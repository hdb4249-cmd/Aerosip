package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.billing.BillingManager
import com.example.data.AppDatabase
import com.example.data.RecordingRetentionManager
import com.example.data.SettingsPreferences
import com.example.data.SipAccount
import com.example.voip.SipDiagnosticsLogger
import com.example.voip.SipDirection
import com.example.voip.SipWssDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CorruptionRecoveryAndStabilityTest {

    @Test
    fun corruptedSqliteDatabaseRecoversAutomaticallyWithoutPersistingCrash() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Close any existing instance and plant corrupted database + WAL/SHM garbage on disk
        AppDatabase.recoverIfCorrupted(app).close()
        val dbFile = app.getDatabasePath(AppDatabase.DB_NAME)
        dbFile.parentFile?.mkdirs()
        dbFile.writeBytes("CORRUPTED_NON_SQLITE_GARBAGE_BYTES_0123456789".repeat(5).toByteArray())
        File(dbFile.parentFile, "${AppDatabase.DB_NAME}-wal").writeBytes(ByteArray(128) { 0x55 })
        File(dbFile.parentFile, "${AppDatabase.DB_NAME}-shm").writeBytes(ByteArray(64) { 0x33 })

        assertFalse(
            "Corrupted non-SQLite file must fail integrity check",
            AppDatabase.isDatabaseFileHealthy(dbFile)
        )

        // Opening through AppDatabase.getDatabase() must self-heal and allow full CRUD
        val recoveredDb = AppDatabase.getDatabase(app)
        assertTrue("Database recovery flag should be raised", AppDatabase.lastRecoveryOccurred)

        val insertedId = recoveredDb.appDao().insertAccount(
            SipAccount(
                name = "Recovered Line",
                username = "1001",
                password = "",
                domain = "sip.example.com",
                port = "5060",
                transport = "UDP"
            )
        )
        assertTrue("Recovered database should accept inserts", insertedId > 0L)
        val accounts = recoveredDb.appDao().getAllAccountsFlow().first()
        assertTrue(accounts.any { it.name == "Recovered Line" })
    }

    @Test
    fun settingsPreferencesSelfHealsCorruptedTypesNaNAndOutOfRangeValues() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rawPrefs = app.getSharedPreferences("aerosip_settings_prefs", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()

        // Plant corrupted types, NaN/Infinity floats, out-of-range ints, invalid enums, and stale quota keys
        rawPrefs.edit()
            .putString("audio_gain", "not_a_float")
            .putInt("dark_theme_pref", 999)
            .putBoolean("video_fps", true)
            .putInt("conn_register_expires", -500)
            .putInt("dialplan_strip_digits", 42)
            .putString("call_dtmf_type", "INVALID_MODE")
            .putString("conn_stun_server", "   ")
            .putInt("quota_daily_net_probe_2020-01-01", 5)
            .putInt("quota_daily_net_probe_2026-12-12", -7)
            .commit()

        val settings = SettingsPreferences(app)
        assertEquals(2.5f, settings.audioGain, 0.001f)
        assertEquals("System", settings.darkThemePreference)
        assertEquals(30, settings.framerate)
        assertEquals(30, settings.refreshInterval)
        assertEquals(6, settings.dialplanStripDigits)
        assertEquals("RFC2833", settings.dtmfType)
        assertEquals("stun.l.google.com:19302", settings.stunServer)
        assertEquals(0, settings.getDailyQuotaUsage("net_probe", "2026-12-12"))

        // Non-finite floats must be rejected on write & read
        rawPrefs.edit().putFloat("audio_gain", Float.NaN).commit()
        assertEquals(2.5f, settings.audioGain, 0.001f)
        settings.audioGain = Float.POSITIVE_INFINITY
        assertEquals(2.5f, settings.audioGain, 0.001f)

        // Incrementing today's daily quota prunes old date keys
        assertEquals(1, settings.incrementDailyQuotaUsage("net_probe", "2026-12-12"))
        assertFalse(
            "Stale previous-day quota key should be pruned",
            rawPrefs.contains("quota_daily_net_probe_2020-01-01")
        )
    }

    @Test
    fun billingManagerSelfHealsCorruptPrefsAndRejectsExtremeTimestampsInConstantTime() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rawPrefs = app.getSharedPreferences("aerosip_billing_prefs", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()

        // Plant corrupted types into billing prefs
        rawPrefs.edit()
            .putInt("is_guest_mode", 123)
            .putBoolean("google_email", true)
            .putString("known_google_accounts", "not_a_set")
            .commit()

        val billing = BillingManager(app)
        assertFalse(billing.isGuestMode.value)
        assertNull(billing.googleEmail.value)
        assertFalse(billing.isPremium.value)

        // O(1) bounded computeValidity must reject ancient/corrupt/future timestamps immediately
        val nowMs = 1_750_000_000_000L
        assertEquals(0L to 0, BillingManager.computeValidity(BillingManager.SKU_MONTHLY, 1L, true, nowMs))
        assertEquals(0L to 0, BillingManager.computeValidity(BillingManager.SKU_ANNUAL, Long.MIN_VALUE, true, nowMs))
        assertEquals(
            0L to 0,
            BillingManager.computeValidity(BillingManager.SKU_MONTHLY, nowMs + 10L * BillingManager.MS_PER_DAY, true, nowMs)
        )
        assertEquals(0L to 0, BillingManager.computeValidity("invalid_sku", nowMs - 1000L, true, nowMs))

        // Valid auto-renewing subscription from 400 days ago advances cleanly in O(1)
        val (expiry, remainingDays) = BillingManager.computeValidity(
            productId = BillingManager.SKU_MONTHLY,
            purchaseTimeMs = nowMs - (400L * BillingManager.MS_PER_DAY),
            isAutoRenewing = true,
            nowMs = nowMs
        )
        assertTrue(expiry > nowMs)
        assertTrue(remainingDays in 1..BillingManager.MONTHLY_CYCLE_DAYS)

        billing.destroy()
    }

    @Test
    fun sipDiagnosticsLoggerIsThreadSafeUnderConcurrentLogging() {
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
    fun synthesizedWavRecordingWritesAtomicValidHeaderWithMatchingSampleRate() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recDir = File(app.filesDir, "recordings")
        recDir.mkdirs()
        val fileName = RecordingRetentionManager.buildRecordingFileName(
            quality = RecordingRetentionManager.QUALITY_STUDIO_HD_48K,
            timestampMs = 1_750_000_000_000L
        )
        val wavFile = File(recDir, fileName)
        wavFile.delete()

        SipWssDriver.writeSynthesizedWavRecording(wavFile.absolutePath, durationSeconds = 1)
        assertTrue("WAV file should exist", wavFile.exists())
        assertFalse("Temporary file should be cleaned up", File(recDir, "$fileName.tmp").exists())

        val header = wavFile.readBytes().copyOfRange(0, 44)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        val sampleRate = ByteBuffer.wrap(header, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(48000, sampleRate)
        wavFile.delete()
    }
}
