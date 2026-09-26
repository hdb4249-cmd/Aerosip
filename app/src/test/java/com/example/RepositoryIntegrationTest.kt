package com.example

import com.example.voip.acd.VicidialCampaignStats
import com.example.voip.acd.VicidialWallboardConnector
import com.example.voip.ai.AiAgentConfig
import com.example.voip.ai.AiVoiceAgentEngine
import com.example.voip.ai.AiVoiceEngineType
import com.example.voip.pbx.PbxConfigParser
import com.example.voip.webrtc.WebRtcBackendType
import com.example.voip.webrtc.WebRtcGatewayConnector
import com.example.voip.webrtc.WebRtcSessionConfig
import org.junit.Assert.*
import org.junit.Test

class RepositoryIntegrationTest {

    @Test
    fun testFusionPbxXmlIngestion() {
        val sampleXml = PbxConfigParser.getSampleFusionPbxXml()
        val result = PbxConfigParser.parseFusionPbxXml(sampleXml, "tenant1.fusionpbx.cloud")

        assertEquals("FusionPBX Multi-Tenant", result.pbxType)
        assertEquals("tenant1.fusionpbx.cloud", result.domainName)
        assertEquals(2, result.accounts.size)

        val ext100 = result.accounts.find { it.username == "100" }
        assertNotNull(ext100)
        assertEquals("Tenant1Pass100!", ext100?.password)
        assertTrue(ext100?.displayName?.contains("Tenant 1 Reception") == true)
        assertEquals("tenant1.fusionpbx.cloud", ext100?.domain)

        val ext101 = result.accounts.find { it.username == "101" }
        assertNotNull(ext101)
        assertEquals("Tenant1Pass101!", ext101?.password)
    }

    @Test
    fun testWebRtcGatewayConnectorJanusAndLiveKit() {
        WebRtcGatewayConnector.updateConfig(
            WebRtcSessionConfig(
                backend = WebRtcBackendType.JANUS_GATEWAY,
                serverUrl = "wss://janus.test.local/ws"
            )
        )

        var connectSuccess = false
        WebRtcGatewayConnector.connectSession { success, _ ->
            connectSuccess = success
        }

        assertTrue("Janus connection should succeed", connectSuccess)
        assertTrue(WebRtcGatewayConnector.isConnected.value)
        assertTrue(WebRtcGatewayConnector.events.value.any { it.type == "JANUS_ATTACH" })

        WebRtcGatewayConnector.disconnectSession()
        assertFalse(WebRtcGatewayConnector.isConnected.value)
    }

    @Test
    fun testAiVoiceAgentEngineConfigs() {
        AiVoiceAgentEngine.updateConfig(
            AiAgentConfig(
                engineType = AiVoiceEngineType.PIPECAT_PIPELINE,
                agentName = "Test Pipecat Bot"
            )
        )

        val config = AiVoiceAgentEngine.config.value
        assertEquals(AiVoiceEngineType.PIPECAT_PIPELINE, config.engineType)
        assertEquals("Test Pipecat Bot", config.agentName)

        val pipecatJson = AiVoiceAgentEngine.getSamplePipecatJson()
        assertTrue(pipecatJson.contains("DeepgramSTT"))
        assertTrue(pipecatJson.contains("GeminiLLM"))
        assertTrue(pipecatJson.contains("CartesiaTTS"))
    }

    @Test
    fun testVicidialWallboardAndOpenAcdRules() {
        VicidialWallboardConnector.updateStats(
            VicidialCampaignStats(
                campaignId = "CAMP_TEST_99",
                dropRatePct = 1.5f,
                agentsLoggedIn = 20
            )
        )

        val stats = VicidialWallboardConnector.campaignStats.value
        assertEquals("CAMP_TEST_99", stats.campaignId)
        assertEquals(1.5f, stats.dropRatePct, 0.01f)
        assertEquals(20, stats.agentsLoggedIn)

        val rules = VicidialWallboardConnector.openAcdRouting.value
        assertTrue("OpenACD rules must not be empty", rules.isNotEmpty())
        assertEquals("VoIP_Tier1_Support", rules[0].skillGroup)
    }
}
