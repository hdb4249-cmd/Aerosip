package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.voip.DialplanConfig

/**
 * Self-healing persistent SharedPreferences store for all AeroSIP Softphone audio, video,
 * connectivity, dialplan, call handling, Bluetooth, theme, and advanced SIP settings.
 *
 * All readers guard against corrupted preference types (ClassCastException) and out-of-range
 * or non-finite values, automatically removing/rewriting corrupted entries to safe defaults
 * so malformed state can never persist across restarts.
 */
class SettingsPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aerosip_settings_prefs", Context.MODE_PRIVATE)

    companion object {
        private val VALID_THEMES = setOf("System", "Dark", "Light")
        private val VALID_ACCENTS = setOf("Cyber Neon", "Indigo Night", "Teal Breeze")
        private val VALID_DTMF = setOf("RFC2833", "SIP INFO", "Inband")
        private val VALID_RESOLUTIONS = setOf("1080p (Full HD)", "720p (HD)", "480p (SD)", "360p (Low BW)")
        private val VALID_FRAMERATES = setOf(15, 30, 60)
        private val VALID_CAMERAS = setOf("Front", "Back")
        private val VALID_RINGTONE_MODES = setOf("Default", "Custom")
        private val VALID_NOTIFICATION_MODES = setOf("Ring + Vibrate", "Ring Only", "Vibrate Only", "Silent")
        private val VALID_RECORDING_QUALITIES = setOf(
            RecordingRetentionManager.QUALITY_STANDARD_8K,
            RecordingRetentionManager.QUALITY_BALANCED_16K,
            RecordingRetentionManager.QUALITY_STUDIO_HD_48K
        )
        private const val DEFAULT_STUN_SERVER = "stun.l.google.com:19302"
        private const val DEFAULT_USER_AGENT = "AeroSIP-Softphone/1.0 (Android)"
    }

    private fun safeGetString(key: String, default: String): String {
        return try {
            prefs.getString(key, default) ?: default
        } catch (_: Throwable) {
            prefs.edit().remove(key).apply()
            default
        }
    }

    private fun safeGetValidatedString(key: String, allowed: Set<String>, default: String): String {
        val raw = safeGetString(key, default)
        return if (raw in allowed) {
            raw
        } else {
            prefs.edit().putString(key, default).apply()
            default
        }
    }

    private fun safeGetBoolean(key: String, default: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, default)
        } catch (_: Throwable) {
            prefs.edit().remove(key).apply()
            default
        }
    }

    private fun safeGetInt(key: String, default: Int, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int {
        val raw = try {
            prefs.getInt(key, default)
        } catch (_: Throwable) {
            prefs.edit().remove(key).apply()
            return default
        }
        val clamped = raw.coerceIn(min, max)
        if (clamped != raw) {
            prefs.edit().putInt(key, clamped).apply()
        }
        return clamped
    }

    private fun safeGetFloat(key: String, default: Float, min: Float, max: Float): Float {
        val raw = try {
            prefs.getFloat(key, default)
        } catch (_: Throwable) {
            prefs.edit().remove(key).apply()
            return default
        }
        if (!raw.isFinite()) {
            prefs.edit().putFloat(key, default).apply()
            return default
        }
        val clamped = raw.coerceIn(min, max)
        if (clamped != raw) {
            prefs.edit().putFloat(key, clamped).apply()
        }
        return clamped
    }

    // --- Theme ---
    var darkThemePreference: String
        get() = safeGetValidatedString("dark_theme_pref", VALID_THEMES, "System")
        set(value) {
            val sanitized = if (value in VALID_THEMES) value else "System"
            prefs.edit().putString("dark_theme_pref", sanitized).apply()
        }

    var selectedThemeAccent: String
        get() = safeGetValidatedString("theme_accent", VALID_ACCENTS, "Cyber Neon")
        set(value) {
            val sanitized = if (value in VALID_ACCENTS) value else "Cyber Neon"
            prefs.edit().putString("theme_accent", sanitized).apply()
        }

    // --- Call Routing & Handling ---
    var autoAnswer: Boolean
        get() = safeGetBoolean("call_auto_answer", false)
        set(value) = prefs.edit().putBoolean("call_auto_answer", value).apply()

    var callWaiting: Boolean
        get() = safeGetBoolean("call_waiting", true)
        set(value) = prefs.edit().putBoolean("call_waiting", value).apply()

    var dtmfType: String
        get() = safeGetValidatedString("call_dtmf_type", VALID_DTMF, "RFC2833")
        set(value) {
            val sanitized = if (value in VALID_DTMF) value else "RFC2833"
            prefs.edit().putString("call_dtmf_type", sanitized).apply()
        }

    var callForwardingEnabled: Boolean
        get() = safeGetBoolean("call_forward_enabled", false)
        set(value) = prefs.edit().putBoolean("call_forward_enabled", value).apply()

    var callForwardingNumber: String
        get() = safeGetString("call_forward_number", "")
        set(value) = prefs.edit().putString("call_forward_number", value.trim()).apply()

    // --- Audio ---
    var echoCancellation: Boolean
        get() = safeGetBoolean("audio_aec", true)
        set(value) = prefs.edit().putBoolean("audio_aec", value).apply()

    var audioGain: Float
        get() = safeGetFloat("audio_gain", 2.5f, 1.0f, 5.0f)
        set(value) {
            val sanitized = if (value.isFinite()) value.coerceIn(1.0f, 5.0f) else 2.5f
            prefs.edit().putFloat("audio_gain", sanitized).apply()
        }

    fun getCodecStates(defaults: List<Pair<String, Boolean>>): List<Pair<String, Boolean>> {
        return defaults.map { (name, defEnabled) ->
            name to safeGetBoolean("codec_$name", defEnabled)
        }
    }

    fun saveCodecStates(codecs: List<Pair<String, Boolean>>) {
        val editor = prefs.edit()
        codecs.forEach { (name, enabled) ->
            editor.putBoolean("codec_$name", enabled)
        }
        editor.apply()
    }

    // --- Video ---
    var videoEnabled: Boolean
        get() = safeGetBoolean("video_enabled", false)
        set(value) = prefs.edit().putBoolean("video_enabled", value).apply()

    var resolution: String
        get() = safeGetValidatedString("video_resolution", VALID_RESOLUTIONS, "720p (HD)")
        set(value) {
            val sanitized = if (value in VALID_RESOLUTIONS) value else "720p (HD)"
            prefs.edit().putString("video_resolution", sanitized).apply()
        }

    var framerate: Int
        get() {
            val raw = safeGetInt("video_fps", 30)
            return if (raw in VALID_FRAMERATES) raw else {
                prefs.edit().putInt("video_fps", 30).apply()
                30
            }
        }
        set(value) {
            val sanitized = if (value in VALID_FRAMERATES) value else 30
            prefs.edit().putInt("video_fps", sanitized).apply()
        }

    var cameraFacing: String
        get() = safeGetValidatedString("video_camera_facing", VALID_CAMERAS, "Front")
        set(value) {
            val sanitized = if (value in VALID_CAMERAS) value else "Front"
            prefs.edit().putString("video_camera_facing", sanitized).apply()
        }

    // --- Connectivity & NAT ---
    var keepAliveUDP: Boolean
        get() = safeGetBoolean("conn_keepalive_udp", true)
        set(value) = prefs.edit().putBoolean("conn_keepalive_udp", value).apply()

    var keepAliveTCP: Boolean
        get() = safeGetBoolean("conn_keepalive_tcp", true)
        set(value) = prefs.edit().putBoolean("conn_keepalive_tcp", value).apply()

    var refreshInterval: Int
        get() = safeGetInt("conn_register_expires", 300, min = 30, max = 3600)
        set(value) = prefs.edit().putInt("conn_register_expires", value.coerceIn(30, 3600)).apply()

    var stunEnabled: Boolean
        get() = safeGetBoolean("conn_stun_enabled", true)
        set(value) = prefs.edit().putBoolean("conn_stun_enabled", value).apply()

    var stunServer: String
        get() {
            val value = safeGetString("conn_stun_server", DEFAULT_STUN_SERVER).trim()
            return value.ifBlank {
                prefs.edit().putString("conn_stun_server", DEFAULT_STUN_SERVER).apply()
                DEFAULT_STUN_SERVER
            }
        }
        set(value) {
            val sanitized = value.trim().ifBlank { DEFAULT_STUN_SERVER }
            prefs.edit().putString("conn_stun_server", sanitized).apply()
        }

    var verifyTlsCertificates: Boolean
        get() = safeGetBoolean("conn_verify_tls", true)
        set(value) = prefs.edit().putBoolean("conn_verify_tls", value).apply()

    var mediaEncryption: String
        get() {
            val raw = safeGetString("conn_media_enc", "optional").trim().lowercase()
            return if (raw in listOf("optional", "mandatory", "off")) raw else "optional"
        }
        set(value) {
            val normalized = value.trim().lowercase().takeIf { it in listOf("optional", "mandatory", "off") } ?: "optional"
            prefs.edit().putString("conn_media_enc", normalized).apply()
        }

    // --- Dialplan ---
    var dialplanCountryCode: String
        get() = safeGetString("dialplan_country_code", "")
        set(value) = prefs.edit().putString("dialplan_country_code", value.trim()).apply()

    var dialplanOutboundPrefix: String
        get() = safeGetString("dialplan_outbound_prefix", "")
        set(value) = prefs.edit().putString("dialplan_outbound_prefix", value.trim()).apply()

    var dialplanStripDigits: Int
        get() = safeGetInt("dialplan_strip_digits", 0, min = 0, max = 6)
        set(value) = prefs.edit().putInt("dialplan_strip_digits", value.coerceIn(0, 6)).apply()

    var dialplanStripLeadingPlus: Boolean
        get() = safeGetBoolean("dialplan_strip_plus", false)
        set(value) = prefs.edit().putBoolean("dialplan_strip_plus", value).apply()

    var dialplanNormalizeFormatting: Boolean
        get() = safeGetBoolean("dialplan_normalize_fmt", true)
        set(value) = prefs.edit().putBoolean("dialplan_normalize_fmt", value).apply()

    fun getDialplanConfig(): DialplanConfig = DialplanConfig(
        countryCode = dialplanCountryCode,
        outboundPrefix = dialplanOutboundPrefix,
        stripDigitsCount = dialplanStripDigits,
        stripLeadingPlus = dialplanStripLeadingPlus,
        normalizeFormatting = dialplanNormalizeFormatting
    )

    // --- Contacts, Bluetooth & Advanced ---
    var contactsSyncEnabled: Boolean
        get() = safeGetBoolean("contacts_sync_enabled", true)
        set(value) = prefs.edit().putBoolean("contacts_sync_enabled", value).apply()

    var bluetoothAutoRoute: Boolean
        get() = safeGetBoolean("bluetooth_auto_route", true)
        set(value) = prefs.edit().putBoolean("bluetooth_auto_route", value).apply()

    var customUserAgent: String
        get() {
            val value = safeGetString("advanced_user_agent", DEFAULT_USER_AGENT).trim()
            return value.ifBlank {
                prefs.edit().putString("advanced_user_agent", DEFAULT_USER_AGENT).apply()
                DEFAULT_USER_AGENT
            }
        }
        set(value) {
            val sanitized = value.trim().ifBlank { DEFAULT_USER_AGENT }
            prefs.edit().putString("advanced_user_agent", sanitized).apply()
        }

    // --- Ringtone & Call Notification Alerts ---
    var ringtoneMode: String
        get() = safeGetValidatedString("ringtone_mode", VALID_RINGTONE_MODES, "Default")
        set(value) {
            val sanitized = if (value in VALID_RINGTONE_MODES) value else "Default"
            prefs.edit().putString("ringtone_mode", sanitized).apply()
        }

    var customRingtoneUri: String
        get() = safeGetString("custom_ringtone_uri", "")
        set(value) = prefs.edit().putString("custom_ringtone_uri", value.trim()).apply()

    var customRingtoneTitle: String
        get() = safeGetString("custom_ringtone_title", "System Default Ringtone")
        set(value) = prefs.edit().putString("custom_ringtone_title", value.ifBlank { "System Default Ringtone" }).apply()

    var callNotificationMode: String
        get() = safeGetValidatedString("call_notification_mode", VALID_NOTIFICATION_MODES, "Ring + Vibrate")
        set(value) {
            val sanitized = if (value in VALID_NOTIFICATION_MODES) value else "Ring + Vibrate"
            prefs.edit().putString("call_notification_mode", sanitized).apply()
        }

    // --- Active Outbound Device Selection ---
    var defaultOutboundAccountId: Int
        get() = safeGetInt("default_outbound_account_id", -1, min = -1)
        set(value) = prefs.edit().putInt("default_outbound_account_id", value.coerceAtLeast(-1)).apply()

    // --- Customizable Call Recordings ---
    var callRecordingEnabled: Boolean
        get() = safeGetBoolean("rec_enabled", true)
        set(value) = prefs.edit().putBoolean("rec_enabled", value).apply()

    var callRecordingAutoStart: Boolean
        get() = safeGetBoolean("rec_auto_start", false)
        set(value) = prefs.edit().putBoolean("rec_auto_start", value).apply()

    var callRecordingQuality: String
        get() = safeGetValidatedString(
            "rec_quality",
            VALID_RECORDING_QUALITIES,
            RecordingRetentionManager.QUALITY_BALANCED_16K
        )
        set(value) {
            val sanitized = if (value in VALID_RECORDING_QUALITIES) {
                value
            } else {
                RecordingRetentionManager.QUALITY_BALANCED_16K
            }
            prefs.edit().putString("rec_quality", sanitized).apply()
        }

    var callRecordingRetentionDays: Int
        get() = safeGetInt("rec_retention_days", 30, min = 0, max = 3650)
        set(value) = prefs.edit().putInt("rec_retention_days", value.coerceIn(0, 3650)).apply()

    // --- Free-Tier Feature Quota Tracking ---
    fun getDailyQuotaUsage(featureKey: String, dateKey: String): Int =
        safeGetInt("quota_daily_${featureKey}_$dateKey", 0, min = 0, max = 100_000)

    fun incrementDailyQuotaUsage(featureKey: String, dateKey: String): Int {
        val next = (getDailyQuotaUsage(featureKey, dateKey) + 1).coerceAtMost(100_000)
        val editor = prefs.edit().putInt("quota_daily_${featureKey}_$dateKey", next)
        // Prune stale daily quota keys from previous dates to prevent unbounded preference growth
        try {
            val prefix = "quota_daily_${featureKey}_"
            val currentKey = "$prefix$dateKey"
            prefs.all.keys.forEach { key ->
                if (key.startsWith(prefix) && key != currentKey) {
                    editor.remove(key)
                }
            }
        } catch (_: Throwable) {}
        editor.apply()
        return next
    }

    fun getLifetimeQuotaUsage(featureKey: String): Int =
        safeGetInt("quota_lifetime_$featureKey", 0, min = 0, max = 100_000)

    fun incrementLifetimeQuotaUsage(featureKey: String): Int {
        val next = (getLifetimeQuotaUsage(featureKey) + 1).coerceAtMost(100_000)
        prefs.edit().putInt("quota_lifetime_$featureKey", next).apply()
        return next
    }
}
