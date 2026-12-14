package com.example.voip.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiVoiceEngineType(val label: String) {
    PIPECAT_PIPELINE("Pipecat AI Pipeline"),
    VOCODE_CORE("Vocode Conversation Agent"),
    BOLNA_AI("Bolna Voice Agent Engine"),
    LIVEKIT_AGENTS("LiveKit Voice Agent Framework")
}

data class AiAgentConfig(
    val engineType: AiVoiceEngineType = AiVoiceEngineType.PIPECAT_PIPELINE,
    val agentName: String = "Enterprise AI Support Bot",
    val systemPrompt: String = "You are a friendly VoIP telecom technical assistant. Answer caller questions concisely.",
    val voiceId: String = "aura-asteria-en",
    val modelName: String = "gemini-2.0-flash",
    val sttProvider: String = "Deepgram / Whisper",
    val ttsProvider: String = "ElevenLabs / Cartesia",
    val endpointUrl: String = "wss://api.pipecat.cloud/v1/stream",
    val enableDtmfDetection: Boolean = true,
    val enableBargeIn: Boolean = true
)

data class PipelineStageMetric(
    val stageName: String,
    val latencyMs: Long,
    val status: String // "OK", "Processing", "Idle"
)

object AiVoiceAgentEngine {

    private val _config = MutableStateFlow(AiAgentConfig())
    val config: StateFlow<AiAgentConfig> = _config.asStateFlow()

    private val _pipelineMetrics = MutableStateFlow(
        listOf(
            PipelineStageMetric("STT Audio Capture (Deepgram)", 45, "OK"),
            PipelineStageMetric("LLM Generation (Gemini)", 180, "OK"),
            PipelineStageMetric("TTS Audio Synthesis (Cartesia)", 65, "OK"),
            PipelineStageMetric("WebRTC / RTP Packetizer", 12, "OK")
        )
    )
    val pipelineMetrics: StateFlow<List<PipelineStageMetric>> = _pipelineMetrics.asStateFlow()

    fun updateConfig(newConfig: AiAgentConfig) {
        _config.value = newConfig
    }

    suspend fun simulateVoiceTurn(userUtterance: String): String {
        val currentCfg = _config.value
        val sttLatency = (38L..52L).random()
        val llmLatency = (140L..210L).random()
        val ttsLatency = (50L..75L).random()
        val rtpLatency = (8L..15L).random()

        kotlinx.coroutines.delay(sttLatency)
        SpeechAudioBridge.addCaption("Caller", userUtterance)

        kotlinx.coroutines.delay(llmLatency)
        val responseText = when {
            userUtterance.contains("balance", ignoreCase = true) ->
                "Your SIP trunk balance is currently $148.50 with 1,240 prepaid international minutes."
            userUtterance.contains("trunk", ignoreCase = true) || userUtterance.contains("health", ignoreCase = true) ->
                "All 3 SIP gateway routes (Asterisk PJSIP, FreeSWITCH, Kamailio) are registered and reporting 0% packet loss."
            userUtterance.contains("tier", ignoreCase = true) || userUtterance.contains("support", ignoreCase = true) || userUtterance.contains("agent", ignoreCase = true) ->
                "Routing your call to OpenACD queue: VoIP_Tier2_Engineers with Longest_Idle_Agent strategy."
            else ->
                "Received your request via ${currentCfg.engineType.label}. Telephony audio bridge is clear and ready."
        }

        kotlinx.coroutines.delay(ttsLatency)
        SpeechAudioBridge.addCaption("AI Assistant", responseText)

        _pipelineMetrics.value = listOf(
            PipelineStageMetric("STT (${currentCfg.sttProvider})", sttLatency, "OK"),
            PipelineStageMetric("LLM (${currentCfg.modelName})", llmLatency, "OK"),
            PipelineStageMetric("TTS (${currentCfg.ttsProvider})", ttsLatency, "OK"),
            PipelineStageMetric("WebRTC / RTP Packetizer", rtpLatency, "OK")
        )

        return responseText
    }

    fun getSamplePipecatJson(): String {
        return """
            {
              "pipeline": [
                {"processor": "DailyWebRTCInput", "params": {"channels": 1, "sample_rate": 16000}},
                {"processor": "DeepgramSTT", "params": {"model": "nova-2", "language": "en"}},
                {"processor": "GeminiLLM", "params": {"model": "gemini-2.0-flash", "temperature": 0.7}},
                {"processor": "CartesiaTTS", "params": {"voice_id": "aura-asteria-en"}},
                {"processor": "DailyWebRTCOutput", "params": {"bitrate": 64000}}
              ],
              "features": {
                "barge_in": true,
                "vad_silence_timeout_ms": 300
              }
            }
        """.trimIndent()
    }

    fun getSampleVocodeConfig(): String {
        return """
            {
              "agent": {
                "type": "chat_agent",
                "prompt_preamble": "You are AeroSIP Telephony Virtual Agent.",
                "actions": [
                  {"type": "check_sip_trunk_status"},
                  {"type": "transfer_call_to_queue", "target_queue": "VIP Sales"}
                ]
              },
              "synthesizer": {
                "type": "elevenlabs",
                "voice_id": "21m00Tcm4TlvDq8ikWAM"
              },
              "transcriber": {
                "type": "deepgram",
                "model": "nova-2"
              }
            }
        """.trimIndent()
    }

    fun getSampleBolnaConfig(): String {
        return """
            {
              "agent_name": "AeroSIP Outbound Reminder Bot",
              "tasks": [
                {
                  "task_type": "conversation",
                  "tools_config": {
                    "input": {"provider": "twilio_websocket", "format": "mulaw_8k"},
                    "output": {"provider": "twilio_websocket", "format": "mulaw_8k"}
                  },
                  "assistant_prompt": "Confirm whether the client wants to renew their PBX trunk."
                }
              ]
            }
        """.trimIndent()
    }
}
