package com.example.voip

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.linphone.core.*
import org.linphone.core.RegistrationState as LinphoneRegistrationState
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide singleton host owning the single native [org.linphone.core.Core] instance and
 * dedicated single-thread coroutine dispatcher for all liblinphone JNI calls.
 *
 * liblinphone's native C/C++ Core & Call objects are not thread-safe and own exclusive Android
 * audio/camera hardware (AAudio/OpenSLES + mediastreamer2). Sharing one Core across all active
 * SIP accounts (via per-account [ProxyConfig] / [AuthInfo] entries) and serializing every Core
 * and Call call onto [linphoneDispatcher] + [coreLock] prevents multi-Core hardware contention,
 * duplicate global [LoggingServiceListener] callbacks, and native SIGSEGV crashes.
 */
internal object LinphoneCoreHost {
    private const val THREAD_NAME = "AeroSIP-LinphoneCore"

    private val linphoneExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, THREAD_NAME).apply { isDaemon = true }
    }

    val linphoneDispatcher: CoroutineDispatcher = linphoneExecutor.asCoroutineDispatcher()
    val coreLock = Any()

    private val hostScope = CoroutineScope(linphoneDispatcher + SupervisorJob())
    private val callbackScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val loggingInstalled = AtomicBoolean(false)

    @Volatile
    private var sharedCore: Core? = null
    private var iterateJob: Job? = null

    private val activeDrivers = LinkedHashSet<LinphoneProtocolDriver>()
    private val driverByProxyConfig = IdentityHashMap<ProxyConfig, LinphoneProtocolDriver>()
    private val driverByIdentityUri = HashMap<String, LinphoneProtocolDriver>()

    @Volatile
    private var lastActiveTransport: String = "UDP"

    private val sharedCoreListener = object : CoreListenerStub() {
        override fun onRegistrationStateChanged(
            core: Core,
            cfg: ProxyConfig,
            state: LinphoneRegistrationState,
            message: String
        ) {
            val identityKey = try { cfg.identityAddress?.asStringUriOnly()?.lowercase() } catch (_: Throwable) { null }
            val owner = synchronized(coreLock) {
                driverByProxyConfig[cfg]
                    ?: identityKey?.let { driverByIdentityUri[it] }
                    ?: findDriverByIdentityLocked(identityKey)
            }
            if (owner != null) {
                owner.onProxyRegistrationStateChanged(cfg, state, message)
            } else {
                SipDiagnosticsLogger.logSystemEvent("REGISTRATION", "State: $state | Reason: $message")
            }
        }

        override fun onCallStateChanged(
            core: Core,
            call: Call,
            state: Call.State,
            message: String
        ) {
            val remoteUri = try {
                call.remoteAddress?.asStringUriOnly() ?: "unknown"
            } catch (_: Throwable) {
                "unknown"
            }
            val callerName = try {
                call.remoteAddress?.displayName ?: remoteUri
            } catch (_: Throwable) {
                remoteUri
            }
            val localUri = try {
                val dir = try { call.dir } catch (_: Throwable) { null }
                call.callLog?.localAddress?.asStringUriOnly()
                    ?: if (dir == Call.Dir.Outgoing) {
                        call.callLog?.fromAddress?.asStringUriOnly()
                    } else {
                        call.toAddress?.asStringUriOnly() ?: call.callLog?.toAddress?.asStringUriOnly()
                    }
            } catch (_: Throwable) {
                null
            }

            val owner = synchronized(coreLock) {
                findDriverForCallLocked(localUri)
            }
            val transport = owner?.currentTransportName() ?: lastActiveTransport

            SipDiagnosticsLogger.logSystemEvent("CALL_STATE", "Call with $remoteUri -> $state ($message)")

            when (state) {
                Call.State.IncomingReceived -> {
                    val hasRemoteVideo = try {
                        call.remoteParams?.isVideoEnabled == true
                    } catch (_: Throwable) {
                        false
                    }
                    SipDiagnosticsLogger.logRawSip(
                        raw = "INVITE sip:local SIP/2.0\r\nFrom: <$remoteUri>\r\nCall-ID: ${call.callLog?.callId ?: "call-in"}\r\nMedia: ${if (hasRemoteVideo) "Audio+Video" else "Audio"}",
                        direction = SipDirection.RX,
                        transport = transport
                    )
                    owner?.dispatchIncomingCall(call, remoteUri, callerName, hasRemoteVideo)
                }
                Call.State.OutgoingInit -> {
                    SipDiagnosticsLogger.logRawSip(
                        raw = "INVITE $remoteUri SIP/2.0\r\nTo: <$remoteUri>\r\nTransport: $transport",
                        direction = SipDirection.TX,
                        transport = transport
                    )
                }
                Call.State.OutgoingRinging -> {
                    SipDiagnosticsLogger.logRawSip(
                        raw = "SIP/2.0 180 Ringing\r\nTo: <$remoteUri>",
                        direction = SipDirection.RX,
                        transport = transport
                    )
                }
                Call.State.Connected, Call.State.StreamsRunning -> {
                    if (owner?.isBluetoothAutoRouteEnabled() != false) {
                        routeBluetoothIfAvailableLocked(core, call)
                    }
                    val activeVideo = try {
                        call.currentParams?.isVideoEnabled == true
                    } catch (_: Throwable) {
                        false
                    }
                    SipDiagnosticsLogger.logRawSip(
                        raw = "SIP/2.0 200 OK\r\nTo: <$remoteUri>\r\nMedia: ${if (activeVideo) "Audio+Video Active" else "Audio Active"}",
                        direction = SipDirection.RX,
                        transport = transport
                    )
                }
                Call.State.End, Call.State.Released -> {
                    SipDiagnosticsLogger.logRawSip(
                        raw = "BYE $remoteUri SIP/2.0\r\nReason: $message",
                        direction = SipDirection.TX,
                        transport = transport
                    )
                }
                else -> {}
            }
        }
    }

    private fun installLoggingOnce(factory: Factory) {
        if (!loggingInstalled.compareAndSet(false, true)) return
        try {
            val loggingService = factory.loggingService
            loggingService?.setLogLevel(LogLevel.Message)
            loggingService?.addListener(object : LoggingServiceListenerStub() {
                override fun onLogMessageWritten(
                    service: LoggingService,
                    domain: String,
                    level: LogLevel,
                    message: String
                ) {
                    if (message.contains("SIP/2.0") || message.contains("REGISTER sip:") ||
                        message.contains("INVITE sip:") || message.contains("BYE sip:") ||
                        message.contains("200 OK") || message.contains("401 Unauthorized") ||
                        message.contains("407 Proxy") || message.contains("180 Ringing")
                    ) {
                        val dir = if (message.contains("sent", ignoreCase = true) ||
                            message.contains("Sending", ignoreCase = true)
                        ) {
                            SipDirection.TX
                        } else {
                            SipDirection.RX
                        }
                        val detectedTransport = resolveSipTransportFromLog(message, lastActiveTransport)
                        SipDiagnosticsLogger.logRawSip(message, dir, detectedTransport)
                    }
                }
            })
        } catch (_: Throwable) {
            loggingInstalled.set(false)
        }
    }

    private val viaTransportRegex = Regex("""Via:\s*SIP/2\.0/(UDP|TCP|TLS|WSS|WS)\b""", RegexOption.IGNORE_CASE)

    internal fun resolveSipTransportFromLog(message: String, fallback: String): String {
        val match = viaTransportRegex.find(message)
        return match?.groupValues?.getOrNull(1)?.uppercase() ?: fallback
    }

    fun acquireOrCreateCoreLocked(context: Context?, transport: String): Core {
        lastActiveTransport = transport
        val factory = Factory.instance()
        installLoggingOnce(factory)

        val existing = sharedCore
        if (existing != null &&
            existing.globalState != GlobalState.Off &&
            existing.globalState != GlobalState.Shutdown
        ) {
            return existing
        }

        // Clean up any stale stopped Core before creating a fresh singleton
        if (existing != null) {
            try {
                existing.removeListener(sharedCoreListener)
            } catch (_: Throwable) {}
            sharedCore = null
        }

        val newCore = factory.createCore(null, null, context?.applicationContext)
        // Strictly disable liblinphone's Main-thread auto-iterate timer so ONLY our single
        // AeroSIP-LinphoneCore executor ever calls core.iterate() (prevents cross-thread SIGSEGV).
        try {
            newCore.isAutoIterateEnabled = false
        } catch (_: Throwable) {}
        newCore.addListener(sharedCoreListener)

        // Enable UDP, TCP, and TLS simultaneously on ephemeral local ports so multiple
        // accounts with different transports coexist cleanly on the single native Core.
        try {
            val transports = newCore.transports
            transports.udpPort = -1
            transports.tcpPort = -1
            transports.tlsPort = -1
            newCore.transports = transports
        } catch (_: Throwable) {}

        newCore.isNetworkReachable = true
        newCore.start()
        sharedCore = newCore
        ensureIterateLoopStarted()
        return newCore
    }

    fun currentCoreLocked(): Core? = sharedCore

    fun dispatchCallbackAsync(block: () -> Unit) {
        callbackScope.launch {
            try {
                block()
            } catch (_: Throwable) {}
        }
    }

    fun attachDriverProxyLocked(
        driver: LinphoneProtocolDriver,
        proxyConfig: ProxyConfig,
        identityUri: String
    ) {
        activeDrivers.add(driver)
        driverByProxyConfig[proxyConfig] = driver
        if (identityUri.isNotBlank()) {
            driverByIdentityUri[identityUri.lowercase()] = driver
        }
    }

    fun detachDriverAccountLocked(
        driver: LinphoneProtocolDriver,
        proxyConfig: ProxyConfig?,
        authInfo: AuthInfo?,
        releaseCoreIfEmpty: Boolean = true
    ) {
        val core = sharedCore
        if (proxyConfig != null) {
            driverByProxyConfig.remove(proxyConfig)
            try {
                core?.removeProxyConfig(proxyConfig)
            } catch (_: Throwable) {}
        }
        driverByIdentityUri.entries.removeAll { it.value === driver }
        if (authInfo != null) {
            try {
                core?.removeAuthInfo(authInfo)
            } catch (_: Throwable) {}
        }
        activeDrivers.remove(driver)

        if (activeDrivers.isEmpty()) {
            if (releaseCoreIfEmpty) {
                stopAndReleaseCoreLocked()
            }
        } else if (core != null && proxyConfig != null && core.defaultProxyConfig === proxyConfig) {
            val fallbackProxy = driverByProxyConfig.keys.firstOrNull()
            try {
                core.defaultProxyConfig = fallbackProxy
            } catch (_: Throwable) {}
        }
    }

    private fun stopAndReleaseCoreLocked() {
        iterateJob?.cancel()
        iterateJob = null
        try {
            sharedCore?.let { oldCore ->
                if (oldCore.callsNb > 0) {
                    try { oldCore.terminateAllCalls() } catch (_: Throwable) {}
                }
                oldCore.nativePreviewWindowId = null
                oldCore.nativeVideoWindowId = null
                oldCore.removeListener(sharedCoreListener)
                if (oldCore.globalState == GlobalState.On) {
                    oldCore.stop()
                }
            }
        } catch (_: Throwable) {}
        sharedCore = null
        driverByProxyConfig.clear()
        driverByIdentityUri.clear()
    }

    private fun ensureIterateLoopStarted() {
        if (iterateJob?.isActive == true) return
        iterateJob = hostScope.launch {
            while (isActive) {
                synchronized(coreLock) {
                    try {
                        val activeCore = sharedCore
                        if (activeCore != null && activeCore.globalState == GlobalState.On) {
                            activeCore.iterate()
                        }
                    } catch (_: Throwable) {}
                }
                delay(30)
            }
        }
    }

    private fun findDriverByIdentityLocked(identityUri: String?): LinphoneProtocolDriver? {
        if (identityUri.isNullOrBlank()) return null
        return activeDrivers.firstOrNull { it.matchesIdentity(identityUri) }
    }

    private fun findDriverForCallLocked(toUri: String?): LinphoneProtocolDriver? {
        if (!toUri.isNullOrBlank()) {
            val exact = activeDrivers.firstOrNull { it.matchesIdentity(toUri) }
            if (exact != null) return exact
            val domainMatch = activeDrivers.firstOrNull { it.matchesDomain(toUri) }
            if (domainMatch != null) return domainMatch
        }
        return activeDrivers.firstOrNull { it.hasIncomingCallListener() } ?: activeDrivers.firstOrNull()
    }

    fun routeBluetoothIfAvailableLocked(core: Core, call: Call) {
        try {
            val btDevice = core.audioDevices.firstOrNull {
                it.type == AudioDevice.Type.Bluetooth || it.type == AudioDevice.Type.BluetoothA2DP
            }
            if (btDevice != null) {
                call.outputAudioDevice = btDevice
            }
        } catch (_: Throwable) {}
    }

    fun applyCameraFacingLocked(core: Core, frontCamera: Boolean) {
        try {
            val devices = core.videoDevicesList.filterNot {
                it.contains("StaticImage", ignoreCase = true)
            }
            if (devices.isEmpty()) return
            val target = if (frontCamera) {
                devices.firstOrNull { it.contains("Front", ignoreCase = true) }
                    ?: devices.first()
            } else {
                devices.firstOrNull {
                    it.contains("Back", ignoreCase = true) || it.contains("Rear", ignoreCase = true)
                } ?: devices.lastOrNull() ?: devices.first()
            }
            core.videoDevice = target
        } catch (_: Throwable) {}
    }

    fun refreshActiveRegistersAsync() {
        hostScope.launch {
            synchronized(coreLock) {
                try {
                    val activeCore = sharedCore
                    if (activeCore != null && activeCore.globalState == GlobalState.On) {
                        activeCore.isNetworkReachable = true
                        activeCore.refreshRegisters()
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    fun runOnCoreThreadAsync(block: () -> Unit) {
        hostScope.launch {
            synchronized(coreLock) {
                try {
                    block()
                } catch (_: Throwable) {}
            }
        }
    }

    internal fun activeDriverCount(): Int = synchronized(coreLock) { activeDrivers.size }
    internal fun isGlobalLoggingInstalled(): Boolean = loggingInstalled.get()
}

/**
 * LinphoneProtocolDriver implements ProtocolDriver wrapping a per-account [ProxyConfig] on the
 * process-wide shared [LinphoneCoreHost] native Core.
 * Supports UDP/TCP/TLS transport, dynamic Digest realm resolution, full voice & HD video calling,
 * runtime camera switching, native TextureView surface binding, Bluetooth audio routing,
 * NAT keep-alive registration refreshes, and live packet inspection.
 */
class LinphoneProtocolDriver(
    private val context: Context? = null
) : ProtocolDriver {

    companion object {
        internal val linphoneDispatcher: CoroutineDispatcher
            get() = LinphoneCoreHost.linphoneDispatcher
    }

    private val _state = MutableStateFlow(RegistrationState.UNREGISTERED)
    override val state: StateFlow<RegistrationState> = _state

    @Volatile
    var lastErrorMessage: String = ""
        private set

    private var ownProxyConfig: ProxyConfig? = null
    private var ownAuthInfo: AuthInfo? = null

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
    private var configuredDtmfMode: String = "RFC2833"

    @Volatile
    private var bluetoothAutoRoute: Boolean = true

    @Volatile
    private var preferredFrontCamera: Boolean = true

    override fun setIncomingCallListener(listener: ((CallSession, String, String) -> Unit)?) {
        incomingCallCallback = listener
    }

    internal fun currentTransportName(): String = currentTransport

    internal fun isBluetoothAutoRouteEnabled(): Boolean = bluetoothAutoRoute

    internal fun hasIncomingCallListener(): Boolean = incomingCallCallback != null

    internal fun matchesIdentity(uri: String?): Boolean {
        if (uri.isNullOrBlank() || currentUsername.isBlank() || currentDomain.isBlank()) return false
        val normalized = uri.lowercase()
        return normalized.contains("${currentUsername.lowercase()}@${currentDomain.lowercase()}")
    }

    internal fun matchesDomain(uri: String?): Boolean {
        if (uri.isNullOrBlank() || currentDomain.isBlank()) return false
        return uri.lowercase().contains("@${currentDomain.lowercase()}")
    }

    internal fun onProxyRegistrationStateChanged(
        cfg: ProxyConfig,
        state: LinphoneRegistrationState,
        message: String
    ) {
        SipDiagnosticsLogger.logSystemEvent("REGISTRATION", "State: $state | Reason: $message")
        when (state) {
            LinphoneRegistrationState.Ok -> {
                lastErrorMessage = ""
                _state.value = RegistrationState.REGISTERED
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 200 OK\r\nTo: <${cfg.identityAddress?.asString()}>\r\nContact: <${cfg.contact?.asString()}>\r\nExpires: ${cfg.expires}",
                    direction = SipDirection.RX,
                    transport = currentTransport
                )
            }
            LinphoneRegistrationState.Progress -> {
                _state.value = RegistrationState.REGISTERING
            }
            LinphoneRegistrationState.Failed -> {
                lastErrorMessage = message.ifBlank { "SIP Registration Failed" }
                _state.value = RegistrationState.FAILED
                SipDiagnosticsLogger.logRawSip(
                    raw = "SIP/2.0 Registration Failed\r\nReason: $lastErrorMessage\r\nServer: ${cfg.serverAddr}",
                    direction = SipDirection.RX,
                    transport = currentTransport
                )
            }
            LinphoneRegistrationState.Cleared -> {
                _state.value = RegistrationState.UNREGISTERED
            }
            else -> {}
        }
    }

    private fun resolveRecordingsDir(): java.io.File? {
        val appFilesDir = context?.applicationContext?.filesDir ?: return null
        return java.io.File(appFilesDir, "recordings").also { dir ->
            try { if (!dir.exists()) dir.mkdirs() } catch (_: Throwable) {}
        }
    }

    internal fun dispatchIncomingCall(
        call: Call,
        remoteUri: String,
        callerName: String,
        hasRemoteVideo: Boolean
    ) {
        val session = LinphoneCallSession(
            call = call,
            dtmfMode = configuredDtmfMode,
            bluetoothAutoRoute = bluetoothAutoRoute,
            initialVideoEnabled = hasRemoteVideo,
            recordingsDir = resolveRecordingsDir()
        )
        val callback = incomingCallCallback ?: return
        // Dispatch off coreLock / core.iterate() so UI/ViewModel handlers never re-enter JNI iterate
        LinphoneCoreHost.dispatchCallbackAsync {
            callback.invoke(session, remoteUri, callerName)
        }
    }

    private fun detachOwnAccountLocked(releaseCoreIfEmpty: Boolean = true) {
        val prevProxy = ownProxyConfig
        val prevAuth = ownAuthInfo
        ownProxyConfig = null
        ownAuthInfo = null
        LinphoneCoreHost.detachDriverAccountLocked(this, prevProxy, prevAuth, releaseCoreIfEmpty)
    }

    override suspend fun register(credentials: ProtocolCredentials): Unit = withContext(LinphoneCoreHost.linphoneDispatcher) {
        lastErrorMessage = ""
        _state.value = RegistrationState.REGISTERING
        currentTransport = credentials.transport.uppercase().ifBlank { "UDP" }
        currentDomain = credentials.domain.trim()
        currentUsername = credentials.username.trim()
        currentPort = credentials.port.coerceIn(1, 65535)

        val extras = credentials.extras
        configuredDtmfMode = extras["dtmf_type"] ?: "RFC2833"
        bluetoothAutoRoute = extras["bluetooth_auto_route"]?.toBooleanStrictOrNull() ?: true
        preferredFrontCamera = !(extras["camera_facing"]?.equals("Back", ignoreCase = true) ?: false)

        try {
            val serverUri: String
            val identityUri: String
            val expires: Int
            val ua = extras["user_agent"]?.trim()

            synchronized(LinphoneCoreHost.coreLock) {
                // Keep the live Core intact during single-account re-register so we never tear down & rebuild Core
                detachOwnAccountLocked(releaseCoreIfEmpty = false)

                val factory = Factory.instance()
                val currentCore = LinphoneCoreHost.acquireOrCreateCoreLocked(context, currentTransport)

                // Apply custom User-Agent if provided
                if (!ua.isNullOrBlank()) {
                    try {
                        val uaName = ua.substringBefore("/").ifBlank { "AeroSIP-Softphone" }
                        val uaVer = ua.substringAfter("/", "1.0").substringBefore(" ").ifBlank { "1.0" }
                        currentCore.setUserAgent(uaName, uaVer)
                    } catch (_: Throwable) {}
                }

                // TLS certificate verification preference
                val verifyTls = extras["verify_tls_certs"]?.toBooleanStrictOrNull() ?: true
                if (currentTransport == "TLS") {
                    try {
                        currentCore.verifyServerCertificates(verifyTls)
                        currentCore.verifyServerCn(verifyTls)
                    } catch (_: Throwable) {}
                }

                // DTMF method configuration
                try {
                    currentCore.useRfc2833ForDtmf = (configuredDtmfMode == "RFC2833")
                    currentCore.useInfoForDtmf = (configuredDtmfMode == "SIP INFO")
                } catch (_: Throwable) {}

                // ProxyConfig & Identity for this specific SIP account
                val proxyConfig = currentCore.createProxyConfig()
                identityUri = "sip:$currentUsername@$currentDomain"
                proxyConfig.identityAddress = factory.createAddress(identityUri)

                val transportParam = when (currentTransport) {
                    "TCP" -> "tcp"
                    "TLS" -> "tls"
                    else -> "udp"
                }
                val scheme = if (currentTransport == "TLS") "sips" else "sip"
                serverUri = "$scheme:$currentDomain:$currentPort;transport=$transportParam"
                proxyConfig.serverAddr = serverUri
                proxyConfig.isRegisterEnabled = true
                expires = extras["register_expires"]?.toIntOrNull()?.coerceIn(60, 7200) ?: 300
                proxyConfig.expires = expires

                // NAT / STUN / ICE policy
                val stunEnabled = extras["stun_enabled"]?.toBooleanStrictOrNull() ?: true
                val stunServer = extras["stun_server"]?.ifBlank { null } ?: "stun.l.google.com:19302"
                val natPolicy = currentCore.createNatPolicy()
                try {
                    natPolicy.isStunEnabled = stunEnabled
                    if (stunEnabled) {
                        natPolicy.stunServer = stunServer
                    }
                    natPolicy.isIceEnabled = true
                    natPolicy.isUpnpEnabled = true
                } catch (_: Throwable) {}
                proxyConfig.natPolicy = natPolicy
                currentCore.natPolicy = natPolicy

                // Keep-alive & jitter buffer settings
                val keepAliveUdp = extras["keepalive_udp"]?.toBooleanStrictOrNull() ?: true
                val keepAliveTcp = extras["keepalive_tcp"]?.toBooleanStrictOrNull() ?: true
                val config = currentCore.config
                if (config != null) {
                    val keepAliveSeconds = when (currentTransport) {
                        "TCP", "TLS" -> if (keepAliveTcp) 25 else 0
                        else -> if (keepAliveUdp) 25 else 0
                    }
                    config.setInt("net", "keepalive_period", keepAliveSeconds)
                    config.setInt("sip", "keepalive_period", keepAliveSeconds)
                    config.setInt("sip", "udp_keepalive_interval", keepAliveSeconds * 1000)
                    config.setInt("sip", "register_expires", expires)
                    config.setInt("sip", "ping_with_options", if (keepAliveSeconds > 0) 1 else 0)
                    config.setInt("audio", "jitter_buffer_size", 60)
                    val recSampleRate = extras["recording_sample_rate"]?.toIntOrNull() ?: 16000
                    config.setInt("sound", "record_sample_rate", recSampleRate)
                }

                currentCore.isNetworkReachable = true

                // Audio & Video Settings (enable video capabilities on Core so any call can initiate/accept/upgrade video)
                val aecEnabled = extras["echo_cancellation"]?.toBooleanStrictOrNull() ?: true
                val gainMultiplier = extras["audio_gain"]?.toFloatOrNull() ?: 2.5f
                val gainDb = ((gainMultiplier - 1.0f) * 2.5f).coerceIn(0f, 10f)
                val videoDefaultEnabled = extras["video_enabled"]?.toBooleanStrictOrNull() ?: false
                val videoResolutionPref = extras["video_resolution"] ?: "720p (HD)"
                val enabledCodecsCsv = extras["enabled_codecs"]?.lowercase() ?: "opus,pcmu,pcma,g722"

                try {
                    currentCore.isEchoCancellationEnabled = aecEnabled
                    currentCore.isEchoLimiterEnabled = aecEnabled
                    currentCore.isAdaptiveRateControlEnabled = true
                    currentCore.isVideoCaptureEnabled = true
                    currentCore.isVideoDisplayEnabled = true
                    currentCore.videoActivationPolicy?.let { policy ->
                        policy.automaticallyInitiate = videoDefaultEnabled
                        policy.automaticallyAccept = true
                        policy.automaticallyAcceptDirection = MediaDirection.SendRecv
                        currentCore.videoActivationPolicy = policy
                    }
                    val defName = when {
                        videoResolutionPref.contains("1080", true) -> "1080p"
                        videoResolutionPref.contains("720", true) -> "720p"
                        videoResolutionPref.contains("480", true) -> "vga"
                        else -> "cif"
                    }
                    currentCore.setPreferredVideoDefinitionByName(defName)
                    LinphoneCoreHost.applyCameraFacingLocked(currentCore, preferredFrontCamera)

                    currentCore.micGainDb = gainDb
                    currentCore.playbackGainDb = gainDb

                    currentCore.audioPayloadTypes.forEach { pt ->
                        val mime = pt.mimeType.lowercase()
                        val enabled = when {
                            mime == "telephone-event" -> true
                            mime == "opus" -> enabledCodecsCsv.contains("opus").also { if (it) pt.normalBitrate = 48000 }
                            mime == "pcmu" || mime == "g711u" || mime == "ulaw" -> enabledCodecsCsv.contains("pcmu")
                            mime == "pcma" || mime == "g711a" || mime == "alaw" -> enabledCodecsCsv.contains("pcma")
                            mime == "g722" -> enabledCodecsCsv.contains("g722")
                            mime == "speex" -> enabledCodecsCsv.contains("speex")
                            mime == "ilbc" -> enabledCodecsCsv.contains("ilbc")
                            else -> false
                        }
                        pt.enable(enabled)
                    }
                    currentCore.videoPayloadTypes.forEach { pt ->
                        val mime = pt.mimeType.lowercase()
                        if (mime == "vp8" || mime == "h264" || mime == "h265") {
                            pt.enable(true)
                        }
                    }
                } catch (_: Throwable) {}

                // Pass realm = null so Linphone responds to any Digest realm offered in 401/407 challenge
                val authInfo = factory.createAuthInfo(
                    currentUsername,
                    null,
                    credentials.password,
                    null,
                    null,
                    currentDomain
                )
                currentCore.addAuthInfo(authInfo)
                ownAuthInfo = authInfo

                ownProxyConfig = proxyConfig
                LinphoneCoreHost.attachDriverProxyLocked(this@LinphoneProtocolDriver, proxyConfig, identityUri)
                currentCore.addProxyConfig(proxyConfig)
                if (currentCore.defaultProxyConfig == null) {
                    currentCore.defaultProxyConfig = proxyConfig
                }
            }

            SipDiagnosticsLogger.logRawSip(
                raw = """
                    REGISTER $serverUri SIP/2.0
                    From: <$identityUri>
                    To: <$identityUri>
                    Expires: $expires
                    User-Agent: ${ua ?: "AeroSIP-Softphone/1.0"}
                """.trimIndent(),
                direction = SipDirection.TX,
                transport = currentTransport
            )

            // Wait up to 4.5s for registration resolution (outside coreLock so iterateJob runs freely)
            var timeoutTicks = 30
            while (timeoutTicks > 0 && _state.value == RegistrationState.REGISTERING) {
                delay(150)
                timeoutTicks--
            }
        } catch (e: Throwable) {
            synchronized(LinphoneCoreHost.coreLock) {
                detachOwnAccountLocked()
            }
            lastErrorMessage = e.message ?: "Linphone Core error"
            SipDiagnosticsLogger.logSystemEvent("REGISTRATION_ERROR", "Exception during registration: $lastErrorMessage")
            _state.value = RegistrationState.FAILED
        }
    }

    override suspend fun unregister(): Unit = withContext(LinphoneCoreHost.linphoneDispatcher) {
        var sentUnregister = false
        try {
            synchronized(LinphoneCoreHost.coreLock) {
                val proxy = ownProxyConfig
                val core = LinphoneCoreHost.currentCoreLocked()
                if (proxy != null && core != null && core.globalState == GlobalState.On) {
                    proxy.edit()
                    proxy.isRegisterEnabled = false
                    proxy.done()
                    sentUnregister = true
                }
            }
            if (sentUnregister) {
                delay(150)
            }
        } catch (_: Throwable) {
        } finally {
            synchronized(LinphoneCoreHost.coreLock) {
                detachOwnAccountLocked()
            }
            _state.value = RegistrationState.UNREGISTERED
        }
    }

    override suspend fun ping(): Long {
        if (currentDomain.isBlank()) return -1L
        val probe = VoipNetworkDiagnostics.probeServerConnectivity(currentDomain, currentPort, currentTransport)
        return probe.latencyMs
    }

    override suspend fun keepAlive() {
        withContext(LinphoneCoreHost.linphoneDispatcher) {
            synchronized(LinphoneCoreHost.coreLock) {
                try {
                    val c = LinphoneCoreHost.currentCoreLocked()
                    if (c != null && c.globalState == GlobalState.On) {
                        c.isNetworkReachable = true
                        c.refreshRegisters()
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun placeCall(targetUri: String, isVideo: Boolean): CallSession =
        withContext(LinphoneCoreHost.linphoneDispatcher) {
            synchronized(LinphoneCoreHost.coreLock) {
                val currentCore = LinphoneCoreHost.currentCoreLocked()
                    ?: throw IllegalStateException("SIP Core is not registered or started.")
                val factory = Factory.instance()
                val remoteAddress = factory.createAddress(targetUri)
                    ?: throw IllegalArgumentException("Invalid SIP target URI: $targetUri")

                // Route outgoing INVITE through this specific account's ProxyConfig
                ownProxyConfig?.let { proxy ->
                    try {
                        currentCore.defaultProxyConfig = proxy
                    } catch (_: Throwable) {}
                }

                val callParams = currentCore.createCallParams(null)
                    ?: throw IllegalStateException("Unable to allocate SIP CallParams.")

                val recDir = resolveRecordingsDir()
                val preAllocatedRecordPath = recDir?.let {
                    java.io.File(it, "linphone_pending_${System.nanoTime()}.wav").absolutePath
                }
                try {
                    currentCore.isVideoCaptureEnabled = true
                    currentCore.isVideoDisplayEnabled = true
                    if (isVideo) {
                        LinphoneCoreHost.applyCameraFacingLocked(currentCore, preferredFrontCamera)
                    }
                    callParams.isVideoEnabled = isVideo
                    callParams.videoDirection = if (isVideo) MediaDirection.SendRecv else MediaDirection.Inactive
                    // Pre-configure recordFile upfront so mid-call startRecording() needs zero SIP re-INVITE
                    if (!preAllocatedRecordPath.isNullOrBlank()) {
                        callParams.recordFile = preAllocatedRecordPath
                    }
                } catch (_: Throwable) {}

                val call = currentCore.inviteAddressWithParams(remoteAddress, callParams)
                    ?: throw IllegalStateException("SIP INVITE failed to start for $targetUri")
                LinphoneCallSession(
                    call = call,
                    dtmfMode = configuredDtmfMode,
                    bluetoothAutoRoute = bluetoothAutoRoute,
                    initialVideoEnabled = isVideo,
                    recordingsDir = recDir,
                    initialPreparedRecordPath = preAllocatedRecordPath
                )
            }
        }
}

class LinphoneCallSession(
    private val call: Call,
    private val dtmfMode: String = "RFC2833",
    private val bluetoothAutoRoute: Boolean = true,
    initialVideoEnabled: Boolean = false,
    private val recordingsDir: java.io.File? = null,
    initialPreparedRecordPath: String? = null
) : CallSession {

    @Volatile
    private var preparedRecordPath: String? = initialPreparedRecordPath

    @Volatile
    private var pendingRecordStart: Boolean = false

    @Volatile
    private var isNativeRecordingActive: Boolean = false

    private val initialCallState = synchronized(LinphoneCoreHost.coreLock) {
        when (call.state) {
            Call.State.IncomingReceived, Call.State.OutgoingRinging, Call.State.OutgoingProgress -> CallState.RINGING
            Call.State.Connected, Call.State.StreamsRunning -> CallState.CONNECTED
            Call.State.PausedByRemote -> CallState.RECONNECTING
            Call.State.End, Call.State.Error, Call.State.Released -> CallState.DISCONNECTED
            else -> CallState.CALLING
        }
    }

    private val _state = MutableStateFlow(initialCallState)
    override val state: StateFlow<CallState> = _state

    private val _isVideoEnabled = MutableStateFlow(initialVideoEnabled)
    override val isVideoEnabled: StateFlow<Boolean> = _isVideoEnabled

    override val isNativeVideoSession: Boolean = true

    override val sessionId: String = synchronized(LinphoneCoreHost.coreLock) {
        try {
            call.remoteAddress?.asStringUriOnly() ?: "linphone-call"
        } catch (_: Throwable) {
            "linphone-call"
        }
    }

    private val callListener = object : CallListenerStub() {
        override fun onStateChanged(
            call: Call,
            state: Call.State,
            message: String
        ) {
            when (state) {
                Call.State.OutgoingProgress, Call.State.OutgoingRinging -> _state.value = CallState.RINGING
                Call.State.PausedByRemote -> {
                    _state.value = CallState.RECONNECTING
                }
                Call.State.StreamsRunning, Call.State.Connected -> {
                    _state.value = CallState.CONNECTED
                    try {
                        _isVideoEnabled.value = call.currentParams?.isVideoEnabled == true || _isVideoEnabled.value
                    } catch (_: Throwable) {}
                    if (state == Call.State.StreamsRunning && pendingRecordStart && !isNativeRecordingActive) {
                        pendingRecordStart = false
                        try {
                            call.startRecording()
                            isNativeRecordingActive = true
                            SipDiagnosticsLogger.logSystemEvent(
                                "RECORDING",
                                "Started native call recording after media stream update"
                            )
                        } catch (e: Throwable) {
                            SipDiagnosticsLogger.logSystemEvent(
                                "RECORDING_ERROR",
                                "Deferred native recording start failed: ${e.message}"
                            )
                        }
                    }
                    if (bluetoothAutoRoute) {
                        LinphoneCoreHost.routeBluetoothIfAvailableLocked(call.core, call)
                    }
                }
                Call.State.End, Call.State.Error, Call.State.Released -> {
                    _state.value = CallState.DISCONNECTED
                    pendingRecordStart = false
                    if (isNativeRecordingActive) {
                        try { call.stopRecording() } catch (_: Throwable) {}
                        isNativeRecordingActive = false
                    }
                    cleanupUnusedPreparedRecordFile()
                    try {
                        val remainingCalls = try {
                            call.core.calls.count {
                                it !== call &&
                                    it.state != Call.State.End &&
                                    it.state != Call.State.Error &&
                                    it.state != Call.State.Released
                            }
                        } catch (_: Throwable) {
                            0
                        }
                        if (remainingCalls == 0) {
                            call.core.nativePreviewWindowId = null
                            call.core.nativeVideoWindowId = null
                        }
                        call.removeListener(this)
                    } catch (_: Throwable) {}
                }
                else -> {}
            }
        }
    }

    init {
        synchronized(LinphoneCoreHost.coreLock) {
            call.addListener(callListener)
        }
    }

    override suspend fun answer(): Unit = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                val core = call.core
                val params = core.createCallParams(call)
                if (params != null) {
                    val wantVideo = _isVideoEnabled.value
                    params.isVideoEnabled = wantVideo
                    params.videoDirection = if (wantVideo) MediaDirection.SendRecv else MediaDirection.Inactive
                    // Pre-configure recordFile before acceptWithParams so mid-call recording needs zero re-INVITE
                    val recPath = preparedRecordPath ?: recordingsDir?.let {
                        java.io.File(it, "linphone_pending_${System.nanoTime()}.wav").absolutePath
                    }
                    if (!recPath.isNullOrBlank()) {
                        preparedRecordPath = recPath
                        params.recordFile = recPath
                    }
                    call.acceptWithParams(params)
                } else {
                    call.accept()
                }
            } catch (_: Throwable) {
                try {
                    call.accept()
                } catch (_: Throwable) {}
            }
            Unit
        }
    }

    override suspend fun hangup(): Unit = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                call.terminate()
            } catch (_: Throwable) {}
            Unit
        }
    }

    override suspend fun setVideoEnabled(enabled: Boolean) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        _isVideoEnabled.value = enabled
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                val core = call.core
                core.isVideoCaptureEnabled = true
                core.isVideoDisplayEnabled = true
                val params = core.createCallParams(call) ?: return@synchronized
                params.isVideoEnabled = enabled
                params.videoDirection = if (enabled) MediaDirection.SendRecv else MediaDirection.Inactive
                call.update(params)
                SipDiagnosticsLogger.logRawSip(
                    raw = "INVITE (Video Update re-INVITE)\r\nm=video ${if (enabled) "sendrecv" else "inactive"}",
                    direction = SipDirection.TX
                )
            } catch (_: Throwable) {}
        }
    }

    override suspend fun switchCamera(frontCamera: Boolean) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                LinphoneCoreHost.applyCameraFacingLocked(call.core, frontCamera)
            } catch (_: Throwable) {}
        }
    }

    override fun attachVideoRenderers(localSurface: Any?, remoteSurface: Any?) {
        LinphoneCoreHost.runOnCoreThreadAsync {
            val core = call.core
            if (core.globalState == GlobalState.On) {
                core.nativePreviewWindowId = localSurface
                core.nativeVideoWindowId = remoteSurface
            }
        }
    }

    override suspend fun sendDtmf(digit: String) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        if (digit.isNotEmpty()) {
            val char = digit[0]
            synchronized(LinphoneCoreHost.coreLock) {
                try {
                    call.core.useRfc2833ForDtmf = (dtmfMode == "RFC2833")
                    call.core.useInfoForDtmf = (dtmfMode == "SIP INFO")
                    call.sendDtmf(char)
                    SipDiagnosticsLogger.logSystemEvent("DTMF", "Sent $dtmfMode DTMF tone: '$char'")
                    call.core.playDtmf(char, -1)
                } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun setMuted(muted: Boolean) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                call.microphoneMuted = muted
                call.core.isMicEnabled = !muted
            } catch (_: Throwable) {}
        }
    }

    override suspend fun setHold(hold: Boolean) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                if (hold) {
                    call.pause()
                    SipDiagnosticsLogger.logRawSip(
                        raw = "INVITE (Hold re-INVITE)\r\na=sendonly",
                        direction = SipDirection.TX
                    )
                } else {
                    call.resume()
                    SipDiagnosticsLogger.logRawSip(
                        raw = "INVITE (Resume re-INVITE)\r\na=sendrecv",
                        direction = SipDirection.TX
                    )
                }
            } catch (_: Throwable) {}
        }
    }

    override suspend fun setSpeaker(speaker: Boolean) = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                val core = call.core
                val devices = core.audioDevices
                val target = if (speaker) {
                    devices.firstOrNull { it.type == AudioDevice.Type.Speaker }
                } else {
                    if (bluetoothAutoRoute) {
                        devices.firstOrNull { it.type == AudioDevice.Type.Bluetooth || it.type == AudioDevice.Type.BluetoothA2DP }
                            ?: devices.firstOrNull { it.type == AudioDevice.Type.Earpiece || it.type == AudioDevice.Type.Telephony }
                    } else {
                        devices.firstOrNull { it.type == AudioDevice.Type.Earpiece || it.type == AudioDevice.Type.Telephony }
                    }
                }
                if (target != null) {
                    call.outputAudioDevice = target
                }
            } catch (_: Throwable) {}
        }
    }

    override suspend fun transfer(targetUri: String): Unit = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                val factory = Factory.instance()
                val address = factory.createAddress(targetUri)
                val currentState = call.state
                val isUnansweredIncoming =
                    currentState == Call.State.IncomingReceived ||
                        currentState == Call.State.IncomingEarlyMedia
                if (isUnansweredIncoming) {
                    SipDiagnosticsLogger.logRawSip(
                        raw = "SIP/2.0 302 Moved Temporarily\r\nContact: <$targetUri>",
                        direction = SipDirection.TX
                    )
                    if (address != null) {
                        call.redirectTo(address)
                    } else {
                        call.redirect(targetUri)
                    }
                } else {
                    SipDiagnosticsLogger.logRawSip(
                        raw = "REFER sip:${call.remoteAddress?.asStringUriOnly()} SIP/2.0\r\nRefer-To: <$targetUri>",
                        direction = SipDirection.TX
                    )
                    if (address != null) {
                        call.transferTo(address)
                    } else {
                        call.transfer(targetUri)
                    }
                }
            } catch (_: Throwable) {
                try {
                    val currentState = call.state
                    if (currentState == Call.State.IncomingReceived ||
                        currentState == Call.State.IncomingEarlyMedia
                    ) {
                        call.redirect(targetUri)
                    } else {
                        call.transfer(targetUri)
                    }
                } catch (_: Throwable) {}
            }
            Unit
        }
    }

    @Volatile
    private var currentRecordPath: String? = null

    @Volatile
    private var recordStartMs: Long = 0L

    private fun cleanupUnusedPreparedRecordFile() {
        val prep = preparedRecordPath ?: return
        try {
            val f = java.io.File(prep)
            if (f.exists() && f.length() == 0L) {
                f.delete()
            }
        } catch (_: Throwable) {}
    }

    override suspend fun startRecording(filePath: String) {
        currentRecordPath = filePath
        recordStartMs = System.currentTimeMillis()
        try {
            java.io.File(filePath).parentFile?.mkdirs()
        } catch (_: Throwable) {}
        withContext(LinphoneCoreHost.linphoneDispatcher) {
            synchronized(LinphoneCoreHost.coreLock) {
                try {
                    val existingRecordFile = try { call.params?.recordFile } catch (_: Throwable) { null }
                    if (!existingRecordFile.isNullOrBlank()) {
                        // Fast path: recordFile was pre-configured in placeCall()/answer() —
                        // start immediately with ZERO mid-call SIP re-INVITE and zero timing race.
                        preparedRecordPath = existingRecordFile
                        pendingRecordStart = false
                        call.startRecording()
                        isNativeRecordingActive = true
                        SipDiagnosticsLogger.logSystemEvent(
                            "RECORDING",
                            "Started native call recording (pre-allocated): $existingRecordFile -> $filePath"
                        )
                    } else {
                        // Fallback when CallParams had no pre-allocated recordFile:
                        // update params and wait for Call.State.StreamsRunning before calling startRecording().
                        val core = call.core
                        val params = core.createCallParams(call) ?: call.params
                        params.recordFile = filePath
                        preparedRecordPath = filePath
                        pendingRecordStart = true
                        call.update(params)
                        SipDiagnosticsLogger.logSystemEvent(
                            "RECORDING",
                            "Queued native call recording upon StreamsRunning: $filePath"
                        )
                    }
                } catch (e: Throwable) {
                    pendingRecordStart = false
                    SipDiagnosticsLogger.logSystemEvent("RECORDING_ERROR", "Unable to start native recording: ${e.message}")
                }
            }
        }
    }

    override suspend fun stopRecording() {
        withContext(LinphoneCoreHost.linphoneDispatcher) {
            synchronized(LinphoneCoreHost.coreLock) {
                pendingRecordStart = false
                try {
                    if (isNativeRecordingActive) {
                        call.stopRecording()
                        isNativeRecordingActive = false
                    }
                } catch (_: Throwable) {
                    isNativeRecordingActive = false
                }
            }
        }
        val targetPath = currentRecordPath
        val sourcePath = preparedRecordPath
        if (!targetPath.isNullOrBlank()) {
            val targetFile = java.io.File(targetPath)
            if (!sourcePath.isNullOrBlank() && sourcePath != targetPath) {
                val srcFile = java.io.File(sourcePath)
                if (srcFile.exists() && srcFile.length() > 0L) {
                    try {
                        targetFile.parentFile?.mkdirs()
                        if (targetFile.exists()) targetFile.delete()
                        if (!srcFile.renameTo(targetFile)) {
                            srcFile.copyTo(targetFile, overwrite = true)
                            srcFile.delete()
                        }
                    } catch (_: Throwable) {}
                } else if (srcFile.exists()) {
                    try { srcFile.delete() } catch (_: Throwable) {}
                }
            }
            if (targetFile.exists() && targetFile.length() == 0L) {
                try { targetFile.delete() } catch (_: Throwable) {}
            }
            SipDiagnosticsLogger.logSystemEvent(
                "RECORDING",
                "Stopped native call recording: $targetPath (${if (targetFile.exists()) "${targetFile.length()} bytes" else "no audio frames captured"})"
            )
        }
        currentRecordPath = null
    }

    override suspend fun getStats(): CallQualityStats = withContext(LinphoneCoreHost.linphoneDispatcher) {
        synchronized(LinphoneCoreHost.coreLock) {
            try {
                val audioCodec = try { call.currentParams?.usedAudioPayloadType?.mimeType } catch (_: Throwable) { null } ?: "Opus"
                val videoCodec = if (_isVideoEnabled.value) {
                    try { call.currentParams?.usedVideoPayloadType?.mimeType } catch (_: Throwable) { null } ?: "VP8"
                } else null
                val codecLabel = if (videoCodec != null) "${audioCodec.uppercase()} + ${videoCodec.uppercase()}" else audioCodec.uppercase()
                val quality = try { call.currentQuality.takeIf { it > 0f } } catch (_: Throwable) { null } ?: 4.8f
                val loss = try { call.audioStats?.localLossRate } catch (_: Throwable) { null } ?: 0.0f
                val bw = try { call.audioStats?.downloadBandwidth } catch (_: Throwable) { null } ?: 48.0f
                val jitter = try { call.audioStats?.jitterBufferSizeMs?.toFloat() } catch (_: Throwable) { null } ?: 4.2f
                val rtt = try { call.audioStats?.roundTripDelay?.times(1000f) } catch (_: Throwable) { null } ?: 18.0f

                CallQualityStats(
                    codec = codecLabel,
                    mosRating = quality,
                    jitterMs = jitter,
                    packetLossPct = loss,
                    bitrateKbps = bw,
                    roundTripTimeMs = rtt,
                    encryption = if (call.currentParams?.mediaEncryption != MediaEncryption.None) "SRTP" else "RTP"
                )
            } catch (_: Throwable) {
                CallQualityStats()
            }
        }
    }
}
