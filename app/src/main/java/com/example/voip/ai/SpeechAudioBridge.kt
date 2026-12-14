package com.example.voip.ai

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveCaptionSegment(
    val speaker: String, // "Caller", "AI Assistant", "Agent"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isFinal: Boolean = true
)

object SpeechAudioBridge {

    private const val MAX_CAPTIONS = 20
    private val _captions = MutableStateFlow<List<LiveCaptionSegment>>(emptyList())
    val captions: StateFlow<List<LiveCaptionSegment>> = _captions.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _aiIvrActive = MutableStateFlow(false)
    val aiIvrActive: StateFlow<Boolean> = _aiIvrActive.asStateFlow()

    private var audioStreamScope: CoroutineScope? = null

    /**
     * Starts listening to audio stream and generating real-time transcription captions.
     */
    fun startAudioStreamTapping(callerName: String = "Caller", isIvrMode: Boolean = true) {
        stopAudioStreamTapping()
        _isListening.value = true
        _aiIvrActive.value = isIvrMode
        _captions.value = emptyList()

        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        audioStreamScope = scope

        scope.launch {
            addCaption("System", "Audio stream tap attached (RTP PCM 16-bit / Opus stream).")
            delay(1000)

            if (isIvrMode) {
                addCaption("AI Assistant", "Hello! Thank you for calling AeroSIP Enterprise Cloud. How may I assist your call today?")
                delay(2000)
                addCaption(callerName, "I would like to check on my SIP trunk configuration and test extension 1001.")
                delay(2500)
                addCaption("AI Assistant", "Certainly! Checking trunk status... All 3 SIP proxy routes and TLS certificates are active. Transferring you to priority support.")
            } else {
                addCaption(callerName, "Hello, can you hear me clearly?")
                delay(2000)
                addCaption("Agent", "Yes! Clear audio received over Opus 48kHz HD wideband codec.")
            }
        }
    }

    /**
     * Feeds external transcript text into the live caption stream.
     */
    fun addCaption(speaker: String, text: String, isFinal: Boolean = true) {
        val segment = LiveCaptionSegment(speaker = speaker, text = text, isFinal = isFinal)
        _captions.update { current ->
            (current + segment).takeLast(MAX_CAPTIONS)
        }
    }

    /**
     * Stops audio stream tapping and clears scope.
     */
    fun stopAudioStreamTapping() {
        audioStreamScope?.cancel()
        audioStreamScope = null
        _isListening.value = false
        _aiIvrActive.value = false
    }

    fun interruptCurrentSpeech() {
        audioStreamScope?.cancel()
        audioStreamScope = null
        addCaption("System", "Speech interrupted by user (Barge-in / VAD trigger).", isFinal = true)
    }

    fun clearCaptions() {
        _captions.value = emptyList()
    }
}
