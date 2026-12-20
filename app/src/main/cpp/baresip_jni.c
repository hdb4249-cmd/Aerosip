/*
 * AeroSIP Softphone — Thread-Safe Baresip + libre JNI Bridge & Pure-C WAV Recorder
 *
 * Proprietary bridge linking BSD-3-Clause libre/baresip/libopus and Apache-2.0 OpenSSL.
 * Zero GPL / Zero LGPL dependencies.
 *
 * Key safety guarantees:
 *  - Serializes all Baresip/libre API calls with re_thread_enter() / re_thread_leave()
 *    plus a g_engine_running shutdown guard so shutdown never races JNI calls.
 *  - Validates every UA and Call jlong handle against live Baresip lists before
 *    dereferencing (preventing use-after-free when a remote BYE races local hangup).
 *  - Supports RFC 3261 302 Moved Temporarily forwarding on unanswered incoming calls
 *    and SIP REFER blind transfer on established calls.
 *  - Implements a pure-C BSD WAV aufilt ("aerosip_wav_rec") that captures and mixes
 *    TX+RX 16-bit PCM directly to a standard RIFF/WAVE file with zero LGPL libsndfile.
 */

#include <jni.h>
#include <android/log.h>
#include <errno.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>

#include <re.h>
#include <baresip.h>

#define LOG_TAG "AeroSIP-BaresipJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/* Event codes mirrored in BaresipNativeBridge.kt */
#define REG_EVENT_REGISTERING  1
#define REG_EVENT_REGISTERED   2
#define REG_EVENT_FAILED       3
#define REG_EVENT_UNREGISTERED 4

#define CALL_EVENT_INCOMING    10
#define CALL_EVENT_OUTGOING    11
#define CALL_EVENT_RINGING     12
#define CALL_EVENT_ESTABLISHED 13
#define CALL_EVENT_CLOSED      14
#define CALL_EVENT_REMOTE_HOLD 15
#define CALL_EVENT_REMOTE_RES  16
#define CALL_EVENT_TRANSFER    17

#define TRACE_DIR_TX 0
#define TRACE_DIR_RX 1

static JavaVM *g_jvm = NULL;
static jclass g_bridge_cls = NULL;
static jmethodID g_mid_on_reg = NULL;
static jmethodID g_mid_on_call = NULL;
static jmethodID g_mid_on_trace = NULL;

static pthread_t g_re_thread;
static pthread_mutex_t g_lifecycle_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_ready_cond = PTHREAD_COND_INITIALIZER;
static int g_init_status = 0; /* 0 = pending, 1 = ready, -1 = failed */
static atomic_bool g_engine_running = false;
static atomic_bool g_thread_started = false;
static atomic_bool g_verify_tls = true;
static char g_user_agent[128] = "AeroSIP-Softphone/1.0";

static void signal_init_status(int status) {
    pthread_mutex_lock(&g_lifecycle_mutex);
    g_init_status = status;
    pthread_cond_broadcast(&g_ready_cond);
    pthread_mutex_unlock(&g_lifecycle_mutex);
}

/* ============================================================================
 * Pure-C Proprietary WAV Recorder aufilt (Zero LGPL libsndfile)
 * ============================================================================ */

#define WAV_TX_RING_SAMPLES 16000

typedef struct {
    pthread_mutex_t lock;
    FILE *fp;
    bool active;
    uintptr_t call_ptr;
    uint32_t sample_rate;
    uint16_t channels;
    uint32_t data_bytes;
    char path[512];
    int16_t tx_buf[WAV_TX_RING_SAMPLES];
    size_t tx_read_idx;
    size_t tx_write_idx;
    size_t tx_avail;
} wav_recorder_state_t;

static wav_recorder_state_t g_wav_rec = {
    .lock = PTHREAD_MUTEX_INITIALIZER,
    .fp = NULL,
    .active = false,
    .call_ptr = 0,
    .sample_rate = 16000,
    .channels = 1,
    .data_bytes = 0,
    .path = {0},
    .tx_read_idx = 0,
    .tx_write_idx = 0,
    .tx_avail = 0
};

static void wav_write_le16(uint8_t *buf, uint16_t v) {
    buf[0] = (uint8_t)(v & 0xFF);
    buf[1] = (uint8_t)((v >> 8) & 0xFF);
}

static void wav_write_le32(uint8_t *buf, uint32_t v) {
    buf[0] = (uint8_t)(v & 0xFF);
    buf[1] = (uint8_t)((v >> 8) & 0xFF);
    buf[2] = (uint8_t)((v >> 16) & 0xFF);
    buf[3] = (uint8_t)((v >> 24) & 0xFF);
}

static void wav_write_header(FILE *fp, uint32_t sample_rate, uint16_t channels, uint32_t data_bytes) {
    uint8_t hdr[44];
    uint32_t byte_rate = sample_rate * channels * 2;
    uint16_t block_align = (uint16_t)(channels * 2);
    uint32_t riff_size = 36 + data_bytes;

    memcpy(hdr + 0, "RIFF", 4);
    wav_write_le32(hdr + 4, riff_size);
    memcpy(hdr + 8, "WAVE", 4);
    memcpy(hdr + 12, "fmt ", 4);
    wav_write_le32(hdr + 16, 16);             /* PCM chunk size */
    wav_write_le16(hdr + 20, 1);              /* PCM format */
    wav_write_le16(hdr + 22, channels);
    wav_write_le32(hdr + 24, sample_rate);
    wav_write_le32(hdr + 28, byte_rate);
    wav_write_le16(hdr + 32, block_align);
    wav_write_le16(hdr + 34, 16);             /* 16-bit signed PCM */
    memcpy(hdr + 36, "data", 4);
    wav_write_le32(hdr + 40, data_bytes);

    fseek(fp, 0, SEEK_SET);
    fwrite(hdr, 1, sizeof(hdr), fp);
}

static int wav_recorder_start(const char *file_path, uint32_t sample_rate, uintptr_t call_ptr) {
    if (!file_path || file_path[0] == '\0') return EINVAL;
    pthread_mutex_lock(&g_wav_rec.lock);
    if (g_wav_rec.fp) {
        wav_write_header(g_wav_rec.fp, g_wav_rec.sample_rate, g_wav_rec.channels, g_wav_rec.data_bytes);
        fclose(g_wav_rec.fp);
        g_wav_rec.fp = NULL;
    }
    g_wav_rec.fp = fopen(file_path, "wb");
    if (!g_wav_rec.fp) {
        g_wav_rec.active = false;
        g_wav_rec.call_ptr = 0;
        pthread_mutex_unlock(&g_wav_rec.lock);
        return errno ? errno : EIO;
    }
    g_wav_rec.sample_rate = (sample_rate >= 8000 && sample_rate <= 48000) ? sample_rate : 16000;
    g_wav_rec.channels = 1;
    g_wav_rec.data_bytes = 0;
    g_wav_rec.call_ptr = call_ptr;
    g_wav_rec.tx_read_idx = 0;
    g_wav_rec.tx_write_idx = 0;
    g_wav_rec.tx_avail = 0;
    snprintf(g_wav_rec.path, sizeof(g_wav_rec.path), "%s", file_path);
    wav_write_header(g_wav_rec.fp, g_wav_rec.sample_rate, g_wav_rec.channels, 0);
    g_wav_rec.active = true;
    pthread_mutex_unlock(&g_wav_rec.lock);
    return 0;
}

static void wav_recorder_stop_locked(void) {
    g_wav_rec.active = false;
    g_wav_rec.call_ptr = 0;
    g_wav_rec.tx_read_idx = 0;
    g_wav_rec.tx_write_idx = 0;
    g_wav_rec.tx_avail = 0;
    if (g_wav_rec.fp) {
        wav_write_header(g_wav_rec.fp, g_wav_rec.sample_rate, g_wav_rec.channels, g_wav_rec.data_bytes);
        fflush(g_wav_rec.fp);
        fclose(g_wav_rec.fp);
        g_wav_rec.fp = NULL;
    }
}

static void wav_recorder_stop(void) {
    pthread_mutex_lock(&g_wav_rec.lock);
    wav_recorder_stop_locked();
    pthread_mutex_unlock(&g_wav_rec.lock);
}

static void wav_recorder_stop_for_call(uintptr_t call_ptr) {
    if (call_ptr == 0) return;
    pthread_mutex_lock(&g_wav_rec.lock);
    if (g_wav_rec.call_ptr == call_ptr) {
        wav_recorder_stop_locked();
    }
    pthread_mutex_unlock(&g_wav_rec.lock);
}

/* Buffer local microphone (TX) PCM (downmixed to mono) into circular ring buffer for mixing on RX cadence */
static void wav_recorder_push_tx(const struct auframe *af) {
    if (!af || !af->sampv || af->sampc == 0) return;
    if (af->fmt != AUFMT_S16LE) return;

    const int16_t *src = (const int16_t *)af->sampv;
    uint16_t tx_ch = (af->ch == 2) ? 2 : 1;
    size_t frames = af->sampc / tx_ch;
    pthread_mutex_lock(&g_wav_rec.lock);
    if (g_wav_rec.active && g_wav_rec.fp) {
        for (size_t i = 0; i < frames; i++) {
            int16_t sample = (tx_ch == 2)
                ? (int16_t)(((int32_t)src[i * 2] + (int32_t)src[i * 2 + 1]) / 2)
                : src[i];
            if (g_wav_rec.tx_avail == WAV_TX_RING_SAMPLES) {
                g_wav_rec.tx_read_idx = (g_wav_rec.tx_read_idx + 1) % WAV_TX_RING_SAMPLES;
                g_wav_rec.tx_avail--;
            }
            g_wav_rec.tx_buf[g_wav_rec.tx_write_idx] = sample;
            g_wav_rec.tx_write_idx = (g_wav_rec.tx_write_idx + 1) % WAV_TX_RING_SAMPLES;
            g_wav_rec.tx_avail++;
        }
    }
    pthread_mutex_unlock(&g_wav_rec.lock);
}

/* Mix remote RX + buffered local TX sample-by-sample (clamped S16LE) at 1.0x playback speed */
static void wav_recorder_mix_rx_and_write(const struct auframe *af) {
    if (!af || !af->sampv || af->sampc == 0) return;
    if (af->fmt != AUFMT_S16LE) return;

    const int16_t *rx = (const int16_t *)af->sampv;
    int16_t mixed[4096];

    pthread_mutex_lock(&g_wav_rec.lock);
    if (g_wav_rec.active && g_wav_rec.fp) {
        if (g_wav_rec.data_bytes == 0 && af->srate >= 8000 && af->srate <= 48000) {
            g_wav_rec.sample_rate = af->srate;
            g_wav_rec.channels = 1;
        }
        uint16_t rx_ch = (af->ch == 2) ? 2 : 1;
        size_t frames_remaining = af->sampc / rx_ch;
        size_t frame_offset = 0;
        while (frames_remaining > 0) {
            size_t chunk = frames_remaining > 4096 ? 4096 : frames_remaining;
            for (size_t i = 0; i < chunk; i++) {
                int32_t rx_mono;
                if (rx_ch == 2) {
                    size_t base = (frame_offset + i) * 2;
                    rx_mono = ((int32_t)rx[base] + (int32_t)rx[base + 1]) / 2;
                } else {
                    rx_mono = (int32_t)rx[frame_offset + i];
                }
                int32_t tx_sample = 0;
                if (g_wav_rec.tx_avail > 0) {
                    tx_sample = (int32_t)g_wav_rec.tx_buf[g_wav_rec.tx_read_idx];
                    g_wav_rec.tx_read_idx = (g_wav_rec.tx_read_idx + 1) % WAV_TX_RING_SAMPLES;
                    g_wav_rec.tx_avail--;
                }
                int32_t sum = rx_mono + tx_sample;
                if (sum > 32767) sum = 32767;
                if (sum < -32768) sum = -32768;
                mixed[i] = (int16_t)sum;
            }
            size_t written_samples = fwrite(mixed, sizeof(int16_t), chunk, g_wav_rec.fp);
            g_wav_rec.data_bytes += (uint32_t)(written_samples * sizeof(int16_t));
            frame_offset += chunk;
            frames_remaining -= chunk;
        }
    }
    pthread_mutex_unlock(&g_wav_rec.lock);
}

/* Keep aufilt_enc_st and aufilt_dec_st at byte offset 0 in separate structs so
 * libre's mem_deref(*stp) always receives the exact base pointer returned by mem_zalloc(). */
struct wav_enc_st {
    struct aufilt_enc_st af; /* offset 0 */
    uint32_t srate;
    uint16_t ch;
};

struct wav_dec_st {
    struct aufilt_dec_st af; /* offset 0 */
    uint32_t srate;
    uint16_t ch;
};

static int wav_enc_update(struct aufilt_enc_st **stp, void **ctx,
                          const struct aufilt *af, struct aufilt_prm *prm,
                          const struct audio *au) {
    (void)ctx; (void)af; (void)au;
    if (!stp) return EINVAL;
    if (*stp) return 0;
    struct wav_enc_st *st = mem_zalloc(sizeof(*st), NULL);
    if (!st) return ENOMEM;
    st->srate = prm ? prm->srate : 16000;
    st->ch = prm ? (uint16_t)prm->ch : 1;
    *stp = &st->af;
    return 0;
}

static int wav_dec_update(struct aufilt_dec_st **stp, void **ctx,
                          const struct aufilt *af, struct aufilt_prm *prm,
                          const struct audio *au) {
    (void)ctx; (void)af; (void)au;
    if (!stp) return EINVAL;
    if (*stp) return 0;
    struct wav_dec_st *st = mem_zalloc(sizeof(*st), NULL);
    if (!st) return ENOMEM;
    st->srate = prm ? prm->srate : 16000;
    st->ch = prm ? (uint16_t)prm->ch : 1;
    *stp = &st->af;
    return 0;
}

static int wav_enc_handler(struct aufilt_enc_st *st, struct auframe *af) {
    (void)st;
    wav_recorder_push_tx(af);
    return 0;
}

static int wav_dec_handler(struct aufilt_dec_st *st, struct auframe *af) {
    (void)st;
    wav_recorder_mix_rx_and_write(af);
    return 0;
}

static struct aufilt g_aerosip_wav_filt = {
    .name    = "aerosip_wav_rec",
    .encupdh = wav_enc_update,
    .ench    = wav_enc_handler,
    .decupdh = wav_dec_update,
    .dech    = wav_dec_handler
};

/* ============================================================================
 * JNI Thread-Attach & Callback Dispatch Helpers
 * ============================================================================ */

static JNIEnv *attach_jni_env(bool *did_attach) {
    *did_attach = false;
    if (!g_jvm) return NULL;
    JNIEnv *env = NULL;
    jint res = (*g_jvm)->GetEnv(g_jvm, (void **)&env, JNI_VERSION_1_6);
    if (res == JNI_EDETACHED) {
        if ((*g_jvm)->AttachCurrentThread(g_jvm, &env, NULL) == JNI_OK) {
            *did_attach = true;
            return env;
        }
        return NULL;
    }
    return (res == JNI_OK) ? env : NULL;
}

static void detach_jni_env(bool did_attach) {
    if (did_attach && g_jvm) {
        (*g_jvm)->DetachCurrentThread(g_jvm);
    }
}

static void emit_reg_event(struct ua *ua, int code, const char *reason) {
    if (!g_bridge_cls || !g_mid_on_reg) return;
    bool attached = false;
    JNIEnv *env = attach_jni_env(&attached);
    if (!env) return;

    jstring jreason = (*env)->NewStringUTF(env, reason ? reason : "");
    (*env)->CallStaticVoidMethod(env, g_bridge_cls, g_mid_on_reg, (jlong)(uintptr_t)ua, (jint)code, jreason);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (jreason) (*env)->DeleteLocalRef(env, jreason);
    detach_jni_env(attached);
}

static void emit_call_event(struct ua *ua, struct call *call, int code,
                            const char *peer_uri, const char *peer_name,
                            bool has_video, const char *reason) {
    if (!g_bridge_cls || !g_mid_on_call) return;
    bool attached = false;
    JNIEnv *env = attach_jni_env(&attached);
    if (!env) return;

    jstring juri = (*env)->NewStringUTF(env, peer_uri ? peer_uri : "");
    jstring jname = (*env)->NewStringUTF(env, peer_name ? peer_name : "");
    jstring jreason = (*env)->NewStringUTF(env, reason ? reason : "");
    (*env)->CallStaticVoidMethod(
        env, g_bridge_cls, g_mid_on_call,
        (jlong)(uintptr_t)ua, (jlong)(uintptr_t)call,
        (jint)code, juri, jname, (jboolean)has_video, jreason
    );
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (juri) (*env)->DeleteLocalRef(env, juri);
    if (jname) (*env)->DeleteLocalRef(env, jname);
    if (jreason) (*env)->DeleteLocalRef(env, jreason);
    detach_jni_env(attached);
}

static void emit_sip_trace(int dir, const char *transport, const char *raw) {
    if (!g_bridge_cls || !g_mid_on_trace || !raw || raw[0] == '\0') return;
    bool attached = false;
    JNIEnv *env = attach_jni_env(&attached);
    if (!env) return;

    jstring jtrans = (*env)->NewStringUTF(env, transport ? transport : "UDP");
    jstring jraw = (*env)->NewStringUTF(env, raw);
    (*env)->CallStaticVoidMethod(env, g_bridge_cls, g_mid_on_trace, (jint)dir, jtrans, jraw);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (jtrans) (*env)->DeleteLocalRef(env, jtrans);
    if (jraw) (*env)->DeleteLocalRef(env, jraw);
    detach_jni_env(attached);
}

/* ============================================================================
 * Pointer-Liveness Guards (Must be called inside re_thread_enter())
 * ============================================================================ */

static bool is_ua_alive(struct ua *target) {
    if (!target) return false;
    struct le *le;
    for (le = list_head(uag_list()); le; le = le->next) {
        if ((struct ua *)le->data == target) return true;
    }
    return false;
}

static bool is_call_alive(struct call *target) {
    if (!target) return false;
    struct le *ua_le;
    for (ua_le = list_head(uag_list()); ua_le; ua_le = ua_le->next) {
        struct ua *ua = (struct ua *)ua_le->data;
        struct le *call_le;
        for (call_le = list_head(ua_calls(ua)); call_le; call_le = call_le->next) {
            if ((struct call *)call_le->data == target) return true;
        }
    }
    return false;
}

/* ============================================================================
 * Baresip Event & SIP Trace Handlers (Called on libre main thread)
 * ============================================================================ */

static void sip_trace_handler(bool tx, enum sip_transp tp, const struct sa *src,
                              const struct sa *dst, const uint8_t *pkt, size_t len, void *arg) {
    (void)src; (void)dst; (void)arg;
    if (!pkt || len == 0) return;

    size_t copy_len = len < 4095 ? len : 4095;
    char *buf = (char *)malloc(copy_len + 1);
    if (!buf) return;
    memcpy(buf, pkt, copy_len);
    buf[copy_len] = '\0';

    const char *tp_name = "UDP";
    switch (tp) {
        case SIP_TRANSP_TCP: tp_name = "TCP"; break;
        case SIP_TRANSP_TLS: tp_name = "TLS"; break;
        default:             tp_name = "UDP"; break;
    }
    emit_sip_trace(tx ? TRACE_DIR_TX : TRACE_DIR_RX, tp_name, buf);
    free(buf);
}

/* Explicitly map Baresip enum bevent_ev to fixed AeroSIP integer IDs so ordinal
 * shifts across Baresip versions can never silently misroute JNI callbacks. */
static int map_bevent_to_aerosip_id(enum bevent_ev ev, const struct call *call) {
    switch (ev) {
        case BEVENT_REGISTERING:     return REG_EVENT_REGISTERING;
        case BEVENT_REGISTER_OK:     return REG_EVENT_REGISTERED;
        case BEVENT_REGISTER_FAIL:   return REG_EVENT_FAILED;
        case BEVENT_UNREGISTERING:   return REG_EVENT_UNREGISTERED;
        case BEVENT_CALL_INCOMING:   return CALL_EVENT_INCOMING;
        case BEVENT_CALL_OUTGOING:   return CALL_EVENT_OUTGOING;
        case BEVENT_CALL_RINGING:
        case BEVENT_CALL_PROGRESS:   return CALL_EVENT_RINGING;
        case BEVENT_CALL_ESTABLISHED: return CALL_EVENT_ESTABLISHED;
        case BEVENT_CALL_HOLD:       return CALL_EVENT_REMOTE_HOLD;
        case BEVENT_CALL_RESUME:     return CALL_EVENT_REMOTE_RES;
        case BEVENT_CALL_REMOTE_SDP:
            if (!call) return 0;
            return call_is_onhold(call) ? CALL_EVENT_REMOTE_HOLD : CALL_EVENT_REMOTE_RES;
        case BEVENT_CALL_TRANSFER:   return CALL_EVENT_TRANSFER;
        case BEVENT_CALL_CLOSED:     return CALL_EVENT_CLOSED;
        default:                     return 0;
    }
}

static void baresip_event_handler(enum bevent_ev ev, struct bevent *event, void *arg) {
    (void)arg;
    struct ua *ua = bevent_get_ua(event);
    struct call *call = bevent_get_call(event);
    const char *txt = bevent_get_text(event);
    int mapped_id = map_bevent_to_aerosip_id(ev, call);

    switch (mapped_id) {
        case REG_EVENT_REGISTERING:
            emit_reg_event(ua, REG_EVENT_REGISTERING, txt ? txt : "Registering...");
            break;
        case REG_EVENT_REGISTERED:
            emit_reg_event(ua, REG_EVENT_REGISTERED, txt ? txt : "200 OK");
            break;
        case REG_EVENT_FAILED:
            emit_reg_event(ua, REG_EVENT_FAILED, txt ? txt : "Registration failed");
            break;
        case REG_EVENT_UNREGISTERED:
            emit_reg_event(ua, REG_EVENT_UNREGISTERED, txt ? txt : "Unregistered");
            break;
        case CALL_EVENT_INCOMING:
            emit_call_event(ua, call, CALL_EVENT_INCOMING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "Incoming");
            break;
        case CALL_EVENT_OUTGOING:
            emit_call_event(ua, call, CALL_EVENT_OUTGOING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "Outgoing");
            break;
        case CALL_EVENT_RINGING:
            emit_call_event(ua, call, CALL_EVENT_RINGING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "180 Ringing");
            break;
        case CALL_EVENT_ESTABLISHED:
            emit_call_event(ua, call, CALL_EVENT_ESTABLISHED,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "200 OK");
            break;
        case CALL_EVENT_REMOTE_HOLD:
            emit_call_event(ua, call, CALL_EVENT_REMOTE_HOLD,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            "Remote Hold");
            break;
        case CALL_EVENT_REMOTE_RES:
            emit_call_event(ua, call, CALL_EVENT_REMOTE_RES,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            "Remote Resumed");
            break;
        case CALL_EVENT_TRANSFER:
            emit_call_event(ua, call, CALL_EVENT_TRANSFER,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "Transfer");
            break;
        case CALL_EVENT_CLOSED:
            wav_recorder_stop_for_call((uintptr_t)call);
            emit_call_event(ua, call, CALL_EVENT_CLOSED,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            false,
                            txt ? txt : "Call ended");
            break;
        default:
            break;
    }
}

/* ============================================================================
 * Dedicated libre Event Loop Thread
 * ============================================================================ */

static void *baresip_main_thread(void *arg) {
    (void)arg;
    int err = libre_init();
    if (err) {
        LOGE("libre_init failed: %d", err);
        atomic_store(&g_engine_running, false);
        signal_init_status(-1);
        return NULL;
    }

    re_thread_async_init(4);

    struct stat st_ca;
    const char *ca_path = (stat("/apex/com.android.conscrypt/cacerts", &st_ca) == 0 && S_ISDIR(st_ca.st_mode))
        ? "/apex/com.android.conscrypt/cacerts"
        : "/system/etc/security/cacerts";

    char default_conf[1024];
    int conf_len = snprintf(
        default_conf,
        sizeof(default_conf),
        "poll_method             epoll\n"
        "sip_listen              0.0.0.0:0\n"
        "sip_capath              %s\n"
        "sip_verify_server       %s\n"
        "audio_player            aaudio\n"
        "audio_source            aaudio\n"
        "audio_alert             aaudio\n"
        "audio_buffer            20-160\n"
        "audio_jitter_buffer_ms  40-160\n",
        ca_path,
        atomic_load(&g_verify_tls) ? "yes" : "no"
    );

    if (conf_len > 0) {
        size_t len = (size_t)conf_len < sizeof(default_conf) ? (size_t)conf_len : sizeof(default_conf) - 1;
        err = conf_configure_buf((const uint8_t *)default_conf, len);
        if (err) {
            LOGW("conf_configure_buf returned %d", err);
        }
    }

    struct config *cfg = conf_config();
    if (cfg) {
        /* Point OpenSSL to Android's Mainline Conscrypt CA store (API 34+) with legacy fallback
         * so valid Let's Encrypt / DigiCert PBX certificates verify cleanly when verify_server = true. */
        snprintf(cfg->sip.capath, sizeof(cfg->sip.capath), "%s", ca_path);
        cfg->sip.verify_server = atomic_load(&g_verify_tls);
        cfg->sip.verify_client = false;
    }

    err = baresip_init(cfg);
    if (err) {
        LOGE("baresip_init failed: %d", err);
        re_thread_async_close();
        libre_close();
        atomic_store(&g_engine_running, false);
        signal_init_status(-1);
        return NULL;
    }

    err = ua_init(g_user_agent, true, true, true);
    if (err) {
        LOGE("ua_init failed: %d", err);
        baresip_close();
        re_thread_async_close();
        libre_close();
        atomic_store(&g_engine_running, false);
        signal_init_status(-1);
        return NULL;
    }

    /* Load statically compiled BSD/Apache modules explicitly so they register
     * even when no external ~/.baresip/config file exists on Android. */
    conf_modules();
    static const char *kModules[] = {
        "account", "contact", "aaudio", "g711", "g722", "opus",
        "stun", "turn", "ice", "srtp", "dtls_srtp", "natpmp",
        "auconv", "auresamp", NULL
    };
    for (int i = 0; kModules[i] != NULL; i++) {
        module_load(".", kModules[i]);
    }

    /* Register AeroSIP's pure-C BSD WAV recording filter */
    aufilt_register(baresip_aufiltl(), &g_aerosip_wav_filt);
    bevent_register(baresip_event_handler, NULL);

    struct sip *sip = uag_sip();
    if (sip) {
        sip_set_trace_handler(sip, sip_trace_handler);
    }

    atomic_store(&g_engine_running, true);
    signal_init_status(1);
    LOGI("Baresip + libre engine started (BSD-3-Clause)");

    re_main(NULL);

    /* Clean shutdown on the libre main thread */
    atomic_store(&g_engine_running, false);
    wav_recorder_stop();
    bevent_unregister(baresip_event_handler);
    aufilt_unregister(&g_aerosip_wav_filt);
    ua_stop_all(true);
    ua_close();
    mod_close();
    baresip_close();
    re_thread_async_close();
    libre_close();
    LOGI("Baresip + libre engine stopped cleanly");
    return NULL;
}

/* ============================================================================
 * Native APK Signing-Certificate SHA-256 Integrity Check
 * ============================================================================ */

#ifndef EXPECTED_CERT_SHA256
#define EXPECTED_CERT_SHA256 ""
#endif

static int hex_nibble(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return 10 + (c - 'a');
    if (c >= 'A' && c <= 'F') return 10 + (c - 'A');
    return -1;
}

static bool parse_expected_sha256(const char *hex, uint8_t out[32]) {
    if (!hex) return false;
    size_t idx = 0;
    size_t i = 0;
    while (hex[i] != '\0') {
        if (hex[i] == ':' || hex[i] == ' ') {
            i++;
            continue;
        }
        int hi = hex_nibble(hex[i]);
        if (hi < 0 || hex[i + 1] == '\0') return false;
        int lo = hex_nibble(hex[i + 1]);
        if (lo < 0 || idx >= 32) return false;
        out[idx++] = (uint8_t)((hi << 4) | lo);
        i += 2;
    }
    return idx == 32;
}

static void clear_jni_exception(JNIEnv *env) {
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
    }
}

static bool verify_signing_cert_sha256(JNIEnv *env) {
    const char *expected_hex = EXPECTED_CERT_SHA256;
    if (!expected_hex || expected_hex[0] == '\0') {
        return true;
    }

    uint8_t expected[32];
    if (!parse_expected_sha256(expected_hex, expected)) {
        LOGE("Configured EXPECTED_CERT_SHA256 is malformed");
        return false;
    }

    bool matched = false;
    jobject app = NULL;
    jobject pm = NULL;
    jstring pkg_name = NULL;
    jobject pkg_info = NULL;
    jobject signing_info = NULL;
    jobjectArray sig_array = NULL;
    jclass md_cls = NULL;
    jobject md = NULL;
    jstring algo = NULL;

    jclass at_cls = (*env)->FindClass(env, "android/app/ActivityThread");
    if (!at_cls) { clear_jni_exception(env); goto done; }
    jmethodID mid_cur_app = (*env)->GetStaticMethodID(env, at_cls, "currentApplication", "()Landroid/app/Application;");
    if (!mid_cur_app) { clear_jni_exception(env); (*env)->DeleteLocalRef(env, at_cls); goto done; }
    app = (*env)->CallStaticObjectMethod(env, at_cls, mid_cur_app);
    (*env)->DeleteLocalRef(env, at_cls);
    if (!app || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

    jclass ctx_cls = (*env)->GetObjectClass(env, app);
    jmethodID mid_get_pm = (*env)->GetMethodID(env, ctx_cls, "getPackageManager", "()Landroid/content/pm/PackageManager;");
    jmethodID mid_get_pkg = (*env)->GetMethodID(env, ctx_cls, "getPackageName", "()Ljava/lang/String;");
    if (!mid_get_pm || !mid_get_pkg) {
        clear_jni_exception(env);
        (*env)->DeleteLocalRef(env, ctx_cls);
        goto done;
    }
    pm = (*env)->CallObjectMethod(env, app, mid_get_pm);
    pkg_name = (jstring)(*env)->CallObjectMethod(env, app, mid_get_pkg);
    (*env)->DeleteLocalRef(env, ctx_cls);
    if (!pm || !pkg_name || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

    jint sdk_int = 0;
    jclass ver_cls = (*env)->FindClass(env, "android/os/Build$VERSION");
    if (ver_cls) {
        jfieldID fid_sdk = (*env)->GetStaticFieldID(env, ver_cls, "SDK_INT", "I");
        if (fid_sdk) sdk_int = (*env)->GetStaticIntField(env, ver_cls, fid_sdk);
        (*env)->DeleteLocalRef(env, ver_cls);
    }
    clear_jni_exception(env);

    jclass pm_cls = (*env)->GetObjectClass(env, pm);
    jmethodID mid_get_pkg_info = (*env)->GetMethodID(env, pm_cls, "getPackageInfo", "(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;");
    (*env)->DeleteLocalRef(env, pm_cls);
    if (!mid_get_pkg_info) { clear_jni_exception(env); goto done; }

    const jint flags = (sdk_int >= 28) ? 0x08000000 /* GET_SIGNING_CERTIFICATES */ : 0x00000040 /* GET_SIGNATURES */;
    pkg_info = (*env)->CallObjectMethod(env, pm, mid_get_pkg_info, pkg_name, flags);
    if (!pkg_info || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

    jclass pi_cls = (*env)->GetObjectClass(env, pkg_info);
    if (sdk_int >= 28) {
        jfieldID fid_si = (*env)->GetFieldID(env, pi_cls, "signingInfo", "Landroid/content/pm/SigningInfo;");
        if (fid_si) signing_info = (*env)->GetObjectField(env, pkg_info, fid_si);
        (*env)->DeleteLocalRef(env, pi_cls);
        if (!signing_info || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

        jclass si_cls = (*env)->GetObjectClass(env, signing_info);
        jmethodID mid_multi = (*env)->GetMethodID(env, si_cls, "hasMultipleSigners", "()Z");
        jmethodID mid_apk = (*env)->GetMethodID(env, si_cls, "getApkContentsSigners", "()[Landroid/content/pm/Signature;");
        jmethodID mid_hist = (*env)->GetMethodID(env, si_cls, "getSigningCertificateHistory", "()[Landroid/content/pm/Signature;");
        (*env)->DeleteLocalRef(env, si_cls);
        if (!mid_multi || !mid_apk || !mid_hist) { clear_jni_exception(env); goto done; }

        jboolean has_multi = (*env)->CallBooleanMethod(env, signing_info, mid_multi);
        sig_array = (jobjectArray)(*env)->CallObjectMethod(env, signing_info, has_multi ? mid_apk : mid_hist);
    } else {
        jfieldID fid_sigs = (*env)->GetFieldID(env, pi_cls, "signatures", "[Landroid/content/pm/Signature;");
        if (fid_sigs) sig_array = (jobjectArray)(*env)->GetObjectField(env, pkg_info, fid_sigs);
        (*env)->DeleteLocalRef(env, pi_cls);
    }
    if (!sig_array || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

    md_cls = (*env)->FindClass(env, "java/security/MessageDigest");
    if (!md_cls) { clear_jni_exception(env); goto done; }
    jmethodID mid_md_inst = (*env)->GetStaticMethodID(env, md_cls, "getInstance", "(Ljava/lang/String;)Ljava/security/MessageDigest;");
    jmethodID mid_md_digest = (*env)->GetMethodID(env, md_cls, "digest", "([B)[B");
    if (!mid_md_inst || !mid_md_digest) { clear_jni_exception(env); goto done; }

    algo = (*env)->NewStringUTF(env, "SHA-256");
    if (!algo) { clear_jni_exception(env); goto done; }
    md = (*env)->CallStaticObjectMethod(env, md_cls, mid_md_inst, algo);
    if (!md || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); goto done; }

    jclass sig_cls = (*env)->FindClass(env, "android/content/pm/Signature");
    if (!sig_cls) { clear_jni_exception(env); goto done; }
    jmethodID mid_sig_bytes = (*env)->GetMethodID(env, sig_cls, "toByteArray", "()[B");
    (*env)->DeleteLocalRef(env, sig_cls);
    if (!mid_sig_bytes) { clear_jni_exception(env); goto done; }

    jsize count = (*env)->GetArrayLength(env, sig_array);
    for (jsize i = 0; i < count; i++) {
        jobject sig = (*env)->GetObjectArrayElement(env, sig_array, i);
        if (!sig) continue;
        jbyteArray raw = (jbyteArray)(*env)->CallObjectMethod(env, sig, mid_sig_bytes);
        (*env)->DeleteLocalRef(env, sig);
        if (!raw || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); continue; }

        jbyteArray digest = (jbyteArray)(*env)->CallObjectMethod(env, md, mid_md_digest, raw);
        (*env)->DeleteLocalRef(env, raw);
        if (!digest || (*env)->ExceptionCheck(env)) { clear_jni_exception(env); continue; }

        if ((*env)->GetArrayLength(env, digest) == 32) {
            jbyte buf[32];
            (*env)->GetByteArrayRegion(env, digest, 0, 32, buf);
            uint8_t diff = 0;
            for (int k = 0; k < 32; k++) {
                diff |= (uint8_t)((uint8_t)buf[k] ^ expected[k]);
            }
            if (diff == 0) {
                matched = true;
            }
        }
        (*env)->DeleteLocalRef(env, digest);
        if (matched) break;
    }

done:
    clear_jni_exception(env);
    if (algo) (*env)->DeleteLocalRef(env, algo);
    if (md) (*env)->DeleteLocalRef(env, md);
    if (md_cls) (*env)->DeleteLocalRef(env, md_cls);
    if (sig_array) (*env)->DeleteLocalRef(env, sig_array);
    if (signing_info) (*env)->DeleteLocalRef(env, signing_info);
    if (pkg_info) (*env)->DeleteLocalRef(env, pkg_info);
    if (pkg_name) (*env)->DeleteLocalRef(env, pkg_name);
    if (pm) (*env)->DeleteLocalRef(env, pm);
    if (app) (*env)->DeleteLocalRef(env, app);
    return matched;
}

/* ============================================================================
 * JNI Lifecycle & Dynamically Registered Native Methods
 * ============================================================================ */

static void jni_nativeSetTlsVerify(
    JNIEnv *env, jclass clazz, jboolean verify
) {
    (void)env; (void)clazz;
    bool enable = (verify == JNI_TRUE);
    atomic_store(&g_verify_tls, enable);
    if (!atomic_load(&g_engine_running)) return;

    re_thread_enter();
    if (atomic_load(&g_engine_running)) {
        struct config *cfg = conf_config();
        if (cfg) {
            cfg->sip.verify_server = enable;
            cfg->sip.verify_client = false;
        }
        /* Do not call one-way tls_disable_verify_server(uag_tls()) because toggling
         * verify back ON cannot re-enable it on a live TLS/WSS context. BaresipCoreHost
         * restarts the engine when idle so both uag_tls() and wss_tls reflect this flag. */
    }
    re_thread_leave();
}

static jboolean jni_nativeInit(
    JNIEnv *env, jclass clazz, jstring jUserAgent, jboolean jVerifyTls
) {
    (void)clazz;
    if (!verify_signing_cert_sha256(env)) {
        LOGE("APK signing certificate mismatch; refusing native engine startup");
        return JNI_FALSE;
    }
    pthread_mutex_lock(&g_lifecycle_mutex);
    if (atomic_load(&g_thread_started)) {
        struct timespec ts;
        clock_gettime(CLOCK_REALTIME, &ts);
        ts.tv_sec += 3;
        while (g_init_status == 0) {
            if (pthread_cond_timedwait(&g_ready_cond, &g_lifecycle_mutex, &ts) == ETIMEDOUT) {
                break;
            }
        }
        bool ready = (g_init_status == 1) && atomic_load(&g_engine_running);
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return ready ? JNI_TRUE : JNI_FALSE;
    }

    atomic_store(&g_verify_tls, jVerifyTls ? true : false);
    if (jUserAgent) {
        const char *ua_str = (*env)->GetStringUTFChars(env, jUserAgent, NULL);
        if (ua_str) {
            snprintf(g_user_agent, sizeof(g_user_agent), "%s", ua_str);
            (*env)->ReleaseStringUTFChars(env, jUserAgent, ua_str);
        }
    }

    g_init_status = 0;
    int rc = pthread_create(&g_re_thread, NULL, baresip_main_thread, NULL);
    if (rc != 0) {
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return JNI_FALSE;
    }
    atomic_store(&g_thread_started, true);

    /* Block until baresip_main_thread finishes libre_init/baresip_init/ua_init
     * and sets g_engine_running = true (up to 3s timeout), preventing first-REGISTER races. */
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    ts.tv_sec += 3;
    while (g_init_status == 0) {
        int wrc = pthread_cond_timedwait(&g_ready_cond, &g_lifecycle_mutex, &ts);
        if (wrc == ETIMEDOUT) {
            LOGE("Timed out waiting for Baresip engine startup");
            break;
        }
    }

    bool ready = (g_init_status == 1) && atomic_load(&g_engine_running);
    if (!ready && g_init_status == -1) {
        pthread_mutex_unlock(&g_lifecycle_mutex);
        pthread_join(g_re_thread, NULL);
        pthread_mutex_lock(&g_lifecycle_mutex);
        atomic_store(&g_thread_started, false);
        g_init_status = 0;
    }
    pthread_mutex_unlock(&g_lifecycle_mutex);
    return ready ? JNI_TRUE : JNI_FALSE;
}

static void jni_nativeShutdown(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    pthread_mutex_lock(&g_lifecycle_mutex);
    if (atomic_load(&g_thread_started)) {
        if (atomic_load(&g_engine_running)) {
            re_thread_enter();
            re_cancel();
            re_thread_leave();
        }
        pthread_mutex_unlock(&g_lifecycle_mutex);
        pthread_join(g_re_thread, NULL);
        pthread_mutex_lock(&g_lifecycle_mutex);
        atomic_store(&g_thread_started, false);
        g_init_status = 0;
    }
    pthread_mutex_unlock(&g_lifecycle_mutex);
}

static jlong jni_nativeAddAccount(
    JNIEnv *env, jclass clazz, jstring jAccountLine
) {
    (void)clazz;
    if (!atomic_load(&g_engine_running) || !jAccountLine) return 0L;

    const char *aor_line = (*env)->GetStringUTFChars(env, jAccountLine, NULL);
    if (!aor_line) return 0L;

    struct ua *ua = NULL;
    re_thread_enter();
    if (atomic_load(&g_engine_running)) {
        int err = ua_alloc(&ua, aor_line);
        if (err) {
            LOGE("ua_alloc failed (%d) for account", err);
            ua = NULL;
        }
    }
    re_thread_leave();

    (*env)->ReleaseStringUTFChars(env, jAccountLine, aor_line);
    return (jlong)(uintptr_t)ua;
}

static void jni_nativeRemoveAccount(JNIEnv *env, jclass clazz, jlong uaPtr) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || uaPtr == 0L) return;

    re_thread_enter();
    struct ua *ua = (struct ua *)(uintptr_t)uaPtr;
    if (atomic_load(&g_engine_running) && is_ua_alive(ua)) {
        ua_unregister(ua);
        mem_deref(ua);
    }
    re_thread_leave();
}

static void jni_nativeRefreshRegisters(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running)) return;

    re_thread_enter();
    if (atomic_load(&g_engine_running)) {
        struct le *le;
        for (le = list_head(uag_list()); le; le = le->next) {
            struct ua *ua = (struct ua *)le->data;
            ua_register(ua);
        }
    }
    re_thread_leave();
}

static jlong jni_nativePlaceCall(
    JNIEnv *env, jclass clazz, jlong uaPtr, jstring jTargetUri, jboolean isVideo
) {
    (void)clazz;
    if (!atomic_load(&g_engine_running) || uaPtr == 0L || !jTargetUri) return 0L;

    const char *uri = (*env)->GetStringUTFChars(env, jTargetUri, NULL);
    if (!uri) return 0L;

    struct call *call = NULL;
    re_thread_enter();
    struct ua *ua = (struct ua *)(uintptr_t)uaPtr;
    if (atomic_load(&g_engine_running) && is_ua_alive(ua)) {
        enum vidmode vm = isVideo ? VIDMODE_ON : VIDMODE_OFF;
        int err = ua_connect(ua, &call, NULL, uri, vm);
        if (err) {
            LOGE("ua_connect failed: %d", err);
            call = NULL;
        }
    }
    re_thread_leave();

    (*env)->ReleaseStringUTFChars(env, jTargetUri, uri);
    return (jlong)(uintptr_t)call;
}

static void jni_nativeAnswerCall(
    JNIEnv *env, jclass clazz, jlong callPtr, jboolean isVideo
) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        enum vidmode vm = isVideo ? VIDMODE_ON : VIDMODE_OFF;
        call_answer(call, 200, vm);
    }
    re_thread_leave();
}

static void jni_nativeHangupCall(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call) && call_state(call) != CALL_STATE_TERMINATED) {
        call_hangup(call, 0, NULL);
    }
    re_thread_leave();
}

static void jni_nativeSetHold(
    JNIEnv *env, jclass clazz, jlong callPtr, jboolean hold
) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        call_hold(call, hold ? true : false);
    }
    re_thread_leave();
}

static void jni_nativeSetMute(
    JNIEnv *env, jclass clazz, jlong callPtr, jboolean mute
) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        struct audio *au = call_audio(call);
        if (au) {
            audio_mute(au, mute ? true : false);
        }
    }
    re_thread_leave();
}

static void jni_nativeSendDtmf(
    JNIEnv *env, jclass clazz, jlong callPtr, jchar digit
) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        call_send_digit(call, (char)digit);
        call_send_digit(call, KEYCODE_REL);
    }
    re_thread_leave();
}

static void jni_nativeTransferCall(
    JNIEnv *env, jclass clazz, jlong callPtr, jstring jTargetUri
) {
    (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L || !jTargetUri) return;

    const char *target = (*env)->GetStringUTFChars(env, jTargetUri, NULL);
    if (!target) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        enum call_state st = call_state(call);
        if (st == CALL_STATE_TERMINATED) {
            re_thread_leave();
            (*env)->ReleaseStringUTFChars(env, jTargetUri, target);
            return;
        }
        char clean_target[512];
        size_t out_idx = 0;
        for (size_t i = 0; target[i] != '\0' && out_idx + 1 < sizeof(clean_target); i++) {
            if (target[i] == '\r' || target[i] == '\n') continue;
            clean_target[out_idx++] = target[i];
        }
        clean_target[out_idx] = '\0';
        if (clean_target[0] != '\0') {
            if (st == CALL_STATE_INCOMING || st == CALL_STATE_EARLY) {
                /* RFC 3261 302 Moved Temporarily via ua_hangupf so Baresip emits
                 * BEVENT_CALL_CLOSED and cleans up call state properly. */
                struct ua *owner_ua = call_get_ua(call);
                if (owner_ua) {
                    ua_hangupf(owner_ua, call, 302, "Moved Temporarily", "Contact: <%s>\r\n", clean_target);
                }
            } else {
                /* RFC 3515 REFER blind transfer for established calls */
                call_transfer(call, clean_target);
            }
        }
    }
    re_thread_leave();

    (*env)->ReleaseStringUTFChars(env, jTargetUri, target);
}

static jboolean jni_nativeStartRecording(
    JNIEnv *env, jclass clazz, jlong callPtr, jstring jFilePath, jint sampleRate
) {
    (void)clazz;
    if (!jFilePath) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, jFilePath, NULL);
    if (!path) return JNI_FALSE;

    int rc = wav_recorder_start(path, (uint32_t)sampleRate, (uintptr_t)callPtr);
    (*env)->ReleaseStringUTFChars(env, jFilePath, path);
    return (rc == 0) ? JNI_TRUE : JNI_FALSE;
}

static void jni_nativeStopRecording(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)env; (void)clazz;
    wav_recorder_stop_for_call((uintptr_t)callPtr);
}

static jstring jni_nativeGetCallStats(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)clazz;
    char out[256] = "N/A|0.0|0.0|0.0|0.0|0.0|NONE";
    if (!atomic_load(&g_engine_running) || callPtr == 0L) {
        return (*env)->NewStringUTF(env, out);
    }

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        struct audio *au = call_audio(call);
        if (au) {
            const struct stream *s = audio_strm(au);
            const struct aucodec *ac_tx = audio_codec(au, true);
            const struct rtcp_stats *rtcp = s ? stream_rtcp_stats(s) : NULL;

            const char *codec_name = (ac_tx && ac_tx->name) ? ac_tx->name : "N/A";
            double jitter_ms = rtcp ? (1.0 * rtcp->rx.jit / 1000.0) : 0.0;
            double rtt_ms = rtcp ? (1.0 * rtcp->rtt / 1000.0) : 0.0;
            double loss_pct = 0.0;
            if (rtcp && rtcp->rx.lost > 0) {
                uint32_t rx_pkts = stream_metric_get_rx_n_packets(s);
                uint64_t total = (uint64_t)rx_pkts + (uint64_t)rtcp->rx.lost;
                if (total > 0) {
                    loss_pct = (100.0 * (double)rtcp->rx.lost) / (double)total;
                }
            }
            bool has_rtcp = rtcp && (rtcp->rx.sent > 0 || rtcp->tx.sent > 0);
            float mos = has_rtcp
                ? (float)(4.5 - (loss_pct * 0.1) - (jitter_ms > 30.0 ? 0.3 : 0.0))
                : 0.0f;
            if (has_rtcp) {
                if (mos < 1.0f) mos = 1.0f;
                if (mos > 4.9f) mos = 4.9f;
            }
            double rx_kbps = s ? ((double)stream_metric_get_rx_bitrate(s) / 1000.0) : 0.0;
            if (rx_kbps < 0.0) rx_kbps = 0.0;

            const char *enc_label = (s && stream_is_secure(s)) ? "SRTP" : "RTP";
            snprintf(
                out, sizeof(out),
                "%s|%.2f|%.2f|%.2f|%.1f|%.1f|%s",
                codec_name, mos, jitter_ms, loss_pct, rx_kbps, rtt_ms, enc_label
            );
        }
    }
    re_thread_leave();

    return (*env)->NewStringUTF(env, out);
}

static const JNINativeMethod g_native_methods[] = {
    { "nativeInit",           "(Ljava/lang/String;Z)Z",   (void *)jni_nativeInit },
    { "nativeSetTlsVerify",   "(Z)V",                     (void *)jni_nativeSetTlsVerify },
    { "nativeShutdown",       "()V",                      (void *)jni_nativeShutdown },
    { "nativeAddAccount",     "(Ljava/lang/String;)J",    (void *)jni_nativeAddAccount },
    { "nativeRemoveAccount",  "(J)V",                     (void *)jni_nativeRemoveAccount },
    { "nativeRefreshRegisters", "()V",                    (void *)jni_nativeRefreshRegisters },
    { "nativePlaceCall",      "(JLjava/lang/String;Z)J",  (void *)jni_nativePlaceCall },
    { "nativeAnswerCall",     "(JZ)V",                    (void *)jni_nativeAnswerCall },
    { "nativeHangupCall",     "(J)V",                     (void *)jni_nativeHangupCall },
    { "nativeSetHold",        "(JZ)V",                    (void *)jni_nativeSetHold },
    { "nativeSetMute",        "(JZ)V",                    (void *)jni_nativeSetMute },
    { "nativeSendDtmf",       "(JC)V",                    (void *)jni_nativeSendDtmf },
    { "nativeTransferCall",   "(JLjava/lang/String;)V",   (void *)jni_nativeTransferCall },
    { "nativeStartRecording", "(JLjava/lang/String;I)Z",  (void *)jni_nativeStartRecording },
    { "nativeStopRecording",  "(J)V",                     (void *)jni_nativeStopRecording },
    { "nativeGetCallStats",   "(J)Ljava/lang/String;",    (void *)jni_nativeGetCallStats }
};

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_jvm = vm;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }

    jclass local_cls = (*env)->FindClass(env, "com/example/voip/BaresipNativeBridge");
    if (!local_cls) return JNI_ERR;

    g_bridge_cls = (jclass)(*env)->NewGlobalRef(env, local_cls);
    (*env)->DeleteLocalRef(env, local_cls);
    if (!g_bridge_cls) return JNI_ERR;

    if ((*env)->RegisterNatives(
            env,
            g_bridge_cls,
            g_native_methods,
            (jint)(sizeof(g_native_methods) / sizeof(g_native_methods[0]))) < 0) {
        (*env)->DeleteGlobalRef(env, g_bridge_cls);
        g_bridge_cls = NULL;
        return JNI_ERR;
    }

    g_mid_on_reg = (*env)->GetStaticMethodID(env, g_bridge_cls, "onRegistrationEvent", "(JILjava/lang/String;)V");
    g_mid_on_call = (*env)->GetStaticMethodID(env, g_bridge_cls, "onCallEvent", "(JJILjava/lang/String;Ljava/lang/String;ZLjava/lang/String;)V");
    g_mid_on_trace = (*env)->GetStaticMethodID(env, g_bridge_cls, "onSipTrace", "(ILjava/lang/String;Ljava/lang/String;)V");
    if (!g_mid_on_reg || !g_mid_on_call || !g_mid_on_trace) {
        (*env)->DeleteGlobalRef(env, g_bridge_cls);
        g_bridge_cls = NULL;
        return JNI_ERR;
    }

    return JNI_VERSION_1_6;
}

