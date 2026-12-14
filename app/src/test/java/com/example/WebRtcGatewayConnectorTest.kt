package com.example

import com.example.voip.webrtc.WebRtcBackendType
import com.example.voip.webrtc.WebRtcGatewayConnector
import com.example.voip.webrtc.WebRtcSessionConfig
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class WebRtcGatewayConnectorTest {

    @Before
    fun setUp() {
        WebRtcGatewayConnector.disconnectSession()
        WebRtcGatewayConnector.clearEvents()
    }

    @Test
    fun testUpdateSessionConfig() {
        val newCfg = WebRtcSessionConfig(
            backend = WebRtcBackendType.LIVEKIT_SFU,
            serverUrl = "wss://livekit.cloud.telecom/rtc",
            roomId = "telecom-room-99",
            participantToken = "sample-jwt-token"
        )
        WebRtcGatewayConnector.updateConfig(newCfg)

        assertEquals(WebRtcBackendType.LIVEKIT_SFU, WebRtcGatewayConnector.currentConfig.value.backend)
        assertEquals("wss://livekit.cloud.telecom/rtc", WebRtcGatewayConnector.currentConfig.value.serverUrl)
        assertEquals("telecom-room-99", WebRtcGatewayConnector.currentConfig.value.roomId)
    }

    @Test
    fun testJanusConnectAndSdpOffer() {
        WebRtcGatewayConnector.updateConfig(
            WebRtcSessionConfig(backend = WebRtcBackendType.JANUS_GATEWAY)
        )

        var connectSuccess = false
        WebRtcGatewayConnector.connectSession { success, _ ->
            connectSuccess = success
        }

        assertTrue("Connection should succeed", connectSuccess)
        assertTrue("isConnected should be true", WebRtcGatewayConnector.isConnected.value)

        WebRtcGatewayConnector.sendTestSdpOffer()

        val events = WebRtcGatewayConnector.events.value
        assertTrue("Events must not be empty", events.isNotEmpty())
        assertTrue("Must have SDP_OFFER event", events.any { it.type == "SDP_OFFER" })
        assertTrue("Must have SDP_ANSWER event", events.any { it.type == "SDP_ANSWER" })
    }

    @Test
    fun testIceCandidateGathering() {
        WebRtcGatewayConnector.updateConfig(
            WebRtcSessionConfig(backend = WebRtcBackendType.KAMAILIO_WSS)
        )
        WebRtcGatewayConnector.connectSession { _, _ -> }
        WebRtcGatewayConnector.gatherIceCandidates()

        val events = WebRtcGatewayConnector.events.value
        assertTrue("Must contain ICE_GATHERING event", events.any { it.type == "ICE_GATHERING" })
        assertTrue("Must contain ICE_CANDIDATE events", events.any { it.type == "ICE_CANDIDATE" })
        assertTrue("Must reach ICE_STATE event", events.any { it.type == "ICE_STATE" })

        WebRtcGatewayConnector.disconnectSession()
        assertFalse("isConnected should be false after disconnect", WebRtcGatewayConnector.isConnected.value)
    }

    @Test
    fun testJanusAndKamailioConfigTemplates() {
        val janusConf = WebRtcGatewayConnector.getSampleJanusConfig()
        assertTrue("Janus config must contain ws_port", janusConf.contains("ws_port"))
        assertTrue("Janus config must contain sip plugin", janusConf.contains("sip = yes"))

        val kamailioConf = WebRtcGatewayConnector.getSampleKamailioConfig()
        assertTrue("Kamailio config must contain WITH_WEBSOCKETS", kamailioConf.contains("WITH_WEBSOCKETS"))
        assertTrue("Kamailio config must contain ws_handle_handshake", kamailioConf.contains("ws_handle_handshake"))
    }
}
