package com.example

import com.example.voip.*
import com.example.voip.ictpbx.IctPbxClient
import com.example.voip.ictpbx.IctPbxExtension
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SipDiagnosticsAndPbxTest {

    @Before
    fun setUp() {
        SipDiagnosticsLogger.clear()
    }

    @Test
    fun testProtocolEngineFactoryReturnsBaresipDriverForTcpAndTls() {
        val udpDriver = ProtocolEngineFactory.createDriver("SIP", "UDP")
        assertTrue("Factory must return BaresipProtocolDriver for SIP UDP", udpDriver is BaresipProtocolDriver)

        val tcpDriver = ProtocolEngineFactory.createDriver("SIP", "TCP")
        assertTrue("Factory must return BaresipProtocolDriver for SIP TCP", tcpDriver is BaresipProtocolDriver)

        val tlsDriver = ProtocolEngineFactory.createDriver("SIP", "TLS")
        assertTrue("Factory must return BaresipProtocolDriver for SIP TLS", tlsDriver is BaresipProtocolDriver)
    }

    @Test
    fun testSipDiagnosticsLoggerParsesRawPackets() {
        val registerPacket = """
            REGISTER sip:pbx.example.com:5060 SIP/2.0
            Via: SIP/2.0/UDP 192.168.1.100:5060;branch=z9hG4bK-abc123
            From: <sip:101@pbx.example.com>;tag=from123
            To: <sip:101@pbx.example.com>
            Call-ID: call-abc-789@pbx.example.com
            CSeq: 1 REGISTER
            Contact: <sip:101@192.168.1.100:5060;transport=udp>
            Expires: 180
            Content-Length: 0
        """.trimIndent()

        SipDiagnosticsLogger.logRawSip(registerPacket, SipDirection.TX, "UDP")

        val logs = SipDiagnosticsLogger.logs.value
        assertEquals("Should have 1 packet logged", 1, logs.size)
        val packet = logs[0]
        assertEquals(SipDirection.TX, packet.direction)
        assertEquals("REGISTER", packet.methodOrStatus)
        assertEquals("call-abc-789@pbx.example.com", packet.callId)
        assertEquals("1 REGISTER", packet.cseq)
        assertEquals("UDP", packet.transport)
        assertFalse("REGISTER should not have SDP", packet.hasSdp)
    }

    @Test
    fun testSipDiagnosticsLoggerDetectsSdpMedia() {
        val inviteWithSdp = """
            INVITE sip:102@pbx.example.com SIP/2.0
            From: <sip:101@pbx.example.com>;tag=112233
            To: <sip:102@pbx.example.com>
            Call-ID: call-sdp-test-01
            CSeq: 101 INVITE
            Content-Type: application/sdp
            
            v=0
            o=aerosip 12345 12345 IN IP4 192.168.1.100
            s=AeroSIP Session
            c=IN IP4 192.168.1.100
            t=0 0
            m=audio 4000 RTP/AVP 111 0 8
            a=rtpmap:111 opus/48000/2
        """.trimIndent()

        SipDiagnosticsLogger.logRawSip(inviteWithSdp, SipDirection.TX, "UDP")

        val logs = SipDiagnosticsLogger.logs.value
        val packet = logs[0]
        assertTrue("Packet should have SDP detected", packet.hasSdp)
        assertTrue("Packet should identify INVITE", packet.methodOrStatus.contains("INVITE"))
    }

    @Test
    fun testIctPbxClientExtensionConversion() {
        val client = IctPbxClient()
        val ext = IctPbxExtension(
            extension = "105",
            username = "105",
            secret = "SecurePass987!",
            domain = "pbx.enterprise.com",
            port = "5061",
            transport = "TLS",
            callerId = "Executive Support 105",
            context = "from-internal"
        )

        val account = client.toSipAccount(ext, isPrimary = true)
        assertEquals("Executive Support 105", account.name)
        assertEquals("105", account.username)
        assertEquals("SecurePass987!", account.password)
        assertEquals("pbx.enterprise.com", account.domain)
        assertEquals("5061", account.port)
        assertEquals("TLS", account.transport)
        assertTrue(account.isPrimary)
        assertTrue(account.isActiveRegistration)
        assertEquals("SIP (TLS)", account.accountType)

        val wssAccount = client.toSipAccount(
            ext.copy(extension = "106", username = "106", port = "443", transport = "WSS"),
            isPrimary = false
        )
        assertEquals("WSS (WebRTC/SIP-over-WS)", wssAccount.accountType)
    }
}
