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
    external fun nativeInit(userAgent: String, verifyTls: Boolean, appContext: android.content.Context?): Boolean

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
     * Single shared builder for Baresip account lines (RFC 3261 AOR + auth + transport + NAT + codecs).
     */
    internal fun buildFormattedAor(
        username: String,
        password: String,
        server: String,
        port: Int,
        transport: String = "UDP",
        regInt: Int = 300,
        outboundProxy: String? = null,
        includeDefaultOutbound: Boolean = false,
        stunServer: String? = null,
        useSrtp: Boolean = true,
        tlsMediaEnc: String = "srtp-mandf",
        plainMediaEnc: String = "srtp",
        useSipsForTls: Boolean = true,
        quoteStunServer: Boolean = true,
        audioCodecs: List<String>? = null
    ): String {
        val cleanUser = username.trim()
        val hostPort = formatHostPort(server, port)
        val normalizedTransport = transport.trim().uppercase().ifBlank { "UDP" }
        val transportParam = when (normalizedTransport) {
            "TCP" -> "tcp"
            "TLS" -> "tls"
            "WSS" -> "wss"
            "WS" -> "ws"
            else -> "udp"
        }
        val scheme = if (normalizedTransport == "TLS" && useSipsForTls) "sips" else "sip"
        val escapedUser = escapeParam(cleanUser)
        val escapedPass = escapeParam(password)

        return buildString {
            append("<$scheme:$cleanUser@$hostPort;transport=$transportParam>")
            append(";auth_user=\"$escapedUser\"")
            if (password.isNotEmpty()) {
                append(";auth_pass=\"$escapedPass\"")
            }
            when {
                !outboundProxy.isNullOrBlank() -> {
                    val proxy = outboundProxy.trim()
                        .replaceFirst(Regex("^sips?:", RegexOption.IGNORE_CASE), "")
                    if (proxy.isNotBlank()) {
                        append(";outbound=\"$scheme:$proxy;transport=$transportParam;lr\"")
                    }
                }
                includeDefaultOutbound -> {
                    append(";outbound=\"$scheme:$hostPort;transport=$transportParam;lr\"")
                }
            }
            append(";regint=${regInt.coerceIn(60, 7200)}")
            if (useSrtp) {
                val mediaEnc = when (normalizedTransport) {
                    "TLS" -> tlsMediaEnc
                    "WSS" -> "dtls_srtp"
                    else -> plainMediaEnc
                }
                append(";mediaenc=$mediaEnc")
            }
            if (!stunServer.isNullOrBlank()) {
                val stun = stunServer.trim().removePrefix("stun:")
                if (quoteStunServer) {
                    append(";medianat=ice;stunserver=\"stun:${escapeParam(stun)}\"")
                } else {
                    append(";medianat=ice;stunserver=stun:$stun")
                }
            }
            if (!audioCodecs.isNullOrEmpty()) {
                append(";audio_codecs=${audioCodecs.joinToString(",")}")
            }
        }
    }

    /**
     * Builds a Baresip account line (RFC 3261 AOR + auth + transport + NAT + BSD codecs).
     */
    internal fun buildAccountLine(credentials: ProtocolCredentials): String {
        val extras = credentials.extras
        val regInt = extras["register_expires"]?.toIntOrNull()?.coerceIn(60, 7200) ?: 300
        val stunEnabled = extras["stun_enabled"]?.toBooleanStrictOrNull() ?: true
        val stunServer = if (stunEnabled) {
            extras["stun_server"]?.trim()?.ifBlank { null } ?: "stun.l.google.com:19302"
        } else {
            null
        }
        val enabledCodecsCsv = extras["enabled_codecs"]?.lowercase() ?: "opus,pcmu,pcma,g722"
        val codecs = buildList {
            if (enabledCodecsCsv.contains("opus")) add("opus/48000/2")
            if (enabledCodecsCsv.contains("g722")) add("G722/16000/1")
            if (enabledCodecsCsv.contains("pcmu") || enabledCodecsCsv.contains("g711u")) add("PCMU/8000/1")
            if (enabledCodecsCsv.contains("pcma") || enabledCodecsCsv.contains("g711a")) add("PCMA/8000/1")
        }.ifEmpty { listOf("opus/48000/2", "PCMU/8000/1", "PCMA/8000/1") }

        val outboundProxy = extras["outbound_proxy"]?.trim()?.ifBlank { null }
        val mediaEncMode = extras[ProtocolCredentials.EXTRA_MEDIA_ENC]?.trim()?.lowercase() ?: "optional"
        val useSrtp = mediaEncMode != "off"
        val tlsMediaEnc = if (mediaEncMode == "mandatory") "srtp-mandf" else "srtp"
        val plainMediaEnc = if (mediaEncMode == "mandatory") "srtp-mand" else "srtp"

        return buildFormattedAor(
            username = credentials.username,
            password = credentials.password,
            server = credentials.domain,
            port = credentials.port,
            transport = credentials.transport,
            regInt = regInt,
            outboundProxy = outboundProxy,
            includeDefaultOutbound = false,
            stunServer = stunServer,
            useSrtp = useSrtp,
            tlsMediaEnc = tlsMediaEnc,
            plainMediaEnc = plainMediaEnc,
            useSipsForTls = true,
            quoteStunServer = true,
            audioCodecs = codecs
        )
    }

    /**
     * Parses pipe-delimited RTCP call metrics returned by `nativeGetCallStats`:
     * `codec|mos|jitterMs|packetLossPct|bitrateKbps|rttMs|encryption`
     */
    internal fun parseStatsPayload(raw: String?): CallQualityStats {
        if (raw.isNullOrBlank()) {
            return CallQualityStats(
                codec = "N/A",
                mosRating = 0.0f,
                jitterMs = 0.0f,
                packetLossPct = 0.0f,
                bitrateKbps = 0.0f,
                roundTripTimeMs = 0.0f,
                encryption = "NONE"
            )
        }
        val parts = raw.split("|")
        if (parts.size < 7) {
            return CallQualityStats(
                codec = "N/A",
                mosRating = 0.0f,
                jitterMs = 0.0f,
                packetLossPct = 0.0f,
                bitrateKbps = 0.0f,
                roundTripTimeMs = 0.0f,
                encryption = "NONE"
            )
        }
        val rawMos = parts[1].toFloatOrNull() ?: 0.0f
        return CallQualityStats(
            codec = parts[0].ifBlank { "N/A" }.uppercase(),
            mosRating = if (rawMos <= 0.0f) 0.0f else rawMos.coerceIn(1.0f, 5.0f),
            jitterMs = parts[2].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 0.0f,
            packetLossPct = parts[3].toFloatOrNull()?.coerceIn(0.0f, 100.0f) ?: 0.0f,
            bitrateKbps = parts[4].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 0.0f,
            roundTripTimeMs = parts[5].toFloatOrNull()?.coerceAtLeast(0.0f) ?: 0.0f,
            encryption = parts[6].ifBlank { "NONE" }
        )
    }
}
