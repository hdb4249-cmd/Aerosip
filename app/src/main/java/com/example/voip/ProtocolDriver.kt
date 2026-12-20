package com.example.voip

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ProtocolDriver defines the core contract for all real-time communication protocols
 * (SIP, IAX2, XMPP, WebRTC/WSS).
 *
 * Abstraction layer / Protocol Factory pattern.
 */
interface ProtocolDriver {
    val state: StateFlow<RegistrationState>

    suspend fun register(credentials: ProtocolCredentials)
    suspend fun unregister()
    suspend fun ping(): Long
    suspend fun keepAlive() {}
    suspend fun placeCall(targetUri: String, isVideo: Boolean = false): CallSession
    fun setIncomingCallListener(listener: ((CallSession, String, String) -> Unit)?) {}
}

enum class RegistrationState {
    UNREGISTERED, REGISTERING, REGISTERED, FAILED, RE_REGISTERING
}

data class ProtocolCredentials(
    val username: String,
    val domain: String,
    val password: String,
    val port: Int,
    val transport: String,
    val extras: Map<String, String> = emptyMap()
) {
    companion object {
        const val EXTRA_VERIFY_TLS = "verify_tls_certs"
        const val EXTRA_MEDIA_ENC = "media_enc" // "optional" (default), "mandatory", or "off"
    }
}

data class CallQualityStats(
    val codec: String = "Opus (48kHz HD)",
    val mosRating: Float = 4.8f,
    val jitterMs: Float = 4.2f,
    val packetLossPct: Float = 0.0f,
    val bitrateKbps: Float = 40.0f,
    val roundTripTimeMs: Float = 18.0f,
    val encryption: String = "SRTP/AES-128"
)

interface CallSession {
    val sessionId: String
    val state: StateFlow<CallState>
    val isVideoEnabled: StateFlow<Boolean>
        get() = MutableStateFlow(false)
    val isNativeVideoSession: Boolean
        get() = false

    suspend fun answer()
    suspend fun hangup()
    suspend fun sendDtmf(digit: String)
    suspend fun setMuted(muted: Boolean) {}
    suspend fun setHold(hold: Boolean) {}
    suspend fun setSpeaker(speaker: Boolean) {}
    suspend fun setVideoEnabled(enabled: Boolean) {}
    suspend fun switchCamera(frontCamera: Boolean) {}
    fun attachVideoRenderers(localSurface: Any?, remoteSurface: Any?) {}
    suspend fun transfer(targetUri: String) {}
    suspend fun startRecording(filePath: String) {}
    suspend fun stopRecording() {}
    suspend fun getStats(): CallQualityStats = CallQualityStats()
}

enum class CallState {
    IDLE, CALLING, RINGING, CONNECTED, HOLD, RECONNECTING, DISCONNECTED
}
