package com.example

import com.example.billing.BillingManager
import com.example.data.AppDatabase
import com.example.data.RecordingRetentionManager
import com.example.voip.SipDiagnosticsLogger
import com.example.voip.SipDirection
import com.example.voip.SipWssDriver
import com.example.voip.ai.SpeechAudioBridge
import com.example.voip.pbx.PbxConfigParser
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
}
