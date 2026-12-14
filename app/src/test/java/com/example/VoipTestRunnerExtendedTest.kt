package com.example

import com.example.voip.test.TestDomain
import com.example.voip.test.TestStatus
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class VoipTestRunnerExtendedTest {

    @Before
    fun setUp() {
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testAllTestDomainsConfigured() {
        val allDomains = TestDomain.values()
        assertEquals(9, allDomains.size)

        for (domain in allDomains) {
            val domainTests = VoipTestRunner.getTestCasesByDomain(domain)
            assertTrue("Domain ${domain.name} should have test cases", domainTests.isNotEmpty())
        }

        assertEquals(34, VoipTestRunner.allTestCases.size)
    }

    @Test
    fun testExecutePbxParserDomainTests() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.PBX_PARSER)

        val results = VoipTestRunner.testResults.value
        val pbxTests = VoipTestRunner.getTestCasesByDomain(TestDomain.PBX_PARSER)

        for (t in pbxTests) {
            val res = results[t.id]
            assertNotNull("Result for ${t.id} must exist", res)
            assertEquals("Test ${t.id} should pass", TestStatus.PASSED, res?.status)
            assertTrue("Assertion summary should not be empty", res?.assertionSummary?.isNotBlank() == true)
        }
    }

    @Test
    fun testExecuteWebRtcDomainTests() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.WEBRTC_WSS)

        val results = VoipTestRunner.testResults.value
        val webrtcTests = VoipTestRunner.getTestCasesByDomain(TestDomain.WEBRTC_WSS)

        for (t in webrtcTests) {
            val res = results[t.id]
            assertNotNull("Result for ${t.id} must exist", res)
            assertEquals("Test ${t.id} should pass", TestStatus.PASSED, res?.status)
        }
    }

    @Test
    fun testExecuteAiVoiceDomainTests() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.AI_VOICE)

        val results = VoipTestRunner.testResults.value
        val aiTests = VoipTestRunner.getTestCasesByDomain(TestDomain.AI_VOICE)

        for (t in aiTests) {
            val res = results[t.id]
            assertNotNull("Result for ${t.id} must exist", res)
            assertEquals("Test ${t.id} should pass", TestStatus.PASSED, res?.status)
        }
    }

    @Test
    fun testExecuteCallCenterDomainTests() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.CALL_CENTER)

        val results = VoipTestRunner.testResults.value
        val callCenterTests = VoipTestRunner.getTestCasesByDomain(TestDomain.CALL_CENTER)

        for (t in callCenterTests) {
            val res = results[t.id]
            assertNotNull("Result for ${t.id} must exist", res)
            assertEquals("Test ${t.id} should pass", TestStatus.PASSED, res?.status)
        }
    }

    @Test
    fun testReportGeneration() = runBlocking {
        VoipTestRunner.runSingleTest("PBX-04-ASTERISK-PJSIP")
        val report = VoipTestRunner.generateReportText()

        assertTrue("Report must contain header", report.contains("AeroSIP Telephony & Protocol Verification Test Report"))
        assertTrue("Report must contain PBX Repos domain", report.contains("PBX REPOS"))
        assertTrue("Report must record PBX-04 result", report.contains("PBX-04-ASTERISK-PJSIP"))
    }
}
