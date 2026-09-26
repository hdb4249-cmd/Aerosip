package com.example.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.UUID

// Data class representing an active VoIP call
data class ActiveCall(
    val id: String = UUID.randomUUID().toString(),
    val state: String = "Idle", // Idle, Ringing, Connected, Ended
    val number: String = "",
    val callerName: String = "",
    val durationSeconds: Int = 0,
    val isMuted: Boolean = false,
    val isOnHold: Boolean = false,
    val isSpeakerphone: Boolean = false,
    val sipAccountName: String = "",
    val isRecording: Boolean = false
)

data class CallRecordingItem(
    val fileName: String,
    val filePath: String,
    val timestamp: Long,
    val sizeBytes: Long,
    val durationFormatted: String = "00:30"
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appDatabase = AppDatabase.getDatabase(application)
    private val appDao = appDatabase.appDao()
    private val repository = SipAccountRepository(appDao)

    // Call quality diagnostics & stats
    var callQualityStats by mutableStateOf(com.example.voip.CallQualityStats())
    
    // Call recordings local state
    var callRecordings by mutableStateOf<List<CallRecordingItem>>(emptyList())
    var currentlyPlayingRecordingPath by mutableStateOf<String?>(null)
    var isPlayingRecording by mutableStateOf(false)
    private var recordingMediaPlayer: android.media.MediaPlayer? = null

    // --- Billing & Google Accounts ---
    val billingManager = com.example.billing.BillingManager(application)
    var googleEmail by mutableStateOf<String?>(null)
    var isGuestMode by mutableStateOf(false)
    var simulationMode by mutableStateOf(true)
    var billingConnected by mutableStateOf(false)

    // --- State Observables ---
    val accounts: StateFlow<List<SipAccount>> = repository.allAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contacts: StateFlow<List<Contact>> = repository.allContacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callLogs: StateFlow<List<CallLog>> = repository.allCallLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- Navigation & View States ---
    var currentScreen by mutableStateOf("Splash") // Splash, Main, Settings, PremiumCenter, UpcomingFeatures, AccountEdit, About
    var activeTab by mutableStateOf(0) // 0 = Hub, 1 = Directory/Contacts, 2 = Logs/History, 3 = Chats, 4 = Settings
    var settingsCategory by mutableStateOf<String?>(null)
    var selectedAccountIdForEdit by mutableStateOf<Int?>(null)
    var searchQuery by mutableStateOf("")
    var showIctPbxDialog by mutableStateOf(false)
    var showPbxImportDialog by mutableStateOf(false)

    // --- Dialer State ---
    var dialInput by mutableStateOf("")

    // --- Active VoIP Call State ---
    var activeCall by mutableStateOf(ActiveCall())
    private var callTimerJob: Job? = null
    private var activeCallJob: Job? = null
    private var activeCallSession: com.example.voip.CallSession? = null

    // Multi-account protocol driver registry (maps accountId -> ProtocolDriver)
    private val activeDrivers = java.util.concurrent.ConcurrentHashMap<Int, com.example.voip.ProtocolDriver>()

    private val telecomEventListener = object : com.example.voip.AeroSipTelecomBridge.CallEventListener {
        override fun onTelecomAnswer() {
            answerCall()
        }
        override fun onTelecomReject() {
            rejectCall()
        }
        override fun onTelecomDisconnect() {
            endCall()
        }
        override fun onTelecomHold(hold: Boolean) {
            if (activeCall.isOnHold != hold) {
                toggleHoldCall()
            }
        }
        override fun onTelecomDtmf(digit: Char) {
            sendDtmf(digit.toString())
        }
    }

    // --- Premium License & Ad Evaluation ---
    var isPremiumActive by mutableStateOf(false)
    var isEvaluationActive by mutableStateOf(false)
    var evaluationTimeLeftSecs by mutableStateOf(2700) // 45 minutes in seconds (45 * 60)
    var showUnlockPromptDialog by mutableStateOf(false) // Prompt before playing ad
    var showRewardedAdDialog by mutableStateOf(false)
    var adPlayProgress by mutableStateOf(0f)
    var showExpiredAlert by mutableStateOf(false)
    var showAdBlockerWarning by mutableStateOf(false)

    // Ad blocker states for backup networks
    var isAdMobBlocked by mutableStateOf(false)
    var isAdsterraBlocked by mutableStateOf(false)
    var isAAdsBlocked by mutableStateOf(false)
    var isBowlsharpBlocked by mutableStateOf(false)

    // --- Call Configurations ---
    var autoAnswer by mutableStateOf(false)
    var callWaiting by mutableStateOf(true)
    var dtmfType by mutableStateOf("RFC2833") // RFC2833, SIP INFO, Inband
    var callForwardingEnabled by mutableStateOf(false)
    var callForwardingNumber by mutableStateOf("")

    // --- Audio Configurations ---
    var echoCancellation by mutableStateOf(true)
    var audioGain by mutableStateOf(2.5f)
    var selectedCodecs by mutableStateOf(
        listOf(
            "Opus (HD Audio)" to true,
            "G.711 PCMU (μ-law)" to true,
            "G.711 PCMA (a-law)" to true,
            "G.722 (Wideband)" to true,
            "Speex (Narrowband)" to false,
            "iLBC (IP Low Bitrate)" to false
        )
    )

    // --- Video Configurations ---
    var videoEnabled by mutableStateOf(true)
    var resolution by mutableStateOf("720p (HD)")
    var framerate by mutableStateOf(30)
    var cameraFacing by mutableStateOf("Front")

    // --- Connectivity KeepAlive ---
    var keepAliveUDP by mutableStateOf(true)
    var keepAliveTCP by mutableStateOf(true)
    var refreshInterval by mutableStateOf(3600)
    var stunEnabled by mutableStateOf(false)

    // --- UI Theme Settings ---
    var darkThemePreference by mutableStateOf("System") // System, Light, Dark
    var selectedThemeAccent by mutableStateOf("Cyber Neon") // Cyber Neon, Teal Breeze, Indigo Night

    init {
        com.example.voip.TelecomHelper.registerPhoneAccount(application)
        com.example.voip.AeroSipTelecomBridge.registerListener(telecomEventListener)

        // Collect BillingManager state flows
        viewModelScope.launch {
            billingManager.isPremium.collect { active ->
                isPremiumActive = active
            }
        }
        viewModelScope.launch {
            billingManager.googleEmail.collect { email ->
                googleEmail = email
            }
        }
        viewModelScope.launch {
            billingManager.isGuestMode.collect { guest ->
                isGuestMode = guest
            }
        }
        viewModelScope.launch {
            billingManager.simulationMode.collect { mode ->
                simulationMode = mode
            }
        }
        viewModelScope.launch {
            billingManager.billingServiceConnected.collect { connected ->
                billingConnected = connected
            }
        }

        // Run database populator on first start
        viewModelScope.launch {
            // Check if databases are empty
            delay(300) // Give short init delay
            checkAndSeedDatabase()
            startEvaluationTicker()
            loadCallRecordings()
            
            // Run DNS-based real network ad-blocking checks on app launch
            runAdBlockCheck()
        }

        // Setup real network connectivity change listener for VoIP auto-reconnect
        com.example.voip.NetworkConnectivityMonitor.startMonitoring(application) { isOnline ->
            if (isOnline) {
                refreshActiveRegistrations()
            }
        }
    }

    fun refreshActiveRegistrations() {
        viewModelScope.launch {
            val list = accounts.value
            for (acc in list) {
                if (acc.isActiveRegistration) {
                    toggleAccountRegistration(acc.id, true)
                }
            }
        }
    }

    fun runAdBlockCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val adMobHost = "pagead2.googlesyndication.com"
            val adsterraHost = "adsterra.com"
            val aadsHost = "a-ads.com"
            val bowlsharpHost = "bowlsharp.com"
            
            val adMobOk = checkHostResolvable(adMobHost)
            val adsterraOk = checkHostResolvable(adsterraHost)
            val aadsOk = checkHostResolvable(aadsHost)
            val bowlsharpOk = checkHostResolvable(bowlsharpHost)
            
            isAdMobBlocked = !adMobOk
            isAdsterraBlocked = !adsterraOk
            isAAdsBlocked = !aadsOk
            isBowlsharpBlocked = !bowlsharpOk
            
            // Strict policy: if ANY of these ad network endpoints or anti-adblock scripts is blocked:
            val hasAdBlock = !adMobOk || !adsterraOk || !aadsOk || !bowlsharpOk
            
            withContext(Dispatchers.Main) {
                // On launch, we run the diagnostic check to set the offline/blocked state flags.
                // We do NOT pop up the blocking overlay warning immediately on startup, keeping the user experience clean.
                // It will only show up if they actively attempt to trigger/use locked features while an adblocker is active.
            }
        }
    }

    private fun checkHostResolvable(host: String): Boolean {
        return try {
            val address = java.net.InetAddress.getByName(host) ?: return false
            val ip = address.hostAddress ?: return false
            // standard loopback/null routing DNS sinkhole check
            if (ip == "127.0.0.1" || ip == "0.0.0.0" || ip == "::1") {
                false
            } else {
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    // Runs a real-time host check. Returns true if successfully verified as clean (unblocked)
    suspend fun verifyAdBlockerDisabled(): Boolean {
        return withContext(Dispatchers.IO) {
            val adMobHost = "pagead2.googlesyndication.com"
            val adsterraHost = "adsterra.com"
            val aadsHost = "a-ads.com"
            val bowlsharpHost = "bowlsharp.com"
            
            val adMobOk = checkHostResolvable(adMobHost)
            val adsterraOk = checkHostResolvable(adsterraHost)
            val aadsOk = checkHostResolvable(aadsHost)
            val bowlsharpOk = checkHostResolvable(bowlsharpHost)
            
            isAdMobBlocked = !adMobOk
            isAdsterraBlocked = !adsterraOk
            isAAdsBlocked = !aadsOk
            isBowlsharpBlocked = !bowlsharpOk
            
            val isStillBlocked = !adMobOk || !adsterraOk || !aadsOk || !bowlsharpOk
            
            withContext(Dispatchers.Main) {
                if (isStillBlocked) {
                    showAdBlockerWarning = true
                    false
                } else {
                    showAdBlockerWarning = false
                    true
                }
            }
        }
    }

    private suspend fun checkAndSeedDatabase() {
        val currentAccounts = repository.allAccounts.first()
        if (currentAccounts.isEmpty()) {
            val defaultAccounts = listOf(
                SipAccount(
                    name = "Primary Line 1",
                    username = "1001",
                    password = "password123",
                    domain = "sip.aerosip.com",
                    port = "5060",
                    transport = "UDP",
                    displayName = "User Extension 1001",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "SIP (UDP/TCP)"
                ),
                SipAccount(
                    name = "Office Trunk WSS",
                    username = "2001",
                    password = "password123",
                    domain = "wss.aerosip.com",
                    port = "443",
                    transport = "WSS",
                    displayName = "WebRTC WSS Trunk",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "WSS (WebRTC/SIP-over-WS)"
                ),
                SipAccount(
                    name = "Secure TLS Node",
                    username = "3001",
                    password = "password123",
                    domain = "tls.aerosip.com",
                    port = "5061",
                    transport = "TLS",
                    displayName = "TLS Encrypted Line",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "SIP (TLS)"
                )
            )
            for (acc in defaultAccounts) {
                repository.insertAccount(acc)
            }
        }

        val currentContacts = repository.allContacts.first()
        if (currentContacts.isEmpty()) {
            val defaultContacts = listOf(
                Contact(name = "Echo Audio Test Center", phone = "*43", email = "echo@sip-test.net", isFavorite = true, avatarColorHex = "E64A19"),
                Contact(name = "Voicemail Server", phone = "*97", email = "vm@myoffice.com", isFavorite = true, avatarColorHex = "F57C00"),
                Contact(name = "AeroSIP Support Desk", phone = "100@aerosip.com", email = "support@aerosip.com", isFavorite = true, avatarColorHex = "00B4D8"),
                Contact(name = "Alice PBX Extension", phone = "1002", email = "alice@sip.office.com", isFavorite = false, avatarColorHex = "388E3C"),
                Contact(name = "Bob Gateway Desk", phone = "1005", email = "bob@sip.office.com", isFavorite = false, avatarColorHex = "0288D1"),
                Contact(name = "Customer Care IVR", phone = "800", email = "ivr@telecom.net", isFavorite = false, avatarColorHex = "7B1FA2")
            )
            for (c in defaultContacts) {
                repository.insertContact(c)
            }
        }

        val currentLogs = repository.allCallLogs.first()
        if (currentLogs.isEmpty()) {
            val defaultLogs = listOf(
                CallLog(phoneNumber = "*43", contactName = "Echo Audio Test Center", durationSeconds = 42, callType = "Outgoing"),
                CallLog(phoneNumber = "1002", contactName = "Alice PBX Extension", durationSeconds = 124, callType = "Incoming"),
                CallLog(phoneNumber = "100@aerosip.com", contactName = "AeroSIP Support Desk", durationSeconds = 0, callType = "Missed")
            )
            for (log in defaultLogs) {
                repository.insertCallLog(log)
            }
        }
    }

    private fun startEvaluationTicker() {
        viewModelScope.launch {
            while (true) {
                delay(1000)
                if (isEvaluationActive) {
                    evaluationTimeLeftSecs -= 1
                    if (evaluationTimeLeftSecs <= 0) {
                        expireEvaluation()
                    }
                }
            }
        }
    }

    private fun expireEvaluation() {
        isEvaluationActive = false
        evaluationTimeLeftSecs = 2700
        showExpiredAlert = true
        viewModelScope.launch {
            // Unregister testing accounts inside the Room database
            repository.resetTestingAccounts()
        }
    }

    private fun isEmulator(): Boolean {
        val fingerprint = android.os.Build.FINGERPRINT ?: ""
        val model = android.os.Build.MODEL ?: ""
        val manufacturer = android.os.Build.MANUFACTURER ?: ""
        val brand = android.os.Build.BRAND ?: ""
        val device = android.os.Build.DEVICE ?: ""
        val product = android.os.Build.PRODUCT ?: ""
        val hardware = android.os.Build.HARDWARE ?: ""
        return (fingerprint.startsWith("generic")
                || fingerprint.startsWith("unknown")
                || model.contains("google_sdk")
                || model.contains("Emulator")
                || model.contains("Android SDK built for x86")
                || manufacturer.contains("Genymotion")
                || brand.startsWith("generic") && device.startsWith("generic")
                || "google_sdk" == product
                || hardware.contains("goldfish")
                || hardware.contains("ranchu"))
    }

    // --- Active Actions ---

    // Trigger registration switch
    fun toggleAccountRegistration(accountId: Int, active: Boolean) {
        viewModelScope.launch {
            val acc = repository.getAccountById(accountId) ?: return@launch
            if (!acc.isPrimary && !isPremiumActive && !isEvaluationActive && active) {
                // Deny registration on locked secondary devices
                currentScreen = "PremiumCenter"
                return@launch
            }

            val updatedAccount = acc.copy(
                isActiveRegistration = active,
                status = if (active) "Registering..." else "Unregistered",
                errorMessage = ""
            )
            repository.updateAccount(updatedAccount)

            if (active) {
                viewModelScope.launch(Dispatchers.IO) {
                    val currentVersion = repository.getAccountById(accountId)
                    if (currentVersion != null && currentVersion.isActiveRegistration) {
                        var success = false
                        var errorMsg = ""
                        
                        try {
                            if (currentVersion.username.isBlank() || currentVersion.domain.isBlank()) {
                                throw Exception("Registration Failed: Username and Domain cannot be empty.")
                            }
                            
                            // Instantiate / get Protocol Driver via Factory
                            val driver = com.example.voip.ProtocolEngineFactory.createDriver(
                                protocolType = currentVersion.accountType,
                                transport = currentVersion.transport,
                                context = getApplication()
                            )

                            // Attach incoming call listener
                            driver.setIncomingCallListener { session, remoteUri, callerName ->
                                viewModelScope.launch(Dispatchers.Main) {
                                    handleIncomingCall(session, remoteUri, callerName, currentVersion)
                                }
                            }
                            
                            val credentials = com.example.voip.ProtocolCredentials(
                                username = currentVersion.username,
                                domain = currentVersion.domain,
                                password = currentVersion.password,
                                port = currentVersion.port.toIntOrNull() ?: 5060,
                                transport = currentVersion.transport
                            )
                            
                            // Route registration to the selected protocol driver
                            driver.register(credentials)
                            val finalState = driver.state.value
                            
                            if (finalState == com.example.voip.RegistrationState.REGISTERED) {
                                success = true
                                errorMsg = ""
                                activeDrivers[accountId] = driver
                            } else {
                                throw Exception("${currentVersion.accountType} Registration Failed via ${currentVersion.transport}.")
                            }
                        } catch (e: Exception) {
                            success = false
                            errorMsg = e.message ?: "Unknown SIP Registration Error"
                            activeDrivers.remove(accountId)
                        }
                        
                        withContext(Dispatchers.Main) {
                            val finalAcc = currentVersion.copy(
                                status = if (success) "Registered" else "Registration Failed",
                                errorMessage = errorMsg
                            )
                            repository.updateAccount(finalAcc)
                        }
                    }
                }
            } else {
                // Unregister and remove driver
                viewModelScope.launch(Dispatchers.IO) {
                    val driver = activeDrivers.remove(accountId)
                    driver?.unregister()
                }
            }
        }
    }

    private fun handleIncomingCall(
        session: com.example.voip.CallSession,
        remoteUri: String,
        callerName: String,
        account: SipAccount
    ) {
        activeCallSession = session
        val contactMatch = contacts.value.firstOrNull { it.phone in remoteUri || remoteUri in it.phone }
        val displayName = contactMatch?.name ?: callerName.ifBlank { "Incoming Caller" }

        activeCall = ActiveCall(
            state = "Incoming",
            number = remoteUri,
            callerName = displayName,
            sipAccountName = "${account.username}@${account.domain}"
        )

        // Trigger hardware vibration and ringing audio alert
        com.example.voip.CallAlertManager.startIncomingCallAlert(getApplication())

        com.example.voip.VoipForegroundService.startCallService(
            getApplication(),
            displayName,
            remoteUri
        )

        // Inform Telecom framework
        com.example.voip.TelecomHelper.reportIncomingCall(getApplication(), remoteUri)

        // Observe call state changes for incoming call
        activeCallJob?.cancel()
        activeCallJob = viewModelScope.launch(Dispatchers.IO) {
            session.state.collect { sessionState ->
                withContext(Dispatchers.Main) {
                    when (sessionState) {
                        com.example.voip.CallState.CONNECTED -> {
                            if (activeCall.state != "Connected") {
                                com.example.voip.CallAlertManager.stopAlert()
                                com.example.voip.ProximityManager.acquireProximityWakeLock(getApplication())
                                activeCall = activeCall.copy(state = "Connected")
                                startCallTimer()
                            }
                        }
                        com.example.voip.CallState.DISCONNECTED -> {
                            handleCallTermination(isMissed = activeCall.state == "Incoming")
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    // Add or Update account
    fun saveAccount(id: Int?, name: String, user: String, pass: String, dom: String, prt: String, trans: String, disp: String, isPri: Boolean, accType: String = "SIP") {
        viewModelScope.launch {
            if (id == null) {
                // Determine whether it's primary or testing. Primary count must not exceed 3.
                val existingPrimary = accounts.value.count { it.isPrimary }
                val setPrimary = isPri && existingPrimary < 3
                
                val newAccount = SipAccount(
                    name = name,
                    username = user,
                    password = pass,
                    domain = dom,
                    port = prt,
                    transport = trans,
                    displayName = disp,
                    status = "Unregistered",
                    isPrimary = setPrimary,
                    isActiveRegistration = false,
                    accountType = accType
                )
                repository.insertAccount(newAccount)
            } else {
                val existing = repository.getAccountById(id)
                if (existing != null) {
                    val updated = existing.copy(
                        name = name,
                        username = user,
                        password = pass,
                        domain = dom,
                        port = prt,
                        transport = trans,
                        displayName = disp,
                        status = "Unregistered", // Reset register on details update
                        isActiveRegistration = false,
                        accountType = accType
                    )
                    repository.updateAccount(updated)
                }
            }
            selectedAccountIdForEdit = null
            currentScreen = "Main"
        }
    }

    fun deleteAccount(accountId: Int) {
        viewModelScope.launch {
            val driver = activeDrivers.remove(accountId)
            driver?.unregister()
            repository.deleteAccountById(accountId)
            if (selectedAccountIdForEdit == accountId) {
                selectedAccountIdForEdit = null
            }
        }
    }

    fun addSipAccount(account: SipAccount) {
        viewModelScope.launch {
            repository.insertAccount(account)
        }
    }

    fun initiateSimulatedIncomingCall(callerNumber: String = "+1 (555) 234-5678", callerName: String = "Incoming VoIP Caller") {
        val primaryAcc = accounts.value.firstOrNull { it.isPrimary } ?: SipAccount(name = "AeroSIP Default", username = "1001", password = "pass", domain = "pbx.local")
        val fakeSession = object : com.example.voip.CallSession {
            override val sessionId: String = "sim-incoming-${System.currentTimeMillis()}"
            private val _state = kotlinx.coroutines.flow.MutableStateFlow(com.example.voip.CallState.RINGING)
            override val state: kotlinx.coroutines.flow.StateFlow<com.example.voip.CallState> = _state

            override suspend fun answer() {
                _state.value = com.example.voip.CallState.CONNECTED
            }

            override suspend fun hangup() {
                _state.value = com.example.voip.CallState.DISCONNECTED
            }

            override suspend fun sendDtmf(digit: String) {
                com.example.voip.SipDiagnosticsLogger.logRawSip("INFO sip:server SIP/2.0\r\nSignal=$digit", com.example.voip.SipDirection.TX, "UDP")
            }
        }
        handleIncomingCall(fakeSession, callerNumber, callerName, primaryAcc)
    }

    // Call Actions
    fun placeCall(number: String, accountId: Int? = null) {
        val cleanNumber = number.trim()
        if (cleanNumber.isBlank()) return
        
        // Find if we have an active Registered SIP account
        val activeReg = if (accountId != null) {
            accounts.value.firstOrNull { it.id == accountId && it.status == "Registered" }
                ?: accounts.value.firstOrNull { it.status == "Registered" }
        } else {
            accounts.value.firstOrNull { it.status == "Registered" }
        }
        if (activeReg == null) {
            // Cannot place call without open registered account
            viewModelScope.launch {
                val errCall = ActiveCall(state = "ErrorNoRegistration", number = cleanNumber)
                val errorCallId = errCall.id
                activeCall = errCall
                delay(3000)
                if (activeCall.id == errorCallId) {
                    activeCall = ActiveCall()
                }
            }
            return
        }

        // Search contact name if number matches
        val conName = contacts.value.firstOrNull { it.phone == cleanNumber }?.name ?: "Unknown Destination"
        val targetUri = if (cleanNumber.startsWith("sip:")) cleanNumber else "sip:$cleanNumber@${activeReg.domain}"

        val initialCall = ActiveCall(
            state = "Ringing",
            number = cleanNumber,
            callerName = conName,
            sipAccountName = activeReg.username + "@" + activeReg.domain
        )
        activeCall = initialCall

        // Inform Telecom framework
        com.example.voip.TelecomHelper.startOutgoingCall(getApplication(), targetUri)

        // Stop existing timer and call job
        callTimerJob?.cancel()
        activeCallJob?.cancel()

        activeCallJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // Get or create driver for this specific account
                val driver = activeDrivers[activeReg.id] ?: com.example.voip.ProtocolEngineFactory.createDriver(
                    protocolType = activeReg.accountType,
                    transport = activeReg.transport,
                    context = getApplication()
                ).also { newDriver ->
                    activeDrivers[activeReg.id] = newDriver
                    newDriver.register(
                        com.example.voip.ProtocolCredentials(
                            username = activeReg.username,
                            domain = activeReg.domain,
                            password = activeReg.password,
                            port = activeReg.port.toIntOrNull() ?: 5060,
                            transport = activeReg.transport
                        )
                    )
                }

                val session = driver.placeCall(targetUri)
                activeCallSession = session

                session.state.collect { sessionState ->
                    withContext(Dispatchers.Main) {
                        when (sessionState) {
                            com.example.voip.CallState.CALLING, com.example.voip.CallState.RINGING -> {
                                activeCall = activeCall.copy(state = "Ringing")
                            }
                            com.example.voip.CallState.CONNECTED -> {
                                if (activeCall.state != "Connected") {
                                    activeCall = activeCall.copy(state = "Connected")
                                    startCallTimer()
                                    com.example.voip.VoipForegroundService.startCallService(
                                        getApplication(),
                                        activeCall.callerName.ifBlank { activeCall.number },
                                        activeCall.number
                                    )
                                }
                            }
                            com.example.voip.CallState.DISCONNECTED -> {
                                handleCallTermination(isMissed = false)
                            }
                            else -> {}
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    activeCall = activeCall.copy(state = "Ended")
                    delay(1200)
                    activeCall = ActiveCall()
                }
            }
        }
    }

    fun simulateIncomingCall() {
        val activeReg = accounts.value.firstOrNull { it.status == "Registered" }
        val sipAccName = activeReg?.let { "${it.username}@${it.domain}" } ?: "101_office@sip.zoi.org"
        
        activeCall = ActiveCall(
            state = "Incoming",
            number = "1002",
            callerName = "Alice PBX Extension",
            sipAccountName = sipAccName
        )
        com.example.voip.VoipForegroundService.startCallService(
            getApplication(),
            "Alice PBX Extension",
            "1002"
        )
    }

    fun answerCall() {
        if (activeCall.state == "Incoming") {
            com.example.voip.CallAlertManager.stopAlert()
            com.example.voip.ProximityManager.acquireProximityWakeLock(getApplication())
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    activeCallSession?.answer()
                } catch (_: Exception) {}
            }
            activeCall = activeCall.copy(state = "Connected")
            startCallTimer()
        }
    }

    fun rejectCall() {
        if (activeCall.state == "Incoming") {
            com.example.voip.CallAlertManager.stopAlert()
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    activeCallSession?.hangup()
                } catch (_: Exception) {}
            }
            handleCallTermination(isMissed = true)
        }
    }

    fun toggleMuteCall() {
        val newMute = !activeCall.isMuted
        activeCall = activeCall.copy(isMuted = newMute)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.setMuted(newMute)
            } catch (_: Exception) {}
        }
    }

    fun toggleHoldCall() {
        val newHold = !activeCall.isOnHold
        activeCall = activeCall.copy(isOnHold = newHold)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.setHold(newHold)
            } catch (_: Exception) {}
        }
    }

    fun toggleSpeakerCall() {
        val newSpeaker = !activeCall.isSpeakerphone
        activeCall = activeCall.copy(isSpeakerphone = newSpeaker)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.setSpeaker(newSpeaker)
            } catch (_: Exception) {}
        }
    }

    fun toggleRecordCall() {
        val newRecordingState = !activeCall.isRecording
        activeCall = activeCall.copy(isRecording = newRecordingState)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (newRecordingState) {
                    val recordDir = java.io.File(getApplication<Application>().filesDir, "recordings")
                    if (!recordDir.exists()) recordDir.mkdirs()
                    val recordFile = java.io.File(recordDir, "call_${System.currentTimeMillis()}.wav")
                    activeCallSession?.startRecording(recordFile.absolutePath)
                } else {
                    activeCallSession?.stopRecording()
                    loadCallRecordings()
                }
            } catch (_: Exception) {}
        }
    }

    fun transferCall(targetUri: String) {
        if (targetUri.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.transfer(targetUri.trim())
            } catch (_: Exception) {}
        }
    }

    fun sendDtmf(digit: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.sendDtmf(digit)
            } catch (_: Exception) {}
        }
    }

    fun endCall() {
        com.example.voip.CallAlertManager.stopAlert()
        com.example.voip.ProximityManager.releaseProximityWakeLock()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                activeCallSession?.hangup()
            } catch (_: Exception) {}
        }
        val isZeroDuration = activeCall.state == "Ringing" || activeCall.state == "Incoming"
        handleCallTermination(isMissed = isZeroDuration)
    }

    private fun handleCallTermination(isMissed: Boolean) {
        com.example.voip.CallAlertManager.stopAlert()
        com.example.voip.ProximityManager.releaseProximityWakeLock()
        callTimerJob?.cancel()
        activeCallJob?.cancel()
        com.example.voip.VoipForegroundService.stopCallService(getApplication())
        com.example.voip.AeroSipConnectionService.endCurrentConnection()

        val duration = activeCall.durationSeconds
        val num = activeCall.number
        val name = activeCall.callerName
        val endedCallId = activeCall.id
        
        activeCall = activeCall.copy(state = "Ended")
        loadCallRecordings()
        
        viewModelScope.launch {
            if (num.isNotBlank()) {
                repository.insertCallLog(
                    CallLog(
                        phoneNumber = num,
                        contactName = name,
                        durationSeconds = if (isMissed) 0 else duration,
                        callType = if (isMissed) "Missed" else "Outgoing"
                    )
                )
            }
            delay(1200)
            if (activeCall.id == endedCallId) {
                activeCall = ActiveCall()
                activeCallSession = null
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
                    com.example.voip.VoipForegroundService.updateCallService(getApplication(), nextDuration)
                }
                // Continuously poll live call quality stats
                try {
                    val stats = activeCallSession?.getStats() ?: com.example.voip.CallQualityStats()
                    callQualityStats = stats
                } catch (_: Exception) {}
            }
        }
    }

    // Call Recording File Management and Audio Playback
    fun loadCallRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val recordDir = java.io.File(getApplication<Application>().filesDir, "recordings")
                if (!recordDir.exists()) {
                    recordDir.mkdirs()
                }
                val files = recordDir.listFiles()?.filter { it.isFile && (it.name.endsWith(".wav") || it.name.endsWith(".m4a") || it.name.endsWith(".aac")) } ?: emptyList()
                val sorted = files.sortedByDescending { it.lastModified() }.map { file ->
                    val sizeBytes = file.length()
                    val durationEstSec = (sizeBytes / 16000).coerceIn(1, 3600).toInt()
                    val m = durationEstSec / 60
                    val s = durationEstSec % 60
                    CallRecordingItem(
                        fileName = file.name,
                        filePath = file.absolutePath,
                        timestamp = file.lastModified(),
                        sizeBytes = sizeBytes,
                        durationFormatted = String.format("%02d:%02d", m, s)
                    )
                }
                withContext(Dispatchers.Main) {
                    callRecordings = sorted
                }
            } catch (_: Exception) {}
        }
    }

    fun playRecording(filePath: String) {
        try {
            stopRecordingPlayback()
            val mp = android.media.MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    isPlayingRecording = false
                    currentlyPlayingRecordingPath = null
                }
                start()
            }
            recordingMediaPlayer = mp
            currentlyPlayingRecordingPath = filePath
            isPlayingRecording = true
        } catch (_: Exception) {
            isPlayingRecording = false
            currentlyPlayingRecordingPath = null
        }
    }

    fun stopRecordingPlayback() {
        try {
            recordingMediaPlayer?.stop()
            recordingMediaPlayer?.release()
        } catch (_: Exception) {}
        recordingMediaPlayer = null
        currentlyPlayingRecordingPath = null
        isPlayingRecording = false
    }

    fun deleteRecording(filePath: String) {
        if (currentlyPlayingRecordingPath == filePath) {
            stopRecordingPlayback()
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = java.io.File(filePath)
                if (file.exists()) {
                    file.delete()
                }
            } catch (_: Exception) {}
            loadCallRecordings()
        }
    }

    // --- Google Rewarded Ad Mock Sequence ---
    fun startAdMockSequence() {
        showRewardedAdDialog = true
        adPlayProgress = 0f
        viewModelScope.launch {
            for (i in 1..20) {
                delay(250) // Runs for 5.0 seconds total ad play progress bar
                adPlayProgress = (i / 20f)
            }
            delay(500)
            // Complete Ad and award the reward
            showRewardedAdDialog = false
            awardEvaluationReward()
        }
    }

    private fun awardEvaluationReward() {
        isEvaluationActive = true
        evaluationTimeLeftSecs = 2700 // Refills to 45 mins
        viewModelScope.launch {
            // Automatically register any active test devices
            val activeAcctCount = accounts.value.count { it.status == "Registered" }
            if (activeAcctCount < 10) {
                // Push evaluation device statuses to auto register
                val list = accounts.value
                for (ac in list) {
                    if (!ac.isPrimary && ac.isActiveRegistration) {
                        viewModelScope.launch {
                            toggleAccountRegistration(ac.id, true)
                        }
                    }
                }
            }
        }
    }

    fun dismissAd() {
        // Safe dismiss if they close early
        showRewardedAdDialog = false
        adPlayProgress = 0f
    }

    // Contact Operations
    fun addNewContact(name: String, phone: String, email: String) {
        viewModelScope.launch {
            // Picks a colorful vector background shade
            val colors = listOf("E64A19", "D81B60", "8E24AA", "1E88E5", "00897B", "43A047", "F4511E", "3949AB")
            val randHex = colors.random()
            repository.insertContact(Contact(name = name, phone = phone, email = email, avatarColorHex = randHex))
        }
    }

    fun toggleContactFavorite(contact: Contact) {
        viewModelScope.launch {
            repository.updateContact(contact.copy(isFavorite = !contact.isFavorite))
        }
    }

    fun deleteContact(contactId: Int) {
        viewModelScope.launch {
            repository.deleteContactById(contactId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearCallLogs()
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopRecordingPlayback()
        com.example.voip.CallAlertManager.stopAlert()
        com.example.voip.ProximityManager.releaseProximityWakeLock()
        com.example.voip.NetworkConnectivityMonitor.stopMonitoring()
        com.example.voip.AeroSipTelecomBridge.unregisterListener(telecomEventListener)
        activeDrivers.values.forEach { driver ->
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    driver.unregister()
                } catch (_: Exception) {}
            }
        }
        activeDrivers.clear()
    }
}
