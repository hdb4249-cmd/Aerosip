package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.CallLog
import com.example.data.CallLogDao
import com.example.data.SettingsPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallLogRoomAndRingtoneTest {

    private lateinit var database: AppDatabase
    private lateinit var callLogDao: CallLogDao

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        callLogDao = database.callLogDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun callLogDao_insertsFiltersDeletesAndClearsCallLogs() = runBlocking {
        val incoming = CallLog(
            phoneNumber = "1001",
            contactName = "Alice",
            timestamp = 1000L,
            durationSeconds = 45,
            callType = "Incoming",
            accountLabel = "100@pbx.example.com"
        )
        val outgoing = CallLog(
            phoneNumber = "1002",
            contactName = "Bob",
            timestamp = 2000L,
            durationSeconds = 120,
            callType = "Outgoing",
            accountLabel = "100@pbx.example.com"
        )
        val missed = CallLog(
            phoneNumber = "1003",
            contactName = null,
            timestamp = 3000L,
            durationSeconds = 0,
            callType = "Missed",
            accountLabel = "101@pbx.example.com"
        )

        val id1 = callLogDao.insertCallLog(incoming).toInt()
        val id2 = callLogDao.insertCallLog(outgoing).toInt()
        val id3 = callLogDao.insertCallLog(missed).toInt()

        val all = callLogDao.getAllCallLogs().first()
        assertEquals(3, all.size)
        // Ordered descending by timestamp
        assertEquals("Missed", all[0].callType)
        assertEquals("Outgoing", all[1].callType)
        assertEquals("Incoming", all[2].callType)

        assertEquals(1, callLogDao.getCallLogsByType("Incoming").first().size)
        assertEquals(1, callLogDao.getCallLogsByType("Outgoing").first().size)
        assertEquals(1, callLogDao.getCallLogsByType("Missed").first().size)

        callLogDao.deleteCallLogById(id2)
        val afterDelete = callLogDao.getAllCallLogs().first()
        assertEquals(2, afterDelete.size)
        assertTrue(afterDelete.none { it.id == id2 })
        assertTrue(afterDelete.any { it.id == id1 && it.accountLabel == "100@pbx.example.com" })
        assertTrue(afterDelete.any { it.id == id3 })

        callLogDao.clearAllCallLogs()
        assertEquals(0, callLogDao.getAllCallLogs().first().size)
    }

    @Test
    fun settingsPreferences_persistsRingtoneNotificationModeAndOutboundAccount() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SettingsPreferences(context)

        prefs.ringtoneMode = "Custom"
        prefs.customRingtoneUri = "content://media/internal/audio/media/42"
        prefs.customRingtoneTitle = "Crystal Chime"
        prefs.callNotificationMode = "Vibrate Only"
        prefs.defaultOutboundAccountId = 7

        val reloaded = SettingsPreferences(context)
        assertEquals("Custom", reloaded.ringtoneMode)
        assertEquals("content://media/internal/audio/media/42", reloaded.customRingtoneUri)
        assertEquals("Crystal Chime", reloaded.customRingtoneTitle)
        assertEquals("Vibrate Only", reloaded.callNotificationMode)
        assertEquals(7, reloaded.defaultOutboundAccountId)
    }
}
