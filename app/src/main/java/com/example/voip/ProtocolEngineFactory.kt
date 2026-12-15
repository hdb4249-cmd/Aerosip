package com.example.voip

import android.content.Context

object ProtocolEngineFactory {
    fun createDriver(
        protocolType: String,
        transport: String,
        context: Context? = null
    ): ProtocolDriver {
        val normalizedType = protocolType.trim().uppercase()
        val normalizedTransport = transport.trim().uppercase()

        return when {
            normalizedType.startsWith("WSS") || normalizedTransport == "WSS" || normalizedTransport == "WS" -> {
                if (BaresipNativeBridge.nativeAvailable) BaresipProtocolDriver(context) else SipWssDriver()
            }
            normalizedType.startsWith("SIP") -> {
                BaresipProtocolDriver(context)
            }
            normalizedType.startsWith("IAX") -> {
                SimulatedIax2Driver()
            }
            normalizedType.startsWith("XMPP") -> {
                SimulatedXmppDriver()
            }
            else -> BaresipProtocolDriver(context)
        }
    }
}

class SimulatedUdpDriver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 20L
    override suspend fun placeCall(targetUri: String, isVideo: Boolean): CallSession =
        SimulatedCallSession("udp-session", isVideo = isVideo)
}

class SimulatedIax2Driver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 30L
    override suspend fun placeCall(targetUri: String, isVideo: Boolean): CallSession =
        SimulatedCallSession("iax2-session", isVideo = isVideo)
}

class SimulatedXmppDriver : ProtocolDriver {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: kotlinx.coroutines.flow.StateFlow<RegistrationState> = _state
    override suspend fun register(credentials: ProtocolCredentials) { _state.value = RegistrationState.REGISTERED }
    override suspend fun unregister() { _state.value = RegistrationState.UNREGISTERED }
    override suspend fun ping(): Long = 10L
    override suspend fun placeCall(targetUri: String, isVideo: Boolean): CallSession =
        SimulatedCallSession("xmpp-session", isVideo = isVideo)
}
