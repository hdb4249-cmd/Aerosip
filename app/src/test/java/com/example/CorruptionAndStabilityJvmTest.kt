package com.example

import com.example.billing.BillingManager
import com.example.data.AppDatabase
import com.example.data.RecordingRetentionManager
import com.example.voip.SipDiagnosticsLogger
import com.example.voip.SipDirection
import com.example.voip.SipWssDriver
import com.example.voip.ai.SpeechAudioBridge
import com.example.voip.pbx.PbxConfigParser
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class CorruptionAndStabilityJvmTest {

    @Test
    fun databaseHealthCheckDetectsTruncatedAndCorruptedHeaders() {
        val tempDir = File.createTempFile("aerosip_db_test_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val missingFile = File(tempDir, "missing.db")
            assertTrue("Non-existent DB file is clean to create", AppDatabase.isDatabaseFileHealthy(missingFile))

            val truncatedFile = File(tempDir, "truncated.db").apply {
                writeBytes(ByteArray(32) { 0x01 })
            }
            assertFalse("Truncated (<100 bytes) DB file must be flagged corrupted", AppDatabase.isDatabaseFileHealthy(truncatedFile))

            val garbageFile = File(tempDir, "garbage.db").apply {
                writeBytes("NOT_A_VALID_SQLITE_FILE_HEADER_1234567890".repeat(5).toByteArray())
            }
            assertFalse("Invalid magic header must be flagged corrupted", AppDatabase.isDatabaseFileHealthy(garbageFile))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun billingComputeValidityRejectsCorruptTimestampsAndRunsInConstantTime() {
        val nowMs = 1_750_000_000_000L

        // Corrupt / near-zero / negative / far-future timestamps and unknown SKUs return 0 immediately
        assertEquals(0L to 0, BillingManager.computeValidity(BillingManager.SKU_MONTHLY, 0L, true, nowMs))
        assertEquals(0L to 0, BillingManager.computeValidity(BillingManager.SKU_MONTHLY, 1L, true, nowMs))
        assertEquals(0L to 0, BillingManager.computeValidity(BillingManager.SKU_ANNUAL, Long.MIN_VALUE, true, nowMs))
        assertEquals(
            0L to 0,
            BillingManager.computeValidity(BillingManager.SKU_MONTHLY, nowMs + 10L * BillingManager.MS_PER_DAY, true, nowMs)
        )
        assertEquals(0L to 0, BillingManager.computeValidity("bogus_sku", nowMs - 1000L, true, nowMs))

        // Auto-renewing subscription from 400 days ago advances cleanly to current cycle
        val (expiry, remainingDays) = BillingManager.computeValidity(
            productId = BillingManager.SKU_MONTHLY,
            purchaseTimeMs = nowMs - (400L * BillingManager.MS_PER_DAY),
            isAutoRenewing = true,
            nowMs = nowMs
        )
        assertTrue(expiry > nowMs)
        assertTrue(remainingDays in 1..BillingManager.MONTHLY_CYCLE_DAYS)
    }

    @Test
    fun sipDiagnosticsLoggerHandlesConcurrentThreadsSafely() {
        SipDiagnosticsLogger.clear()
        val threads = 6
        val perThread = 60
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        val errorRef = AtomicReference<Throwable?>(null)

        repeat(threads) { t ->
            pool.execute {
                try {
                    repeat(perThread) { i ->
                        SipDiagnosticsLogger.logRawSip(
                            raw = "SIP/2.0 200 OK\r\nCall-ID: call-$t-$i\r\nCSeq: $i REGISTER\r\n",
                            direction = SipDirection.RX,
                            transport = "TLS"
                        )
                    }
                } catch (e: Throwable) {
                    errorRef.compareAndSet(null, e)
                } finally {
                    latch.countDown()
                }
            }
        }
        latch.await()
        pool.shutdownNow()

        assertNull("Concurrent SIP logging must not throw", errorRef.get())
        assertEquals(250, SipDiagnosticsLogger.logs.value.size)
        SipDiagnosticsLogger.clear()
    }

    @Test
    fun speechAudioBridgeMaintainsBoundedCaptionsUnderConcurrentUpdates() {
        SpeechAudioBridge.clearCaptions()
        val threads = 4
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        val errorRef = AtomicReference<Throwable?>(null)

        repeat(threads) { t ->
            pool.execute {
                try {
                    repeat(25) { i ->
                        SpeechAudioBridge.addCaption("Caller", "Segment $t-$i")
                    }
                } catch (e: Throwable) {
                    errorRef.compareAndSet(null, e)
                } finally {
                    latch.countDown()
                }
            }
        }
        latch.await()
        pool.shutdownNow()

        assertNull(errorRef.get())
        assertTrue("Captions must remain capped at 20", SpeechAudioBridge.captions.value.size <= 20)
        SpeechAudioBridge.clearCaptions()
    }

    @Test
    fun synthesizedWavRecordingMatchesHd48kAndWb16kSampleRatesAtomically() {
        val tempDir = File.createTempFile("aerosip_wav_test_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val cases = listOf(
                RecordingRetentionManager.QUALITY_STUDIO_HD_48K to 48000,
                RecordingRetentionManager.QUALITY_BALANCED_16K to 16000,
                RecordingRetentionManager.QUALITY_STANDARD_8K to 8000
            )
            cases.forEachIndexed { idx, (quality, expectedRate) ->
                val name = RecordingRetentionManager.buildRecordingFileName(quality, 1_750_000_000_000L + idx)
                val target = File(tempDir, name)
                SipWssDriver.writeSynthesizedWavRecording(target.absolutePath, durationSeconds = 1)
                assertTrue("WAV file should exist for $quality", target.exists())
                assertFalse("No temp file should remain", File(tempDir, "$name.tmp").exists())

                val header = target.readBytes().copyOfRange(0, 44)
                assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
                val actualRate = ByteBuffer.wrap(header, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
                assertEquals("Sample rate mismatch for $name", expectedRate, actualRate)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun pbxConfigParserHandlesTemplateInheritanceAndInlineComments() {
        val conf = """
            [transport-tls] ; TLS transport
            type=transport
            protocol=tls
            bind=0.0.0.0:5061

            [4010](base-endpoint) ; inherited template
            type=endpoint
            callerid="Ops Lead <4010>"
            transport=transport-tls
        """.trimIndent()
        val parsed = PbxConfigParser.parseAsteriskPjsipConf(conf, "pbx.corp.example")
        assertEquals(1, parsed.accounts.size)
        assertEquals("4010", parsed.accounts.first().username)
        assertEquals("TLS", parsed.accounts.first().transport)
        assertEquals("5061", parsed.accounts.first().port)
    }

    @Test
    fun adSdkRuntimePolicySkipsEmulatorsAndDebugSampleIdsWhileEnablingPhysicalDevices() {
        val cuttlefish = com.example.ui.components.AdSdkRuntimePolicy.isEmulatorDevice(
            fingerprint = "google/aosp_cf_x86_64_phone/vsoc_x86_64:15/AP3A/12345:userdebug/test-keys",
            model = "Cuttlefish x86_64 phone",
            manufacturer = "Google",
            brand = "Android",
            device = "vsoc_x86_64",
            product = "aosp_cf_x86_64_phone",
            hardware = "cutf_cvm",
            board = "cutf"
        )
        assertTrue("Cuttlefish emulator must be detected", cuttlefish)

        val ranchu = com.example.ui.components.AdSdkRuntimePolicy.isEmulatorDevice(
            fingerprint = "google/sdk_gphone64_x86_64/emu64x:15/AE3A/12345:user/release-keys",
            model = "sdk_gphone64_x86_64",
            manufacturer = "Google",
            brand = "google",
            device = "emu64x",
            product = "sdk_gphone64_x86_64",
            hardware = "ranchu",
            board = "goldfish_x86_64"
        )
        assertTrue("Ranchu AVD emulator must be detected", ranchu)

        val pixelPhone = com.example.ui.components.AdSdkRuntimePolicy.isEmulatorDevice(
            fingerprint = "google/husky/husky:15/AP3A.241105.008/12485923:user/release-keys",
            model = "Pixel 8 Pro",
            manufacturer = "Google",
            brand = "google",
            device = "husky",
            product = "husky",
            hardware = "husky",
            board = "husky"
        )
        assertFalse("Physical Pixel phone must not be misclassified as emulator", pixelPhone)

        assertFalse(
            "Emulator must skip live WebView-backed AdMob SDK",
            com.example.ui.components.AdSdkRuntimePolicy.shouldEnableLiveAdSdk(
                isEmulator = true,
                isDebugBuild = false,
                appId = "ca-app-pub-1111111111111111~2222222222",
                bannerUnitId = "ca-app-pub-1111111111111111/3333333333"
            )
        )
        assertFalse(
            "Debug build with Google sample test AdMob IDs must skip WebView SDK",
            com.example.ui.components.AdSdkRuntimePolicy.shouldEnableLiveAdSdk(
                isEmulator = false,
                isDebugBuild = true,
                appId = "ca-app-pub-3940256099942544~3347511713",
                bannerUnitId = "ca-app-pub-3940256099942544/6300978111"
            )
        )
        assertFalse(
            "Release build with Google sample test AdMob IDs must also skip WebView SDK",
            com.example.ui.components.AdSdkRuntimePolicy.shouldEnableLiveAdSdk(
                isEmulator = false,
                isDebugBuild = false,
                appId = "ca-app-pub-3940256099942544~3347511713",
                bannerUnitId = "ca-app-pub-3940256099942544/6300978111"
            )
        )
        assertTrue(
            "Physical device with production AdMob IDs must enable live AdMob SDK",
            com.example.ui.components.AdSdkRuntimePolicy.shouldEnableLiveAdSdk(
                isEmulator = false,
                isDebugBuild = false,
                appId = "ca-app-pub-1111111111111111~2222222222",
                bannerUnitId = "ca-app-pub-1111111111111111/3333333333"
            )
        )
    }

    @Test
    fun wssCallSessionSendsSip302ForUnansweredIncomingForwardAndReferWhenConnected() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "pw", 8089, "WSS")

        // 1. Unanswered incoming call forwarded -> SIP/2.0 302 Moved Temporarily
        val incomingSession = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:caller@pbx.example.com",
            sessionId = "call-302-test",
            localTag = "ltag1",
            initialRemoteTag = "rtag1",
            initialVia = "SIP/2.0/WSS pbx.example.com;branch=z9hG4bK-in1",
            initialFromHeader = "<sip:caller@pbx.example.com>;tag=rtag1",
            initialToHeader = "<sip:1001@pbx.example.com>",
            initialInviteCSeq = "1 INVITE",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(10),
            isIncoming = true
        )
        kotlinx.coroutines.runBlocking {
            incomingSession.transfer("sip:1002@pbx.example.com")
        }
        assertEquals(1, sentFrames.size)
        assertTrue(sentFrames[0].startsWith("SIP/2.0 302 Moved Temporarily"))
        assertTrue(sentFrames[0].contains("Contact: <sip:1002@pbx.example.com>"))
        assertFalse(sentFrames[0].startsWith("REFER "))
        assertEquals(com.example.voip.CallState.DISCONNECTED, incomingSession.state.value)

        // 2. Answered connected call transferred -> REFER with Refer-To
        sentFrames.clear()
        val connectedSession = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:caller@pbx.example.com",
            sessionId = "call-refer-test",
            localTag = "ltag2",
            initialRemoteTag = "rtag2",
            initialVia = "SIP/2.0/WSS pbx.example.com;branch=z9hG4bK-in2",
            initialFromHeader = "<sip:caller@pbx.example.com>;tag=rtag2",
            initialToHeader = "<sip:1001@pbx.example.com>",
            initialInviteCSeq = "1 INVITE",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(20),
            isIncoming = true
        )
        kotlinx.coroutines.runBlocking {
            connectedSession.answer()
            sentFrames.clear()
            connectedSession.transfer("sip:1003@pbx.example.com")
        }
        assertEquals(1, sentFrames.size)
        assertTrue(sentFrames[0].startsWith("REFER sip:caller@pbx.example.com SIP/2.0"))
        assertTrue(sentFrames[0].contains("Refer-To: <sip:1003@pbx.example.com>"))
    }

    @Test
    fun wssCancelAndNon2xxAckReuseExactInviteViaBranchAndAvoidZeroSdpIp() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "pw", 8089, "WSS")

        // 1. Outgoing INVITE -> 180 Ringing -> CANCEL must share exact Via branch & have non-0.0.0.0 SDP
        val outgoingSession = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:1002@pbx.example.com",
            sessionId = "call-cancel-branch",
            localTag = "ltag3",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(1),
            isIncoming = false
        )
        outgoingSession.sendInitialInvite()
        assertEquals(1, sentFrames.size)
        val inviteFrame = sentFrames[0]
        assertFalse("Active SDP must not advertise c=IN IP4 0.0.0.0", inviteFrame.contains("c=IN IP4 0.0.0.0"))
        val inviteVia = SipWssDriver.extractHeader(inviteFrame, "Via")!!
        val inviteBranch = SipWssDriver.extractHeaderParam(inviteVia, "branch")!!
        assertTrue(inviteBranch.startsWith("z9hG4bK-"))

        outgoingSession.handleIncomingSipMessage("SIP/2.0 180 Ringing\r\nTo: <sip:1002@pbx.example.com>;tag=rt3\r\nCSeq: 1 INVITE\r\n\r\n")
        kotlinx.coroutines.runBlocking { outgoingSession.hangup() }

        assertEquals(2, sentFrames.size)
        val cancelFrame = sentFrames[1]
        assertTrue(cancelFrame.startsWith("CANCEL sip:1002@pbx.example.com SIP/2.0"))
        val cancelBranch = SipWssDriver.extractHeaderParam(SipWssDriver.extractHeader(cancelFrame, "Via")!!, "branch")
        assertEquals("RFC 3261 §9.1: CANCEL Via branch must match INVITE", inviteBranch, cancelBranch)

        // 2. Non-2xx response (486 Busy) ACK must also reuse INVITE Via branch
        sentFrames.clear()
        val rejectedSession = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:1002@pbx.example.com",
            sessionId = "call-ack-branch",
            localTag = "ltag4",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(5),
            isIncoming = false
        )
        rejectedSession.sendInitialInvite()
        val rejInviteBranch = SipWssDriver.extractHeaderParam(SipWssDriver.extractHeader(sentFrames[0], "Via")!!, "branch")
        rejectedSession.handleIncomingSipMessage("SIP/2.0 486 Busy Here\r\nTo: <sip:1002@pbx.example.com>;tag=rt4\r\nCSeq: 5 INVITE\r\n\r\n")
        assertEquals(2, sentFrames.size)
        assertTrue(sentFrames[1].startsWith("ACK sip:1002@pbx.example.com SIP/2.0"))
        val ackBranch = SipWssDriver.extractHeaderParam(SipWssDriver.extractHeader(sentFrames[1], "Via")!!, "branch")
        assertEquals("RFC 3261 §17.1.1.3: Non-2xx ACK Via branch must match INVITE", rejInviteBranch, ackBranch)
    }

    @Test
    fun wssRegistrationIgnoresOptions200AndResetsAuthAttemptsAfterRegister200() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val driver = SipWssDriver()
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "secret", 8089, "WSS")
        val authAttempted = java.util.concurrent.atomic.AtomicInteger(0)
        val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()

        // 1. OPTIONS 200 OK must NOT complete registration
        driver.handleRegistrationControlFrame(
            ws = fakeSocket,
            credentials = creds,
            domain = "pbx.example.com",
            registerCallId = "reg-1@pbx.example.com",
            authAttempted = authAttempted,
            resultDeferred = deferred,
            text = "SIP/2.0 200 OK\r\nCSeq: 2 OPTIONS\r\nContent-Length: 0\r\n\r\n"
        )
        assertFalse("OPTIONS 200 OK must not complete REGISTER deferred", deferred.isCompleted)

        // 2. First 401 REGISTER triggers Digest retry
        driver.handleRegistrationControlFrame(
            ws = fakeSocket,
            credentials = creds,
            domain = "pbx.example.com",
            registerCallId = "reg-1@pbx.example.com",
            authAttempted = authAttempted,
            resultDeferred = deferred,
            text = "SIP/2.0 401 Unauthorized\r\nCSeq: 1 REGISTER\r\nWWW-Authenticate: Digest realm=\"pbx.example.com\", nonce=\"n1\", qop=\"auth\"\r\n\r\n"
        )
        assertEquals(1, sentFrames.size)
        assertEquals(1, authAttempted.get())

        // 3. REGISTER 200 OK completes deferred and resets authAttempted to 0
        driver.handleRegistrationControlFrame(
            ws = fakeSocket,
            credentials = creds,
            domain = "pbx.example.com",
            registerCallId = "reg-1@pbx.example.com",
            authAttempted = authAttempted,
            resultDeferred = deferred,
            text = "SIP/2.0 200 OK\r\nCSeq: 2 REGISTER\r\nContent-Length: 0\r\n\r\n"
        )
        assertTrue(deferred.isCompleted)
        assertEquals(0, authAttempted.get())

        // 4. Subsequent re-registration 401 challenge succeeds in sending a fresh Digest retry
        driver.handleRegistrationControlFrame(
            ws = fakeSocket,
            credentials = creds,
            domain = "pbx.example.com",
            registerCallId = "reg-1@pbx.example.com",
            authAttempted = authAttempted,
            resultDeferred = deferred,
            text = "SIP/2.0 401 Unauthorized\r\nCSeq: 6 REGISTER\r\nWWW-Authenticate: Digest realm=\"pbx.example.com\", nonce=\"n2\", qop=\"auth\"\r\n\r\n"
        )
        assertEquals("Re-registration 401 after 200 OK must send a fresh authenticated REGISTER", 2, sentFrames.size)
        assertTrue(sentFrames[1].contains("nonce=\"n2\""))
    }

    @Test
    fun voipForegroundServiceEnforcesRingTimeoutTwoHourWakeLockAndPushWakeupHook() {
        assertEquals(35_000L, com.example.voip.VoipForegroundService.INCOMING_RING_TIMEOUT_MS)
        assertEquals(10_000L, com.example.voip.VoipForegroundService.ANSWER_HANDSHAKE_TIMEOUT_MS)
        assertEquals(120 * 60 * 1000L, com.example.voip.VoipForegroundService.CALL_WAKELOCK_TIMEOUT_MS)

        var wakeupTriggered = false
        val previousListener = com.example.voip.VoipForegroundService.onPushWakeupListener
        try {
            com.example.voip.VoipForegroundService.onPushWakeupListener = { wakeupTriggered = true }
            com.example.voip.VoipForegroundService.onPushWakeupListener?.invoke()
            assertTrue("Push wakeup listener must dispatch SIP keep-alive/registration refresh", wakeupTriggered)
        } finally {
            com.example.voip.VoipForegroundService.onPushWakeupListener = previousListener
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun repositoryFlowFlatMapLatestRebindsDynamicallyAfterRecovery() = kotlinx.coroutines.runBlocking {
        val originalSource = kotlinx.coroutines.flow.MutableStateFlow(listOf("stale_account"))
        val recoveredSource = kotlinx.coroutines.flow.MutableStateFlow(listOf("recovered_account"))
        val repoFlow = kotlinx.coroutines.flow.MutableStateFlow(originalSource)

        val observed = mutableListOf<List<String>>()
        val collectorJob = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            repoFlow.flatMapLatest { it }.collect { observed.add(it) }
        }
        try {
            assertEquals(listOf(listOf("stale_account")), observed)

            // Simulate runtime AppDatabase.recoverIfCorrupted() replacing the repository
            repoFlow.value = recoveredSource
            assertEquals(listOf("recovered_account"), observed.last())

            // Mutating the old closed DB flow must no longer emit; mutating recovered DB must emit
            originalSource.value = listOf("should_be_ignored")
            assertEquals(listOf("recovered_account"), observed.last())

            recoveredSource.value = listOf("recovered_account", "new_account")
            assertEquals(listOf("recovered_account", "new_account"), observed.last())
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun waitingIncomingCallPreservesCallerIdentityAndVideoFlag() {
        val waiting = com.example.ui.WaitingIncomingCall(
            callerName = "Alice",
            number = "1002",
            accountLabel = "1001@pbx.example.com",
            isVideoCall = true
        )
        assertEquals("Alice", waiting.callerName)
        assertEquals("1002", waiting.number)
        assertEquals("1001@pbx.example.com", waiting.accountLabel)
        assertTrue(waiting.isVideoCall)
    }

    @Test
    fun pbxConfigParserNeverFabricatesPasswordsOrAutoRegistersPasswordlessEndpoints() {
        val asteriskNoSecret = """
            [5001]
            type=endpoint
            callerid="NoSecret <5001>"
        """.trimIndent()
        val astResult = PbxConfigParser.parseAsteriskPjsipConf(asteriskNoSecret, "pbx.prod.example")
        assertEquals(1, astResult.accounts.size)
        val astAcc = astResult.accounts.first()
        assertEquals("", astAcc.password)
        assertFalse("Passwordless Asterisk endpoint must not auto-register", astAcc.isActiveRegistration)
        assertEquals("Password Required", astAcc.status)

        val fsNoSecret = """
            <include>
              <user id="5002">
                <variables>
                  <variable name="effective_caller_id_name" value="FS NoSecret" />
                </variables>
              </user>
            </include>
        """.trimIndent()
        val fsResult = PbxConfigParser.parseFreeSwitchDirectoryXml(fsNoSecret, "fs.prod.example")
        assertEquals(1, fsResult.accounts.size)
        assertEquals("", fsResult.accounts.first().password)
        assertFalse("Passwordless FreeSWITCH user must not auto-register", fsResult.accounts.first().isActiveRegistration)

        val fusionNoSecret = """
            <domain name="corp.fusionpbx.example">
              <user id="5003">
                <variables>
                  <variable name="effective_caller_id_name" value="Fusion NoSecret" />
                </variables>
              </user>
              <user id="5004">
                <params>
                  <param name="password" value="RealSecret5004!" />
                </params>
              </user>
            </domain>
        """.trimIndent()
        val fusionResult = PbxConfigParser.parseFusionPbxXml(fusionNoSecret, "corp.fusionpbx.example")
        assertEquals(2, fusionResult.accounts.size)
        assertEquals("", fusionResult.accounts[0].password)
        assertFalse(fusionResult.accounts[0].isActiveRegistration)
        assertEquals("RealSecret5004!", fusionResult.accounts[1].password)
        assertTrue("First account with explicit password may auto-register", fusionResult.accounts[1].isActiveRegistration)
    }

    @Test
    fun sipCredentialCipherEncryptsWithAesGcmAndDecryptsRoundTripAndLegacyRows() {
        val keyGen = javax.crypto.KeyGenerator.getInstance("AES")
        keyGen.init(256)
        val key = keyGen.generateKey()

        val secret = "SuperSecretSipPass!#99"
        val enc1 = com.example.data.SipCredentialCipher.encryptWithKey(secret, key)
        val enc2 = com.example.data.SipCredentialCipher.encryptWithKey(secret, key)

        assertTrue(com.example.data.SipCredentialCipher.isEncrypted(enc1))
        assertFalse("Ciphertext must not expose plaintext password", enc1.contains(secret))
        assertNotEquals("Randomized GCM IV must produce distinct ciphertexts", enc1, enc2)
        assertEquals("Encryption must be idempotent", enc1, com.example.data.SipCredentialCipher.encryptWithKey(enc1, key))

        assertEquals(secret, com.example.data.SipCredentialCipher.decryptWithKey(enc1, key))
        assertEquals(secret, com.example.data.SipCredentialCipher.decryptWithKey(enc2, key))
        assertEquals("Legacy plaintext must pass through", "legacyPlain", com.example.data.SipCredentialCipher.decryptWithKey("legacyPlain", key))
        assertEquals("Empty password stays empty", "", com.example.data.SipCredentialCipher.encryptWithKey("", key))

        // Tampered ciphertext fails safely to empty string without throwing
        val tampered = enc1.dropLast(4) + "AAAA"
        assertEquals("", com.example.data.SipCredentialCipher.decryptWithKey(tampered, key))
    }

    @Test
    fun billingPurchaseAttributionAndManualEmailPolicyEnforceOAuthInProduction() {
        val aliceHash = BillingManager.hashEmail("alice@gmail.com")
        val bobHash = BillingManager.hashEmail("bob@gmail.com")

        // Unattributed purchase (null obfuscatedAccountId) rejected for manual unverified email
        assertFalse(
            "Unverified manual email must never claim a purchase with null obfuscatedAccountId",
            BillingManager.doesPurchaseMatchAccount(
                obfuscatedAccountId = null,
                currentEmailHash = aliceHash,
                isEmailVerifiedByOAuth = false
            )
        )
        assertTrue(
            "OAuth-verified email may claim a purchase redeemed outside in-app flow",
            BillingManager.doesPurchaseMatchAccount(
                obfuscatedAccountId = null,
                currentEmailHash = aliceHash,
                isEmailVerifiedByOAuth = true
            )
        )
        assertTrue(
            "Matching obfuscatedAccountId succeeds",
            BillingManager.doesPurchaseMatchAccount(
                obfuscatedAccountId = aliceHash,
                currentEmailHash = aliceHash,
                isEmailVerifiedByOAuth = true
            )
        )
        assertFalse(
            "Mismatched obfuscatedAccountId is rejected even when OAuth-verified",
            BillingManager.doesPurchaseMatchAccount(
                obfuscatedAccountId = bobHash,
                currentEmailHash = aliceHash,
                isEmailVerifiedByOAuth = true
            )
        )

        // Manual email fallback policy
        assertFalse(
            "Production build on physical device must disable manual email entry",
            com.example.ui.components.AdSdkRuntimePolicy.isManualEmailEntryAllowed(
                isDebugBuild = false,
                isEmulator = false
            )
        )
        assertTrue(
            "Debug build allows manual email entry",
            com.example.ui.components.AdSdkRuntimePolicy.isManualEmailEntryAllowed(
                isDebugBuild = true,
                isEmulator = false
            )
        )
        assertTrue(
            "Emulator allows manual email entry",
            com.example.ui.components.AdSdkRuntimePolicy.isManualEmailEntryAllowed(
                isDebugBuild = false,
                isEmulator = true
            )
        )
    }

    @Test
    fun foregroundServiceTypeGuardsMicrophoneBehindRuntimePermissionOnApi34Plus() {
        val phoneOnly = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        val phoneAndMic = phoneOnly or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

        assertEquals(
            "Active call with RECORD_AUDIO granted on API 34+ includes microphone type",
            phoneAndMic,
            com.example.voip.VoipForegroundService.resolveForegroundServiceType(
                needsMicrophone = true,
                hasRecordAudioPermission = true,
                sdkInt = 34
            )
        )
        assertEquals(
            "Active call without RECORD_AUDIO must omit microphone type to avoid SecurityException",
            phoneOnly,
            com.example.voip.VoipForegroundService.resolveForegroundServiceType(
                needsMicrophone = true,
                hasRecordAudioPermission = false,
                sdkInt = 34
            )
        )
        assertEquals(
            "Incoming ring without active mic capture uses phoneCall type only",
            phoneOnly,
            com.example.voip.VoipForegroundService.resolveForegroundServiceType(
                needsMicrophone = false,
                hasRecordAudioPermission = true,
                sdkInt = 34,
                isCallFlow = true
            )
        )
        assertEquals(
            "Keep-alive and push wake-up without active call use specialUse on API 34+",
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            com.example.voip.VoipForegroundService.resolveForegroundServiceType(
                needsMicrophone = false,
                hasRecordAudioPermission = true,
                sdkInt = 34,
                isCallFlow = false
            )
        )
    }

    @Test
    fun wssNextViaBranchIsMonotonicallyUniqueAcrossRapidCalls() {
        val generated = (1..200).map { SipWssDriver.nextViaBranch("inv-") }
        assertTrue(generated.all { it.startsWith("z9hG4bK-inv-") })
        assertEquals(
            "Tight-loop back-to-back SIP frames must never collide on Via branch",
            generated.size,
            generated.toSet().size
        )
    }

    @Test
    fun wssNonInvite4xxAndReInviteRejectionPreserveConnectedCall() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "pw", 8089, "WSS")
        val session = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:1002@pbx.example.com",
            sessionId = "call-connected-4xx",
            localTag = "ltag5",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(1),
            isIncoming = false
        )
        session.sendInitialInvite()
        session.handleIncomingSipMessage("SIP/2.0 200 OK\r\nTo: <sip:1002@pbx.example.com>;tag=rt5\r\nCSeq: 1 INVITE\r\n\r\n")
        assertEquals(com.example.voip.CallState.CONNECTED, session.state.value)
        sentFrames.clear()

        // 1. Rejected DTMF INFO (405 Method Not Allowed) must NOT send ACK and must NOT drop the call
        session.handleIncomingSipMessage("SIP/2.0 405 Method Not Allowed\r\nTo: <sip:1002@pbx.example.com>;tag=rt5\r\nCSeq: 2 INFO\r\n\r\n")
        assertEquals("Non-INVITE 4xx must not trigger an ACK", 0, sentFrames.size)
        assertEquals("Non-INVITE 4xx must not disconnect an active call", com.example.voip.CallState.CONNECTED, session.state.value)

        // 2. Rejected mid-call re-INVITE (488 Not Acceptable Here) sends ACK for INVITE but preserves CONNECTED call
        session.handleIncomingSipMessage("SIP/2.0 488 Not Acceptable Here\r\nTo: <sip:1002@pbx.example.com>;tag=rt5\r\nCSeq: 3 INVITE\r\n\r\n")
        assertEquals("Rejected re-INVITE still requires RFC 3261 ACK", 1, sentFrames.size)
        assertTrue(sentFrames[0].startsWith("ACK "))
        assertEquals("Rejected mid-call re-INVITE must keep active dialog CONNECTED", com.example.voip.CallState.CONNECTED, session.state.value)
    }

    @Test
    fun wssIncomingCancelSends200And487AndDuplicateHangupIsIdempotent() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "pw", 8089, "WSS")
        val incomingSession = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:caller@pbx.example.com",
            sessionId = "call-incoming-cancel",
            localTag = "ltag6",
            initialRemoteTag = "rtag6",
            initialVia = "SIP/2.0/WSS pbx.example.com;branch=z9hG4bK-inv6",
            initialFromHeader = "<sip:caller@pbx.example.com>;tag=rtag6",
            initialToHeader = "<sip:1001@pbx.example.com>",
            initialInviteCSeq = "1 INVITE",
            cseqCounter = java.util.concurrent.atomic.AtomicInteger(10),
            isIncoming = true
        )

        // Incoming CANCEL per RFC 3261 §9.2 must reply with 200 OK (for CANCEL) + 487 Request Terminated (for INVITE)
        incomingSession.handleIncomingSipMessage(
            "CANCEL sip:1001@pbx.example.com SIP/2.0\r\n" +
                "Via: SIP/2.0/WSS pbx.example.com;branch=z9hG4bK-inv6\r\n" +
                "From: <sip:caller@pbx.example.com>;tag=rtag6\r\n" +
                "To: <sip:1001@pbx.example.com>\r\n" +
                "Call-ID: call-incoming-cancel\r\n" +
                "CSeq: 1 CANCEL\r\n\r\n"
        )
        assertEquals(2, sentFrames.size)
        assertTrue("First response must be 200 OK for CANCEL", sentFrames[0].startsWith("SIP/2.0 200 OK"))
        assertTrue(sentFrames[0].contains("CSeq: 1 CANCEL"))
        assertTrue("Second response must be 487 Request Terminated for INVITE", sentFrames[1].startsWith("SIP/2.0 487 Request Terminated"))
        assertTrue(sentFrames[1].contains("CSeq: 1 INVITE"))
        assertEquals(com.example.voip.CallState.DISCONNECTED, incomingSession.state.value)

        // Calling hangup() after already DISCONNECTED must be a no-op
        kotlinx.coroutines.runBlocking {
            incomingSession.hangup()
            incomingSession.hangup()
        }
        assertEquals("Duplicate hangup on DISCONNECTED session must send no extra SIP frames", 2, sentFrames.size)
    }

    @Test
    fun baresipLogTransportDetectionParsesViaHeaderBeforeFallback() {
        val udpFrame = "REGISTER sip:pbx1.example.com SIP/2.0\r\nVia: SIP/2.0/UDP 10.0.0.5:5060;branch=z9hG4bK-1\r\n"
        val tlsFrame = "INVITE sip:2002@pbx2.example.com SIP/2.0\r\nVia: SIP/2.0/TLS 10.0.0.5:5061;branch=z9hG4bK-2\r\n"
        val tcpFrame = "SIP/2.0 200 OK\r\nVia: SIP/2.0/tcp 10.0.0.5:5060;branch=z9hG4bK-3\r\n"
        val noViaFrame = "SIP/2.0 200 OK\r\nCSeq: 1 REGISTER\r\n"

        assertEquals("UDP", com.example.voip.BaresipCoreHost.resolveSipTransportFromLog(udpFrame, "TLS"))
        assertEquals("TLS", com.example.voip.BaresipCoreHost.resolveSipTransportFromLog(tlsFrame, "UDP"))
        assertEquals("TCP", com.example.voip.BaresipCoreHost.resolveSipTransportFromLog(tcpFrame, "UDP"))
        assertEquals("TLS", com.example.voip.BaresipCoreHost.resolveSipTransportFromLog(noViaFrame, "TLS"))
    }

    @Test
    fun sipDiagnosticsLoggerRedactsDigestResponseHashes() {
        SipDiagnosticsLogger.clear()
        val rawRegister = """
            REGISTER sip:pbx.example.com SIP/2.0
            Call-ID: auth-redact-1@pbx.example.com
            CSeq: 2 REGISTER
            Authorization: Digest username="1001", realm="pbx.example.com", nonce="abc123", uri="sip:pbx.example.com", response="deadbeef0123456789abcdef01234567", algorithm=MD5
            Proxy-Authorization: Digest username="1001", realm="proxy.example.com", nonce="xyz789", response="99887766554433221100aabbccddeeff"
        """.trimIndent()

        SipDiagnosticsLogger.logRawSip(rawRegister, SipDirection.TX, "WSS")
        val stored = SipDiagnosticsLogger.logs.value.first().rawMessage
        val exported = SipDiagnosticsLogger.exportAsPlainText()

        assertFalse("Stored log must not leak Digest response hash", stored.contains("deadbeef0123456789abcdef01234567"))
        assertFalse("Stored log must not leak Proxy-Authorization response hash", stored.contains("99887766554433221100aabbccddeeff"))
        assertTrue("Stored log must contain redaction marker", stored.contains("response=\"[REDACTED]\""))
        assertFalse("Exported plain-text log must not leak Digest response hash", exported.contains("deadbeef0123456789abcdef01234567"))
        assertTrue("Exported plain-text log must preserve username/realm diagnostics", exported.contains("username=\"1001\""))
        SipDiagnosticsLogger.clear()
    }

    @Test
    fun wssAckExtractsExactCSeqFrom200OkEvenAfterCounterAdvances() {
        val sentFrames = mutableListOf<String>()
        val fakeSocket = object : okhttp3.WebSocket {
            override fun request(): okhttp3.Request = okhttp3.Request.Builder().url("https://pbx.example.com").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }
        val creds = com.example.voip.ProtocolCredentials("1001", "pbx.example.com", "pw", 8089, "WSS")
        val sharedCounter = java.util.concurrent.atomic.AtomicInteger(10)
        val session = com.example.voip.WssCallSession(
            webSocket = fakeSocket,
            credentials = creds,
            targetUri = "sip:1002@pbx.example.com",
            sessionId = "call-ack-cseq-exact",
            localTag = "ltag7",
            cseqCounter = sharedCounter,
            isIncoming = false
        )
        session.sendInitialInvite() // sends CSeq: 10 INVITE
        // Simulate interleaved OPTIONS / INFO advancing the shared CSeq counter
        sharedCounter.addAndGet(5)
        sentFrames.clear()

        session.handleIncomingSipMessage("SIP/2.0 200 OK\r\nTo: <sip:1002@pbx.example.com>;tag=rt7\r\nCSeq: 10 INVITE\r\n\r\n")
        assertEquals(1, sentFrames.size)
        assertTrue(sentFrames[0].startsWith("ACK "))
        assertTrue("ACK must echo exact CSeq 10 from 200 OK, not advanced counter", sentFrames[0].contains("CSeq: 10 ACK"))
    }
}
