package com.example.voip

import android.content.Context

object ProtocolEngineFactory {
    fun createDriver(
        protocolType: String,
        transport: String,
        context: Context? = null
    ): ProtocolDriver {
        return when (protocolType) {
            "WSS (WebRTC/SIP-over-WS)" -> SipWssDriver()
            "SIP", "SIP (UDP/TCP)" -> {
                when (transport) {
                    "WSS", "TLS" -> SipWssDriver() // Reuse WSS driver for TLS/WSS
                    else -> LinphoneProtocolDriver(context) // Standard SIP over UDP uses real Linphone driver
                }
            }
            "IAX2" -> SimulatedIax2Driver()
            "XMPP" -> SimulatedXmppDriver()
            else -> LinphoneProtocolDriver(context)
        }
    }
}

// Simulated drivers for other protocols
class SimulatedUdpDriver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 20L
    override suspend fun placeCall(targetUri: String): CallSession = SimulatedCallSession("udp-session")
}

class SimulatedIax2Driver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 30L
    override suspend fun placeCall(targetUri: String): CallSession = SimulatedCallSession("iax2-session")
}

class SimulatedXmppDriver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 10L
    override suspend fun placeCall(targetUri: String): CallSession = SimulatedCallSession("xmpp-session")
}
