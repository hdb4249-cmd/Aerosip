package com.example

import com.example.voip.ai.AiAgentConfig
import com.example.voip.ai.AiVoiceAgentEngine
import com.example.voip.ai.AiVoiceEngineType
import com.example.voip.ai.SpeechAudioBridge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AiVoiceAgentEngineTest {

    @Before
    fun setUp() {
        SpeechAudioBridge.clearCaptions()
        AiVoiceAgentEngine.updateConfig(AiAgentConfig())
    }

    @Test
    fun testEngineConfigUpdates() {
        val newCfg = AiAgentConfig(
            engineType = AiVoiceEngineType.VOCODE_CORE,
            agentName = "Enterprise Telecom Assistant",
            modelName = "gemini-2.0-flash",
            sttProvider = "Deepgram Nova-2",
            ttsProvider = "Cartesia Sonic"
        )
        AiVoiceAgentEngine.updateConfig(newCfg)

        assertEquals(AiVoiceEngineType.VOCODE_CORE, AiVoiceAgentEngine.config.value.engineType)
        assertEquals("Enterprise Telecom Assistant", AiVoiceAgentEngine.config.value.agentName)
        assertEquals("Deepgram Nova-2", AiVoiceAgentEngine.config.value.sttProvider)
    }

    @Test
    fun testSimulateVoiceTurnBalance() = runBlocking {
        val reply = AiVoiceAgentEngine.simulateVoiceTurn("What is my current SIP trunk balance?")
        assertTrue("Reply should contain balance information", reply.contains("balance", ignoreCase = true) || reply.contains("$"))

        val captions = SpeechAudioBridge.captions.value
        assertTrue("Captions must include caller and assistant", captions.size >= 2)
        assertEquals("Caller", captions[0].speaker)
        assertEquals("AI Assistant", captions[1].speaker)

        val metrics = AiVoiceAgentEngine.pipelineMetrics.value
        assertEquals("Must report 4 pipeline stages", 4, metrics.size)
        assertTrue("Total latency should be non-zero", metrics.sumOf { it.latencyMs } > 0)
    }

    @Test
    fun testSimulateVoiceTurnSupportTransfer() = runBlocking {
        val reply = AiVoiceAgentEngine.simulateVoiceTurn("Please transfer my call to a support agent")
        assertTrue("Reply should mention routing or queue", reply.contains("queue", ignoreCase = true) || reply.contains("OpenACD", ignoreCase = true))
    }

    @Test
    fun testEngineSampleJsonSchemas() {
        val pipecatJson = AiVoiceAgentEngine.getSamplePipecatJson()
        assertTrue("Pipecat JSON must define pipeline array", pipecatJson.contains("\"pipeline\""))
        assertTrue("Pipecat JSON must contain DeepgramSTT", pipecatJson.contains("DeepgramSTT"))

        val vocodeJson = AiVoiceAgentEngine.getSampleVocodeConfig()
        assertTrue("Vocode JSON must define agent", vocodeJson.contains("\"agent\""))
        assertTrue("Vocode JSON must define transfer action", vocodeJson.contains("transfer_call_to_queue"))

        val bolnaJson = AiVoiceAgentEngine.getSampleBolnaConfig()
        assertTrue("Bolna JSON must contain agent_name", bolnaJson.contains("agent_name"))
    }
}
