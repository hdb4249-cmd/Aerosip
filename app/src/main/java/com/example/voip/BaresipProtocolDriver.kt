package com.example.voip

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Process-wide singleton host managing the single Baresip + libre native engine instance
 * (BSD-3-Clause) and dedicated single-thread dispatcher (`AeroSIP-BaresipCore`) for all
 * serialized JNI operations.
 *
 * Drop-in permissive replacement for the former GPLv3 Linphone Core host.
 */
internal object BaresipCoreHost {
    private const val THREAD_NAME = "AeroSIP-BaresipCore"

    private val baresipExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, THREAD_NAME).apply { isDaemon = true }
    }

    val baresipDispatcher: CoroutineDispatcher = baresipExecutor.asCoroutineDispatcher()
    val coreLock = Any()

    private val hostScope = CoroutineScope(baresipDispatcher + SupervisorJob())
    private val callbackScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @Volatile
    private var engineInitialized: Boolean = false

    @Volatile
    private var lastActiveTransport: String = "UDP"

    @Volatile
    private var activeVerifyTls: Boolean = true

    private val activeDrivers = LinkedHashSet<BaresipProtocolDriver>()
    private val driverByUaPtr = HashMap<Long, BaresipProtocolDriver>()
    private val driverByIdentityUri = HashMap<String, BaresipProtocolDriver>()
    private val sessionByCallPtr = ConcurrentHashMap<Long, BaresipCallSession>()

    private val viaTransportRegex = Regex("""Via:\s*SIP/2\.0/(UDP|TCP|TLS|WSS|WS)\b""", RegexOption.IGNORE_CASE)

    internal fun resolveSipTransportFromLog(message: String, fallback: String): String {
        val match = viaTransportRegex.find(message)
        return match?.groupValues?.getOrNull(1)?.uppercase() ?: fallback
    }

    private fun resetAttachedDriversStateLocked(excludeDriver: BaresipProtocolDriver? = null) {
        val toReset = activeDrivers.filter { it !== excludeDriver }
        toReset.forEach { it.resetOwnStateAfterHostReset() }
        activeDrivers.removeAll(toReset.toSet())
    }

    fun ensureEngineStartedLocked(
        userAgent: String,
        transport: String,
        verifyTls: Boolean = true,
        excludeDriver: BaresipProtocolDriver? = null,
        appContext: Context? = null
    ): Boolean {
        lastActiveTransport = transport
        if (!BaresipNativeBridge.isNativeLibraryLoaded) return false
        if (engineInitialized) {
            if (activeVerifyTls != verifyTls && sessionByCallPtr.isEmpty()) {
                try {
                    BaresipNativeBridge.nativeShutdown()
                } catch (_: Throwable) {}
                engineInitialized = false
                driverByUaPtr.clear()
                driverByIdentityUri.clear()
                sessionByCallPtr.clear()
                resetAttachedDriversStateLocked(excludeDriver)
            } else {
                try {
                    BaresipNativeBridge.nativeSetTlsVerify(verifyTls)
                } catch (_: Throwable) {}
                activeVerifyTls = verifyTls
                return true
            }
        }
        val ok = try {
            BaresipNativeBridge.nativeInit(
                userAgent.ifBlank { "AeroSIP-Softphone/1.0" },
                verifyTls,
                appContext?.applicationContext ?: appContext
            )
        } catch (_: Throwable) {
            false
        }
        if (ok) {
            engineInitialized = true
            activeVerifyTls = verifyTls
        }
        return ok
    }

    fun attachDriverLocked(
        driver: BaresipProtocolDriver,
        uaPtr: Long,
        identityUri: String
    ) {
        activeDrivers.add(driver)
        if (uaPtr != 0L) {
            driverByUaPtr[uaPtr] = driver
        }
        if (identityUri.isNotBlank()) {
            driverByIdentityUri[identityUri.lowercase()] = driver
        }
    }

    fun detachDriverLocked(
        driver: BaresipProtocolDriver,
        uaPtr: Long,
        shutdownIfEmpty: Boolean = true
    ) {
        if (uaPtr != 0L) {
            driverByUaPtr.remove(uaPtr)
            if (BaresipNativeBridge.isNativeLibraryLoaded && engineInitialized) {
                try {
                    BaresipNativeBridge.nativeRemoveAccount(uaPtr)
                } catch (_: Throwable) {}
            }
        }
        driverByIdentityUri.entries.removeAll { it.value === driver }
        activeDrivers.remove(driver)

        if (activeDrivers.isEmpty() && shutdownIfEmpty && engineInitialized) {
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeShutdown()
                } catch (_: Throwable) {}
            }
            engineInitialized = false
            driverByUaPtr.clear()
            driverByIdentityUri.clear()
            sessionByCallPtr.clear()
        }
    }

    fun registerCallSession(callPtr: Long, session: BaresipCallSession) {
        if (callPtr != 0L) {
            sessionByCallPtr[callPtr] = session
        }
    }

    fun unregisterCallSession(callPtr: Long) {
        if (callPtr != 0L) {
            sessionByCallPtr.remove(callPtr)
        }
    }

    fun dispatchCallbackAsync(block: () -> Unit) {
        callbackScope.launch {
            try {
                block()
            } catch (_: Throwable) {}
        }
    }

    fun handleNativeRegistrationEvent(uaPtr: Long, stateCode: Int, reason: String) {
        val owner = synchronized(coreLock) { driverByUaPtr[uaPtr] }
        if (owner != null) {
            owner.onNativeRegistrationEvent(stateCode, reason)
        } else {
            SipDiagnosticsLogger.logSystemEvent("REGISTRATION", "Baresip UA event=$stateCode | $reason")
        }
    }

    fun handleNativeCallEvent(
        uaPtr: Long,
        callPtr: Long,
        eventCode: Int,
        peerUri: String,
        peerName: String,
        hasVideo: Boolean,
        reason: String
    ) {
        val owner = synchronized(coreLock) {
            if (uaPtr != 0L) {
                driverByUaPtr[uaPtr]
            } else {
                activeDrivers.firstOrNull { it.hasIncomingCallListener() }
                    ?: activeDrivers.firstOrNull()
            }
        }
        val transport = owner?.currentTransportName() ?: lastActiveTransport
        val existingSession = sessionByCallPtr[callPtr]

        SipDiagnosticsLogger.logSystemEvent("CALL_STATE", "Baresip call with $peerUri -> event=$eventCode ($reason)")

        when (eventCode) {
            BaresipNativeBridge.CALL_EVENT_INCOMING -> {
                SipDiagnosticsLogger.logRawSip(
                    raw = "INVITE sip:local SIP/2.0\r\nFrom: <$peerUri>\r\nMedia: ${if (hasVideo) "Audio+Video" else "Audio"}",
                    direction = SipDirection.RX,
                    transport = transport
                )
                owner?.dispatchIncomingCall(callPtr, peerUri, peerName.ifBlank { peerUri }, hasVideo)
            }
            BaresipNativeBridge.CALL_EVENT_OUTGOING -> {
                SipDiagnosticsLogger.logRawSip(
                    raw = "INVITE $peerUri SIP/2.0\r\nTo: <$peerUri>\r\nTransport: $transport",
                    direction = SipDirection.TX,
                    transport = transport
                )
            }
            BaresipNativeBridge.CALL_EVENT_RINGING -> {
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 180 Ringing\r\nTo: <$peerUri>",
                    direction = SipDirection.RX,
                    transport = transport
                )
                existingSession?.onNativeCallEvent(eventCode, hasVideo)
            }
            BaresipNativeBridge.CALL_EVENT_ESTABLISHED -> {
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 200 OK\r\nTo: <$peerUri>\r\nMedia: ${if (hasVideo) "Audio+Video Active" else "Audio Active"}",
                    direction = SipDirection.RX,
                    transport = transport
                )
                existingSession?.onNativeCallEvent(eventCode, hasVideo)
            }
            BaresipNativeBridge.CALL_EVENT_REMOTE_HOLD,
            BaresipNativeBridge.CALL_EVENT_REMOTE_RESUMED -> {
                existingSession?.onNativeCallEvent(eventCode, hasVideo)
            }
            BaresipNativeBridge.CALL_EVENT_CLOSED -> {
                SipDiagnosticsLogger.logRawSip(
                    raw = "BYE $peerUri SIP/2.0\r\nReason: $reason",
                    direction = SipDirection.TX,
                    transport = transport
                )
                existingSession?.onNativeCallEvent(eventCode, false)
                unregisterCallSession(callPtr)
            }
        }
    }

    fun handleNativeSipTrace(direction: Int, transport: String, rawMessage: String) {
        val dir = if (direction == BaresipNativeBridge.TRACE_DIR_TX) SipDirection.TX else SipDirection.RX
        val resolvedTransport = resolveSipTransportFromLog(rawMessage, transport.ifBlank { lastActiveTransport })
        SipDiagnosticsLogger.logRawSip(rawMessage, dir, resolvedTransport)
    }

    fun refreshActiveRegistersAsync() {
        hostScope.launch {
            synchronized(coreLock) {
                if (BaresipNativeBridge.isNativeLibraryLoaded && engineInitialized) {
                    try {
                        BaresipNativeBridge.nativeRefreshRegisters()
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    fun restartForTlsVerifyIfIdleAsync(verifyTls: Boolean, onRestarted: () -> Unit = {}) {
        hostScope.launch {
            var restarted = false
            synchronized(coreLock) {
                if (BaresipNativeBridge.isNativeLibraryLoaded && engineInitialized && activeVerifyTls != verifyTls && sessionByCallPtr.isEmpty()) {
                    try {
                        BaresipNativeBridge.nativeShutdown()
                    } catch (_: Throwable) {}
                    engineInitialized = false
                    activeVerifyTls = verifyTls
                    driverByUaPtr.clear()
                    driverByIdentityUri.clear()
                    resetAttachedDriversStateLocked(excludeDriver = null)
                    restarted = true
                }
            }
            if (restarted) {
                onRestarted()
            }
        }
    }

    internal fun activeDriverCount(): Int = synchronized(coreLock) { activeDrivers.size }
}

/**
 * BaresipProtocolDriver implements [ProtocolDriver] backed by the permissive BSD-3-Clause
 * Baresip + libre native SIP/RTP/SRTP/ICE engine via [BaresipNativeBridge].
 *
 * Drop-in replacement for the former GPLv3 Linphone driver supporting multi-account UDP/TCP/TLS
 * registration, Hold, Mute, DTMF, Blind Transfer, RFC 3261 302 Unanswered Call Forwarding,
 * Call Waiting, proprietary pure-C WAV Call Recording, and live RTCP quality telemetry.
 */
class BaresipProtocolDriver(
    private val context: Context? = null
) : ProtocolDriver {

    companion object {
        internal val baresipDispatcher: CoroutineDispatcher
            get() = BaresipCoreHost.baresipDispatcher

        fun refreshActiveRegistersAsync() {
            BaresipCoreHost.refreshActiveRegistersAsync()
        }

        fun buildBaresipAor(
            username: String,
            password: String,
            server: String,
            port: Int = 5060,
            transport: String = "UDP",
            outboundProxy: String? = null,
            stunServer: String? = null,
            useSrtp: Boolean = true,
            regInt: Int = 300
        ): String = BaresipNativeBridge.buildFormattedAor(
            username = username,
            password = password,
            server = server,
            port = port,
            transport = transport,
            regInt = regInt,
            outboundProxy = outboundProxy,
            includeDefaultOutbound = false,
            stunServer = stunServer,
            useSrtp = useSrtp,
            tlsMediaEnc = "srtp-mandf",
            useSipsForTls = true,
            quoteStunServer = true,
            audioCodecs = null
        )
    }

    private val _state = MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: StateFlow<RegistrationState> = _state

    @Volatile
    var lastErrorMessage: String = ""
        private set

    @Volatile
    private var ownUaPtr: Long = 0L

    @Volatile
    private var incomingCallCallback: ((CallSession, String, String) -> Unit)? = null

    @Volatile
    private var currentTransport: String = "UDP"

    @Volatile
    private var currentDomain: String = ""

    @Volatile
    private var currentUsername: String = ""

    @Volatile
    private var currentPort: Int = 5060

    @Volatile
    private var recordingSampleRate: Int = 16000

    @Volatile
    private var currentVerifyTls: Boolean = true

    override fun setIncomingCallListener(listener: ((CallSession, String, String) -> Unit)?) {
        incomingCallCallback = listener
    }

    internal fun currentTransportName(): String = currentTransport

    internal fun hasIncomingCallListener(): Boolean = incomingCallCallback != null

    internal fun onNativeRegistrationEvent(stateCode: Int, reason: String) {
        SipDiagnosticsLogger.logSystemEvent("REGISTRATION", "Baresip state=$stateCode | Reason: $reason")
        when (stateCode) {
            BaresipNativeBridge.REG_EVENT_REGISTERING -> {
                _state.value = RegistrationState.REGISTERING
            }
            BaresipNativeBridge.REG_EVENT_REGISTERED -> {
                lastErrorMessage = ""
                _state.value = RegistrationState.REGISTERED
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 200 OK\r\nTo: <sip:$currentUsername@$currentDomain>\r\nReason: $reason",
                    direction = SipDirection.RX,
                    transport = currentTransport
                )
            }
            BaresipNativeBridge.REG_EVENT_FAILED -> {
                lastErrorMessage = reason.ifBlank { "SIP Registration Failed" }
                _state.value = RegistrationState.FAILED
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 Registration Failed\r\nReason: $lastErrorMessage\r\nServer: $currentDomain:$currentPort",
                    direction = SipDirection.RX,
                    transport = currentTransport
                )
            }
            BaresipNativeBridge.REG_EVENT_UNREGISTERED -> {
                _state.value = RegistrationState.UNREGISTERED
            }
        }
    }

    internal fun dispatchIncomingCall(
        callPtr: Long,
        remoteUri: String,
        callerName: String,
        hasRemoteVideo: Boolean
    ) {
        val session = BaresipCallSession(
            callPtr = callPtr,
            remoteUri = remoteUri,
            isIncoming = true,
            initialVideoEnabled = hasRemoteVideo,
            recordingSampleRate = recordingSampleRate
        )
        BaresipCoreHost.registerCallSession(callPtr, session)
        val callback = incomingCallCallback ?: return
        BaresipCoreHost.dispatchCallbackAsync {
            callback.invoke(session, remoteUri, callerName)
        }
    }

    internal fun resetOwnStateAfterHostReset() {
        ownUaPtr = 0L
        _state.value = RegistrationState.UNREGISTERED
    }

    private fun detachOwnAccountLocked(shutdownIfEmpty: Boolean = true) {
        val prevUa = ownUaPtr
        ownUaPtr = 0L
        BaresipCoreHost.detachDriverLocked(this, prevUa, shutdownIfEmpty)
    }

    override suspend fun register(credentials: ProtocolCredentials): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        lastErrorMessage = ""
        _state.value = RegistrationState.REGISTERING
        currentTransport = credentials.transport.uppercase().ifBlank { "UDP" }
        currentDomain = credentials.domain.trim()
        currentUsername = credentials.username.trim()
        currentPort = credentials.port.coerceIn(1, 65535)
        recordingSampleRate = credentials.extras["recording_sample_rate"]?.toIntOrNull()?.coerceIn(8000, 48000) ?: 16000
        currentVerifyTls = credentials.extras[ProtocolCredentials.EXTRA_VERIFY_TLS]?.toBooleanStrictOrNull() ?: true

        val uaHeader = credentials.extras["user_agent"]?.trim()?.ifBlank { null } ?: "AeroSIP-Softphone/1.0"
        val accountLine = BaresipNativeBridge.buildAccountLine(credentials)
        val identityUri = "sip:$currentUsername@$currentDomain"

        try {
            var uaPtr = 0L
            synchronized(BaresipCoreHost.coreLock) {
                // Keep the live Baresip engine intact during single-account re-register
                detachOwnAccountLocked(shutdownIfEmpty = false)

                if (!BaresipNativeBridge.isNativeLibraryLoaded) {
                    lastErrorMessage =
                        "Baresip native library (libaerosip_baresip.so) not bundled in this build. " +
                            "Run scripts/build_baresip_android.sh with Android NDK to enable live SIP media."
                    SipDiagnosticsLogger.logSystemEvent("REGISTRATION_ERROR", lastErrorMessage)
                    _state.value = RegistrationState.FAILED
                    return@withContext
                }

                if (context != null && !com.example.security.AppIntegrityGuard.isGenuineBuild(context)) {
                    lastErrorMessage = "Application integrity check failed."
                    _state.value = RegistrationState.FAILED
                    return@withContext
                }

                val verifyTls = credentials.extras[ProtocolCredentials.EXTRA_VERIFY_TLS]?.toBooleanStrictOrNull() ?: true
                val started = BaresipCoreHost.ensureEngineStartedLocked(
                    uaHeader,
                    currentTransport,
                    verifyTls,
                    excludeDriver = this@BaresipProtocolDriver,
                    appContext = context
                )
                if (!started) {
                    lastErrorMessage = "Unable to initialize Baresip native SIP engine."
                    _state.value = RegistrationState.FAILED
                    return@withContext
                }

                uaPtr = BaresipNativeBridge.nativeAddAccount(accountLine)
                if (uaPtr == 0L) {
                    lastErrorMessage = "Baresip ua_alloc failed for $identityUri"
                    _state.value = RegistrationState.FAILED
                    return@withContext
                }

                ownUaPtr = uaPtr
                BaresipCoreHost.attachDriverLocked(this@BaresipProtocolDriver, uaPtr, identityUri)
            }

            SipDiagnosticsLogger.logRawSip(
                raw = """
                    REGISTER sip:$currentDomain:$currentPort;transport=${currentTransport.lowercase()} SIP/2.0
                    From: <$identityUri>
                    To: <$identityUri>
                    User-Agent: $uaHeader
                """.trimIndent(),
                direction = SipDirection.TX,
                transport = currentTransport
            )

            // Wait up to 9s for registration resolution outside coreLock (DNS SRV + TLS + 401 Digest)
            var timeoutTicks = 60
            while (timeoutTicks > 0 && _state.value == RegistrationState.REGISTERING) {
                delay(150)
                timeoutTicks--
            }
        } catch (e: Throwable) {
            synchronized(BaresipCoreHost.coreLock) {
                detachOwnAccountLocked(shutdownIfEmpty = true)
            }
            lastErrorMessage = e.message ?: "Baresip native engine error"
            SipDiagnosticsLogger.logSystemEvent("REGISTRATION_ERROR", "Exception during registration: $lastErrorMessage")
            _state.value = RegistrationState.FAILED
        }
    }

    override suspend fun unregister(): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        try {
            synchronized(BaresipCoreHost.coreLock) {
                detachOwnAccountLocked(shutdownIfEmpty = true)
            }
        } catch (_: Throwable) {
        } finally {
            _state.value = RegistrationState.UNREGISTERED
        }
    }

    override suspend fun ping(): Long {
        if (currentDomain.isBlank()) return -1L
        val probe = VoipNetworkDiagnostics.probeServerConnectivity(
            host = currentDomain,
            port = currentPort,
            transport = currentTransport,
            verifyTls = currentVerifyTls
        )
        return probe.latencyMs
    }

    override suspend fun keepAlive() {
        BaresipCoreHost.refreshActiveRegistersAsync()
    }

    override suspend fun placeCall(targetUri: String, isVideo: Boolean): CallSession =
        withContext(BaresipCoreHost.baresipDispatcher) {
            synchronized(BaresipCoreHost.coreLock) {
                if (!BaresipNativeBridge.isNativeLibraryLoaded) {
                    throw IllegalStateException("Baresip native library is not loaded.")
                }
                val uaPtr = ownUaPtr
                if (uaPtr == 0L) {
                    throw IllegalStateException("SIP account is not registered on Baresip engine.")
                }
                val callPtr = BaresipNativeBridge.nativePlaceCall(uaPtr, targetUri, isVideo)
                if (callPtr == 0L) {
                    throw IllegalStateException("Baresip ua_connect failed for $targetUri")
                }
                val session = BaresipCallSession(
                    callPtr = callPtr,
                    remoteUri = targetUri,
                    isIncoming = false,
                    initialVideoEnabled = isVideo,
                    recordingSampleRate = recordingSampleRate
                )
                BaresipCoreHost.registerCallSession(callPtr, session)
                session
            }
        }
}

class BaresipCallSession(
    private val callPtr: Long,
    remoteUri: String,
    private val isIncoming: Boolean,
    initialVideoEnabled: Boolean = false,
    private val recordingSampleRate: Int = 16000
) : CallSession {

    override val sessionId: String = remoteUri.ifBlank { "baresip-call-$callPtr" }

    private val _state = MutableStateFlow(if (isIncoming) CallState.RINGING else CallState.CALLING)
    override val state: StateFlow<CallState> = _state

    private val _isVideoEnabled = MutableStateFlow(initialVideoEnabled)
    override val isVideoEnabled: StateFlow<Boolean> = _isVideoEnabled

    override val isNativeVideoSession: Boolean = false

    @Volatile
    private var currentRecordPath: String? = null

    @Volatile
    private var isRecordingActive: Boolean = false

    internal fun onNativeCallEvent(eventCode: Int, hasVideo: Boolean) {
        when (eventCode) {
            BaresipNativeBridge.CALL_EVENT_RINGING -> {
                if (_state.value != CallState.CONNECTED) {
                    _state.value = CallState.RINGING
                }
            }
            BaresipNativeBridge.CALL_EVENT_ESTABLISHED -> {
                if (hasVideo) _isVideoEnabled.value = true
                _state.value = CallState.CONNECTED
            }
            BaresipNativeBridge.CALL_EVENT_REMOTE_HOLD -> {
                _state.value = CallState.HOLD
            }
            BaresipNativeBridge.CALL_EVENT_REMOTE_RESUMED -> {
                if (_state.value == CallState.HOLD) {
                    _state.value = CallState.CONNECTED
                }
            }
            BaresipNativeBridge.CALL_EVENT_CLOSED -> {
                if (isRecordingActive) {
                    isRecordingActive = false
                    if (BaresipNativeBridge.isNativeLibraryLoaded) {
                        try { BaresipNativeBridge.nativeStopRecording(callPtr) } catch (_: Throwable) {}
                    }
                }
                _state.value = CallState.DISCONNECTED
            }
        }
    }

    override suspend fun answer(): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        synchronized(BaresipCoreHost.coreLock) {
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeAnswerCall(callPtr, _isVideoEnabled.value)
                } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun hangup(): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        if (_state.value == CallState.DISCONNECTED) return@withContext
        synchronized(BaresipCoreHost.coreLock) {
            if (isRecordingActive && BaresipNativeBridge.isNativeLibraryLoaded) {
                isRecordingActive = false
                try { BaresipNativeBridge.nativeStopRecording(callPtr) } catch (_: Throwable) {}
            }
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeHangupCall(callPtr)
                } catch (_: Throwable) {}
            }
        }
        _state.value = CallState.DISCONNECTED
        BaresipCoreHost.unregisterCallSession(callPtr)
    }

    override suspend fun sendDtmf(digit: String): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        val ch = digit.firstOrNull() ?: return@withContext
        synchronized(BaresipCoreHost.coreLock) {
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeSendDtmf(callPtr, ch)
                    SipDiagnosticsLogger.logSystemEvent("DTMF", "Sent Baresip DTMF tone: '$ch'")
                } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun setMuted(muted: Boolean): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        synchronized(BaresipCoreHost.coreLock) {
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try { BaresipNativeBridge.nativeSetMute(callPtr, muted) } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun setHold(hold: Boolean): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        synchronized(BaresipCoreHost.coreLock) {
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeSetHold(callPtr, hold)
                    SipDiagnosticsLogger.logRawSip(
                        raw = if (hold) "INVITE (Hold re-INVITE)\r\na=sendonly" else "INVITE (Resume re-INVITE)\r\na=sendrecv",
                        direction = SipDirection.TX
                    )
                } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun transfer(targetUri: String): Unit = withContext(BaresipCoreHost.baresipDispatcher) {
        synchronized(BaresipCoreHost.coreLock) {
            val isUnansweredIncoming = isIncoming && _state.value == CallState.RINGING
            SipDiagnosticsLogger.logRawSip(
                raw = if (isUnansweredIncoming) {
                    "SIP/2.0 302 Moved Temporarily\r\nContact: <$targetUri>"
                } else {
                    "REFER $sessionId SIP/2.0\r\nRefer-To: <$targetUri>"
                },
                direction = SipDirection.TX
            )
            if (BaresipNativeBridge.isNativeLibraryLoaded) {
                try {
                    BaresipNativeBridge.nativeTransferCall(callPtr, targetUri)
                } catch (_: Throwable) {}
            }
            if (isUnansweredIncoming) {
                _state.value = CallState.DISCONNECTED
                BaresipCoreHost.unregisterCallSession(callPtr)
            }
        }
    }

    override suspend fun startRecording(filePath: String) {
        currentRecordPath = filePath
        try {
            File(filePath).parentFile?.mkdirs()
        } catch (_: Throwable) {}
        withContext(BaresipCoreHost.baresipDispatcher) {
            synchronized(BaresipCoreHost.coreLock) {
                if (BaresipNativeBridge.isNativeLibraryLoaded) {
                    val ok = try {
                        BaresipNativeBridge.nativeStartRecording(callPtr, filePath, recordingSampleRate)
                    } catch (_: Throwable) {
                        false
                    }
                    isRecordingActive = ok
                    SipDiagnosticsLogger.logSystemEvent(
                        if (ok) "RECORDING" else "RECORDING_ERROR",
                        if (ok) "Started proprietary C WAV aufilt recording: $filePath" else "Unable to open WAV recording file: $filePath"
                    )
                }
            }
        }
    }

    override suspend fun stopRecording() {
        withContext(BaresipCoreHost.baresipDispatcher) {
            synchronized(BaresipCoreHost.coreLock) {
                isRecordingActive = false
                if (BaresipNativeBridge.isNativeLibraryLoaded) {
                    try { BaresipNativeBridge.nativeStopRecording(callPtr) } catch (_: Throwable) {}
                }
            }
        }
        currentRecordPath?.let { path ->
            val file = File(path)
            if (file.exists() && file.length() <= 44L) {
                try { file.delete() } catch (_: Throwable) {}
            }
            SipDiagnosticsLogger.logSystemEvent(
                "RECORDING",
                "Stopped proprietary C WAV recording: $path (${if (file.exists()) "${file.length()} bytes" else "no audio frames captured"})"
            )
        }
        currentRecordPath = null
    }

    override suspend fun getStats(): CallQualityStats = withContext(BaresipCoreHost.baresipDispatcher) {
        synchronized(BaresipCoreHost.coreLock) {
            if (!BaresipNativeBridge.isNativeLibraryLoaded) {
                return@synchronized CallQualityStats()
            }
            val raw = try {
                BaresipNativeBridge.nativeGetCallStats(callPtr)
            } catch (_: Throwable) {
                null
            }
            BaresipNativeBridge.parseStatsPayload(raw)
        }
    }
}
