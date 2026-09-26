package com.example

import com.example.voip.pbx.PbxConfigParser
import org.junit.Assert.*
import org.junit.Test

class PbxConfigParserTest {

    @Test
    fun testParseAsteriskPjsipSampleConfig() {
        val sampleConfig = PbxConfigParser.getSampleAsteriskPjsipConfig()
        val result = PbxConfigParser.parseAsteriskPjsipConf(sampleConfig, defaultHost = "asterisk.company.com")

        assertEquals("Asterisk PJSIP", result.pbxType)
        assertEquals("asterisk.company.com", result.serverHost)
        assertTrue("Should parse at least 3 endpoints", result.accounts.size >= 3)

        val ep1001 = result.accounts.find { it.username == "1001" }
        assertNotNull("Endpoint 1001 must exist", ep1001)
        assertEquals("ExecutiveSecure1001!", ep1001?.password)
        assertEquals("UDP", ep1001?.transport)
        assertEquals("5060", ep1001?.port)
        assertTrue(ep1001?.name?.contains("CEO") == true || ep1001?.displayName?.contains("CEO") == true)

        val ep1002 = result.accounts.find { it.username == "1002" }
        assertNotNull("Endpoint 1002 must exist", ep1002)
        assertEquals("EngineerPass1002!", ep1002?.password)
        assertEquals("TLS", ep1002?.transport)
        assertEquals("5061", ep1002?.port)
    }

    @Test
    fun testParseFreeSwitchDirectoryXml() {
        val sampleXml = PbxConfigParser.getSampleFreeSwitchXml()
        val result = PbxConfigParser.parseFreeSwitchDirectoryXml(sampleXml, defaultHost = "fs.pbx.org")

        assertEquals("FreeSWITCH Sofia", result.pbxType)
        assertEquals("fs.pbx.org", result.serverHost)
        assertEquals(2, result.accounts.size)

        val user1000 = result.accounts.find { it.username == "1000" }
        assertNotNull(user1000)
        assertEquals("FreeSwitchPass1000!", user1000?.password)
        assertEquals("Support Lead 1000", user1000?.displayName)

        val user1001 = result.accounts.find { it.username == "1001" }
        assertNotNull(user1001)
        assertEquals("FreeSwitchPass1001!", user1001?.password)
        assertEquals("Operations Desk 1001", user1001?.displayName)
    }
}
