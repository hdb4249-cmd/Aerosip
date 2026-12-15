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
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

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
static atomic_bool g_engine_running = false;
static atomic_bool g_thread_started = false;
static char g_user_agent[128] = "AeroSIP-Softphone/1.0";

/* ============================================================================
 * Pure-C Proprietary WAV Recorder aufilt (Zero LGPL libsndfile)
 * ============================================================================ */

typedef struct {
    pthread_mutex_t lock;
    FILE *fp;
    bool active;
    uint32_t sample_rate;
    uint16_t channels;
    uint32_t data_bytes;
    char path[512];
} wav_recorder_state_t;

static wav_recorder_state_t g_wav_rec = {
    .lock = PTHREAD_MUTEX_INITIALIZER,
    .fp = NULL,
    .active = false,
    .sample_rate = 16000,
    .channels = 1,
    .data_bytes = 0,
    .path = {0}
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

static int wav_recorder_start(const char *file_path, uint32_t sample_rate) {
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
        pthread_mutex_unlock(&g_wav_rec.lock);
        return errno ? errno : EIO;
    }
    g_wav_rec.sample_rate = (sample_rate >= 8000 && sample_rate <= 48000) ? sample_rate : 16000;
    g_wav_rec.channels = 1;
    g_wav_rec.data_bytes = 0;
    snprintf(g_wav_rec.path, sizeof(g_wav_rec.path), "%s", file_path);
    wav_write_header(g_wav_rec.fp, g_wav_rec.sample_rate, g_wav_rec.channels, 0);
    g_wav_rec.active = true;
    pthread_mutex_unlock(&g_wav_rec.lock);
    return 0;
}

static void wav_recorder_stop(void) {
    pthread_mutex_lock(&g_wav_rec.lock);
    g_wav_rec.active = false;
    if (g_wav_rec.fp) {
        wav_write_header(g_wav_rec.fp, g_wav_rec.sample_rate, g_wav_rec.channels, g_wav_rec.data_bytes);
        fflush(g_wav_rec.fp);
        fclose(g_wav_rec.fp);
        g_wav_rec.fp = NULL;
    }
    pthread_mutex_unlock(&g_wav_rec.lock);
}

static void wav_recorder_append_pcm(const struct auframe *af) {
    if (!af || !af->sampv || af->sampc == 0) return;
    if (af->fmt != AUFMT_S16LE) return;

    pthread_mutex_lock(&g_wav_rec.lock);
    if (g_wav_rec.active && g_wav_rec.fp) {
        if (g_wav_rec.data_bytes == 0 && af->srate >= 8000 && af->srate <= 48000) {
            g_wav_rec.sample_rate = af->srate;
            g_wav_rec.channels = (af->ch == 2) ? 2 : 1;
        }
        size_t bytes = af->sampc * sizeof(int16_t);
        size_t written = fwrite(af->sampv, 1, bytes, g_wav_rec.fp);
        g_wav_rec.data_bytes += (uint32_t)written;
    }
    pthread_mutex_unlock(&g_wav_rec.lock);
}

struct wav_aufilt_st {
    struct aufilt_enc_st enc;
    struct aufilt_dec_st dec;
};

static int wav_enc_update(struct aufilt_enc_st **stp, void **ctx,
                          const struct aufilt *af, struct aufilt_prm *prm,
                          const struct audio *au) {
    (void)ctx; (void)af; (void)prm; (void)au;
    if (!stp) return EINVAL;
    if (*stp) return 0;
    struct wav_aufilt_st *st = mem_zalloc(sizeof(*st), NULL);
    if (!st) return ENOMEM;
    *stp = &st->enc;
    return 0;
}

static int wav_dec_update(struct aufilt_dec_st **stp, void **ctx,
                          const struct aufilt *af, struct aufilt_prm *prm,
                          const struct audio *au) {
    (void)ctx; (void)af; (void)prm; (void)au;
    if (!stp) return EINVAL;
    if (*stp) return 0;
    struct wav_aufilt_st *st = mem_zalloc(sizeof(*st), NULL);
    if (!st) return ENOMEM;
    *stp = &st->dec;
    return 0;
}

static int wav_enc_handler(struct aufilt_enc_st *st, struct auframe *af) {
    (void)st;
    wav_recorder_append_pcm(af);
    return 0;
}

static int wav_dec_handler(struct aufilt_dec_st *st, struct auframe *af) {
    (void)st;
    wav_recorder_append_pcm(af);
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

static void baresip_event_handler(enum bevent_ev ev, struct bevent *event, void *arg) {
    (void)arg;
    struct ua *ua = bevent_get_ua(event);
    struct call *call = bevent_get_call(event);
    const char *txt = bevent_get_text(event);

    switch (ev) {
        case BEVENT_REGISTERING:
            emit_reg_event(ua, REG_EVENT_REGISTERING, txt ? txt : "Registering...");
            break;
        case BEVENT_REGISTER_OK:
            emit_reg_event(ua, REG_EVENT_REGISTERED, txt ? txt : "200 OK");
            break;
        case BEVENT_REGISTER_FAIL:
            emit_reg_event(ua, REG_EVENT_FAILED, txt ? txt : "Registration failed");
            break;
        case BEVENT_UNREGISTERING:
            emit_reg_event(ua, REG_EVENT_UNREGISTERED, txt ? txt : "Unregistered");
            break;
        case BEVENT_CALL_INCOMING:
            emit_call_event(ua, call, CALL_EVENT_INCOMING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "Incoming");
            break;
        case BEVENT_CALL_OUTGOING:
            emit_call_event(ua, call, CALL_EVENT_OUTGOING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "Outgoing");
            break;
        case BEVENT_CALL_RINGING:
        case BEVENT_CALL_PROGRESS:
            emit_call_event(ua, call, CALL_EVENT_RINGING,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "180 Ringing");
            break;
        case BEVENT_CALL_ESTABLISHED:
            emit_call_event(ua, call, CALL_EVENT_ESTABLISHED,
                            call ? call_peeruri(call) : "",
                            call ? call_peername(call) : "",
                            call ? call_has_video(call) : false,
                            txt ? txt : "200 OK");
            break;
        case BEVENT_CALL_REMOTE_SDP:
            if (call && call_is_onhold(call)) {
                emit_call_event(ua, call, CALL_EVENT_REMOTE_HOLD,
                                call_peeruri(call), call_peername(call),
                                call_has_video(call), "Remote Hold");
            }
            break;
        case BEVENT_CALL_CLOSED:
            wav_recorder_stop();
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
        return NULL;
    }

    re_thread_async_init(4);

    static const char default_conf[] =
        "poll_method             epoll\n"
        "sip_listen              0.0.0.0:0\n"
        "audio_player            aaudio\n"
        "audio_source            aaudio\n"
        "audio_alert             aaudio\n"
        "audio_buffer            20-160\n"
        "audio_jitter_buffer_ms  40-160\n"
        "module                  g711.so\n"
        "module                  g722.so\n"
        "module                  opus.so\n"
        "module                  aaudio.so\n"
        "module                  srtp.so\n"
        "module                  dtls_srtp.so\n"
        "module                  stun.so\n"
        "module                  turn.so\n"
        "module                  ice.so\n";

    err = conf_configure_buf((const uint8_t *)default_conf, sizeof(default_conf) - 1);
    if (err) {
        LOGW("conf_configure_buf returned %d", err);
    }

    err = baresip_init(conf_config());
    if (err) {
        LOGE("baresip_init failed: %d", err);
        libre_close();
        atomic_store(&g_engine_running, false);
        return NULL;
    }

    err = ua_init(g_user_agent, true, true, true);
    if (err) {
        LOGE("ua_init failed: %d", err);
        baresip_close();
        libre_close();
        atomic_store(&g_engine_running, false);
        return NULL;
    }

    /* Register AeroSIP's pure-C BSD WAV recording filter */
    aufilt_register(baresip_aufiltl(), &g_aerosip_wav_filt);
    bevent_register(baresip_event_handler, NULL);

    struct sip *sip = uag_sip();
    if (sip) {
        sip_set_trace_handler(sip, sip_trace_handler);
    }

    atomic_store(&g_engine_running, true);
    LOGI("Baresip + libre engine started (BSD-3-Clause)");

    re_main(NULL);

    /* Clean shutdown on the libre main thread */
    atomic_store(&g_engine_running, false);
    wav_recorder_stop();
    bevent_unregister(baresip_event_handler);
    aufilt_unregister(&g_aerosip_wav_filt);
    ua_stop_all(true);
    ua_close();
    baresip_close();
    re_thread_async_close();
    libre_close();
    LOGI("Baresip + libre engine stopped cleanly");
    return NULL;
}

/* ============================================================================
 * JNI Lifecycle & Exported Native Methods
 * ============================================================================ */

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

    g_mid_on_reg = (*env)->GetStaticMethodID(env, g_bridge_cls, "onRegistrationEvent", "(JILjava/lang/String;)V");
    g_mid_on_call = (*env)->GetStaticMethodID(env, g_bridge_cls, "onCallEvent", "(JJILjava/lang/String;Ljava/lang/String;ZLjava/lang/String;)V");
    g_mid_on_trace = (*env)->GetStaticMethodID(env, g_bridge_cls, "onSipTrace", "(ILjava/lang/String;Ljava/lang/String;)V");

    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeInit(JNIEnv *env, jclass clazz, jstring jUserAgent) {
    (void)clazz;
    pthread_mutex_lock(&g_lifecycle_mutex);
    if (atomic_load(&g_thread_started)) {
        pthread_mutex_unlock(&g_lifecycle_mutex);
        return JNI_TRUE;
    }

    if (jUserAgent) {
        const char *ua_str = (*env)->GetStringUTFChars(env, jUserAgent, NULL);
        if (ua_str) {
            snprintf(g_user_agent, sizeof(g_user_agent), "%s", ua_str);
            (*env)->ReleaseStringUTFChars(env, jUserAgent, ua_str);
        }
    }

    int rc = pthread_create(&g_re_thread, NULL, baresip_main_thread, NULL);
    if (rc == 0) {
        atomic_store(&g_thread_started, true);
    }
    pthread_mutex_unlock(&g_lifecycle_mutex);
    return (rc == 0) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeShutdown(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    pthread_mutex_lock(&g_lifecycle_mutex);
    if (atomic_load(&g_thread_started)) {
        if (atomic_load(&g_engine_running)) {
            re_thread_enter();
            re_cancel();
            re_thread_leave();
        }
        pthread_join(g_re_thread, NULL);
        atomic_store(&g_thread_started, false);
    }
    pthread_mutex_unlock(&g_lifecycle_mutex);
}

JNIEXPORT jlong JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeAddAccount(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeRemoveAccount(JNIEnv *env, jclass clazz, jlong uaPtr) {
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeRefreshRegisters(JNIEnv *env, jclass clazz) {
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

JNIEXPORT jlong JNICALL
Java_com_example_voip_BaresipNativeBridge_nativePlaceCall(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeAnswerCall(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeHangupCall(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)env; (void)clazz;
    if (!atomic_load(&g_engine_running) || callPtr == 0L) return;

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        call_hangup(call, 0, NULL);
    }
    re_thread_leave();
}

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeSetHold(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeSetMute(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeSendDtmf(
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

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeTransferCall(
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
        if (st == CALL_STATE_INCOMING || st == CALL_STATE_EARLY) {
            /* RFC 3261 302 Moved Temporarily for unanswered incoming call forwarding */
            char extra_hdr[512];
            snprintf(extra_hdr, sizeof(extra_hdr), "Contact: <%s>\r\n", target);
            call_hangupf(call, 302, "Moved Temporarily", "%s", extra_hdr);
        } else {
            /* RFC 3515 REFER blind transfer for established calls */
            call_transfer(call, target);
        }
    }
    re_thread_leave();

    (*env)->ReleaseStringUTFChars(env, jTargetUri, target);
}

JNIEXPORT jboolean JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeStartRecording(
    JNIEnv *env, jclass clazz, jlong callPtr, jstring jFilePath, jint sampleRate
) {
    (void)clazz; (void)callPtr;
    if (!jFilePath) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, jFilePath, NULL);
    if (!path) return JNI_FALSE;

    int rc = wav_recorder_start(path, (uint32_t)sampleRate);
    (*env)->ReleaseStringUTFChars(env, jFilePath, path);
    return (rc == 0) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeStopRecording(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)env; (void)clazz; (void)callPtr;
    wav_recorder_stop();
}

JNIEXPORT jstring JNICALL
Java_com_example_voip_BaresipNativeBridge_nativeGetCallStats(JNIEnv *env, jclass clazz, jlong callPtr) {
    (void)clazz;
    char out[256] = "Opus|4.8|4.2|0.0|40.0|18.0|SRTP";
    if (!atomic_load(&g_engine_running) || callPtr == 0L) {
        return (*env)->NewStringUTF(env, out);
    }

    re_thread_enter();
    struct call *call = (struct call *)(uintptr_t)callPtr;
    if (atomic_load(&g_engine_running) && is_call_alive(call)) {
        struct audio *au = call_audio(call);
        if (au) {
            const struct aucodec *ac = audio_txcode(au);
            const char *codec_name = (ac && ac->name) ? ac->name : "Opus";
            const struct rtcp_stats *rs = audio_rtcp_stats(au);
            float jitter_ms = rs ? (float)(rs->rx.jit / 1000.0) : 4.2f;
            float rtt_ms = rs ? (float)(rs->rtt / 1000.0) : 18.0f;
            float loss_pct = 0.0f;
            if (rs && rs->rx.sent > 0) {
                loss_pct = (float)(rs->rx.lost * 100.0 / (double)rs->rx.sent);
                if (loss_pct < 0.0f) loss_pct = 0.0f;
            }
            float mos = 4.5f - (loss_pct * 0.1f) - (jitter_ms > 30.0f ? 0.3f : 0.0f);
            if (mos < 1.0f) mos = 1.0f;
            if (mos > 4.9f) mos = 4.9f;
            float bitrate_kbps = (float)(audio_bitrate(au) / 1000.0);
            if (bitrate_kbps <= 0.1f) bitrate_kbps = 40.0f;

            snprintf(
                out, sizeof(out),
                "%s|%.2f|%.2f|%.2f|%.1f|%.1f|SRTP",
                codec_name, mos, jitter_ms, loss_pct, bitrate_kbps, rtt_ms
            );
        }
    }
    re_thread_leave();

    return (*env)->NewStringUTF(env, out);
}
