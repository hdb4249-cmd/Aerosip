package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SettingsPreferences
import com.example.voip.DialplanConfig
import com.example.voip.DialplanEngine
import com.example.voip.VoipNetworkDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionReadinessUnitTest {

    @Test
    fun dialplanEngine_normalizesNationalAndInternationalNumbers() {
        val config = DialplanConfig(
            countryCode = "1",
            outboundPrefix = "",
            stripDigitsCount = 0,
            stripLeadingPlus = false,
            normalizeFormatting = true
        )

        assertEquals("+14155551234", DialplanEngine.normalizeNumber("(415) 555-1234", config))
        assertEquals("+442079460999", DialplanEngine.normalizeNumber("+44 20 7946 0999", config))
        // Preserve short extensions and PBX feature codes untouched
        assertEquals("101", DialplanEngine.normalizeNumber("101", config))
        assertEquals("*43", DialplanEngine.normalizeNumber("*43", config))
        assertEquals("alice@pbx.example.com", DialplanEngine.normalizeNumber(" alice @pbx.example.com", config))
    }

    @Test
    fun dialplanEngine_appliesStripAndOutboundPrefixAndBuildsSipsUri() {
        val config = DialplanConfig(
            countryCode = "",
            outboundPrefix = "9",
            stripDigitsCount = 1,
            stripLeadingPlus = true,
            normalizeFormatting = true
        )

        val uri = DialplanEngine.buildTargetUri(
            rawInput = "+1-800-555-0199",
            domain = "sip.company.com",
            port = "5061",
            transport = "TLS",
            config = config
        )

        assertEquals("sips:98005550199@sip.company.com;transport=tls", uri)
    }

    @Test
    fun dialplanEngine_buildsWssAndTcpUrisWithCustomPorts() {
        val wssUri = DialplanEngine.buildTargetUri(
            rawInput = "2001",
            domain = "edge.company.com",
            port = "8443",
            transport = "WSS"
        )
        assertEquals("sip:2001@edge.company.com:8443;transport=wss", wssUri)

        val tcpUri = DialplanEngine.buildTargetUri(
            rawInput = "sip:support@helpdesk.example.org",
            domain = "ignored.local",
            port = "5060",
            transport = "TCP"
        )
        assertEquals("sip:support@helpdesk.example.org", tcpUri)
    }

    @Test
    fun voipNetworkDiagnostics_buildsValidRfc5389StunBindingRequestAndDecodesXorMappedAddress() {
        val fixedTxId = ByteArray(12) { (it + 1).toByte() }
        val (packet, txId) = VoipNetworkDiagnostics.buildStunBindingRequest(fixedTxId)

        assertEquals(20, packet.size)
        assertEquals(0x00.toByte(), packet[0])
        assertEquals(0x01.toByte(), packet[1])
        assertEquals(0x21.toByte(), packet[4])
        assertEquals(0x12.toByte(), packet[5])
        assertEquals(0xA4.toByte(), packet[6])
        assertEquals(0x42.toByte(), packet[7])

        // Construct synthetic STUN Binding Success Response (0x0101) with XOR-MAPPED-ADDRESS (0x0020)
        // for 203.0.113.45:5060 XORed with magic cookie 0x2112A442
        val resp = ByteArray(32)
        resp[0] = 0x01
        resp[1] = 0x01
        resp[2] = 0x00
        resp[3] = 12 // attribute total length
        resp[4] = 0x21
        resp[5] = 0x12
        resp[6] = 0xA4.toByte()
        resp[7] = 0x42
        System.arraycopy(txId, 0, resp, 8, 12)

        // Attribute header: type=0x0020, length=8
        resp[20] = 0x00
        resp[21] = 0x20
        resp[22] = 0x00
        resp[23] = 0x08
        // Value: reserved=0x00, family=0x01 (IPv4)
        resp[24] = 0x00
        resp[25] = 0x01
        // Port 5060 (0x13C4) XOR 0x2112 = 0x32D6
        val xorPort = 5060 xor 0x2112
        resp[26] = ((xorPort ushr 8) and 0xFF).toByte()
        resp[27] = (xorPort and 0xFF).toByte()
        // IP 203.0.113.45 XOR 0x21.0x12.0xA4.0x42
        resp[28] = (203 xor 0x21).toByte()
        resp[29] = (0 xor 0x12).toByte()
        resp[30] = (113 xor 0xA4).toByte()
        resp[31] = (45 xor 0x42).toByte()

        val decoded = VoipNetworkDiagnostics.parseStunMappedAddress(resp, resp.size, txId)
        assertNotNull(decoded)
        assertEquals("203.0.113.45:5060", decoded)
    }

    @Test
    fun settingsPreferences_persistsDialplanSecurityAndCodecs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SettingsPreferences(context)

        prefs.stunServer = "stun.example.net:3478"
        prefs.dialplanCountryCode = "+44"
        prefs.dialplanOutboundPrefix = "0"
        prefs.dialplanStripDigits = 2
        prefs.dialplanStripLeadingPlus = true
        prefs.verifyTlsCertificates = false
        prefs.saveCodecStates(listOf("opus/48000" to true, "PCMU/8000" to false))

        val reloaded = SettingsPreferences(context)
        assertEquals("stun.example.net:3478", reloaded.stunServer)
        assertEquals("+44", reloaded.dialplanCountryCode)
        assertEquals("0", reloaded.dialplanOutboundPrefix)
        assertEquals(2, reloaded.dialplanStripDigits)
        assertTrue(reloaded.dialplanStripLeadingPlus)
        assertFalse(reloaded.verifyTlsCertificates)

        val codecs = reloaded.getCodecStates(listOf("opus/48000" to false, "PCMU/8000" to true))
        assertEquals(listOf("opus/48000" to true, "PCMU/8000" to false), codecs)
    }

    @Test
    fun telecomHelper_safelyHandlesCallsAndRegistrationWithoutThrowing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.voip.TelecomHelper.registerPhoneAccount(context)
        com.example.voip.TelecomHelper.startOutgoingCall(context, "sip:1002@pbx.example.com")
        com.example.voip.TelecomHelper.reportIncomingCall(context, "sip:1003@pbx.example.com")
    }

    @org.junit.After
    fun flushMainLooper() {
        val mainShadow = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        mainShadow.idle()
        mainShadow.idleFor(32, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    @Test
    fun mainViewModel_callWaitingDisabledRejectsSecondIncomingCallWhileConnected() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(
            store,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(app)
        )[com.example.ui.MainViewModel::class.java]
        try {
            vm.callWaiting = false
            vm.activeCall = com.example.ui.ActiveCall(
                state = "Connected",
                number = "1002",
                callerName = "Alice",
                sipAccountName = "1001@pbx.example.com"
            )

            val account = com.example.data.SipAccount(
                id = 99,
                name = "Primary",
                username = "1001",
                password = "secret",
                domain = "pbx.example.com",
                port = "5060",
                transport = "UDP",
                displayName = "1001",
                status = "Registered",
                isPrimary = true,
                isActiveRegistration = true
            )

            val method = com.example.ui.MainViewModel::class.java.getDeclaredMethod(
                "handleIncomingCall",
                com.example.voip.CallSession::class.java,
                String::class.java,
                String::class.java,
                com.example.data.SipAccount::class.java
            )
            method.isAccessible = true
            val secondSession = com.example.voip.SimulatedCallSession("incoming-second")
            method.invoke(vm, secondSession, "1009", "Second Caller", account)

            assertEquals("Connected", vm.activeCall.state)
            assertEquals("1002", vm.activeCall.number)
        } finally {
            store.clear()
        }
    }
}
