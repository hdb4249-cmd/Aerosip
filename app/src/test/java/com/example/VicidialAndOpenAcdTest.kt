package com.example

import com.example.voip.acd.OpenAcdQueueRouting
import com.example.voip.acd.VicidialCampaignStats
import com.example.voip.acd.VicidialWallboardConnector
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class VicidialAndOpenAcdTest {

    @Before
    fun setUp() {
        VicidialWallboardConnector.resetStats()
    }

    @Test
    fun testInitialStatsAndProperties() {
        val stats = VicidialWallboardConnector.campaignStats.value
        assertEquals("CAMP_AERO_01", stats.campaignId)
        assertTrue(stats.callsTotal > 0)
        assertTrue(stats.agentsLoggedIn > 0)
    }

    @Test
    fun testSimulateCallActivityAnswered() {
        val initialCalls = VicidialWallboardConnector.campaignStats.value.callsTotal
        val initialAnswered = VicidialWallboardConnector.campaignStats.value.callsAnswered

        VicidialWallboardConnector.simulateCallActivity(isAnswered = true)

        val updated = VicidialWallboardConnector.campaignStats.value
        assertEquals(initialCalls + 1, updated.callsTotal)
        assertEquals(initialAnswered + 1, updated.callsAnswered)
    }

    @Test
    fun testSimulateCallActivityDropped() {
        val initialCalls = VicidialWallboardConnector.campaignStats.value.callsTotal
        val initialDropped = VicidialWallboardConnector.campaignStats.value.callsDropped

        VicidialWallboardConnector.simulateCallActivity(isAnswered = false)

        val updated = VicidialWallboardConnector.campaignStats.value
        assertEquals(initialCalls + 1, updated.callsTotal)
        assertEquals(initialDropped + 1, updated.callsDropped)
        assertTrue("Drop rate must be positive", updated.dropRatePct > 0f)
    }

    @Test
    fun testAddOpenAcdRoutingRule() {
        val initialRules = VicidialWallboardConnector.openAcdRouting.value.size
        val newRule = OpenAcdQueueRouting(
            skillGroup = "Executive_Escalations",
            routingAlgorithm = "Skills_Weighted_Round_Robin",
            overflowTimeoutSec = 15,
            overflowAction = "Dispatch_To_Director"
        )
        VicidialWallboardConnector.addRoutingRule(newRule)

        val updatedRules = VicidialWallboardConnector.openAcdRouting.value
        assertEquals(initialRules + 1, updatedRules.size)
        assertTrue("Must contain new rule", updatedRules.any { it.skillGroup == "Executive_Escalations" })
    }
}
