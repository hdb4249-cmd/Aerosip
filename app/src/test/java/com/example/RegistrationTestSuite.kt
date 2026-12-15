package com.example

import com.example.voip.*
import com.example.voip.test.TestDomain
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.security.MessageDigest

class RegistrationTestSuite {

    @Before
    fun setUp() {
        SipDiagnosticsLogger.clear()
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testUdpRegistrationDriverAndPacketLogging() = runBlocking {
        VoipTestRunner.runSingleTest("REG-01-UDP-MD5")
        val results = VoipTestRunner.testResults.value
        val res = results["REG-01-UDP-MD5"]
        assertNotNull("Result for REG-01-UDP-MD5 must exist", res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Packets should contain REGISTER", res?.capturedPackets?.any { it.contains("REGISTER") } == true)
        assertTrue("Packets should contain 401 challenge", res?.capturedPackets?.any { it.contains("401 Unauthorized") } == true)
        assertTrue("Packets should contain 200 OK", res?.capturedPackets?.any { it.contains("200 OK") } == true)
    }

    @Test
    fun testTcpRegistrationDriver() = runBlocking {
        VoipTestRunner.runSingleTest("REG-02-TCP-MD5")
        val results = VoipTestRunner.testResults.value
        val res = results["REG-02-TCP-MD5"]
        assertNotNull("Result for REG-02-TCP-MD5 must exist", res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Transport should specify TCP", res?.capturedPackets?.any { it.contains("transport=tcp") } == true)
    }

    @Test
    fun testTlsRegistrationDriver() = runBlocking {
        VoipTestRunner.runSingleTest("REG-03-TLS-AUTH")
        val results = VoipTestRunner.testResults.value
        val res = results["REG-03-TLS-AUTH"]
        assertNotNull("Result for REG-03-TLS-AUTH must exist", res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("URI scheme must be sips", res?.capturedPackets?.any { it.contains("sips:") } == true)
    }

    @Test
    fun testDigestAuthMd5Computation() = runBlocking {
        VoipTestRunner.runSingleTest("REG-04-AUTH-CHALLENGE")
        val results = VoipTestRunner.testResults.value
        val res = results["REG-04-AUTH-CHALLENGE"]
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)

        val username = "testuser"
        val realm = "pbx.aerosip.example"
        val password = "secretPassword"
        val ha1 = MessageDigest.getInstance("MD5")
            .digest("$username:$realm:$password".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertNotNull(ha1)
        assertEquals(32, ha1.length)
    }

    @Test
    fun testRegistrationExpiryAndAutoRefreshTiming() = runBlocking {
        VoipTestRunner.runSingleTest("REG-05-EXPIRY-REFRESH")
        val results = VoipTestRunner.testResults.value
        val res = results["REG-05-EXPIRY-REFRESH"]
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
    }

    @Test
    fun testExecuteFullRegistrationDomain() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.REGISTRATION)
        val results = VoipTestRunner.testResults.value
        val regTests = VoipTestRunner.getTestCasesByDomain(TestDomain.REGISTRATION)
        assertEquals(5, regTests.size)
        for (t in regTests) {
            assertEquals("Test ${t.id} must pass", com.example.voip.test.TestStatus.PASSED, results[t.id]?.status)
        }
    }
}
