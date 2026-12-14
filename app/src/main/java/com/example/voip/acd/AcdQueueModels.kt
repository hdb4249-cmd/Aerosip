package com.example.voip.acd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AgentStatus(val displayName: String) {
    AVAILABLE("Available"),
    ON_CALL("On Call"),
    PAUSED("Paused"),
    WRAP_UP("Wrap-Up (ACW)"),
    LOGGED_OUT("Logged Out")
}

enum class PauseReason(val label: String) {
    BREAK("Short Break"),
    LUNCH("Lunch"),
    TRAINING("Training & Coaching"),
    MEETING("Team Meeting"),
    BACK_OFFICE("Back Office Work")
}

data class AcdCaller(
    val id: String,
    val callerNumber: String,
    val callerName: String,
    val queueName: String,
    val waitTimeSeconds: Int,
    val priority: Int = 1 // 1 = Normal, 2 = High, 3 = VIP
)

data class AcdQueue(
    val id: String,
    val name: String,
    val strategy: String = "roundrobin", // "ringall", "roundrobin", "leastrecent"
    val callersWaiting: Int = 0,
    val activeAgents: Int = 0,
    val avgWaitTimeSeconds: Int = 0,
    val serviceLevelPercent: Int = 95,
    val maxWaitTimeSeconds: Int = 120
)

data class CallCenterAgent(
    val agentId: String = "AGENT-101",
    val agentName: String = "Lead Agent (Alex)",
    val extension: String = "2001",
    val status: AgentStatus = AgentStatus.AVAILABLE,
    val pauseReason: PauseReason? = null,
    val callsHandledToday: Int = 14,
    val avgTalkTimeSeconds: Int = 185,
    val assignedQueues: List<String> = listOf("Technical Support", "VIP Priority Sales", "General Dispatch")
)

object AcdQueueManager {

    private val _agent = MutableStateFlow(CallCenterAgent())
    val agent: StateFlow<CallCenterAgent> = _agent.asStateFlow()

    private val _queues = MutableStateFlow(
        listOf(
            AcdQueue(
                id = "Q-TECH",
                name = "Technical Support",
                strategy = "leastrecent",
                callersWaiting = 2,
                activeAgents = 4,
                avgWaitTimeSeconds = 34,
                serviceLevelPercent = 94
            ),
            AcdQueue(
                id = "Q-VIP",
                name = "VIP Priority Sales",
                strategy = "ringall",
                callersWaiting = 1,
                activeAgents = 3,
                avgWaitTimeSeconds = 12,
                serviceLevelPercent = 98
            ),
            AcdQueue(
                id = "Q-GEN",
                name = "General Dispatch",
                strategy = "roundrobin",
                callersWaiting = 3,
                activeAgents = 5,
                avgWaitTimeSeconds = 48,
                serviceLevelPercent = 89
            )
        )
    )
    val queues: StateFlow<List<AcdQueue>> = _queues.asStateFlow()

    private val _waitingCallers = MutableStateFlow(
        listOf(
            AcdCaller(id = "C-101", callerNumber = "+1 (555) 234-5678", callerName = "Enterprise Global (Austin)", queueName = "VIP Priority Sales", waitTimeSeconds = 18, priority = 3),
            AcdCaller(id = "C-102", callerNumber = "+1 (555) 876-5432", callerName = "Acme Corp Network Ops", queueName = "Technical Support", waitTimeSeconds = 42, priority = 2),
            AcdCaller(id = "C-103", callerNumber = "+1 (555) 345-6789", callerName = "Pacific Cloud Systems", queueName = "Technical Support", waitTimeSeconds = 25, priority = 1),
            AcdCaller(id = "C-104", callerNumber = "+1 (555) 901-2345", callerName = "Direct Inward Caller", queueName = "General Dispatch", waitTimeSeconds = 55, priority = 1)
        )
    )
    val waitingCallers: StateFlow<List<AcdCaller>> = _waitingCallers.asStateFlow()

    fun setAgentStatus(newStatus: AgentStatus, reason: PauseReason? = null) {
        _agent.value = _agent.value.copy(
            status = newStatus,
            pauseReason = if (newStatus == AgentStatus.PAUSED) reason ?: PauseReason.BREAK else null
        )
    }

    fun answerNextQueueCaller(callerId: String): AcdCaller? {
        val caller = _waitingCallers.value.find { it.id == callerId }
        if (caller != null) {
            _waitingCallers.value = _waitingCallers.value.filter { it.id != callerId }
            _agent.value = _agent.value.copy(
                status = AgentStatus.ON_CALL,
                callsHandledToday = _agent.value.callsHandledToday + 1
            )
        }
        return caller
    }

    fun completeCall() {
        _agent.value = _agent.value.copy(status = AgentStatus.WRAP_UP)
    }

    fun finishWrapUp() {
        _agent.value = _agent.value.copy(status = AgentStatus.AVAILABLE)
    }

    fun simulateIncomingQueueCaller(
        name: String = "Enterprise Global Corp",
        number: String = "+1 (555) 432-8765",
        queue: String = "VIP Priority Sales",
        priority: Int = 3
    ) {
        val newCaller = AcdCaller(
            id = "C-${(100..999).random()}",
            callerNumber = number,
            callerName = name,
            queueName = queue,
            waitTimeSeconds = (2..15).random(),
            priority = priority
        )
        val current = _waitingCallers.value.toMutableList()
        current.add(0, newCaller)
        _waitingCallers.value = current
    }
}
