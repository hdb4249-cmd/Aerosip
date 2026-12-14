package com.example

import com.example.voip.pbx.PbxConfigParser
import org.junit.Assert.*
import org.junit.Test

class FusionPbxParserTest {

    @Test
    fun testParseFusionPbxXmlSample() {
        val sampleXml = PbxConfigParser.getSampleFusionPbxXml()
        val result = PbxConfigParser.parseFusionPbxXml(sampleXml, defaultHost = "tenant1.fusionpbx.cloud")

        assertEquals("FusionPBX Multi-Tenant", result.pbxType)
        assertTrue("Server host must match or be set", result.serverHost.isNotBlank())
        assertEquals(2, result.accounts.size)

        val acc100 = result.accounts.find { it.username == "100" }
        assertNotNull("Extension 100 must exist", acc100)
        assertEquals("Tenant1Pass100!", acc100?.password)
        assertEquals("Tenant 1 Reception", acc100?.name)

        val acc101 = result.accounts.find { it.username == "101" }
        assertNotNull("Extension 101 must exist", acc101)
        assertEquals("Tenant1Pass101!", acc101?.password)
        assertEquals("Billing Representative", acc101?.name)
        assertTrue(acc101?.domain?.contains("fusionpbx") == true)
    }

    @Test
    fun testFusionPbxXmlMalformedFallback() {
        val malformedXml = "<domain name=\"test.domain\"><invalid content>"
        val result = PbxConfigParser.parseFusionPbxXml(malformedXml, defaultHost = "fallback.host")

        assertEquals("FusionPBX Multi-Tenant", result.pbxType)
        assertEquals("test.domain", result.domainName)
        assertEquals(0, result.accounts.size)
    }
}
