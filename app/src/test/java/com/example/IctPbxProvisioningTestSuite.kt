package com.example

import com.example.voip.ictpbx.IctPbxClient
import com.example.voip.ictpbx.IctPbxExtension
import com.example.voip.test.TestDomain
import com.example.voip.test.VoipTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class IctPbxProvisioningTestSuite {

    @Before
    fun setUp() {
        VoipTestRunner.resetAllTests()
    }

    @Test
    fun testIctPbxTokenDiscovery() = runBlocking {
        VoipTestRunner.runSingleTest("PBX-01-ICTPBX-TOKEN-SYNC")
        val res = VoipTestRunner.testResults.value["PBX-01-ICTPBX-TOKEN-SYNC"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Contains extension 101", res?.capturedPackets?.any { it.contains("Extension: 101") } == true)
        assertTrue("Contains domain demo.ictpbx.org", res?.capturedPackets?.any { it.contains("Domain: demo.ictpbx.org") } == true)
    }

    @Test
    fun testIctCoreBasicAuthDiscovery() = runBlocking {
        VoipTestRunner.runSingleTest("PBX-02-ICTCORE-BASIC-AUTH")
        val res = VoipTestRunner.testResults.value["PBX-02-ICTCORE-BASIC-AUTH"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("Contains extension 202", res?.capturedPackets?.any { it.contains("Extension: 202") } == true)
        assertTrue("Port must be 5061 for TLS", res?.capturedPackets?.any { it.contains("TLS Port: 5061") } == true)
    }

    @Test
    fun testSipbxgoDialplanMapping() = runBlocking {
        VoipTestRunner.runSingleTest("PBX-03-SIPBXGO-DIALPLAN")
        val res = VoipTestRunner.testResults.value["PBX-03-SIPBXGO-DIALPLAN"]
        assertNotNull(res)
        assertEquals(com.example.voip.test.TestStatus.PASSED, res?.status)
        assertTrue("PBX system identified as SIPBXGO", res?.capturedPackets?.any { it.contains("PBX System: SIPBXGO") } == true)
    }

    @Test
    fun testClientExtensionConversionModel() {
        val client = IctPbxClient()
        val ext = IctPbxExtension(
            extension = "999",
            username = "999",
            secret = "SuperSecret999",
            domain = "pbx.sipbxgo.io",
            port = "5060",
            transport = "UDP",
            callerId = "Operator 999",
            context = "internal"
        )
        val account = client.toSipAccount(ext, isPrimary = true)
        assertEquals("Operator 999", account.name)
        assertEquals("999", account.username)
        assertEquals("SuperSecret999", account.password)
        assertEquals("pbx.sipbxgo.io", account.domain)
        assertEquals("5060", account.port)
        assertEquals("UDP", account.transport)
        assertTrue("Should be primary", account.isPrimary)
    }

    @Test
    fun testExecuteFullPbxDomain() = runBlocking {
        VoipTestRunner.runDomainTests(TestDomain.PBX_PROVISIONING)
        val results = VoipTestRunner.testResults.value
        val pbxTests = VoipTestRunner.getTestCasesByDomain(TestDomain.PBX_PROVISIONING)
        assertEquals(3, pbxTests.size)
        for (t in pbxTests) {
            assertEquals("Test ${t.id} must pass", com.example.voip.test.TestStatus.PASSED, results[t.id]?.status)
        }
    }
}
