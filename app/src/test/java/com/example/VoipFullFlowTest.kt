package com.example

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.ActiveCall
import com.example.ui.MainViewModel
import com.example.ui.screens.CallOverlayScreen
import com.example.ui.screens.SlidingDialerSheet
import com.example.ui.theme.MyApplicationTheme
import com.example.voip.CallEndReason
import com.example.voip.CallLifecycleEvent
import com.example.voip.CallStateMachine
import com.example.voip.DialplanConfig
import com.example.voip.DialplanEngine
import com.example.voip.LinphoneProtocolDriver
import com.example.voip.ProtocolEngineFactory
import com.example.voip.SimulatedIax2Driver
import com.example.voip.SimulatedXmppDriver
import com.example.voip.SipWssDriver
import com.example.voip.VoipCallLifecycle
import com.example.voip.VoipForegroundService
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp", sdk = [36])
class VoipFullFlowTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewModelStores = mutableListOf<ViewModelStore>()

    private fun createManagedViewModel(app: Application): MainViewModel {
        val store = ViewModelStore()
        viewModelStores.add(store)
        return ViewModelProvider(
            store,
            ViewModelProvider.AndroidViewModelFactory(app)
        )[MainViewModel::class.java]
    }

    @After
    fun tearDownViewModels() {
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
    }

    @Test
    fun callStateMachine_fullOutgoingIncomingAndReconnectingTransitions() {
        val sm = CallStateMachine()
        assertEquals(VoipCallLifecycle.IDLE, sm.state)
        assertFalse(sm.isActiveCall)
        assertFalse(sm.isReconnecting)

        // Illegal transition from IDLE directly to MediaConnected
        assertFalse(sm.tryApply(CallLifecycleEvent.MediaConnected))
        assertEquals(VoipCallLifecycle.IDLE, sm.state)

        // Outgoing: IDLE -> CALLING -> RINGING -> IN_CALL
        assertTrue(sm.tryApply(CallLifecycleEvent.StartOutgoing))
        assertEquals(VoipCallLifecycle.CALLING, sm.state)
        assertTrue(sm.isActiveCall)

        assertTrue(sm.tryApply(CallLifecycleEvent.RemoteRinging))
        assertEquals(VoipCallLifecycle.RINGING, sm.state)

        assertTrue(sm.tryApply(CallLifecycleEvent.MediaConnected))
        assertEquals(VoipCallLifecycle.IN_CALL, sm.state)
        assertFalse(sm.isReconnecting)

        // Local network loss -> RECONNECTING_SELF -> LocalNetworkRestored -> IN_CALL
        assertTrue(sm.tryApply(CallLifecycleEvent.LocalNetworkLost))
        assertEquals(VoipCallLifecycle.RECONNECTING_SELF, sm.state)
        assertTrue(sm.isReconnecting)
        assertTrue(sm.isActiveCall)

        assertTrue(sm.tryApply(CallLifecycleEvent.LocalNetworkRestored))
        assertEquals(VoipCallLifecycle.IN_CALL, sm.state)
        assertFalse(sm.isReconnecting)

        // Peer connection interruption -> RECONNECTING_PEER -> PeerConnectionRestored -> IN_CALL
        assertTrue(sm.tryApply(CallLifecycleEvent.PeerConnectionInterrupted))
        assertEquals(VoipCallLifecycle.RECONNECTING_PEER, sm.state)
        assertTrue(sm.isReconnecting)

        assertTrue(sm.tryApply(CallLifecycleEvent.PeerConnectionRestored))
        assertEquals(VoipCallLifecycle.IN_CALL, sm.state)
        assertFalse(sm.isReconnecting)

        // End call & check reason
        assertTrue(sm.tryApply(CallLifecycleEvent.End(CallEndReason.LOCAL_HANGUP)))
        assertEquals(VoipCallLifecycle.ENDED, sm.state)
        assertEquals(CallEndReason.LOCAL_HANGUP, sm.lastEndReason)
        assertFalse(sm.isActiveCall)

        // Incoming flow from ENDED -> RINGING -> REJECTED
        assertTrue(sm.tryApply(CallLifecycleEvent.StartIncoming))
        assertEquals(VoipCallLifecycle.RINGING, sm.state)
        assertEquals(null, sm.lastEndReason)
        assertTrue(sm.tryApply(CallLifecycleEvent.End(CallEndReason.REJECTED)))
        assertEquals(VoipCallLifecycle.ENDED, sm.state)
        assertEquals(CallEndReason.REJECTED, sm.lastEndReason)

        // Reset restores IDLE cleanly
        sm.reset()
        assertEquals(VoipCallLifecycle.IDLE, sm.state)
        assertEquals(null, sm.lastEndReason)
    }

    @Test
    fun protocolFactoryAndDialplan_coverAllAccountAndTransportCombinations() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val udpDriver = ProtocolEngineFactory.createDriver("SIP (UDP/TCP)", "UDP", context)
        val tcpDriver = ProtocolEngineFactory.createDriver("SIP (UDP/TCP)", "TCP", context)
        val tlsDriver = ProtocolEngineFactory.createDriver("SIP (TLS)", "TLS", context)
        val wssDriver = ProtocolEngineFactory.createDriver("WSS (WebRTC/SIP-over-WS)", "WSS", context)
        val wsDriver = ProtocolEngineFactory.createDriver("SIP", "WS", context)
        val iaxDriver = ProtocolEngineFactory.createDriver("IAX2", "UDP", context)
        val xmppDriver = ProtocolEngineFactory.createDriver("XMPP", "TCP", context)

        assertTrue(udpDriver is LinphoneProtocolDriver)
        assertTrue(tcpDriver is LinphoneProtocolDriver)
        assertTrue(tlsDriver is LinphoneProtocolDriver)
        assertTrue(wssDriver is SipWssDriver)
        assertTrue(wsDriver is SipWssDriver)
        assertTrue(iaxDriver is SimulatedIax2Driver)
        assertTrue(xmppDriver is SimulatedXmppDriver)

        val dialConfig = DialplanConfig(countryCode = "1", normalizeFormatting = true)
        assertEquals(
            "sip:1002@pbx.example.com",
            DialplanEngine.buildTargetUri("1002", "pbx.example.com", "5060", "UDP", dialConfig)
        )
        assertEquals(
            "sip:1002@pbx.example.com:5080;transport=tcp",
            DialplanEngine.buildTargetUri("1002", "pbx.example.com", "5080", "TCP", dialConfig)
        )
        assertEquals(
            "sips:1002@pbx.example.com;transport=tls",
            DialplanEngine.buildTargetUri("1002", "pbx.example.com", "5061", "TLS", dialConfig)
        )
        assertEquals(
            "sip:+14155551234@edge.example.com;transport=wss",
            DialplanEngine.buildTargetUri("(415) 555-1234", "edge.example.com", "443", "WSS", dialConfig)
        )
        assertEquals(
            "sip:*43@pbx.example.com",
            DialplanEngine.buildTargetUri("*43", "pbx.example.com", "5060", "UDP", dialConfig)
        )
    }

    @Test
    fun sipWssDriver_parsesHeadersAndComputesDigestHeader() {
        val sampleResponse = """
            SIP/2.0 401 Unauthorized
            Via: SIP/2.0/WSS client.invalid;branch=z9hG4bK-1234
            From: <sip:1001@pbx.example.com>;tag=local1
            To: <sip:1002@pbx.example.com>;tag=remote99
            Call-ID: wss-call-42@pbx.example.com
            CSeq: 2 INVITE
            WWW-Authenticate: Digest realm="pbx.example.com", nonce="abc123nonce", algorithm=MD5
            Content-Length: 0
        """.trimIndent()

        assertEquals(
            "wss-call-42@pbx.example.com",
            SipWssDriver.extractHeader(sampleResponse, "Call-ID")
        )
        assertEquals("pbx.example.com", SipWssDriver.extractParam(sampleResponse, "realm"))
        assertEquals("abc123nonce", SipWssDriver.extractParam(sampleResponse, "nonce"))
        val toHeader = SipWssDriver.extractHeader(sampleResponse, "To").orEmpty()
        assertEquals("remote99", SipWssDriver.extractHeaderParam(toHeader, "tag"))

        val auth = SipWssDriver.computeDigestHeader(
            headerName = "Authorization",
            method = "INVITE",
            username = "1001",
            realm = "pbx.example.com",
            password = "secret",
            nonce = "abc123nonce",
            uri = "sip:1002@pbx.example.com"
        )
        assertTrue(auth.startsWith("Authorization: Digest "))
        assertTrue(auth.contains("username=\"1001\""))
        assertTrue(auth.contains("nonce=\"abc123nonce\""))
        assertTrue(auth.contains("response=\""))
    }

    @Test
    fun voipForegroundService_managesBackgroundKeepAliveAndVideoCallNotifications() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotifManager = shadowOf(notifManager)

        val controller = Robolectric.buildService(VoipForegroundService::class.java).create()
        val service = controller.get()

        // 1. Start keep-alive background service
        val keepAliveIntent = Intent(context, VoipForegroundService::class.java).apply {
            action = VoipForegroundService.ACTION_START_KEEPALIVE
            putExtra(VoipForegroundService.EXTRA_REGISTERED_COUNT, 2)
            putExtra(VoipForegroundService.EXTRA_ACCOUNT_NAME, "1001@pbx.example.com")
        }
        service.onStartCommand(keepAliveIntent, 0, 1)
        assertTrue(VoipForegroundService.isServiceActive)
        val keepAliveNotif = shadowNotifManager.getNotification(VoipForegroundService.NOTIFICATION_ID_KEEPALIVE)
        assertNotNull(keepAliveNotif)
        assertEquals(
            "2 Active SIP Lines • Listening for background calls",
            keepAliveNotif.extras.getString(Notification.EXTRA_TEXT)
        )

        // 2. Incoming HD Video call notification with Answer/Decline actions
        val incomingVideoIntent = Intent(context, VoipForegroundService::class.java).apply {
            action = VoipForegroundService.ACTION_INCOMING_CALL
            putExtra(VoipForegroundService.EXTRA_CALLER_NAME, "Alice")
            putExtra(VoipForegroundService.EXTRA_CALLER_NUMBER, "1002")
            putExtra(VoipForegroundService.EXTRA_IS_VIDEO, true)
        }
        service.onStartCommand(incomingVideoIntent, 0, 2)
        val incomingNotif = shadowNotifManager.getNotification(VoipForegroundService.NOTIFICATION_ID_CALL)
        assertNotNull(incomingNotif)
        assertEquals("Alice", incomingNotif.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(incomingNotif.extras.getString(Notification.EXTRA_TEXT)?.contains("Incoming HD Video Call") == true)
        assertEquals(2, incomingNotif.actions?.size ?: 0)

        // 3. Notification action dispatch for Answer -> Hang Up
        val receivedActions = mutableListOf<String>()
        VoipForegroundService.onCallActionListener = { action -> receivedActions.add(action) }

        service.onStartCommand(Intent(context, VoipForegroundService::class.java).apply {
            action = VoipForegroundService.ACTION_ANSWER_CALL
        }, 0, 3)
        service.onStartCommand(Intent(context, VoipForegroundService::class.java).apply {
            action = VoipForegroundService.ACTION_END_CALL
        }, 0, 4)

        assertEquals(
            listOf(VoipForegroundService.ACTION_ANSWER_CALL, VoipForegroundService.ACTION_END_CALL),
            receivedActions
        )
        VoipForegroundService.onCallActionListener = null
        controller.destroy()
        assertFalse(VoipForegroundService.isServiceActive)
    }

    @Test
    fun callOverlayScreen_rendersIncomingVideoAndReconnectingState() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = createManagedViewModel(app)
        viewModel.activeCall = ActiveCall(
            state = "Incoming",
            number = "1002",
            callerName = "Alice Video",
            sipAccountName = "1001@pbx.example.com",
            isIncoming = true,
            isVideoCall = true,
            isReconnecting = true
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                CallOverlayScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("INCOMING HD VIDEO CALL").assertIsDisplayed()
        composeTestRule.onNodeWithText("RECONNECTING NETWORK...").assertIsDisplayed()
        composeTestRule.onNodeWithTag("answer_call_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reject_call_button").assertIsDisplayed()

        // Switch to Connected video call state and verify stage + controls render
        composeTestRule.runOnUiThread {
            viewModel.activeCall = viewModel.activeCall.copy(
                state = "Connected",
                isIncoming = false,
                isReconnecting = false,
                durationSeconds = 12
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("video_call_stage").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("local_video_pip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("end_call_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun slidingDialerSheet_togglesVoiceAndHdVideoCallModes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = createManagedViewModel(app)
        viewModel.videoEnabled = false
        viewModel.dialInput = "1002"

        composeTestRule.setContent {
            MyApplicationTheme {
                SlidingDialerSheet(
                    viewModel = viewModel,
                    isVisible = true,
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dial_mode_voice").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dial_mode_video").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("DIAL").performScrollTo().assertIsDisplayed()

        // Switch to HD Video mode
        composeTestRule.onNodeWithTag("dial_mode_video").performClick()
        composeTestRule.waitForIdle()

        assertTrue(viewModel.videoEnabled)
        composeTestRule.onNodeWithText("VIDEO CALL").assertIsDisplayed()

        // Switch back to Voice Call mode
        composeTestRule.onNodeWithTag("dial_mode_voice").performClick()
        composeTestRule.waitForIdle()

        assertFalse(viewModel.videoEnabled)
        composeTestRule.onNodeWithText("DIAL").assertIsDisplayed()
    }
}
