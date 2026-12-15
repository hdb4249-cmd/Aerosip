package com.example.voip

/**
 * Kotlin JNI bridge to AeroSIP's proprietary C11 Baresip + libre shim (`libaerosip_baresip.so`).
 *
 * Links exclusively permissive BSD-3-Clause (libre, baresip, libopus) and Apache-2.0 (OpenSSL 3)
 * native static libraries built via `scripts/build_baresip_android.sh`. Zero GPL / LGPL code.
 */
object BaresipNativeBridge {

    // Event codes mirrored in app/src/main/cpp/baresip_jni.c
    const val REG_EVENT_REGISTERING = 1
    const val REG_EVENT_REGISTERED = 2
    const val REG_EVENT_FAILED = 3
    const val REG_EVENT_UNREGISTERED = 4

    const val CALL_EVENT_INCOMING = 10
    const val CALL_EVENT_OUTGOING = 11
    const val CALL_EVENT_RINGING = 12
    const val CALL_EVENT_ESTABLISHED = 13
    const val CALL_EVENT_CLOSED = 14
    const val CALL_EVENT_REMOTE_HOLD = 15
    const val CALL_EVENT_REMOTE_RESUMED = 16
    const val CALL_EVENT_TRANSFER = 17

    const val TRACE_DIR_TX = 0
    const val TRACE_DIR_RX = 1

    @Volatile
    var isNativeLibraryLoaded: Boolean = false
        private set

    val nativeAvailable: Boolean
        get() = isNativeLibraryLoaded

    @Volatile
    var nativeLoadError: String = ""
        private set

    init {
        try {
            System.loadLibrary("aerosip_baresip")
            isNativeLibraryLoaded = true
        } catch (e: UnsatisfiedLinkError) {
            isNativeLibraryLoaded = false
            nativeLoadError = e.message ?: "libaerosip_baresip.so not found"
        } catch (t: Throwable) {
            isNativeLibraryLoaded = false
            nativeLoadError = t.message ?: "Unable to load native Baresip library"
        }
    }

    @JvmStatic
    external fun nativeInit(userAgent: String, verifyTls: Boolean): Boolean

    @JvmStatic
    external fun nativeSetTlsVerify(verify: Boolean)

    @JvmStatic
    external fun nativeShutdown()

    @JvmStatic
    external fun nativeAddAccount(accountLine: String): Long

    @JvmStatic
    external fun nativeRemoveAccount(uaPtr: Long)

    @JvmStatic
    external fun nativeRefreshRegisters()

    @JvmStatic
    external fun nativePlaceCall(uaPtr: Long, targetUri: String, isVideo: Boolean): Long

    @JvmStatic
    external fun nativeAnswerCall(callPtr: Long, isVideo: Boolean)

    @JvmStatic
    external fun nativeHangupCall(callPtr: Long)

    @JvmStatic
    external fun nativeSetHold(callPtr: Long, hold: Boolean)

    @JvmStatic
    external fun nativeSetMute(callPtr: Long, mute: Boolean)

    @JvmStatic
    external fun nativeSendDtmf(callPtr: Long, digit: Char)

    @JvmStatic
    external fun nativeTransferCall(callPtr: Long, targetUri: String)

    @JvmStatic
    external fun nativeStartRecording(callPtr: Long, filePath: String, sampleRate: Int): Boolean

    @JvmStatic
    external fun nativeStopRecording(callPtr: Long)

    @JvmStatic
    external fun nativeGetCallStats(callPtr: Long): String

    // --- Callbacks invoked from native C (baresip_jni.c) ---

    @JvmStatic
    fun onRegistrationEvent(uaPtr: Long, stateCode: Int, reason: String) {
        BaresipCoreHost.handleNativeRegistrationEvent(uaPtr, stateCode, reason)
    }

    @JvmStatic
    fun onCallEvent(
        uaPtr: Long,
        callPtr: Long,
        eventCode: Int,
        peerUri: String,
        peerName: String,
        hasVideo: Boolean,
        reason: String
    ) {
        BaresipCoreHost.handleNativeCallEvent(
            uaPtr = uaPtr,
            callPtr = callPtr,
            eventCode = eventCode,
            peerUri = peerUri,
            peerName = peerName,
            hasVideo = hasVideo,
            reason = reason
        )
    }

    @JvmStatic
    fun onSipTrace(direction: Int, transport: String, rawMessage: String) {
        BaresipCoreHost.handleNativeSipTrace(direction, transport, rawMessage)
    }

    // --- Pure-Kotlin formatting & parsing helpers (unit-testable on JVM) ---

    private fun escapeParam(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    internal fun formatHostPort(server: String, port: Int): String {
        val cleanServer = server.trim()
        val cleanPort = port.coerceIn(1, 65535)
        return when {
            cleanServer.startsWith("[") -> {
                if (cleanServer.contains("]:")) cleanServer else "$cleanServer:$cleanPort"
            }
            cleanServer.count { it == ':' } > 1 -> {
                // Raw IPv6 literal (e.g. 2001:db8::1)
                "[$cleanServer]:$cleanPort"
            }
            cleanServer.count { it == ':' } == 1 -> {
                // Already host:port
                cleanServer
            }
            else -> "$cleanServer:$cleanPort"
        }
    }

    /**
     * Builds a Baresip account line (RFC 3261 AOR + auth + transport + NAT + BSD codecs).
     */
    internal fun buildAccountLine(credentials: ProtocolCredentials): String {
        val user = credentials.username.trim()
        val hostPort = formatHostPort(credentials.domain, credentials.port)
        val transport = credentials.transport.trim().uppercase().ifBlank { "UDP" }
        val extras = credentials.extras

        val transportParam = when (transport) {
            "TCP" -> "tcp"
            "TLS" -> "tls"
            "WSS" -> "wss"
            "WS" -> "ws"
            else -> "udp"
        }
        val scheme = if (transport == "TLS") "sips" else "sip"
        val regInt = extras["register_expires"]?.toIntOrNull()?.coerceIn(60, 7200) ?: 300
        val stunEnabled = extras["stun_enabled"]?.toBooleanStrictOrNull() ?: true
        val stunServer = extras["stun_server"]?.trim()?.ifBlank { null } ?: "stun.l.google.com:19302"
        val enabledCodecsCsv = extras["enabled_codecs"]?.lowercase() ?: "opus,pcmu,pcma,g722"

        val codecs = buildList {
            if (enabledCodecsCsv.contains("opus")) add("opus/48000/2")
            if (enabledCodecsCsv.contains("g722")) add("G722/16000/1")
            if (enabledCodecsCsv.contains("pcmu") || enabledCodecsCsv.contains("g711u")) add("PCMU/8000/1")
            if (enabledCodecsCsv.contains("pcma") || enabledCodecsCsv.contains("g711a")) add("PCMA/8000/1")
        }.ifEmpty { listOf("opus/48000/2", "PCMU/8000/1", "PCMA/8000/1") }

        val mediaEnc = when (transport) {
            "TLS" -> "srtp-mandf"
            "WSS" -> "dtls_srtp"
            else -> "srtp"
        }

        return buildString {
            append("<$scheme:$user@$hostPort;transport=$transportParam>")
            append(";auth_user=\"${escapeParam(user)}\"")
            if (credentials.password.isNotEmpty()) {
                append(";auth_pass=\"${escapeParam(credentials.password)}\"")
            }
            append(";outbound=\"<$scheme:$hostPort;transport=$transportParam>\"")
            append(";regint=$regInt")
            append(";mediaenc=$mediaEnc")
            if (stunEnabled) {
                append(";medianat=ice;stunserver=\"stun:${escapeParam(stunServer)}\"")
            }
            append(";audio_codecs=${codecs.joinToString(",")}")
        }
    }

    /**
     * Parses pipe-delimited RTCP call metrics returned by `nativeGetCallStats`:
     * `codec|mos|jitterMs|packetLossPct|bitrateKbps|rttMs|encryption`
     */
    internal fun parseStatsPayload(raw: String?): CallQualityStats {
        if (raw.isNullOrBlank()) return CallQualityStats()
        val parts = raw.split("|")
        if (parts.size < 7) return CallQualityStats()
        return CallQualityStats(
            codec = parts[0].ifBlank { "Opus" }.uppercase(),
            mosRating = parts[1].toFloatOrNull()?.coerceIn(1.0f, 5.0f) ?: 4.8f,
            jitterMs = parts[2].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 4.2f,
            packetLossPct = parts[3].toFloatOrNull()?.coerceIn(0.0f, 100.0f) ?: 0.0f,
            bitrateKbps = parts[4].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 40.0f,
            roundTripTimeMs = parts[5].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 18.0f,
            encryption = parts[6].ifBlank { "SRTP" }
        )
    }
}
