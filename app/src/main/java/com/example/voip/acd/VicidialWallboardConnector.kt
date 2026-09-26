package com.example.voip.acd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VicidialCampaignStats(
    val campaignId: String = "CAMP_AERO_01",
    val campaignName: String = "Inbound Telecom VIP",
    val callsTotal: Int = 184,
    val callsAnswered: Int = 173,
    val callsDropped: Int = 4,
    val dropRatePct: Float = 2.1f,
    val agentsLoggedIn: Int = 12,
    val agentsInCall: Int = 8,
    val agentsWaiting: Int = 3,
    val agentsPaused: Int = 1,
    val dialLevel: Float = 1.8f
)

data class OpenAcdQueueRouting(
    val skillGroup: String = "VoIP_Tier2_Engineers",
    val routingAlgorithm: String = "Longest_Idle_Agent",
    val overflowTimeoutSec: Int = 45,
    val overflowAction: String = "Transfer_to_Voicemail_IVR"
)

object VicidialWallboardConnector {

    private val _campaignStats = MutableStateFlow(VicidialCampaignStats())
    val campaignStats: StateFlow<VicidialCampaignStats> = _campaignStats.asStateFlow()

    private val _openAcdRouting = MutableStateFlow(
        listOf(
            OpenAcdQueueRouting("VoIP_Tier1_Support", "Round_Robin", 30, "Queue_Tier2"),
            OpenAcdQueueRouting("VoIP_Tier2_Engineers", "Longest_Idle_Agent", 45, "Supervisor_Escalation"),
            OpenAcdQueueRouting("Billing_And_Accounts", "Ring_All", 20, "Voicemail")
        )
    )
    val openAcdRouting: StateFlow<List<OpenAcdQueueRouting>> = _openAcdRouting.asStateFlow()

    fun updateStats(stats: VicidialCampaignStats) {
        _campaignStats.value = stats
    }
}
