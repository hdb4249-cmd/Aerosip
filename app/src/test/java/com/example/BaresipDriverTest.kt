package com.example

import com.example.voip.BaresipCoreHost
import com.example.voip.BaresipNativeBridge
import com.example.voip.BaresipProtocolDriver
import com.example.voip.ProtocolCredentials
import com.example.voip.ProtocolEngineFactory
import com.example.voip.RegistrationState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaresipDriverTest {

    @Test
    fun testProtocolEngineFactoryReturnsBaresipDriverForUdpTcpTls() {
        val udpDriver = ProtocolEngineFactory.createDriver("SIP", "UDP")
        val tcpDriver = ProtocolEngineFactory.createDriver("SIP", "TCP")
        val tlsDriver = ProtocolEngineFactory.createDriver("SIP", "TLS")
        assertTrue("Factory must return BaresipProtocolDriver for SIP UDP", udpDriver is BaresipProtocolDriver)
        assertTrue("Factory must return BaresipProtocolDriver for SIP TCP", tcpDriver is BaresipProtocolDriver)
        assertTrue("Factory must return BaresipProtocolDriver for SIP TLS", tlsDriver is BaresipProtocolDriver)
    }

    @Test
    fun testBaresipDriverInitialState() {
        val driver = BaresipProtocolDriver()
        assertTrue("Initial registration state must be UNREGISTERED", driver.state.value == RegistrationState.UNREGISTERED)
    }

    @Test
    fun testBaresipDriverRegistrationAttemptHandlesMissingNativeLibGracefully() = runBlocking {
        val driver = BaresipProtocolDriver()
        val credentials = ProtocolCredentials(
            username = "testuser",
            domain = "sip.example.com",
            password = "testpassword",
            port = 5060,
            transport = "UDP"
        )
        driver.register(credentials)
        val state = driver.state.value
        assertTrue("State should transition from UNREGISTERED", state != RegistrationState.UNREGISTERED)

        driver.unregister()
        assertTrue("State should reset to UNREGISTERED after unregister", driver.state.value == RegistrationState.UNREGISTERED)
    }

    @Test
    fun testBaresipDispatcherPinsAllWorkToSingleDedicatedThread() = runBlocking {
        val threadIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
        val threadNames = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val jobs = (1..20).map {
            kotlinx.coroutines.withContext(BaresipProtocolDriver.baresipDispatcher) {
                @Suppress("DEPRECATION")
                threadIds.add(Thread.currentThread().id)
                threadNames.add(Thread.currentThread().name)
            }
        }
        assertTrue(
            "All Baresip JNI dispatches must execute on a single dedicated thread, saw ids=$threadIds names=$threadNames",
            jobs.size == 20 && threadIds.size == 1 && threadNames.all { it.startsWith("AeroSIP-BaresipCore") }
        )
    }

    @Test
    fun testMultipleDriversCleanUpWithoutLeakingSharedHostSlots() = runBlocking {
        val d1 = BaresipProtocolDriver()
        val d2 = BaresipProtocolDriver()
        d1.register(ProtocolCredentials("1001", "pbx1.example.com", "pw1", 5060, "UDP"))
        d2.register(ProtocolCredentials("1002", "pbx2.example.com", "pw2", 5061, "TLS"))
        d1.unregister()
        d2.unregister()
        assertTrue(d1.state.value == RegistrationState.UNREGISTERED)
        assertTrue(d2.state.value == RegistrationState.UNREGISTERED)
        assertTrue("Shared host must have zero active drivers after unregister", BaresipCoreHost.activeDriverCount() == 0)
    }

    @Test
    fun testBaresipAccountLineBuilderAndStatsParser() {
        val creds = ProtocolCredentials(
            username = "1001",
            domain = "pbx.corp.example",
            password = "Sec\"ret\\99",
            port = 5061,
            transport = "TLS",
            extras = mapOf(
                "register_expires" to "600",
                "stun_enabled" to "true",
                "stun_server" to "stun.l.google.com:19302",
                "enabled_codecs" to "opus,g722,pcmu"
            )
        )
        val line = BaresipNativeBridge.buildAccountLine(creds)
        assertTrue(line.startsWith("<sips:1001@pbx.corp.example:5061;transport=tls>"))
        assertTrue(line.contains("auth_user=\"1001\""))
        assertTrue(line.contains("auth_pass=\"Sec\\\"ret\\\\99\""))
        assertTrue(line.contains("regint=600"))
        assertTrue(line.contains("mediaenc=srtp"))
        assertTrue(!line.contains("mediaenc=srtp-mandf"))
        assertTrue(line.contains("audio_codecs=opus/48000/2,G722/16000/1,PCMU/8000/1"))

        val mandatoryLine = BaresipNativeBridge.buildAccountLine(
            creds.copy(extras = creds.extras + (ProtocolCredentials.EXTRA_MEDIA_ENC to "mandatory"))
        )
        assertTrue(mandatoryLine.contains("mediaenc=srtp-mandf"))

        val offLine = BaresipNativeBridge.buildAccountLine(
            creds.copy(extras = creds.extras + (ProtocolCredentials.EXTRA_MEDIA_ENC to "off"))
        )
        assertTrue(!offLine.contains("mediaenc="))

        val stats = BaresipNativeBridge.parseStatsPayload("opus|4.45|6.25|0.50|38.4|24.1|SRTP")
        assertEquals("OPUS", stats.codec)
        assertEquals(4.45f, stats.mosRating, 0.01f)
        assertEquals(6.25f, stats.jitterMs, 0.01f)
        assertEquals(0.50f, stats.packetLossPct, 0.01f)
        assertEquals(38.4f, stats.bitrateKbps, 0.1f)
        assertEquals(24.1f, stats.roundTripTimeMs, 0.1f)
        assertEquals("SRTP", stats.encryption)
    }

    @Test
    fun buildsValidBaresipAorWithTlsSrtpAndIce() {
        val aor = BaresipProtocolDriver.buildBaresipAor(
            username = "1001",
            password = "sec;ret\"pw",
            server = "pbx.example.com",
            port = 5061,
            transport = "TLS",
            outboundProxy = "edge.example.com",
            stunServer = "stun.l.google.com:19302",
            useSrtp = true
        )
        assertTrue(aor.contains("<sips:1001@pbx.example.com:5061;transport=tls>"))
        assertTrue(aor.contains(";auth_user=\"1001\";auth_pass=\"sec;ret\\\"pw\""))
        assertTrue(aor.contains(";outbound=\"<sips:edge.example.com;transport=tls;lr>\""))
        assertTrue(aor.contains(";mediaenc=srtp-mandf"))
        assertTrue(aor.contains(";medianat=ice;stunserver=\"stun:stun.l.google.com:19302\""))

        val lineWithProxy = BaresipNativeBridge.buildAccountLine(
            ProtocolCredentials(
                username = "1001",
                domain = "pbx.example.com",
                password = "pw",
                port = 5061,
                transport = "TLS",
                extras = mapOf("outbound_proxy" to "edge.example.com:5061")
            )
        )
        assertTrue(lineWithProxy.contains(";outbound=\"<sips:edge.example.com:5061;transport=tls;lr>\""))

        val lineWithSchemeProxy = BaresipNativeBridge.buildAccountLine(
            ProtocolCredentials(
                username = "1001",
                domain = "pbx.example.com",
                password = "pw",
                port = 5061,
                transport = "TLS",
                extras = mapOf("outbound_proxy" to "sip:edge.example.com:5061")
            )
        )
        assertTrue(lineWithSchemeProxy.contains(";outbound=\"<sips:edge.example.com:5061;transport=tls;lr>\""))

        val lineWithSipsSchemeProxy = BaresipNativeBridge.buildAccountLine(
            ProtocolCredentials(
                username = "1001",
                domain = "pbx.example.com",
                password = "pw",
                port = 5061,
                transport = "TLS",
                extras = mapOf("outbound_proxy" to "sips:edge.example.com")
            )
        )
        assertTrue(lineWithSipsSchemeProxy.contains(";outbound=\"<sips:edge.example.com;transport=tls;lr>\""))

        val lineWithDefaultOutbound = BaresipNativeBridge.buildAccountLine(
            ProtocolCredentials(
                username = "1001",
                domain = "pbx.example.com",
                password = "pw",
                port = 5060,
                transport = "UDP"
            )
        )
        assertTrue(!lineWithDefaultOutbound.contains(";outbound="))

        val rtpStats = BaresipNativeBridge.parseStatsPayload("pcmu|4.20|4.00|0.00|64.0|18.0|RTP")
        assertEquals("PCMU", rtpStats.codec)
        assertEquals("RTP", rtpStats.encryption)

        val emptyStats = BaresipNativeBridge.parseStatsPayload("N/A|0.0|0.0|0.0|0.0|0.0|NONE")
        assertEquals("N/A", emptyStats.codec)
        assertEquals(0.0f, emptyStats.mosRating, 0.001f)
        assertEquals("NONE", emptyStats.encryption)
    }

    @Test
    fun formatsIpv6LiteralsAndExistingHostPortSafelyInBaresipAor() {
        val rawIpv6Aor = BaresipProtocolDriver.buildBaresipAor(
            username = "1001",
            password = "pw",
            server = "2001:db8::1",
            port = 5061,
            transport = "TLS"
        )
        assertTrue(rawIpv6Aor.startsWith("<sips:1001@[2001:db8::1]:5061;transport=tls>"))

        val bracketedIpv6Aor = BaresipProtocolDriver.buildBaresipAor(
            username = "1001",
            password = "pw",
            server = "[2001:db8::1]:5065",
            port = 5061,
            transport = "UDP"
        )
        assertTrue(bracketedIpv6Aor.startsWith("<sip:1001@[2001:db8::1]:5065;transport=udp>"))

        val explicitHostPortAor = BaresipProtocolDriver.buildBaresipAor(
            username = "1001",
            password = "pw",
            server = "pbx.example.com:5080",
            port = 5060,
            transport = "TCP"
        )
        assertTrue(explicitHostPortAor.startsWith("<sip:1001@pbx.example.com:5080;transport=tcp>"))

        assertEquals(
            "sip:1001@[2001:db8::1]:5065",
            com.example.voip.DialplanEngine.buildTargetUri("1001", "2001:db8::1", "5065", "UDP")
        )
        assertEquals(
            "sip:1001@[2001:db8::1]",
            com.example.voip.DialplanEngine.buildTargetUri("1001", "2001:db8::1", "5060", "UDP")
        )
    }

    @Test
    fun sipCredentialCipherIsolatesJvmTestPrefixFromKeystorePrefix() {
        val encrypted = com.example.data.SipCredentialCipher.encrypt("My;Secret#Pass")
        assertTrue(encrypted.startsWith("enc:v1:jvm:"))
        assertTrue(com.example.data.SipCredentialCipher.isEncrypted(encrypted))
        assertEquals("My;Secret#Pass", com.example.data.SipCredentialCipher.decrypt(encrypted))
    }
}
