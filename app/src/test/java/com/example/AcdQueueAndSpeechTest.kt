package com.example

import com.example.voip.acd.*
import com.example.voip.ai.SpeechAudioBridge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AcdQueueAndSpeechTest {

    @Before
    fun setUp() {
        SpeechAudioBridge.clearCaptions()
        AcdQueueManager.setAgentStatus(AgentStatus.AVAILABLE)
    }

    @Test
    fun testAgentStatusTransitions() {
        assertEquals(AgentStatus.AVAILABLE, AcdQueueManager.agent.value.status)

        AcdQueueManager.setAgentStatus(AgentStatus.PAUSED, PauseReason.LUNCH)
        assertEquals(AgentStatus.PAUSED, AcdQueueManager.agent.value.status)
        assertEquals(PauseReason.LUNCH, AcdQueueManager.agent.value.pauseReason)

        AcdQueueManager.setAgentStatus(AgentStatus.AVAILABLE)
        assertEquals(AgentStatus.AVAILABLE, AcdQueueManager.agent.value.status)
        assertNull(AcdQueueManager.agent.value.pauseReason)
    }

    @Test
    fun testAnswerQueueCaller() {
        val callers = AcdQueueManager.waitingCallers.value
        assertTrue("Must have callers in queue", callers.isNotEmpty())
        val firstCaller = callers.first()

        val handledCountBefore = AcdQueueManager.agent.value.callsHandledToday
        val answered = AcdQueueManager.answerNextQueueCaller(firstCaller.id)

        assertNotNull(answered)
        assertEquals(firstCaller.id, answered?.id)
        assertEquals(AgentStatus.ON_CALL, AcdQueueManager.agent.value.status)
        assertEquals(handledCountBefore + 1, AcdQueueManager.agent.value.callsHandledToday)

        AcdQueueManager.completeCall()
        assertEquals(AgentStatus.WRAP_UP, AcdQueueManager.agent.value.status)

        AcdQueueManager.finishWrapUp()
        assertEquals(AgentStatus.AVAILABLE, AcdQueueManager.agent.value.status)
    }

    @Test
    fun testSpeechAudioBridgeCaptions() {
        SpeechAudioBridge.addCaption("Caller", "Testing voice clarity over Opus.")
        SpeechAudioBridge.addCaption("AI Assistant", "Acknowledged. Routing to support queue.")

        val caps = SpeechAudioBridge.captions.value
        assertEquals(2, caps.size)
        assertEquals("Caller", caps[0].speaker)
        assertTrue(caps[0].text.contains("Opus"))
        assertEquals("AI Assistant", caps[1].speaker)
    }

    @Test
    fun testSimulateIncomingQueueCaller() {
        val initialCount = AcdQueueManager.waitingCallers.value.size
        AcdQueueManager.simulateIncomingQueueCaller(
            name = "Test Enterprise Global",
            number = "+1 (555) 999-1111",
            queue = "VIP Priority Sales",
            priority = 3
        )
        val afterCount = AcdQueueManager.waitingCallers.value.size
        assertEquals(initialCount + 1, afterCount)
        val newestCaller = AcdQueueManager.waitingCallers.value.first()
        assertEquals("Test Enterprise Global", newestCaller.callerName)
        assertEquals(3, newestCaller.priority)
    }

    @Test
    fun testSpeechAudioBridgeBargeIn() {
        SpeechAudioBridge.startAudioStreamTapping("Caller", true)
        assertTrue(SpeechAudioBridge.isListening.value)
        
        SpeechAudioBridge.interruptCurrentSpeech()
        val caps = SpeechAudioBridge.captions.value
        assertTrue(caps.any { it.text.contains("Barge-in") })
    }
}
