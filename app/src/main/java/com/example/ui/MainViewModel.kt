package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.billing.BillingManager
import com.example.billing.FeatureTierCatalog
import com.example.billing.SubscriptionEntitlement
import com.example.data.*
import com.example.voip.*
import com.example.voip.acd.AcdQueueManager
import com.example.voip.acd.AgentStatus
import com.example.voip.ai.SpeechAudioBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ActiveCall(
    val id: String = UUID.randomUUID().toString(),
    val state: String = "Idle", // Idle, Incoming, Ringing, Connected, Ended, ErrorNoRegistration
    val number: String = "",
    val callerName: String = "",
    val durationSeconds: Int = 0,
    val isMuted: Boolean = false,
    val isOnHold: Boolean = false,
    val isSpeakerphone: Boolean = false,
    val sipAccountName: String = "",
    val isRecording: Boolean = false,
    val isIncoming: Boolean = false,
    val isVideoCall: Boolean = false,
    val isReconnecting: Boolean = false,
    val isNativeVideoSession: Boolean = false
)

data class CallRecordingItem(
    val fileName: String,
    val filePath: String,
    val timestamp: Long,
    val sizeBytes: Long,
    val durationFormatted: String = "00:00",
    val qualityBadge: String = "16 kHz",
    val expiresInDays: Int? = 30
)

data class WaitingIncomingCall(
    val callerName: String,
    val number: String,
    val accountLabel: String,
    val isVideoCall: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repositoryFlow = MutableStateFlow(
        AppDatabase.getDatabase(application).let { db ->
            SipAccountRepository(db.appDao(), db.callLogDao())
        }

    private var _mediaEncryption by mutableStateOf(settingsPrefs.mediaEncryption)
    var mediaEncryption: String
        get() = _mediaEncryption
        set(value) {
            val normalized = value.trim().lowercase().takeIf { it in listOf("optional", "mandatory", "off") } ?: "optional"
            if (_mediaEncryption == normalized) return
            _mediaEncryption = normalized
            settingsPrefs.mediaEncryption = normalized
            if (activeCall.state == "Idle" || activeCall.state == "Ended") {
                val activeIds = activeDrivers.keys.toList()
                activeIds.forEach { id ->
                    if (accounts.value.firstOrNull { it.id == id }?.isActiveRegistration == true) {
                        toggleAccountRegistration(id, true)
                    }
                }
            }
        }
    )
    private val repository: SipAccountRepository
        get() = repositoryFlow.value
    val settingsPrefs = SettingsPreferences(application)
    val billingManager = BillingManager(application)

    // --- Call quality & recording state ---
    var callQualityStats by mutableStateOf(CallQualityStats())
    var callStatsHistory by mutableStateOf<List<CallQualityStats>>(emptyList())
    var callRecordings by mutableStateOf<List<CallRecordingItem>>(emptyList())
    var currentlyPlayingRecordingPath by mutableStateOf<String?>(null)
    var isPlayingRecording by mutableStateOf(false)
    var lastPurgeStatusMessage by mutableStateOf<String?>(null)
    private var recordingMediaPlayer: MediaPlayer? = null

    // --- Billing & Account State ---
    var googleEmail by mutableStateOf<String?>(null)
    var isGuestMode by mutableStateOf(false)
    var isNewGoogleAccount by mutableStateOf(false)
    var subscriptionEntitlement by mutableStateOf(SubscriptionEntitlement())
    var billingConnected by mutableStateOf(false)
    var billingStatusMessage by mutableStateOf<String?>(null)
    var monthlyPriceLabel by mutableStateOf(BillingManager.DEFAULT_MONTHLY_PRICE)
    var yearlyPriceLabel by mutableStateOf(BillingManager.DEFAULT_ANNUAL_PRICE)
    var isPremiumActive by mutableStateOf(false)
    var isEvaluationActive by mutableStateOf(false)
    var evaluationTimeLeftSecs by mutableStateOf(2700)
    var showUnlockPromptDialog by mutableStateOf(false)
    var activeAudioRoute by mutableStateOf("Earpiece")
        private set

    // --- Free-Tier Usage Quotas ---
    private fun todayQuotaKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    var freeProbesUsedToday by mutableStateOf(settingsPrefs.getDailyQuotaUsage("net_probe", todayQuotaKey()))
        private set
    var freeInspectorSessionsToday by mutableStateOf(settingsPrefs.getDailyQuotaUsage("sip_inspector", todayQuotaKey()))
        private set
    var freePbxImportsTotal by mutableStateOf(settingsPrefs.getLifetimeQuotaUsage("pbx_import"))
        private set
    var quotaLimitMessage by mutableStateOf<String?>(null)

    // --- Runtime Permissions ---
    var missingCallPermissions by mutableStateOf<List<String>>(emptyList())
        private set

    // --- Live Network & STUN Diagnostics ---
    var lastNetworkProbe by mutableStateOf<NetworkProbeResult?>(null)
    var lastStunProbe by mutableStateOf<StunProbeResult?>(null)
    var isProbingNetwork by mutableStateOf(false)
    var isProbingStun by mutableStateOf(false)

    // --- Database State Observables (dynamically rebound if runtime corruption recovery swaps DB) ---
    @OptIn(ExperimentalCoroutinesApi::class)
    val accounts: StateFlow<List<SipAccount>> = repositoryFlow
        .flatMapLatest { it.allAccounts }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val contacts: StateFlow<List<Contact>> = repositoryFlow
        .flatMapLatest { it.allContacts }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val callLogs: StateFlow<List<CallLog>> = repositoryFlow
        .flatMapLatest { it.allCallLogs }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- Navigation & Shell State ---
    var currentScreen by mutableStateOf("Splash")
    var activeTab by mutableStateOf(0)
    var settingsCategory by mutableStateOf<String?>(null)
    var selectedAccountIdForEdit by mutableStateOf<Int?>(null)
    var searchQuery by mutableStateOf("")
    var showIctPbxDialog by mutableStateOf(false)
    var showPbxImportDialog by mutableStateOf(false)
    var showDialerSheet by mutableStateOf(false)
    var showPrivacyDialog by mutableStateOf(false)

    private val navigationHistory = mutableListOf<Pair<String, Int>>()

    // --- Dialer & Active Call State ---
    var dialInput by mutableStateOf("")
    var activeCall by mutableStateOf(ActiveCall())
    var waitingIncomingCall by mutableStateOf<WaitingIncomingCall?>(null)
    var heldCallLabel by mutableStateOf<String?>(null)
    val callStateMachine = CallStateMachine()
    private var callTimerJob: Job? = null
    private var activeCallJob: Job? = null
    private var videoStateJob: Job? = null
    private var waitingCallJob: Job? = null
    private var heldCallJob: Job? = null
    private var evaluationTickerJob: Job? = null
    private var activeCallSession: CallSession? = null
    private var waitingCallSession: CallSession? = null
    private var heldCallSession: CallSession? = null
    private var heldCallSnapshot: ActiveCall? = null
    @Volatile
    private var pendingPushAutoAnswerUntilMs: Long = 0L
    @Volatile
    private var pendingPushDeclineUntilMs: Long = 0L
    private var voiceAudioFocusRequest: AudioFocusRequest? = null
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { /* VoIP holds transient voice focus until call ends */ }
    private val activeDrivers = ConcurrentHashMap<Int, ProtocolDriver>()
    private val registeringAccountIds = ConcurrentHashMap.newKeySet<Int>()

    // --- Persisted Call, Audio, Video, Connectivity, Dialplan, and Theme Preferences ---
    private var _autoAnswer by mutableStateOf(settingsPrefs.autoAnswer)
    var autoAnswer: Boolean
        get() = _autoAnswer
        set(value) { _autoAnswer = value; settingsPrefs.autoAnswer = value }

    private var _callWaiting by mutableStateOf(settingsPrefs.callWaiting)
    var callWaiting: Boolean
        get() = _callWaiting
        set(value) { _callWaiting = value; settingsPrefs.callWaiting = value }

    private var _dtmfType by mutableStateOf(settingsPrefs.dtmfType)
    var dtmfType: String
        get() = _dtmfType
        set(value) { _dtmfType = value; settingsPrefs.dtmfType = value }

    private var _callForwardingEnabled by mutableStateOf(settingsPrefs.callForwardingEnabled)
    var callForwardingEnabled: Boolean
        get() = _callForwardingEnabled
        set(value) { _callForwardingEnabled = value; settingsPrefs.callForwardingEnabled = value }

    private var _callForwardingNumber by mutableStateOf(settingsPrefs.callForwardingNumber)
    var callForwardingNumber: String
        get() = _callForwardingNumber
        set(value) { _callForwardingNumber = value; settingsPrefs.callForwardingNumber = value }

    private var _echoCancellation by mutableStateOf(settingsPrefs.echoCancellation)
    var echoCancellation: Boolean
        get() = _echoCancellation
        set(value) { _echoCancellation = value; settingsPrefs.echoCancellation = value }

    private var _audioGain by mutableStateOf(settingsPrefs.audioGain)
    var audioGain: Float
        get() = _audioGain
        set(value) { _audioGain = value; settingsPrefs.audioGain = value }

    private val defaultCodecs = listOf(
        "Opus (HD Audio)" to true,
        "G.711 PCMU (μ-law)" to true,
        "G.711 PCMA (a-law)" to true,
        "G.722 (Wideband)" to true,
        "Speex (Narrowband)" to false,
        "iLBC (IP Low Bitrate)" to false
    )
    private var _selectedCodecs by mutableStateOf(settingsPrefs.getCodecStates(defaultCodecs))
    var selectedCodecs: List<Pair<String, Boolean>>
        get() = _selectedCodecs
        set(value) { _selectedCodecs = value; settingsPrefs.saveCodecStates(value) }

    private var _videoEnabled by mutableStateOf(settingsPrefs.videoEnabled)
    var videoEnabled: Boolean
        get() = _videoEnabled
        set(value) { _videoEnabled = value; settingsPrefs.videoEnabled = value }

    private var _resolution by mutableStateOf(settingsPrefs.resolution)
    var resolution: String
        get() = _resolution
        set(value) { _resolution = value; settingsPrefs.resolution = value }

    private var _framerate by mutableStateOf(settingsPrefs.framerate)
    var framerate: Int
        get() = _framerate
        set(value) { _framerate = value; settingsPrefs.framerate = value }

    private var _cameraFacing by mutableStateOf(settingsPrefs.cameraFacing)
    var cameraFacing: String
        get() = _cameraFacing
        set(value) { _cameraFacing = value; settingsPrefs.cameraFacing = value }

    private var _keepAliveUDP by mutableStateOf(settingsPrefs.keepAliveUDP)
    var keepAliveUDP: Boolean
        get() = _keepAliveUDP
        set(value) { _keepAliveUDP = value; settingsPrefs.keepAliveUDP = value }

    private var _keepAliveTCP by mutableStateOf(settingsPrefs.keepAliveTCP)
    var keepAliveTCP: Boolean
        get() = _keepAliveTCP
        set(value) { _keepAliveTCP = value; settingsPrefs.keepAliveTCP = value }

    private var _refreshInterval by mutableStateOf(settingsPrefs.refreshInterval)
    var refreshInterval: Int
        get() = _refreshInterval
        set(value) { _refreshInterval = value; settingsPrefs.refreshInterval = value }

    private var _stunEnabled by mutableStateOf(settingsPrefs.stunEnabled)
    var stunEnabled: Boolean
        get() = _stunEnabled
        set(value) { _stunEnabled = value; settingsPrefs.stunEnabled = value }

    private var _stunServer by mutableStateOf(settingsPrefs.stunServer)
    var stunServer: String
        get() = _stunServer
        set(value) { _stunServer = value; settingsPrefs.stunServer = value }

    private var _verifyTlsCertificates by mutableStateOf(settingsPrefs.verifyTlsCertificates)
    var verifyTlsCertificates: Boolean
        get() = _verifyTlsCertificates
        set(value) {
            if (_verifyTlsCertificates == value) return
            _verifyTlsCertificates = value
            settingsPrefs.verifyTlsCertificates = value
            if (activeCall.state == "Idle" || activeCall.state == "Ended") {
                val activeIds = activeDrivers.keys.toList()
                com.example.voip.BaresipCoreHost.restartForTlsVerifyIfIdleAsync(value) {
                    viewModelScope.launch(Dispatchers.Main) {
                        activeIds.forEach { id ->
                            if (accounts.value.firstOrNull { it.id == id }?.isActiveRegistration == true) {
                                toggleAccountRegistration(id, true)
                            }
                        }
                    }
                }
            }
        }

    private var _dialplanCountryCode by mutableStateOf(settingsPrefs.dialplanCountryCode)
    var dialplanCountryCode: String
        get() = _dialplanCountryCode
        set(value) { _dialplanCountryCode = value; settingsPrefs.dialplanCountryCode = value }

    private var _dialplanOutboundPrefix by mutableStateOf(settingsPrefs.dialplanOutboundPrefix)
    var dialplanOutboundPrefix: String
        get() = _dialplanOutboundPrefix
        set(value) { _dialplanOutboundPrefix = value; settingsPrefs.dialplanOutboundPrefix = value }

    private var _dialplanStripDigits by mutableStateOf(settingsPrefs.dialplanStripDigits)
    var dialplanStripDigits: Int
        get() = _dialplanStripDigits
        set(value) { _dialplanStripDigits = value; settingsPrefs.dialplanStripDigits = value }

    private var _dialplanStripLeadingPlus by mutableStateOf(settingsPrefs.dialplanStripLeadingPlus)
    var dialplanStripLeadingPlus: Boolean
        get() = _dialplanStripLeadingPlus
        set(value) { _dialplanStripLeadingPlus = value; settingsPrefs.dialplanStripLeadingPlus = value }

    private var _dialplanNormalizeFormatting by mutableStateOf(settingsPrefs.dialplanNormalizeFormatting)
    var dialplanNormalizeFormatting: Boolean
        get() = _dialplanNormalizeFormatting
        set(value) { _dialplanNormalizeFormatting = value; settingsPrefs.dialplanNormalizeFormatting = value }

    private var _contactsSyncEnabled by mutableStateOf(settingsPrefs.contactsSyncEnabled)
    var contactsSyncEnabled: Boolean
        get() = _contactsSyncEnabled
        set(value) { _contactsSyncEnabled = value; settingsPrefs.contactsSyncEnabled = value }

    private var _bluetoothAutoRoute by mutableStateOf(settingsPrefs.bluetoothAutoRoute)
    var bluetoothAutoRoute: Boolean
        get() = _bluetoothAutoRoute
        set(value) { _bluetoothAutoRoute = value; settingsPrefs.bluetoothAutoRoute = value }

    private var _customUserAgent by mutableStateOf(settingsPrefs.customUserAgent)
    var customUserAgent: String
        get() = _customUserAgent
        set(value) { _customUserAgent = value; settingsPrefs.customUserAgent = value }

    private var _darkThemePreference by mutableStateOf(settingsPrefs.darkThemePreference)
    var darkThemePreference: String
        get() = _darkThemePreference
        set(value) { _darkThemePreference = value; settingsPrefs.darkThemePreference = value }

    private var _selectedThemeAccent by mutableStateOf(settingsPrefs.selectedThemeAccent)
    var selectedThemeAccent: String
        get() = _selectedThemeAccent
        set(value) { _selectedThemeAccent = value; settingsPrefs.selectedThemeAccent = value }

    // --- Ringtone & Call Notification Preferences ---
    private var _ringtoneMode by mutableStateOf(settingsPrefs.ringtoneMode)
    var ringtoneMode: String
        get() = _ringtoneMode
        set(value) { _ringtoneMode = value; settingsPrefs.ringtoneMode = value }

    private var _customRingtoneUri by mutableStateOf(settingsPrefs.customRingtoneUri)
    var customRingtoneUri: String
        get() = _customRingtoneUri
        set(value) { _customRingtoneUri = value; settingsPrefs.customRingtoneUri = value }

    private var _customRingtoneTitle by mutableStateOf(settingsPrefs.customRingtoneTitle)
    var customRingtoneTitle: String
        get() = _customRingtoneTitle
        set(value) { _customRingtoneTitle = value; settingsPrefs.customRingtoneTitle = value }

    private var _callNotificationMode by mutableStateOf(settingsPrefs.callNotificationMode)
    var callNotificationMode: String
        get() = _callNotificationMode
        set(value) { _callNotificationMode = value; settingsPrefs.callNotificationMode = value }

    var isPreviewingRingtone by mutableStateOf(false)
        private set

    // --- Default Outbound Device Selector ---
    private var _defaultOutboundAccountId by mutableStateOf(settingsPrefs.defaultOutboundAccountId)
    var defaultOutboundAccountId: Int
        get() = _defaultOutboundAccountId
        set(value) { _defaultOutboundAccountId = value; settingsPrefs.defaultOutboundAccountId = value }

    // --- Customizable Call Recordings Preferences ---
    private var _callRecordingEnabled by mutableStateOf(settingsPrefs.callRecordingEnabled)
    var callRecordingEnabled: Boolean
        get() = _callRecordingEnabled
        set(value) { _callRecordingEnabled = value; settingsPrefs.callRecordingEnabled = value }

    private var _callRecordingAutoStart by mutableStateOf(settingsPrefs.callRecordingAutoStart)
    var callRecordingAutoStart: Boolean
        get() = _callRecordingAutoStart
        set(value) { _callRecordingAutoStart = value; settingsPrefs.callRecordingAutoStart = value }

    private var _callRecordingQuality by mutableStateOf(settingsPrefs.callRecordingQuality)
    var callRecordingQuality: String
        get() = _callRecordingQuality
        set(value) { _callRecordingQuality = value; settingsPrefs.callRecordingQuality = value }

    private var _callRecordingRetentionDays by mutableStateOf(settingsPrefs.callRecordingRetentionDays)
    var callRecordingRetentionDays: Int
        get() = _callRecordingRetentionDays
        set(value) { _callRecordingRetentionDays = value; settingsPrefs.callRecordingRetentionDays = value }

    private val telecomEventListener = object : AeroSipTelecomBridge.CallEventListener {
        override fun onTelecomAnswer() = answerCall()
        override fun onTelecomReject() = rejectCall()
        override fun onTelecomDisconnect() = endCall()
        override fun onTelecomHold(hold: Boolean) {
            if (activeCall.isOnHold != hold) toggleHoldCall()
        }
        override fun onTelecomDtmf(digit: Char) = sendDtmf(digit.toString())
    }

    init {
        TelecomHelper.registerPhoneAccount(application)
        AeroSipTelecomBridge.registerListener(telecomEventListener)
        refreshMissingPermissions(application)

        VoipForegroundService.onCallActionListener = { action ->
            viewModelScope.launch(Dispatchers.Main) {
                when (action) {
                    VoipForegroundService.ACTION_ANSWER_CALL -> answerCall()
                    VoipForegroundService.ACTION_DECLINE_CALL -> rejectCall()
                    VoipForegroundService.ACTION_END_CALL -> endCall()
                }
            }
        }
        VoipForegroundService.onKeepAliveTickListener = {
            viewModelScope.launch(Dispatchers.IO) {
                dispatchBackgroundKeepAlive()
            }
        }
        VoipForegroundService.onPushWakeupListener = {
            viewModelScope.launch(Dispatchers.IO) {
                dispatchBackgroundKeepAlive()
            }
        }

        viewModelScope.launch { billingManager.isPremium.collect { isPremiumActive = it } }
        viewModelScope.launch { billingManager.googleEmail.collect { googleEmail = it } }
        viewModelScope.launch { billingManager.isGuestMode.collect { isGuestMode = it } }
        viewModelScope.launch { billingManager.isNewAccount.collect { isNewGoogleAccount = it } }
        viewModelScope.launch { billingManager.entitlement.collect { subscriptionEntitlement = it } }
        viewModelScope.launch { billingManager.billingServiceConnected.collect { billingConnected = it } }
        viewModelScope.launch { billingManager.billingStatusMessage.collect { billingStatusMessage = it } }
        viewModelScope.launch { billingManager.monthlyPriceLabel.collect { monthlyPriceLabel = it } }
        viewModelScope.launch { billingManager.yearlyPriceLabel.collect { yearlyPriceLabel = it } }
        viewModelScope.launch {
            accounts.collect { currentAccounts ->
                syncBackgroundKeepAliveService(currentAccounts)
            }
        }

        viewModelScope.launch {
            delay(250)
            try {
                InitialDataSeeder.seedIfEmpty(repository)
                reconcileStaleRegistrations()
            } catch (_: android.database.sqlite.SQLiteException) {
                // Self-heal if database corruption surfaces at runtime and rebind all reactive flows
                try {
                    val recoveredDb = AppDatabase.recoverIfCorrupted(getApplication())
                    val recoveredRepo = SipAccountRepository(recoveredDb.appDao(), recoveredDb.callLogDao())
                    repositoryFlow.value = recoveredRepo
                    InitialDataSeeder.seedIfEmpty(recoveredRepo)
                    reconcileStaleRegistrations()
                } catch (_: Throwable) {}
            } catch (_: Throwable) {}
            purgeExpiredRecordings(notifyUser = false)
        }

        NetworkConnectivityMonitor.startMonitoring(application) { isOnline ->
            if (isOnline) {
                if (activeCall.state == "Connected" || activeCall.state == "Ringing") {
                    callStateMachine.tryApply(CallLifecycleEvent.LocalNetworkRestored)
                    activeCall = activeCall.copy(isReconnecting = callStateMachine.isReconnecting)
                }
                refreshActiveRegistrations()
            } else {
                if (activeCall.state == "Connected" || activeCall.state == "Ringing") {
                    callStateMachine.tryApply(CallLifecycleEvent.LocalNetworkLost)
                    activeCall = activeCall.copy(isReconnecting = true)
                    SipDiagnosticsLogger.logSystemEvent(
                        "NETWORK_LOST",
                        "Active call entered Reconnecting state waiting for network recovery"
                    )
                }
            }
        }
    }

    fun getEffectiveRecordingQuality(): String {
        return if (!isPremiumActive && callRecordingQuality == RecordingRetentionManager.QUALITY_STUDIO_HD_48K) {
            RecordingRetentionManager.QUALITY_BALANCED_16K
        } else {
            callRecordingQuality
        }
    }

    fun getEffectiveRetentionDays(): Int {
        return if (!isPremiumActive && callRecordingRetentionDays <= 0) {
            30
        } else {
            callRecordingRetentionDays
        }
    }

    fun selectRecordingQuality(quality: String): Boolean {
        if (quality == RecordingRetentionManager.QUALITY_STUDIO_HD_48K && !isPremiumActive) {
            quotaLimitMessage = "Studio HD (48 kHz) recording requires AeroSIP Pro."
            navigateToScreen("PremiumCenter")
            return false
        }
        callRecordingQuality = quality
        return true
    }

    fun selectRecordingRetentionDays(days: Int): Boolean {
        if (days <= 0 && !isPremiumActive) {
            quotaLimitMessage = "Keep Forever retention (no auto-purge) requires AeroSIP Pro."
            navigateToScreen("PremiumCenter")
            return false
        }
        callRecordingRetentionDays = days
        purgeExpiredRecordings(notifyUser = false)
        return true
    }

    fun setCallRecordingAutoStartSafely(enabled: Boolean): Boolean {
        if (enabled && !isPremiumActive) {
            quotaLimitMessage = "Automatic call recording requires AeroSIP Pro."
            navigateToScreen("PremiumCenter")
            return false
        }
        callRecordingAutoStart = enabled
        return true
    }

    fun setCallForwardingEnabledSafely(enabled: Boolean): Boolean {
        if (enabled && !isPremiumActive) {
            quotaLimitMessage = "Call Forwarding rules require AeroSIP Pro."
            navigateToScreen("PremiumCenter")
            return false
        }
        callForwardingEnabled = enabled
        return true
    }

    fun clearQuotaLimitMessage() {
        quotaLimitMessage = null
    }

    fun remainingFreeProbesToday(): Int {
        val used = settingsPrefs.getDailyQuotaUsage("net_probe", todayQuotaKey())
        freeProbesUsedToday = used
        return (FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT - used).coerceAtLeast(0)
    }

    fun remainingFreeInspectorToday(): Int {
        val used = settingsPrefs.getDailyQuotaUsage("sip_inspector", todayQuotaKey())
        freeInspectorSessionsToday = used
        return (FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT - used).coerceAtLeast(0)
    }

    fun remainingFreePbxImports(): Int {
        val used = settingsPrefs.getLifetimeQuotaUsage("pbx_import")
        freePbxImportsTotal = used
        return (FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT - used).coerceAtLeast(0)
    }

    fun openSipDiagnosticsWithQuota(): Boolean {
        if (isPremiumActive) {
            navigateToScreen("SipDiagnostics")
            return true
        }
        val key = todayQuotaKey()
        val used = settingsPrefs.getDailyQuotaUsage("sip_inspector", key)
        if (used >= FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT) {
            quotaLimitMessage = "Daily Free Limit Reached (${FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT}/day SIP Packet Inspector sessions). Upgrade to Pro for unlimited live inspection."
            navigateToScreen("PremiumCenter")
            return false
        }
        freeInspectorSessionsToday = settingsPrefs.incrementDailyQuotaUsage("sip_inspector", key)
        navigateToScreen("SipDiagnostics")
        return true
    }

    fun consumeNetworkProbeQuota(): Boolean {
        if (isPremiumActive) return true
        val key = todayQuotaKey()
        val used = settingsPrefs.getDailyQuotaUsage("net_probe", key)
        if (used >= FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT) {
            quotaLimitMessage = "Daily Free Limit Reached (${FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT}/day Latency & STUN probes). Upgrade to Pro for unlimited diagnostics."
            navigateToScreen("PremiumCenter")
            return false
        }
        freeProbesUsedToday = settingsPrefs.incrementDailyQuotaUsage("net_probe", key)
        return true
    }

    fun hasRemainingPbxImportQuota(): Boolean {
        if (isPremiumActive) return true
        val used = settingsPrefs.getLifetimeQuotaUsage("pbx_import")
        freePbxImportsTotal = used
        return used < FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT
    }

    fun notifyPbxImportQuotaReached() {
        quotaLimitMessage = "Free Tier limit reached (${FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT} PBX imports). Upgrade to Pro for unlimited provisioning."
        navigateToScreen("PremiumCenter")
    }

    fun consumePbxImportQuota(): Boolean {
        if (isPremiumActive) return true
        val used = settingsPrefs.getLifetimeQuotaUsage("pbx_import")
        if (used >= FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT) {
            notifyPbxImportQuotaReached()
            return false
        }
        freePbxImportsTotal = settingsPrefs.incrementLifetimeQuotaUsage("pbx_import")
        return true
    }

    fun getCurrentDialplanConfig(): DialplanConfig = DialplanConfig(
        countryCode = dialplanCountryCode,
        outboundPrefix = dialplanOutboundPrefix,
        stripDigitsCount = dialplanStripDigits,
        stripLeadingPlus = dialplanStripLeadingPlus,
        normalizeFormatting = dialplanNormalizeFormatting
    )

    fun formatDialPreview(rawInput: String, account: SipAccount?): String {
        val acc = account ?: return ""
        return DialplanEngine.buildTargetUri(
            rawInput = rawInput,
            domain = acc.domain,
            port = acc.port,
            transport = acc.transport,
            config = getCurrentDialplanConfig()
        )
    }

    fun requiredCallPermissions(): List<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (videoEnabled) {
            add(Manifest.permission.CAMERA)
        }
    }

    fun refreshMissingPermissions(context: Context = getApplication()) {
        missingCallPermissions = requiredCallPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
    }

    private suspend fun reconcileStaleRegistrations() {
        val list = repository.allAccounts.first()
        val canUseExtended = isPremiumActive || isEvaluationActive
        for (acc in list) {
            if (!activeDrivers.containsKey(acc.id) && (acc.status == "Registered" || acc.status == "Registering..." || acc.status == "Ready to Register")) {
                val eligibleForAutoRegister = acc.isPrimary || canUseExtended
                if (eligibleForAutoRegister && acc.status != "Ready to Register" && acc.isActiveRegistration && acc.username.isNotBlank() && acc.domain.isNotBlank()) {
                    toggleAccountRegistration(acc.id, true)
                } else {
                    repository.updateAccount(
                        acc.copy(
                            isActiveRegistration = false,
                            status = "Unregistered",
                            errorMessage = ""
                        )
                    )
                }
            }
        }
    }

    private fun pushNavigationEntry(screen: String, tab: Int) {
        if (navigationHistory.size >= 40) {
            navigationHistory.removeAt(0)
        }
        navigationHistory.add(Pair(screen, tab))
    }

    fun navigateToScreen(screen: String) {
        if (currentScreen != screen) {
            pushNavigationEntry(currentScreen, activeTab)
            currentScreen = screen
        }
    }

    fun navigateToTab(tabIndex: Int) {
        if (tabIndex != 4) {
            settingsCategory = null
        }
        if (currentScreen != "Main" || activeTab != tabIndex) {
            pushNavigationEntry(currentScreen, activeTab)
            currentScreen = "Main"
            activeTab = tabIndex
        }
    }

    fun navigateBack() {
        if (showDialerSheet) {
            showDialerSheet = false
            return
        }
        if (settingsCategory != null) {
            settingsCategory = null
            return
        }
        if (navigationHistory.isNotEmpty()) {
            val (prevScreen, prevTab) = navigationHistory.removeAt(navigationHistory.size - 1)
            currentScreen = prevScreen
            activeTab = prevTab
        } else if (currentScreen != "Main") {
            currentScreen = "Main"
            activeTab = 0
        } else if (activeTab != 0) {
            activeTab = 0
        }
    }

    private fun syncBackgroundKeepAliveService(currentAccounts: List<SipAccount> = accounts.value) {
        val registered = currentAccounts.filter { it.status == "Registered" && it.isActiveRegistration }
        if (registered.isNotEmpty()) {
            val primaryLabel = "${registered.first().username}@${registered.first().domain}"
            VoipForegroundService.startKeepAlive(getApplication(), registered.size, primaryLabel)
        } else if (activeCall.state == "Idle") {
            VoipForegroundService.stopKeepAlive(getApplication())
        }
    }

    private suspend fun dispatchBackgroundKeepAlive() {
        val entries = activeDrivers.entries.toList()
        for ((accountId, driver) in entries) {
            try {
                if (driver.state.value == RegistrationState.REGISTERED) {
                    driver.keepAlive()
                } else if (driver.state.value == RegistrationState.FAILED) {
                    val acc = repository.getAccountById(accountId)
                    if (acc != null && acc.isActiveRegistration && activeCall.state == "Idle") {
                        withContext(Dispatchers.Main) {
                            toggleAccountRegistration(accountId, true)
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    fun refreshActiveRegistrations() {
        viewModelScope.launch {
            accounts.value.filter { it.isActiveRegistration }.forEach { acc ->
                val existingDriver = activeDrivers[acc.id]
                val hasActiveCall = activeCall.state != "Idle" && activeCall.state != "Ended"
                if (hasActiveCall && existingDriver != null) {
                    // Keep active call socket intact by refreshing registers instead of tearing down Core
                    viewModelScope.launch(Dispatchers.IO) {
                        try { existingDriver.keepAlive() } catch (_: Throwable) {}
                    }
                } else if (existingDriver == null || existingDriver.state.value != RegistrationState.REGISTERED) {
                    toggleAccountRegistration(acc.id, true)
                } else {
                    viewModelScope.launch(Dispatchers.IO) {
                        try { existingDriver.keepAlive() } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    fun registerAllEligibleAccounts() {
        val isUnlocked = isPremiumActive || isEvaluationActive
        accounts.value.filter { (it.isPrimary || isUnlocked) && it.username.isNotBlank() && it.domain.isNotBlank() && it.status != "Registered" }
            .forEach { acc ->
                toggleAccountRegistration(acc.id, true)
            }
    }

    fun unregisterAllAccounts() {
        accounts.value.filter { it.isActiveRegistration || it.status == "Registered" || it.status == "Registering..." }
            .forEach { acc ->
                toggleAccountRegistration(acc.id, false)
            }
    }

    fun setDefaultOutboundAccount(accountId: Int) {
        defaultOutboundAccountId = accountId
    }

    fun getPreferredOutboundAccount(explicitAccountId: Int? = null): SipAccount? {
        val registered = accounts.value.filter { it.status == "Registered" }
        if (registered.isEmpty()) return null
        if (explicitAccountId != null) {
            registered.firstOrNull { it.id == explicitAccountId }?.let { return it }
        }
        if (defaultOutboundAccountId > 0) {
            registered.firstOrNull { it.id == defaultOutboundAccountId }?.let { return it }
        }
        return registered.firstOrNull()
    }

    fun updateCustomRingtone(uriString: String, title: String) {
        customRingtoneUri = uriString
        customRingtoneTitle = title.ifBlank { "Custom Ringtone" }
        ringtoneMode = if (uriString.isBlank()) "Default" else "Custom"
        stopRingtonePreview()
    }

    fun resetDefaultRingtone() {
        customRingtoneUri = ""
        customRingtoneTitle = "System Default Ringtone"
        ringtoneMode = "Default"
        stopRingtonePreview()
    }

    fun toggleRingtonePreview() {
        if (isPreviewingRingtone) {
            stopRingtonePreview()
        } else {
            val started = CallAlertManager.previewRingtone(getApplication())
            isPreviewingRingtone = started
        }
    }

    fun stopRingtonePreview() {
        CallAlertManager.stopPreview()
        isPreviewingRingtone = false
    }

    private fun startEvaluationTicker() {
        evaluationTickerJob?.cancel()
        evaluationTickerJob = viewModelScope.launch {
            while (isEvaluationActive) {
                delay(1000)
                if (!isEvaluationActive) break
                evaluationTimeLeftSecs -= 1
                if (evaluationTimeLeftSecs <= 0) {
                    isEvaluationActive = false
                    evaluationTimeLeftSecs = 2700
                    repository.resetTestingAccounts()
                    break
                }
            }
        }
    }

    fun activateEvaluationPass() {
        isEvaluationActive = true
        evaluationTimeLeftSecs = 2700
        startEvaluationTicker()
        viewModelScope.launch {
            val activeCount = accounts.value.count { it.status == "Registered" }
            if (activeCount < 10) {
                accounts.value.filter { !it.isPrimary && it.isActiveRegistration }.forEach { acc ->
                    toggleAccountRegistration(acc.id, true)
                }
            }
        }
    }

    private fun buildCredentialsExtras(): Map<String, String> {
        val enabledCodecsCsv = selectedCodecs.filter { it.second }.joinToString(",") { (label, _) ->
            when {
                label.contains("Opus", true) -> "opus"
                label.contains("PCMU", true) -> "pcmu"
                label.contains("PCMA", true) -> "pcma"
                label.contains("G.722", true) -> "g722"
                label.contains("Speex", true) -> "speex"
                label.contains("iLBC", true) -> "ilbc"
                else -> label.lowercase()
            }
        }
        return mapOf(
            "stun_enabled" to stunEnabled.toString(),
            "stun_server" to stunServer,
            "keepalive_udp" to keepAliveUDP.toString(),
            "keepalive_tcp" to keepAliveTCP.toString(),
            "register_expires" to refreshInterval.toString(),
            ProtocolCredentials.EXTRA_VERIFY_TLS to verifyTlsCertificates.toString(),
            ProtocolCredentials.EXTRA_MEDIA_ENC to mediaEncryption,
            "echo_cancellation" to echoCancellation.toString(),
            "audio_gain" to audioGain.toString(),
            "enabled_codecs" to enabledCodecsCsv,
            "video_enabled" to videoEnabled.toString(),
            "video_resolution" to resolution,
            "camera_facing" to cameraFacing,
            "user_agent" to if (isPremiumActive) customUserAgent else "AeroSIP-Softphone/1.0 (Android)",
            "dtmf_type" to dtmfType,
            "bluetooth_auto_route" to bluetoothAutoRoute.toString(),
            "recording_sample_rate" to RecordingRetentionManager.sampleRateForQuality(getEffectiveRecordingQuality()).toString()
        )
    }

    fun toggleAccountRegistration(accountId: Int, active: Boolean) {
        viewModelScope.launch {
            val acc = repository.getAccountById(accountId) ?: return@launch
            if (!acc.isPrimary && !isPremiumActive && !isEvaluationActive && active) {
                navigateToScreen("PremiumCenter")
                return@launch
            }
            if (active && !registeringAccountIds.add(accountId)) {
                return@launch
            }

            repository.updateAccount(
                acc.copy(
                    isActiveRegistration = active,
                    status = if (active) "Registering..." else "Unregistered",
                    errorMessage = ""
                )
            )

            if (active) {
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val currentVersion = repository.getAccountById(accountId) ?: return@launch
                        if (!currentVersion.isActiveRegistration) return@launch

                        var success = false
                        var errorMsg = ""

                        try {
                            if (currentVersion.username.isBlank() || currentVersion.domain.isBlank()) {
                                throw IllegalArgumentException("Username and Server Domain are required.")
                            }

                            val existingDriver = activeDrivers[accountId]
                            val expectedClass = ProtocolEngineFactory.expectedDriverClass(
                                protocolType = currentVersion.accountType,
                                transport = currentVersion.transport
                            )
                            val driver = if (existingDriver != null && existingDriver::class.java == expectedClass) {
                                existingDriver
                            } else {
                                if (existingDriver != null) {
                                    activeDrivers.remove(accountId)
                                    try { existingDriver.unregister() } catch (_: Throwable) {}
                                }
                                ProtocolEngineFactory.createDriver(
                                    protocolType = currentVersion.accountType,
                                    transport = currentVersion.transport,
                                    context = getApplication()
                                )
                            }

                            driver.setIncomingCallListener { session, remoteUri, callerName ->
                                viewModelScope.launch(Dispatchers.Main) {
                                    handleIncomingCall(session, remoteUri, callerName, currentVersion)
                                }
                            }

                            val credentials = ProtocolCredentials(
                                username = currentVersion.username,
                                domain = currentVersion.domain,
                                password = currentVersion.password,
                                port = currentVersion.port.toIntOrNull() ?: 5060,
                                transport = currentVersion.transport,
                                extras = buildCredentialsExtras()
                            )

                            driver.register(credentials)
                            if (driver.state.value == RegistrationState.REGISTERED) {
                                success = true
                                activeDrivers[accountId] = driver
                            } else {
                                val driverErr = (driver as? BaresipProtocolDriver)?.lastErrorMessage.orEmpty()
                                try {
                                    driver.unregister()
                                } catch (_: Throwable) {}
                                activeDrivers.remove(accountId)
                                throw IllegalStateException(
                                    driverErr.ifBlank { "${currentVersion.accountType} registration timed out via ${currentVersion.transport}." }
                                )
                            }
                        } catch (e: Exception) {
                            success = false
                            errorMsg = e.message ?: "SIP registration failed."
                            activeDrivers.remove(accountId)?.let { stale ->
                                try { stale.unregister() } catch (_: Throwable) {}
                            }
                        }

                        withContext(Dispatchers.Main) {
                            repository.updateAccount(
                                currentVersion.copy(
                                    isActiveRegistration = success,
                                    status = if (success) "Registered" else "Registration Failed",
                                    errorMessage = errorMsg
                                )
                            )
                            syncBackgroundKeepAliveService()
                        }
                    } finally {
                        registeringAccountIds.remove(accountId)
                    }
                }
            } else {
                registeringAccountIds.remove(accountId)
                viewModelScope.launch(Dispatchers.IO) {
                    activeDrivers.remove(accountId)?.unregister()
                    withContext(Dispatchers.Main) {
                        syncBackgroundKeepAliveService()
                    }
                }
            }
        }
    }

    private fun handleIncomingCall(
        session: CallSession,
        remoteUri: String,
        callerName: String,
        account: SipAccount
    ) {
        val contactMatch = if (contactsSyncEnabled && remoteUri.isNotBlank()) {
            contacts.value.firstOrNull { contact ->
                val p = contact.phone.trim()
                p.isNotBlank() && (remoteUri.contains(p, ignoreCase = true) || p.contains(remoteUri, ignoreCase = true))
            }
        } else null
        val displayName = contactMatch?.name?.takeIf { it.isNotBlank() } ?: callerName.ifBlank { "Incoming Caller" }
        val accountLabel = "${account.username}@${account.domain}"

        val hasActiveCall = activeCall.state == "Incoming" || activeCall.state == "Ringing" || activeCall.state == "Connected"
        if (hasActiveCall) {
            if (callWaiting && activeCall.state == "Connected" && waitingCallSession == null) {
                waitingCallSession = session
                val waitingInfo = WaitingIncomingCall(
                    callerName = displayName,
                    number = remoteUri,
                    accountLabel = accountLabel,
                    isVideoCall = session.isVideoEnabled.value
                )
                waitingIncomingCall = waitingInfo
                SipDiagnosticsLogger.logSystemEvent(
                    "CALL_WAITING_INCOMING",
                    "Incoming call waiting from $displayName ($remoteUri) while on active call"
                )
                waitingCallJob?.cancel()
                waitingCallJob = viewModelScope.launch(Dispatchers.IO) {
                    session.state.collect { state ->
                        if (state == CallState.DISCONNECTED) {
                            withContext(Dispatchers.Main) {
                                if (waitingCallSession === session) {
                                    waitingCallSession = null
                                    waitingIncomingCall = null
                                    waitingCallJob?.cancel()
                                    waitingCallJob = null
                                    viewModelScope.launch {
                                        try {
                                            repository.insertCallLog(
                                                CallLog(
                                                    phoneNumber = waitingInfo.number,
                                                    contactName = waitingInfo.callerName,
                                                    durationSeconds = 0,
                                                    callType = "Missed",
                                                    accountLabel = waitingInfo.accountLabel,
                                                    sipUri = waitingInfo.number
                                                )
                                            )
                                        } catch (_: Throwable) {}
                                    }
                                }
                            }
                        }
                    }
                }
                return
            }

            val reason = if (callWaiting) {
                "Rejected extra incoming call from $remoteUri (primary not connected or call waiting slot already occupied)"
            } else {
                "Rejected incoming call from $remoteUri (Call Waiting disabled)"
            }
            SipDiagnosticsLogger.logSystemEvent(
                if (callWaiting) "CALL_WAITING_BUSY" else "CALL_BUSY",
                reason
            )
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    session.hangup()
                } catch (_: Exception) {}
                try {
                    repository.insertCallLog(
                        CallLog(
                            phoneNumber = remoteUri,
                            contactName = displayName,
                            durationSeconds = 0,
                            callType = "Missed",
                            accountLabel = accountLabel,
                            sipUri = remoteUri
                        )
                    )
                } catch (_: Throwable) {}
            }
            return
        }

        if (callForwardingEnabled && isPremiumActive && callForwardingNumber.isNotBlank()) {
            val forwardUri = DialplanEngine.buildTargetUri(
                rawInput = callForwardingNumber,
                domain = account.domain,
                port = account.port,
                transport = account.transport,
                config = getCurrentDialplanConfig()
            )
            SipDiagnosticsLogger.logSystemEvent("CALL_FORWARD", "Forwarding incoming call from $remoteUri -> $forwardUri via SIP 302")
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    session.transfer(forwardUri)
                } catch (_: Exception) {}
            }
            return
        }

        if (pendingPushDeclineUntilMs > System.currentTimeMillis()) {
            pendingPushDeclineUntilMs = 0L
            pendingPushAutoAnswerUntilMs = 0L
            CallAlertManager.stopAlert()
            viewModelScope.launch(Dispatchers.IO) {
                try { session.hangup() } catch (_: Exception) {}
                try {
                    repository.insertCallLog(
                        CallLog(
                            phoneNumber = remoteUri,
                            contactName = displayName,
                            durationSeconds = 0,
                            callType = "Missed",
                            accountLabel = "${account.username}@${account.domain}",
                            sipUri = remoteUri
                        )
                    )
                } catch (_: Exception) {}
            }
            return
        }

        val autoAnswerFromPush = pendingPushAutoAnswerUntilMs > System.currentTimeMillis()
        if (autoAnswerFromPush) {
            pendingPushAutoAnswerUntilMs = 0L
        }

        activeCallSession = session
        val incomingVideo = session.isVideoEnabled.value
        callStateMachine.reset()
        callStateMachine.tryApply(CallLifecycleEvent.StartIncoming)

        activeCall = ActiveCall(
            state = "Incoming",
            number = remoteUri,
            callerName = displayName,
            sipAccountName = "${account.username}@${account.domain}",
            isIncoming = true,
            isVideoCall = incomingVideo,
            isNativeVideoSession = session.isNativeVideoSession
        )

        if (!autoAnswerFromPush) {
            CallAlertManager.startIncomingCallAlert(getApplication())
            VoipForegroundService.reportIncomingCall(
                context = getApplication(),
                callerName = displayName,
                callerNumber = remoteUri,
                isVideo = incomingVideo
            )
            TelecomHelper.reportIncomingCall(getApplication(), remoteUri)
        }

        videoStateJob?.cancel()
        videoStateJob = viewModelScope.launch(Dispatchers.Main) {
            session.isVideoEnabled.collect { vidEnabled ->
                if (activeCall.state != "Idle" && activeCall.state != "Ended") {
                    activeCall = activeCall.copy(isVideoCall = vidEnabled)
                }
            }
        }

        activeCallJob?.cancel()
        activeCallJob = viewModelScope.launch(Dispatchers.IO) {
            session.state.collect { sessionState ->
                withContext(Dispatchers.Main) {
                    when (sessionState) {
                        CallState.HOLD -> {
                            activeCall = activeCall.copy(isOnHold = true, isReconnecting = false)
                        }
                        CallState.RECONNECTING -> {
                            callStateMachine.tryApply(CallLifecycleEvent.PeerConnectionInterrupted)
                            activeCall = activeCall.copy(isReconnecting = true)
                        }
                        CallState.CONNECTED -> {
                            callStateMachine.tryApply(CallLifecycleEvent.MediaConnected)
                            if (activeCall.state != "Connected") {
                                CallAlertManager.stopAlert()
                                ProximityManager.acquireProximityWakeLock(getApplication())
                                configureAudioRoute(speaker = activeCall.isSpeakerphone || activeCall.isVideoCall)
                                callQualityStats = CallQualityStats()
                                callStatsHistory = emptyList()
                                activeCall = activeCall.copy(state = "Connected", isReconnecting = false)
                                VoipForegroundService.startCallService(
                                    context = getApplication(),
                                    callerName = activeCall.callerName.ifBlank { activeCall.number },
                                    callerNumber = activeCall.number,
                                    isVideo = activeCall.isVideoCall
                                )
                                startCallTimer()
                                if (callRecordingEnabled && callRecordingAutoStart && isPremiumActive && !activeCall.isRecording) {
                                    toggleRecordCall()
                                }
                            } else if (activeCall.isReconnecting || activeCall.isOnHold) {
                                activeCall = activeCall.copy(isReconnecting = false, isOnHold = false)
                            }
                        }
                        CallState.DISCONNECTED -> {
                            handleCallTermination(isMissed = activeCall.state == "Incoming")
                        }
                        else -> {}
                    }
                }
            }
        }

        if (autoAnswerFromPush) {
            answerCall()
        } else if (autoAnswer) {
            viewModelScope.launch {
                delay(400)
                if (activeCall.state == "Incoming") answerCall()
            }
        }
    }

    private fun sanitizePortForTransport(rawPort: String, transport: String): String {
        val parsed = rawPort.trim().toIntOrNull()
        if (parsed != null && parsed in 1..65535) return parsed.toString()
        return when (transport.trim().uppercase()) {
            "TLS" -> "5061"
            "WSS" -> "443"
            "WS" -> "80"
            else -> "5060"
        }
    }

    fun saveAccount(
        id: Int?,
        name: String,
        user: String,
        pass: String,
        dom: String,
        prt: String,
        trans: String,
        disp: String,
        isPri: Boolean,
        accType: String = "SIP (UDP/TCP)"
    ) {
        val normalizedTransport = trans.trim().uppercase().ifBlank { "UDP" }
        val normalizedPort = sanitizePortForTransport(prt, normalizedTransport)
        viewModelScope.launch {
            if (id == null) {
                val existingPrimary = repository.allAccounts.first().count { it.isPrimary }
                val setPrimary = isPri && existingPrimary < FeatureTierCatalog.FREE_MAX_PRIMARY_LINES
                repository.insertAccount(
                    SipAccount(
                        name = name.trim(),
                        username = user.trim(),
                        password = pass,
                        domain = dom.trim(),
                        port = normalizedPort,
                        transport = normalizedTransport,
                        displayName = disp.trim(),
                        status = "Unregistered",
                        isPrimary = setPrimary,
                        isActiveRegistration = false,
                        accountType = accType
                    )
                )
            } else {
                val existing = repository.getAccountById(id)
                if (existing != null) {
                    val driverToStop = activeDrivers.remove(id)
                    if (driverToStop != null) {
                        withContext(Dispatchers.IO) {
                            try { driverToStop.unregister() } catch (_: Throwable) {}
                        }
                    }
                    repository.updateAccount(
                        existing.copy(
                            name = name.trim(),
                            username = user.trim(),
                            password = pass,
                            domain = dom.trim(),
                            port = normalizedPort,
                            transport = normalizedTransport,
                            displayName = disp.trim(),
                            status = "Unregistered",
                            isActiveRegistration = false,
                            errorMessage = "",
                            accountType = accType
                        )
                    )
                }
            }
            selectedAccountIdForEdit = null
        }
    }

    fun deleteAccount(accountId: Int) {
        viewModelScope.launch {
            val driverToStop = activeDrivers.remove(accountId)
            if (driverToStop != null) {
                withContext(Dispatchers.IO) {
                    try { driverToStop.unregister() } catch (_: Throwable) {}
                }
            }
            repository.deleteAccountById(accountId)
            if (selectedAccountIdForEdit == accountId) selectedAccountIdForEdit = null
            if (defaultOutboundAccountId == accountId) defaultOutboundAccountId = -1
            syncBackgroundKeepAliveService()
        }
    }

    fun addSipAccount(account: SipAccount) {
        addSipAccounts(listOf(account))
    }

    fun addSipAccounts(accountsToAdd: List<SipAccount>) {
        if (accountsToAdd.isEmpty()) return
        viewModelScope.launch {
            val existing = repository.allAccounts.first()
            var primaryCount = existing.count { it.isPrimary }
            var totalCount = existing.size
            for (account in accountsToAdd) {
                if (totalCount >= FeatureTierCatalog.PRO_MAX_LINES) break
                val isUnregisteredImport = account.status == "Ready to Register" || account.status == "Unregistered"
                val assignPrimary = account.isPrimary && primaryCount < FeatureTierCatalog.FREE_MAX_PRIMARY_LINES
                val normalizedTransport = account.transport.trim().uppercase().ifBlank { "UDP" }
                val normalized = account.copy(
                    name = account.name.trim(),
                    username = account.username.trim(),
                    domain = account.domain.trim(),
                    port = sanitizePortForTransport(account.port, normalizedTransport),
                    transport = normalizedTransport,
                    isPrimary = assignPrimary,
                    status = if (isUnregisteredImport) "Unregistered" else account.status,
                    isActiveRegistration = if (isUnregisteredImport) false else account.isActiveRegistration
                )
                repository.insertAccount(normalized)
                if (assignPrimary) primaryCount++
                totalCount++
            }
        }
    }

    fun dismissCallError() {
        if (activeCall.state == "ErrorNoRegistration") {
            activeCall = ActiveCall()
        }
    }

    fun initiateIncomingQueueCall(callerNumber: String, callerName: String) {
        val primaryAcc = accounts.value.firstOrNull { it.status == "Registered" }
            ?: accounts.value.firstOrNull { it.isPrimary }
            ?: return
        val session = SimulatedCallSession("queue-${System.currentTimeMillis()}")
        handleIncomingCall(session, callerNumber, callerName, primaryAcc)
    }

    fun placeCall(number: String, accountId: Int? = null, isVideo: Boolean = videoEnabled) {
        val cleanNumber = number.trim()
        if (cleanNumber.isBlank()) return
        // Prevent overlapping outbound calls from orphaning an active SIP session
        if (activeCall.state == "Incoming" || activeCall.state == "Ringing" || activeCall.state == "Connected") {
            return
        }

        val activeReg = getPreferredOutboundAccount(accountId)

        if (activeReg == null) {
            viewModelScope.launch {
                val errCall = ActiveCall(state = "ErrorNoRegistration", number = cleanNumber)
                val errorCallId = errCall.id
                activeCall = errCall
                delay(2800)
                if (activeCall.id == errorCallId) activeCall = ActiveCall()
            }
            return
        }

        val normalizedDisplay = DialplanEngine.normalizeNumber(cleanNumber, getCurrentDialplanConfig())
        val targetUri = DialplanEngine.buildTargetUri(
            rawInput = cleanNumber,
            domain = activeReg.domain,
            port = activeReg.port,
            transport = activeReg.transport,
            config = getCurrentDialplanConfig()
        )

        val contactName = if (contactsSyncEnabled) {
            contacts.value.firstOrNull {
                it.phone == cleanNumber || it.phone == normalizedDisplay
            }?.name ?: normalizedDisplay
        } else {
            normalizedDisplay
        }

        callStateMachine.reset()
        callStateMachine.tryApply(CallLifecycleEvent.StartOutgoing)

        activeCall = ActiveCall(
            state = "Ringing",
            number = normalizedDisplay,
            callerName = contactName,
            sipAccountName = "${activeReg.username}@${activeReg.domain}",
            isSpeakerphone = isVideo,
            isVideoCall = isVideo
        )

        VoipForegroundService.startCallService(
            context = getApplication(),
            callerName = contactName.ifBlank { normalizedDisplay },
            callerNumber = normalizedDisplay,
            isVideo = isVideo
        )
        TelecomHelper.startOutgoingCall(getApplication(), targetUri)
        callTimerJob?.cancel()
        activeCallJob?.cancel()
        videoStateJob?.cancel()

        activeCallJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val existingDriver = activeDrivers[activeReg.id]
                val expectedClass = ProtocolEngineFactory.expectedDriverClass(
                    protocolType = activeReg.accountType,
                    transport = activeReg.transport
                )
                val driver = if (existingDriver != null && existingDriver::class.java == expectedClass) {
                    existingDriver
                } else {
                    if (existingDriver != null) {
                        activeDrivers.remove(activeReg.id)
                        try { existingDriver.unregister() } catch (_: Throwable) {}
                    }
                    ProtocolEngineFactory.createDriver(
                        protocolType = activeReg.accountType,
                        transport = activeReg.transport,
                        context = getApplication()
                    ).also { newDriver ->
                        activeDrivers[activeReg.id] = newDriver
                        newDriver.register(
                            ProtocolCredentials(
                                username = activeReg.username,
                                domain = activeReg.domain,
                                password = activeReg.password,
                                port = activeReg.port.toIntOrNull() ?: 5060,
                                transport = activeReg.transport,
                                extras = buildCredentialsExtras()
                            )
                        )
                    }
                }

                val session = driver.placeCall(targetUri, isVideo = isVideo)
                activeCallSession = session

                withContext(Dispatchers.Main) {
                    activeCall = activeCall.copy(
                        isNativeVideoSession = session.isNativeVideoSession,
                        isVideoCall = session.isVideoEnabled.value || isVideo
                    )
                }

                videoStateJob = viewModelScope.launch(Dispatchers.Main) {
                    session.isVideoEnabled.collect { vidEnabled ->
                        if (activeCall.state != "Idle" && activeCall.state != "Ended") {
                            activeCall = activeCall.copy(isVideoCall = vidEnabled)
                        }
                    }
                }

                session.state.collect { sessionState ->
                    withContext(Dispatchers.Main) {
                        when (sessionState) {
                            CallState.CALLING -> {
                                activeCall = activeCall.copy(state = "Ringing")
                            }
                            CallState.RINGING -> {
                                callStateMachine.tryApply(CallLifecycleEvent.RemoteRinging)
                                activeCall = activeCall.copy(state = "Ringing")
                            }
                            CallState.HOLD -> {
                                activeCall = activeCall.copy(isOnHold = true, isReconnecting = false)
                            }
                            CallState.RECONNECTING -> {
                                callStateMachine.tryApply(CallLifecycleEvent.PeerConnectionInterrupted)
                                activeCall = activeCall.copy(isReconnecting = true)
                            }
                            CallState.CONNECTED -> {
                                callStateMachine.tryApply(CallLifecycleEvent.MediaConnected)
                                if (activeCall.state != "Connected") {
                                    ProximityManager.acquireProximityWakeLock(getApplication())
                                    configureAudioRoute(speaker = activeCall.isSpeakerphone)
                                    callQualityStats = CallQualityStats()
                                    callStatsHistory = emptyList()
                                    activeCall = activeCall.copy(state = "Connected", isReconnecting = false)
                                    startCallTimer()
                                    if (callRecordingEnabled && callRecordingAutoStart && isPremiumActive && !activeCall.isRecording) {
                                        toggleRecordCall()
                                    }
                                    VoipForegroundService.startCallService(
                                        context = getApplication(),
                                        callerName = activeCall.callerName.ifBlank { activeCall.number },
                                        callerNumber = activeCall.number,
                                        isVideo = activeCall.isVideoCall
                                    )
                                } else if (activeCall.isReconnecting || activeCall.isOnHold) {
                                    activeCall = activeCall.copy(isReconnecting = false, isOnHold = false)
                                }
                            }
                            CallState.DISCONNECTED -> handleCallTermination(isMissed = false)
                            else -> {}
                        }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    handleCallTermination(isMissed = true)
                }
            }
        }
    }

    private fun requestVoiceAudioFocus(am: AudioManager) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (voiceAudioFocusRequest == null) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    voiceAudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setOnAudioFocusChangeListener(audioFocusChangeListener)
                        .build()
                }
                voiceAudioFocusRequest?.let { am.requestAudioFocus(it) }
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        } catch (_: Throwable) {}
    }

    private fun abandonVoiceAudioFocus() {
        try {
            val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                voiceAudioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                voiceAudioFocusRequest = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try { am.clearCommunicationDevice() } catch (_: Throwable) {}
                }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusChangeListener)
                @Suppress("DEPRECATION")
                if (am.isBluetoothScoOn) {
                    am.isBluetoothScoOn = false
                    am.stopBluetoothSco()
                }
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}
    }

    private fun configureAudioRoute(speaker: Boolean) {
        var resolvedRoute = if (speaker) "Speaker" else "Earpiece"
        try {
            val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
            requestVoiceAudioFocus(am)
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val btDevice = if (!speaker && bluetoothAutoRoute) {
                    devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                } else null
                val targetDevice = when {
                    speaker -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    btDevice != null -> {
                        resolvedRoute = "Bluetooth"
                        btDevice
                    }
                    else -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (targetDevice != null) am.setCommunicationDevice(targetDevice)
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = speaker
                @Suppress("DEPRECATION")
                if (!speaker && bluetoothAutoRoute && am.isBluetoothScoAvailableOffCall) {
                    am.startBluetoothSco()
                    am.isBluetoothScoOn = true
                    resolvedRoute = "Bluetooth"
                }
            }
        } catch (_: Throwable) {}
        activeAudioRoute = resolvedRoute
    }

    fun answerCall() {
        pendingPushDeclineUntilMs = 0L
        if (activeCall.state != "Incoming" && activeCallSession == null) {
            // User tapped Answer on an FCM wakeup notification before the SIP INVITE arrived;
            // auto-answer if the real INVITE lands within 8 seconds (otherwise VoipForegroundService's
            // answer handshake timeout cleanly dismisses the notification).
            pendingPushAutoAnswerUntilMs = System.currentTimeMillis() + 8_000L
            viewModelScope.launch(Dispatchers.IO) {
                dispatchBackgroundKeepAlive()
            }
            return
        }
        pendingPushAutoAnswerUntilMs = 0L
        if (activeCall.state == "Incoming") {
            CallAlertManager.stopAlert()
            ProximityManager.acquireProximityWakeLock(getApplication())
            val useSpeaker = activeCall.isVideoCall || activeCall.isSpeakerphone
            configureAudioRoute(speaker = useSpeaker)
            viewModelScope.launch(Dispatchers.IO) {
                try { activeCallSession?.answer() } catch (_: Exception) {}
            }
            callStateMachine.tryApply(CallLifecycleEvent.MediaConnected)
            AeroSipConnectionService.currentConnection?.setActive()
            callQualityStats = CallQualityStats()
            callStatsHistory = emptyList()
            activeCall = activeCall.copy(
                state = "Connected",
                isSpeakerphone = useSpeaker,
                isReconnecting = false
            )
            VoipForegroundService.startCallService(
                context = getApplication(),
                callerName = activeCall.callerName.ifBlank { activeCall.number },
                callerNumber = activeCall.number,
                isVideo = activeCall.isVideoCall
            )
            startCallTimer()
            if (callRecordingEnabled && callRecordingAutoStart && isPremiumActive && !activeCall.isRecording) {
                toggleRecordCall()
            }
        }
    }

    fun rejectCall() {
        pendingPushAutoAnswerUntilMs = 0L
        if (activeCall.state == "Incoming") {
            CallAlertManager.stopAlert()
            callStateMachine.tryApply(CallLifecycleEvent.End(CallEndReason.REJECTED))
            viewModelScope.launch(Dispatchers.IO) {
                try { activeCallSession?.hangup() } catch (_: Exception) {}
            }
            handleCallTermination(isMissed = true)
        } else if (activeCallSession == null) {
            // User tapped Decline on an FCM wakeup notification before the SIP INVITE arrived;
            // silently reject the pending INVITE if it arrives within the next 8 seconds.
            CallAlertManager.stopAlert()
            pendingPushDeclineUntilMs = System.currentTimeMillis() + 8_000L
        }
    }

    fun toggleMuteCall() {
        val newMute = !activeCall.isMuted
        activeCall = activeCall.copy(isMuted = newMute)
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.setMuted(newMute) } catch (_: Exception) {}
        }
    }

    fun toggleHoldCall() {
        val newHold = !activeCall.isOnHold
        activeCall = activeCall.copy(isOnHold = newHold)
        if (newHold) {
            AeroSipConnectionService.currentConnection?.setOnHold()
        } else {
            AeroSipConnectionService.currentConnection?.setActive()
        }
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.setHold(newHold) } catch (_: Exception) {}
        }
    }

    fun toggleSpeakerCall() {
        val newSpeaker = !activeCall.isSpeakerphone
        activeCall = activeCall.copy(isSpeakerphone = newSpeaker)
        configureAudioRoute(speaker = newSpeaker)
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.setSpeaker(newSpeaker) } catch (_: Exception) {}
        }
    }

    fun toggleVideoCall() {
        val inCall = activeCall.state == "Connected" || activeCall.state == "Ringing"
        if (inCall) {
            val nextVideo = !activeCall.isVideoCall
            activeCall = activeCall.copy(isVideoCall = nextVideo)
            if (nextVideo) {
                videoEnabled = true
                configureAudioRoute(speaker = true)
                activeCall = activeCall.copy(isSpeakerphone = true)
            }
            viewModelScope.launch(Dispatchers.IO) {
                try { activeCallSession?.setVideoEnabled(nextVideo) } catch (_: Exception) {}
            }
        } else {
            videoEnabled = !videoEnabled
        }
        refreshMissingPermissions()
    }

    fun flipCamera() {
        val nextFront = cameraFacing != "Front"
        cameraFacing = if (nextFront) "Front" else "Back"
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.switchCamera(nextFront) } catch (_: Exception) {}
        }
    }

    fun attachVideoSurfaces(localSurface: Any?, remoteSurface: Any?) {
        activeCallSession?.attachVideoRenderers(localSurface, remoteSurface)
    }

    fun toggleRecordCall() {
        if (!activeCall.isRecording && !callRecordingEnabled) {
            lastPurgeStatusMessage = "Call recording is turned off in Settings -> Recordings."
            return
        }
        val session = activeCallSession
        if (!activeCall.isRecording && session == null) {
            lastPurgeStatusMessage = "No active call audio session available to record."
            return
        }
        val newRecordingState = !activeCall.isRecording
        activeCall = activeCall.copy(isRecording = newRecordingState)
        val effectiveQuality = getEffectiveRecordingQuality()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (newRecordingState) {
                    val recordDir = File(getApplication<Application>().filesDir, "recordings")
                    if (!recordDir.exists()) recordDir.mkdirs()
                    val fileName = RecordingRetentionManager.buildRecordingFileName(
                        quality = effectiveQuality,
                        timestampMs = System.currentTimeMillis()
                    )
                    val recordFile = File(recordDir, fileName)
                    session?.startRecording(recordFile.absolutePath)
                } else {
                    session?.stopRecording()
                    purgeExpiredRecordings(notifyUser = false)
                }
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (newRecordingState) {
                        activeCall = activeCall.copy(isRecording = false)
                        lastPurgeStatusMessage = "Unable to start call recording."
                    }
                }
            }
        }
    }

    fun transferCall(targetInput: String) {
        val clean = targetInput.trim()
        if (clean.isBlank()) return
        val activeReg = getPreferredOutboundAccount() ?: accounts.value.firstOrNull { it.status == "Registered" }
        val normalizedTarget = if (activeReg != null) {
            DialplanEngine.buildTargetUri(clean, activeReg.domain, activeReg.port, activeReg.transport, getCurrentDialplanConfig())
        } else clean
        SipDiagnosticsLogger.logSystemEvent(
            "CALL_TRANSFER",
            "Blind transfer (SIP REFER) dispatched to $normalizedTarget"
        )
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.transfer(normalizedTarget) } catch (_: Exception) {}
            withContext(Dispatchers.Main) {
                if (activeCall.state != "Idle" && activeCall.state != "Ended") {
                    handleCallTermination(isMissed = false)
                }
            }
        }
    }

    fun sendDtmf(digit: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.sendDtmf(digit) } catch (_: Exception) {}
        }
    }

    fun acceptWaitingCall() {
        val nextSession = waitingCallSession ?: return
        val waiting = waitingIncomingCall ?: return

        waitingCallJob?.cancel()
        waitingCallJob = null
        waitingCallSession = null
        waitingIncomingCall = null

        // If another secondary call was already held, hang it up before holding the current call
        val previousHeldSession = heldCallSession
        val previousHeldSnapshot = heldCallSnapshot
        if (previousHeldSession != null) {
            heldCallJob?.cancel()
            heldCallJob = null
            heldCallSession = null
            heldCallSnapshot = null
            heldCallLabel = null
            viewModelScope.launch(Dispatchers.IO) {
                try { previousHeldSession.hangup() } catch (_: Exception) {}
            }
            if (previousHeldSnapshot != null && previousHeldSnapshot.number.isNotBlank()) {
                viewModelScope.launch {
                    try {
                        repository.insertCallLog(
                            CallLog(
                                phoneNumber = previousHeldSnapshot.number,
                                contactName = previousHeldSnapshot.callerName,
                                durationSeconds = previousHeldSnapshot.durationSeconds,
                                callType = if (previousHeldSnapshot.isIncoming) "Incoming" else "Outgoing",
                                accountLabel = previousHeldSnapshot.sipAccountName,
                                sipUri = previousHeldSnapshot.number
                            )
                        )
                    } catch (_: Throwable) {}
                }
            }
        }

        // Put the current active call on hold and store it in the secondary slot
        val currentSession = activeCallSession
        val currentSnapshot = activeCall.copy(isOnHold = true, isRecording = false)
        if (currentSession != null && activeCall.state == "Connected") {
            if (activeCall.isRecording) {
                viewModelScope.launch(Dispatchers.IO) {
                    try { currentSession.stopRecording() } catch (_: Exception) {}
                }
            }
            viewModelScope.launch(Dispatchers.IO) {
                try { currentSession.setHold(true) } catch (_: Exception) {}
            }
            heldCallSession = currentSession
            heldCallSnapshot = currentSnapshot
            heldCallLabel = currentSnapshot.callerName.ifBlank { currentSnapshot.number }
            observeHeldCallSession(currentSession, currentSnapshot)
        }

        // Promote and answer the waiting incoming call
        activeCallSession = nextSession
        callTimerJob?.cancel()
        activeCallJob?.cancel()
        videoStateJob?.cancel()
        callQualityStats = CallQualityStats()
        callStatsHistory = emptyList()

        activeCall = ActiveCall(
            state = "Connected",
            number = waiting.number,
            callerName = waiting.callerName,
            sipAccountName = waiting.accountLabel,
            isIncoming = true,
            isVideoCall = waiting.isVideoCall,
            isNativeVideoSession = nextSession.isNativeVideoSession,
            isSpeakerphone = activeCall.isSpeakerphone || waiting.isVideoCall
        )
        viewModelScope.launch(Dispatchers.IO) {
            try { nextSession.answer() } catch (_: Exception) {}
        }
        VoipForegroundService.startCallService(
            context = getApplication(),
            callerName = waiting.callerName.ifBlank { waiting.number },
            callerNumber = waiting.number,
            isVideo = waiting.isVideoCall
        )
        observeActiveSessionLifecycle(nextSession)
        startCallTimer()
    }

    fun declineWaitingCall() {
        val session = waitingCallSession ?: return
        val waiting = waitingIncomingCall
        waitingCallJob?.cancel()
        waitingCallJob = null
        waitingCallSession = null
        waitingIncomingCall = null

        SipDiagnosticsLogger.logSystemEvent(
            "CALL_WAITING_DECLINED",
            "Declined waiting call from ${waiting?.number ?: "unknown"}"
        )
        viewModelScope.launch(Dispatchers.IO) {
            try { session.hangup() } catch (_: Exception) {}
            if (waiting != null && waiting.number.isNotBlank()) {
                try {
                    repository.insertCallLog(
                        CallLog(
                            phoneNumber = waiting.number,
                            contactName = waiting.callerName,
                            durationSeconds = 0,
                            callType = "Missed",
                            accountLabel = waiting.accountLabel,
                            sipUri = waiting.number
                        )
                    )
                } catch (_: Throwable) {}
            }
        }
    }

    fun swapHeldCall() {
        val nextActiveSession = heldCallSession ?: return
        val nextActiveSnapshot = heldCallSnapshot ?: return
        val currentSession = activeCallSession ?: return
        if (activeCall.state != "Connected") return

        val currentSnapshot = activeCall.copy(isOnHold = true, isRecording = false)
        heldCallJob?.cancel()
        heldCallJob = null
        callTimerJob?.cancel()
        activeCallJob?.cancel()
        videoStateJob?.cancel()

        viewModelScope.launch(Dispatchers.IO) {
            try { currentSession.setHold(true) } catch (_: Exception) {}
            try { nextActiveSession.setHold(false) } catch (_: Exception) {}
        }

        heldCallSession = currentSession
        heldCallSnapshot = currentSnapshot
        heldCallLabel = currentSnapshot.callerName.ifBlank { currentSnapshot.number }
        observeHeldCallSession(currentSession, currentSnapshot)

        activeCallSession = nextActiveSession
        activeCall = nextActiveSnapshot.copy(state = "Connected", isOnHold = false)
        VoipForegroundService.startCallService(
            context = getApplication(),
            callerName = activeCall.callerName.ifBlank { activeCall.number },
            callerNumber = activeCall.number,
            isVideo = activeCall.isVideoCall
        )
        observeActiveSessionLifecycle(nextActiveSession)
        startCallTimer()
    }

    private fun observeHeldCallSession(session: CallSession, snapshot: ActiveCall) {
        heldCallJob?.cancel()
        heldCallJob = viewModelScope.launch(Dispatchers.IO) {
            session.state.collect { state ->
                if (state == CallState.DISCONNECTED) {
                    withContext(Dispatchers.Main) {
                        if (heldCallSession === session) {
                            heldCallSession = null
                            heldCallSnapshot = null
                            heldCallLabel = null
                            heldCallJob?.cancel()
                            heldCallJob = null
                            if (snapshot.number.isNotBlank()) {
                                viewModelScope.launch {
                                    try {
                                        repository.insertCallLog(
                                            CallLog(
                                                phoneNumber = snapshot.number,
                                                contactName = snapshot.callerName,
                                                durationSeconds = snapshot.durationSeconds,
                                                callType = if (snapshot.isIncoming) "Incoming" else "Outgoing",
                                                accountLabel = snapshot.sipAccountName,
                                                sipUri = snapshot.number
                                            )
                                        )
                                    } catch (_: Throwable) {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun observeActiveSessionLifecycle(session: CallSession) {
        videoStateJob?.cancel()
        videoStateJob = viewModelScope.launch(Dispatchers.Main) {
            session.isVideoEnabled.collect { vidEnabled ->
                if (activeCall.state != "Idle" && activeCall.state != "Ended") {
                    activeCall = activeCall.copy(isVideoCall = vidEnabled)
                }
            }
        }
        activeCallJob?.cancel()
        activeCallJob = viewModelScope.launch(Dispatchers.IO) {
            session.state.collect { sessionState ->
                withContext(Dispatchers.Main) {
                    if (activeCallSession !== session) return@withContext
                    when (sessionState) {
                        CallState.HOLD -> {
                            activeCall = activeCall.copy(isOnHold = true, isReconnecting = false)
                        }
                        CallState.RECONNECTING -> {
                            callStateMachine.tryApply(CallLifecycleEvent.PeerConnectionInterrupted)
                            activeCall = activeCall.copy(isReconnecting = true)
                        }
                        CallState.CONNECTED -> {
                            if (activeCall.isReconnecting || activeCall.isOnHold) {
                                activeCall = activeCall.copy(isReconnecting = false, isOnHold = false)
                            }
                        }
                        CallState.DISCONNECTED -> {
                            handleCallTermination(isMissed = activeCall.state == "Incoming")
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    fun endCall() {
        CallAlertManager.stopAlert()
        ProximityManager.releaseProximityWakeLock()
        viewModelScope.launch(Dispatchers.IO) {
            try { activeCallSession?.hangup() } catch (_: Exception) {}
        }
        val isZeroDuration = activeCall.state == "Ringing" || activeCall.state == "Incoming"
        handleCallTermination(isMissed = isZeroDuration)
    }

    private fun handleCallTermination(isMissed: Boolean) {
        // Idempotency guard: prevent duplicate call logs & recursive cleanup when local hangup races remote DISCONNECTED
        if (activeCall.state == "Idle" || activeCall.state == "Ended") return
        CallAlertManager.stopAlert()
        SpeechAudioBridge.stopAudioStreamTapping()
        callTimerJob?.cancel()
        activeCallJob?.cancel()
        videoStateJob?.cancel()
        val sessionToClose = activeCallSession
        val wasRecording = activeCall.isRecording
        if (wasRecording && sessionToClose != null) {
            viewModelScope.launch(Dispatchers.IO) {
                try { sessionToClose.stopRecording() } catch (_: Exception) {}
                loadCallRecordings()
            }
        }
        sessionToClose?.attachVideoRenderers(null, null)

        val duration = activeCall.durationSeconds
        val num = activeCall.number
        val name = activeCall.callerName
        val accountLabel = activeCall.sipAccountName
        val wasIncoming = activeCall.isIncoming
        val endedCallId = activeCall.id

        // Log the just-ended call regardless of whether a held line will auto-resume
        viewModelScope.launch {
            if (num.isNotBlank()) {
                repository.insertCallLog(
                    CallLog(
                        phoneNumber = num,
                        contactName = name,
                        durationSeconds = if (isMissed) 0 else duration,
                        callType = when {
                            isMissed && wasIncoming -> "Missed"
                            wasIncoming -> "Incoming"
                            else -> "Outgoing"
                        },
                        accountLabel = accountLabel,
                        sipUri = num
                    )
                )
            }
        }

        // If a secondary call is waiting on hold, automatically resume it instead of dropping audio/service
        val resumeHeldSession = heldCallSession
        val resumeHeldSnapshot = heldCallSnapshot
        if (resumeHeldSession != null && resumeHeldSnapshot != null) {
            heldCallJob?.cancel()
            heldCallJob = null
            heldCallSession = null
            heldCallSnapshot = null
            heldCallLabel = null
            activeCallSession = resumeHeldSession
            activeCall = resumeHeldSnapshot.copy(state = "Connected", isOnHold = false)
            viewModelScope.launch(Dispatchers.IO) {
                try { resumeHeldSession.setHold(false) } catch (_: Exception) {}
            }
            VoipForegroundService.startCallService(
                context = getApplication(),
                callerName = activeCall.callerName.ifBlank { activeCall.number },
                callerNumber = activeCall.number,
                isVideo = activeCall.isVideoCall
            )
            observeActiveSessionLifecycle(resumeHeldSession)
            startCallTimer()
            return
        }

        // If an unanswered call-waiting caller is still ringing, promote it to primary Incoming state
        val promoteWaitingSession = waitingCallSession
        val promoteWaitingInfo = waitingIncomingCall
        if (promoteWaitingSession != null && promoteWaitingInfo != null) {
            waitingCallJob?.cancel()
            waitingCallJob = null
            waitingCallSession = null
            waitingIncomingCall = null
            activeCallSession = promoteWaitingSession
            activeCall = ActiveCall(
                state = "Incoming",
                number = promoteWaitingInfo.number,
                callerName = promoteWaitingInfo.callerName,
                sipAccountName = promoteWaitingInfo.accountLabel,
                isIncoming = true,
                isVideoCall = promoteWaitingInfo.isVideoCall,
                isNativeVideoSession = promoteWaitingSession.isNativeVideoSession
            )
            CallAlertManager.startIncomingCallAlert(getApplication())
            VoipForegroundService.reportIncomingCall(
                context = getApplication(),
                callerName = promoteWaitingInfo.callerName,
                callerNumber = promoteWaitingInfo.number,
                isVideo = promoteWaitingInfo.isVideoCall
            )
            observeActiveSessionLifecycle(promoteWaitingSession)
            return
        }

        ProximityManager.releaseProximityWakeLock()
        activeAudioRoute = "Earpiece"
        callStateMachine.tryApply(
            CallLifecycleEvent.End(if (isMissed) CallEndReason.CANCELLED else CallEndReason.LOCAL_HANGUP)
        )
        VoipForegroundService.stopCallService(getApplication())
        AeroSipConnectionService.endCurrentConnection()
        abandonVoiceAudioFocus()

        activeCall = activeCall.copy(state = "Ended", isReconnecting = false, isRecording = false)
        callStatsHistory = emptyList()
        callQualityStats = CallQualityStats()
        purgeExpiredRecordings(notifyUser = false)

        if (AcdQueueManager.agent.value.status == AgentStatus.ON_CALL) {
            AcdQueueManager.completeCall()
        }

        viewModelScope.launch {
            delay(1000)
            if (activeCall.id == endedCallId) {
                activeCall = ActiveCall()
                activeCallSession = null
                callStateMachine.reset()
                syncBackgroundKeepAliveService()
            }
        }
    }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (activeCall.state == "Connected") {
                delay(1000)
                if (!activeCall.isOnHold) {
                    val nextDuration = activeCall.durationSeconds + 1
                    activeCall = activeCall.copy(durationSeconds = nextDuration)
                    VoipForegroundService.updateCallService(
                        context = getApplication(),
                        durationSecs = nextDuration,
                        isVideo = activeCall.isVideoCall
                    )
                }
                try {
                    val stats = activeCallSession?.getStats() ?: CallQualityStats()
                    callQualityStats = stats
                    callStatsHistory = (callStatsHistory + stats).takeLast(24)
                } catch (_: Exception) {}
            }
        }
    }

    fun runLiveLatencyProbe() {
        if (isProbingNetwork) return
        val targetAcc = accounts.value.firstOrNull { it.status == "Registered" }
            ?: accounts.value.firstOrNull { it.domain.isNotBlank() }
        if (targetAcc == null) {
            lastNetworkProbe = NetworkProbeResult(
                host = "-",
                resolvedIp = null,
                reachable = false,
                latencyMs = -1L,
                protocolUsed = "SIP",
                detailMessage = "Add a SIP account to probe latency"
            )
            return
        }
        if (!consumeNetworkProbeQuota()) return
        viewModelScope.launch {
            isProbingNetwork = true
            lastNetworkProbe = VoipNetworkDiagnostics.probeServerConnectivity(
                host = targetAcc.domain,
                port = targetAcc.port.toIntOrNull() ?: 5060,
                transport = targetAcc.transport,
                verifyTls = verifyTlsCertificates
            )
            isProbingNetwork = false
        }
    }

    fun runLiveStunProbe() {
        if (isProbingStun) return
        if (!consumeNetworkProbeQuota()) return
        viewModelScope.launch {
            isProbingStun = true
            lastStunProbe = VoipNetworkDiagnostics.probeStunBinding(stunServer)
            isProbingStun = false
        }
    }

    fun purgeExpiredRecordings(notifyUser: Boolean = false) {
        val retentionDays = getEffectiveRetentionDays()
        viewModelScope.launch(Dispatchers.IO) {
            var purgedCount = 0
            try {
                val recordDir = File(getApplication<Application>().filesDir, "recordings")
                if (!recordDir.exists()) recordDir.mkdirs()
                val nowMs = System.currentTimeMillis()
                recordDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".wav") || file.name.endsWith(".m4a") || file.name.endsWith(".aac"))) {
                        if (RecordingRetentionManager.isExpired(file.lastModified(), retentionDays, nowMs)) {
                            if (currentlyPlayingRecordingPath == file.absolutePath) {
                                withContext(Dispatchers.Main) { stopRecordingPlayback() }
                            }
                            if (file.delete()) purgedCount++
                        }
                    }
                }
            } catch (_: Exception) {}
            loadCallRecordings()
            if (notifyUser || purgedCount > 0) {
                withContext(Dispatchers.Main) {
                    lastPurgeStatusMessage = if (purgedCount > 0) {
                        "Purged $purgedCount expired recording(s) older than ${RecordingRetentionManager.formatRetentionLabel(retentionDays)}."
                    } else {
                        "No expired recordings to purge (${RecordingRetentionManager.formatRetentionLabel(retentionDays)})."
                    }
                }
            }
        }
    }

    fun loadCallRecordings() {
        val retentionDays = getEffectiveRetentionDays()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val recordDir = File(getApplication<Application>().filesDir, "recordings")
                if (!recordDir.exists()) recordDir.mkdirs()
                val nowMs = System.currentTimeMillis()
                val files = recordDir.listFiles()?.filter {
                    it.isFile && it.length() > 0 && (it.name.endsWith(".wav") || it.name.endsWith(".m4a") || it.name.endsWith(".aac"))
                } ?: emptyList()
                val sorted = files.sortedByDescending { it.lastModified() }.map { file ->
                    val sizeBytes = file.length()
                    val durationEstSec = RecordingRetentionManager.readWavDurationSeconds(file)
                        ?: RecordingRetentionManager.estimateDurationSeconds(file.name, sizeBytes)
                    CallRecordingItem(
                        fileName = file.name,
                        filePath = file.absolutePath,
                        timestamp = file.lastModified(),
                        sizeBytes = sizeBytes,
                        durationFormatted = String.format(Locale.US, "%02d:%02d", durationEstSec / 60, durationEstSec % 60),
                        qualityBadge = RecordingRetentionManager.parseQualityBadge(file.name),
                        expiresInDays = RecordingRetentionManager.daysUntilPurge(file.lastModified(), retentionDays, nowMs)
                    )
                }
                withContext(Dispatchers.Main) { callRecordings = sorted }
            } catch (_: Exception) {}
        }
    }

    private fun resolveSafeRecordingFile(filePath: String): File? {
        return try {
            val recordDir = File(getApplication<Application>().filesDir, "recordings").canonicalFile
            val target = File(filePath).canonicalFile
            val prefix = recordDir.path + File.separator
            if (target.path.startsWith(prefix)) target else null
        } catch (_: Throwable) {
            null
        }
    }

    fun playRecording(filePath: String) {
        stopRecordingPlayback()
        val safeFile = resolveSafeRecordingFile(filePath)
        if (safeFile == null || !safeFile.isFile || safeFile.length() <= 44L) {
            lastPurgeStatusMessage = "Recording file is missing or incomplete."
            return
        }
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer().apply {
                setDataSource(safeFile.absolutePath)
                setOnPreparedListener { player ->
                    try {
                        player.start()
                        isPlayingRecording = true
                    } catch (_: Throwable) {
                        stopRecordingPlayback()
                    }
                }
                setOnCompletionListener {
                    stopRecordingPlayback()
                }
                setOnErrorListener { _, _, _ ->
                    lastPurgeStatusMessage = "Unable to play recording (corrupted audio file)."
                    stopRecordingPlayback()
                    true
                }
                prepareAsync()
            }
            recordingMediaPlayer = mp
            currentlyPlayingRecordingPath = safeFile.absolutePath
            isPlayingRecording = true
        } catch (_: Throwable) {
            try { mp?.release() } catch (_: Throwable) {}
            recordingMediaPlayer = null
            isPlayingRecording = false
            currentlyPlayingRecordingPath = null
            lastPurgeStatusMessage = "Unable to play recording file."
        }
    }

    fun stopRecordingPlayback() {
        val player = recordingMediaPlayer
        recordingMediaPlayer = null
        currentlyPlayingRecordingPath = null
        isPlayingRecording = false
        if (player != null) {
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Throwable) {}
            try {
                player.release()
            } catch (_: Throwable) {}
        }
    }

    fun deleteRecording(filePath: String) {
        if (currentlyPlayingRecordingPath == filePath) stopRecordingPlayback()
        val safeFile = resolveSafeRecordingFile(filePath) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try { safeFile.takeIf { it.exists() }?.delete() } catch (_: Exception) {}
            loadCallRecordings()
        }
    }

    fun addNewContact(name: String, phone: String, email: String) {
        viewModelScope.launch {
            val colors = listOf("E64A19", "D81B60", "8E24AA", "1E88E5", "00897B", "43A047", "F4511E", "3949AB")
            repository.insertContact(
                Contact(
                    name = name.trim(),
                    phone = phone.trim(),
                    email = email.trim(),
                    avatarColorHex = colors.random()
                )
            )
        }
    }

    fun updateContactDetails(contact: Contact, name: String, phone: String, email: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isBlank() || cleanPhone.isBlank()) return
        viewModelScope.launch {
            repository.updateContact(
                contact.copy(
                    name = cleanName,
                    phone = cleanPhone,
                    email = email.trim()
                )
            )
        }
    }

    fun toggleContactFavorite(contact: Contact) {
        viewModelScope.launch { repository.updateContact(contact.copy(isFavorite = !contact.isFavorite)) }
    }

    fun deleteContact(contactId: Int) {
        viewModelScope.launch { repository.deleteContactById(contactId) }
    }

    fun deleteCallLog(id: Int) {
        viewModelScope.launch { repository.deleteCallLogById(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { repository.clearCallLogs() }
    }

    override fun onCleared() {
        super.onCleared()
        evaluationTickerJob?.cancel()
        billingManager.destroy()
        stopRecordingPlayback()
        CallAlertManager.stopAlert()
        abandonVoiceAudioFocus()
        ProximityManager.releaseProximityWakeLock()
        NetworkConnectivityMonitor.stopMonitoring()
        AeroSipTelecomBridge.unregisterListener(telecomEventListener)
        VoipForegroundService.onCallActionListener = null
        VoipForegroundService.onKeepAliveTickListener = null
        VoipForegroundService.onPushWakeupListener = null
        waitingCallJob?.cancel()
        heldCallJob?.cancel()
        val extraSessions = listOfNotNull(waitingCallSession, heldCallSession)
        waitingCallSession = null
        heldCallSession = null
        val driversToClose = activeDrivers.values.toList()
        activeDrivers.clear()
        if (driversToClose.isNotEmpty() || extraSessions.isNotEmpty()) {
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                extraSessions.forEach { session ->
                    try { session.hangup() } catch (_: Exception) {}
                }
                driversToClose.forEach { driver ->
                    try { driver.unregister() } catch (_: Exception) {}
                }
            }
        }
    }
}
