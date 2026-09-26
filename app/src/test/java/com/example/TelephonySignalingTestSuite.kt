package com.example

import com.example.voip.*
import com.example.voip.test.TestDomain
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class TelephonySignalingTestSuite {

    @Before
    fun setUp() {
        SipDiagnosticsLogger.clear()
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testOutboundInviteWithSdpOffer() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-01-OUTBOUND-INVITE")
        val res = VoipTestRunner.testResults.value["CALL-01-OUTBOUND-INVITE"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("INVITE must contain SDP", res?.capturedPackets?.any { it.contains("m=audio") } == true)
        assertTrue("INVITE must have Opus", res?.capturedPackets?.any { it.contains("rtpmap:111 opus") } == true)
    }

    @Test
    fun testInboundRingingAndStateTransition() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-02-INBOUND-RINGING")
        val res = VoipTestRunner.testResults.value["CALL-02-INBOUND-RINGING"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Must parse 180 Ringing", res?.capturedPackets?.any { it.contains("180 Ringing") } == true)
    }

    @Test
    fun testCallHoldAndResumeSdp() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-03-HOLD-RESUME")
        val res = VoipTestRunner.testResults.value["CALL-03-HOLD-RESUME"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Hold must include a=sendonly", res?.capturedPackets?.any { it.contains("a=sendonly") } == true)
    }

    @Test
    fun testBlindTransferReferRequest() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-04-TRANSFER-REFER")
        val res = VoipTestRunner.testResults.value["CALL-04-TRANSFER-REFER"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Must contain REFER", res?.capturedPackets?.any { it.contains("REFER") } == true)
        assertTrue("Must contain Refer-To", res?.capturedPackets?.any { it.contains("Refer-To: <sip:300@pbx.example.com>") } == true)
    }

    @Test
    fun testConferenceMixingBridge() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-05-CONF-MIXING")
        val res = VoipTestRunner.testResults.value["CALL-05-CONF-MIXING"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
    }

    @Test
    fun testDtmfRfc2833AndSipInfo() = runBlocking {
        VoipTestRunner.runSingleTest("CALL-06-DTMF-RFC2833")
        val rfc2833Res = VoipTestRunner.testResults.value["CALL-06-DTMF-RFC2833"]
        assertEquals(com.example.voip.test.TestStatus.PASSED, rfc2833Res?.status)
        assertTrue("Should produce digits 1, 2, 3", rfc2833Res?.capturedPackets?.any { it.contains("Digit '1'") } == true)

        VoipTestRunner.runSingleTest("CALL-07-DTMF-INFO")
        val infoRes = VoipTestRunner.testResults.value["CALL-07-DTMF-INFO"]
        assertEquals(com.example.voip.test.TestStatus.PASSED, infoRes?.status)
        assertTrue("Should produce INFO packet", infoRes?.capturedPackets?.any { it.contains("INFO") } == true)
        assertTrue("Content-Type must be application/dtmf-relay", infoRes?.capturedPackets?.any { it.contains("application/dtmf-relay") } == true)
    }

    @Test
    fun testExecuteFullTelephonyDomain() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.TELEPHONY)
        val results = VoipTestRunner.testResults.value
        val telephonyTests = VoipTestRunner.getTestCasesByDomain(TestDomain.TELEPHONY)
        assertEquals(7, telephonyTests.size)
        for (t in telephonyTests) {
            assertEquals("Test ${t.id} must pass", com.example.voip.test.TestStatus.PASSED, results[t.id]?.status)
        }
    }
}
