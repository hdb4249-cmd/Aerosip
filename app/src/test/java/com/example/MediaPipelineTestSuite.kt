package com.example

import com.example.voip.SipDiagnosticsLogger
import com.example.voip.test.TestDomain
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class MediaPipelineTestSuite {

    @Before
    fun setUp() {
        SipDiagnosticsLogger.clear()
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testOpusHdCodecConfiguration() = runBlocking {
        VoipTestRunner.runSingleTest("MEDIA-01-OPUS-HD")
        val res = VoipTestRunner.testResults.value["MEDIA-01-OPUS-HD"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Opus payload 111 verified", res?.capturedPackets?.any { it.contains("111 opus/48000/2") } == true)
    }

    @Test
    fun testPcmuG711uPayload() = runBlocking {
        VoipTestRunner.runSingleTest("MEDIA-02-PCMU-G711U")
        val res = VoipTestRunner.testResults.value["MEDIA-02-PCMU-G711U"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("PCMU payload 0 verified", res?.capturedPackets?.any { it.contains("0 PCMU/8000") } == true)
    }

    @Test
    fun testPcmaG711aPayload() = runBlocking {
        VoipTestRunner.runSingleTest("MEDIA-03-PCMA-G711A")
        val res = VoipTestRunner.testResults.value["MEDIA-03-PCMA-G711A"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("PCMA payload 8 verified", res?.capturedPackets?.any { it.contains("8 PCMA/8000") } == true)
    }

    @Test
    fun testCodecOfferAnswerNegotiation() = runBlocking {
        VoipTestRunner.runSingleTest("MEDIA-04-CODEC-NEGOTIATION")
        val res = VoipTestRunner.testResults.value["MEDIA-04-CODEC-NEGOTIATION"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Opus selected as top priority answer", res?.capturedPackets?.any { it.contains("111 (Opus)") } == true)
    }

    @Test
    fun testExecuteFullMediaDomain() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.MEDIA)
        val results = VoipTestRunner.testResults.value
        val mediaTests = VoipTestRunner.getTestCasesByDomain(TestDomain.MEDIA)
        assertEquals(4, mediaTests.size)
        for (t in mediaTests) {
            assertEquals("Test ${t.id} must pass", com.example.voip.test.TestStatus.PASSED, results[t.id]?.status)
        }
    }
}
