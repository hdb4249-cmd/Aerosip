package com.example

import com.example.billing.BillingManager
import com.example.data.Contact
import com.example.voip.CallState
import com.example.voip.DialplanConfig
import com.example.voip.DialplanEngine
import com.example.voip.SimulatedCallSession
import com.example.voip.SipWssDriver
import com.example.voip.T9DialerMatcher
import com.example.voip.pbx.PbxConfigParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class T9DialerAndFlowImprovementsTest {

    private val sampleContacts = listOf(
        Contact(id = 1, name = "Alice Smith", phone = "1001", email = "alice@corp.io", isFavorite = false),
        Contact(id = 2, name = "Bob Marley", phone = "+1 (415) 555-0199", email = "bob@corp.io", isFavorite = true),
        Contact(id = 3, name = "Alice Support", phone = "2002", email = "support@corp.io", isFavorite = true),
        Contact(id = 4, name = "PBX NOC", phone = "9900", email = "noc@corp.io", isFavorite = false)
    )

    @Test
    fun t9Digits_convertsLettersToStandardKeypadDigits() {
        assertEquals("25423", T9DialerMatcher.toT9Digits("Alice"))
        assertEquals("729662", T9DialerMatcher.toT9Digits("PBX NOC"))
        assertEquals("+14155550199", T9DialerMatcher.normalizePhoneDigits("+1 (415) 555-0199"))
    }

    @Test
    fun t9Matcher_matchesNameByNumericKeypadSequence_andPrioritizesFavorites() {
        // "254" -> A(2) L(5) I(4) matches both Alice contacts, favorite first
        val matches = T9DialerMatcher.filterContacts(sampleContacts, "254")
        assertEquals(2, matches.size)
        assertEquals("Alice Support", matches[0].name)
        assertEquals("Alice Smith", matches[1].name)
    }

    @Test
    fun t9Matcher_matchesWordInitialAcronyms() {
        // "26" -> B(2) M(6) matches Bob Marley
        val matches = T9DialerMatcher.filterContacts(sampleContacts, "26")
        assertTrue(matches.any { it.name == "Bob Marley" })
    }

    @Test
    fun t9Matcher_matchesFormattedPhoneNumbersRegardlessOfPunctuation() {
        val matches = T9DialerMatcher.filterContacts(sampleContacts, "415555")
        assertEquals(1, matches.size)
        assertEquals("Bob Marley", matches[0].name)
    }

    @Test
    fun t9Matcher_returnsEmptyForBlankQuery() {
        assertTrue(T9DialerMatcher.filterContacts(sampleContacts, "   ").isEmpty())
        assertFalse(T9DialerMatcher.matches(sampleContacts.first(), ""))
    }

    @Test
    fun billingDefaults_exposeExpectedFallbackPricing() {
        assertEquals("$4.99/mo", BillingManager.DEFAULT_MONTHLY_PRICE)
        assertEquals("$39.99/yr", BillingManager.DEFAULT_ANNUAL_PRICE)
    }

    @Test
    fun dialplanEngine_stripsTelSchemeAndDeduplicatesExistingCountryCode() {
        val usConfig = DialplanConfig(
            countryCode = "+1",
            outboundPrefix = "",
            stripDigitsCount = 0,
            stripLeadingPlus = false,
            normalizeFormatting = true
        )

        // tel: URI is normalized into E.164 and builds valid sip:/sips: URI (never sip:tel:...)
        assertEquals("+14155550199", DialplanEngine.normalizeNumber("tel:(415) 555-0199;phone-context=us", usConfig))
        assertEquals(
            "sips:+14155550199@sip.company.com;transport=tls",
            DialplanEngine.buildTargetUri("tel:(415) 555-0199", "sip.company.com", "5061", "TLS", usConfig)
        )

        // 11-digit number already starting with country code '1' does not get double '+11...'
        assertEquals("+18005550199", DialplanEngine.normalizeNumber("1-800-555-0199", usConfig))
    }

    @Test
    fun pbxConfigParser_resolvesWssTransportAndCustomBindPortsAndSingleQuotedXml() {
        val customPjsip = """
            [transport-wss]
            type=transport
            protocol=wss ; WebSocket over TLS
            bind=0.0.0.0:9443

            [3005](endpoint-template)
            type=endpoint
            callerid="WebRTC Agent <3005>"
            transport=transport-wss ; inline comment
        """.trimIndent()

        val pjsipResult = PbxConfigParser.parseAsteriskPjsipConf(customPjsip, "webrtc.pbx.io")
        assertEquals(1, pjsipResult.accounts.size)
        val ep3005 = pjsipResult.accounts.first()
        assertEquals("3005", ep3005.username)
        assertEquals("WSS", ep3005.transport)
        assertEquals("9443", ep3005.port)
        assertEquals("WSS (WebRTC/SIP-over-WS)", ep3005.accountType)

        val fusionResult = PbxConfigParser.parseFusionPbxXml(
            PbxConfigParser.getSampleFusionPbxXml(),
            "tenant1.fusionpbx.cloud"
        )
        val ext100 = fusionResult.accounts.first { it.username == "100" }
        assertEquals("TLS", ext100.transport)
        assertEquals("5061", ext100.port)
        assertEquals("SIP (TLS)", ext100.accountType)

        val singleQuoteFsXml = """
            <include>
              <user id='2050'>
                <params>
                  <param name='password' value='SingleQuotePass!' />
                  <param name='sip-port' value='5080' />
                </params>
                <variables>
                  <variable name='effective_caller_id_name' value='NOC Desk 2050' />
                  <variable name='sip_transport' value='tcp' />
                </variables>
              </user>
            </include>
        """.trimIndent()
        val fsResult = PbxConfigParser.parseFreeSwitchDirectoryXml(singleQuoteFsXml, "fs.corp.local")
        assertEquals(1, fsResult.accounts.size)
        val fsUser = fsResult.accounts.first()
        assertEquals("2050", fsUser.username)
        assertEquals("SingleQuotePass!", fsUser.password)
        assertEquals("5080", fsUser.port)
        assertEquals("TCP", fsUser.transport)
    }

    @Test
    fun sipWssDriver_computesRfc2617QopAuthDigestAndWritesValidRiffWavRecordings() = runBlocking {
        val challenge = """
            SIP/2.0 401 Unauthorized
            WWW-Authenticate: Digest realm="kamailio.cloud", nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093", qop="auth,auth-int", algorithm=MD5
        """.trimIndent()

        assertEquals("auth,auth-int", SipWssDriver.extractParam(challenge, "qop"))

        val authHeader = SipWssDriver.computeDigestHeader(
            headerName = "Authorization",
            method = "REGISTER",
            username = "1001",
            realm = "kamailio.cloud",
            password = "secret",
            nonce = "dcd98b7102dd2f0e8b11d0f600bfb0c093",
            uri = "sip:kamailio.cloud",
            qop = "auth,auth-int",
            nc = "00000001",
            cnonce = "0a4f113b"
        )
        assertTrue(authHeader.contains("qop=auth"))
        assertTrue(authHeader.contains("nc=00000001"))
        assertTrue(authHeader.contains("cnonce=\"0a4f113b\""))

        val tempWav = File.createTempFile("rec_48k_test_", ".wav")
        try {
            val session = SimulatedCallSession(sessionId = "sim-rec-1", autoConnect = false)
            session.answer()
            assertEquals(CallState.CONNECTED, session.state.value)

            session.startRecording(tempWav.absolutePath)
            session.stopRecording()

            assertTrue("Recording file must exist and have PCM payload", tempWav.exists() && tempWav.length() > 44L)
            val headerBytes = tempWav.readBytes().take(12).toByteArray()
            assertEquals("RIFF", String(headerBytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(headerBytes, 8, 4, Charsets.US_ASCII))

            // Blind transfer transitions session to DISCONNECTED
            session.transfer("sip:300@kamailio.cloud")
            assertEquals(CallState.DISCONNECTED, session.state.value)
        } finally {
            tempWav.delete()
        }
    }
}
