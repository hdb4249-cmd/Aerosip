package com.example

import com.example.voip.SipDiagnosticsLogger
import com.example.voip.test.TestDomain
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class NatTraversalTestSuite {

    @Before
    fun setUp() {
        SipDiagnosticsLogger.clear()
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testStunBindingAddressDiscovery() = runBlocking {
        VoipTestRunner.runSingleTest("NAT-01-STUN-BINDING")
        val res = VoipTestRunner.testResults.value["NAT-01-STUN-BINDING"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("STUN server must be mapped", res?.capturedPackets?.any { it.contains("stun.linphone.org") } == true)
        assertTrue("Reflexive address must be resolved", res?.capturedPackets?.any { it.contains("198.51.100.42") } == true)
    }

    @Test
    fun testIceCandidateGathering() = runBlocking {
        VoipTestRunner.runSingleTest("NAT-02-ICE-CANDIDATES")
        val res = VoipTestRunner.testResults.value["NAT-02-ICE-CANDIDATES"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Host candidate present", res?.capturedPackets?.any { it.contains("typ host") } == true)
        assertTrue("Srflx candidate present", res?.capturedPackets?.any { it.contains("typ srflx") } == true)
    }

    @Test
    fun testSymmetricNatKeepAliveInterval() = runBlocking {
        VoipTestRunner.runSingleTest("NAT-03-SYMMETRIC-KEEPALIVE")
        val res = VoipTestRunner.testResults.value["NAT-03-SYMMETRIC-KEEPALIVE"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Interval must be 20s", res?.capturedPackets?.any { it.contains("Interval: 20s") } == true)
    }

    @Test
    fun testExecuteFullNatDomain() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.NAT_TRAVERSAL)
        val results = VoipTestRunner.testResults.value
        val natTests = VoipTestRunner.getTestCasesByDomain(TestDomain.NAT_TRAVERSAL)
        assertEquals(3, natTests.size)
        for (t in natTests) {
            assertEquals("Test ${t.id} must pass", com.example.voip.test.TestStatus.PASSED, results[t.id]?.status)
        }
    }
}
