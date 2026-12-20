package com.example.voip

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class NetworkProbeResult(
    val host: String,
    val resolvedIp: String?,
    val reachable: Boolean,
    val latencyMs: Long,
    val protocolUsed: String,
    val tlsCipherSuite: String? = null,
    val detailMessage: String
)

data class StunProbeResult(
    val stunServer: String,
    val success: Boolean,
    val mappedPublicAddress: String?,
    val rttMs: Long,
    val detailMessage: String
)

/**
 * Real socket and RFC 5389 UDP STUN diagnostics for VoIP signaling and NAT verification.
 */
object VoipNetworkDiagnostics {

    private const val STUN_MAGIC_COOKIE = 0x2112A442

    suspend fun probeServerConnectivity(
        host: String,
        port: Int,
        transport: String,
        verifyTls: Boolean = true
    ): NetworkProbeResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) {
            return@withContext NetworkProbeResult(
                host = cleanHost,
                resolvedIp = null,
                reachable = false,
                latencyMs = -1L,
                protocolUsed = transport,
                detailMessage = "Host is empty"
            )
        }

        val resolvedIp = try {
            InetAddress.getByName(cleanHost).hostAddress
        } catch (e: Exception) {
            return@withContext NetworkProbeResult(
                host = cleanHost,
                resolvedIp = null,
                reachable = false,
                latencyMs = -1L,
                protocolUsed = transport,
                detailMessage = "DNS resolution failed: ${e.message ?: "Unknown host"}"
            )
        }

        val upper = transport.uppercase()
        if (upper == "UDP") {
            // For UDP hosts, probe via DNS resolution + UDP datagram SIP OPTIONS probe to measure real network path RTT
            val start = System.currentTimeMillis()
            return@withContext try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 1800
                    val target = InetSocketAddress(resolvedIp, port.coerceIn(1, 65535))
                    val localIp = SipWssDriver.resolveLocalIpv4Address().ifBlank { "127.0.0.1" }
                    val optionsBytes = (
                        "OPTIONS sip:$cleanHost:$port SIP/2.0\r\n" +
                            "Via: SIP/2.0/UDP $localIp:5060;rport;branch=z9hG4bK-probe-${System.currentTimeMillis()}\r\n" +
                            "From: <sip:probe@$cleanHost>;tag=probe\r\n" +
                            "To: <sip:$cleanHost>\r\n" +
                            "Call-ID: probe-${System.currentTimeMillis()}@aerosip\r\n" +
                            "CSeq: 1 OPTIONS\r\n" +
                            "Content-Length: 0\r\n\r\n"
                        ).toByteArray()
                    socket.send(DatagramPacket(optionsBytes, optionsBytes.size, target))
                    val buf = ByteArray(1024)
                    val respPacket = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(respPacket)
                        val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        val statusLine = String(respPacket.data, 0, respPacket.length).lineSequence().firstOrNull().orEmpty()
                        NetworkProbeResult(
                            host = cleanHost,
                            resolvedIp = resolvedIp,
                            reachable = true,
                            latencyMs = rtt,
                            protocolUsed = "UDP SIP OPTIONS",
                            detailMessage = if (statusLine.isNotBlank()) "Reply: $statusLine" else "UDP response received"
                        )
                    } catch (_: Exception) {
                        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        NetworkProbeResult(
                            host = cleanHost,
                            resolvedIp = resolvedIp,
                            reachable = false,
                            latencyMs = elapsed,
                            protocolUsed = "UDP",
                            detailMessage = "DNS resolved ($resolvedIp); no SIP OPTIONS reply within timeout"
                        )
                    }
                }
            } catch (e: Exception) {
                NetworkProbeResult(
                    host = cleanHost,
                    resolvedIp = resolvedIp,
                    reachable = false,
                    latencyMs = -1L,
                    protocolUsed = "UDP",
                    detailMessage = "UDP socket error: ${e.message}"
                )
            }
        }

        // TCP / TLS / WSS stream socket handshake timing
        val start = System.currentTimeMillis()
        try {
            if (upper == "TLS" || upper == "WSS") {
                val factory: SSLSocketFactory = if (verifyTls) {
                    SSLSocketFactory.getDefault() as SSLSocketFactory
                } else {
                    val trustAll = arrayOf<TrustManager>(
                        object : X509TrustManager {
                            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {}
                            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {}
                            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                        }
                    )
                    SSLContext.getInstance("TLS").apply {
                        init(null, trustAll, SecureRandom())
                    }.socketFactory
                }
                (factory.createSocket() as SSLSocket).use { sslSocket ->
                    sslSocket.soTimeout = 3000
                    sslSocket.connect(InetSocketAddress(resolvedIp, port.coerceIn(1, 65535)), 3000)
                    sslSocket.startHandshake()
                    val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val cipher = sslSocket.session?.cipherSuite
                    val note = if (verifyTls) {
                        "TLS handshake verified (${cipher ?: "TLS"})"
                    } else {
                        "TLS connected (${cipher ?: "TLS"}, verification disabled)"
                    }
                    return@withContext NetworkProbeResult(
                        host = cleanHost,
                        resolvedIp = resolvedIp,
                        reachable = true,
                        latencyMs = rtt,
                        protocolUsed = upper,
                        tlsCipherSuite = cipher,
                        detailMessage = note
                    )
                }
            } else {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(resolvedIp, port.coerceIn(1, 65535)), 3000)
                    val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    return@withContext NetworkProbeResult(
                        host = cleanHost,
                        resolvedIp = resolvedIp,
                        reachable = true,
                        latencyMs = rtt,
                        protocolUsed = "TCP",
                        detailMessage = "TCP socket connected on port $port"
                    )
                }
            }
        } catch (e: Exception) {
            return@withContext NetworkProbeResult(
                host = cleanHost,
                resolvedIp = resolvedIp,
                reachable = false,
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                protocolUsed = upper,
                detailMessage = "${upper} connect failed: ${e.message ?: "Unreachable"}"
            )
        }
    }

    /**
     * Builds a compliant 20-byte RFC 5389 STUN Binding Request packet.
     */
    fun buildStunBindingRequest(transactionId: ByteArray? = null): Pair<ByteArray, ByteArray> {
        val txId = transactionId?.takeIf { it.size == 12 } ?: ByteArray(12).also {
            SecureRandom().nextBytes(it)
        }
        val packet = ByteArray(20)
        // Message Type: Binding Request (0x0001)
        packet[0] = 0x00
        packet[1] = 0x01
        // Message Length: 0 (no attributes)
        packet[2] = 0x00
        packet[3] = 0x00
        // Magic Cookie: 0x2112A442
        packet[4] = 0x21
        packet[5] = 0x12
        packet[6] = 0xA4.toByte()
        packet[7] = 0x42
        System.arraycopy(txId, 0, packet, 8, 12)
        return packet to txId
    }

    /**
     * Parses RFC 5389 XOR-MAPPED-ADDRESS (0x0020) or MAPPED-ADDRESS (0x0001) from STUN response.
     */
    fun parseStunMappedAddress(data: ByteArray, length: Int, expectedTxId: ByteArray? = null): String? {
        if (length < 20) return null
        val msgType = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (msgType != 0x0101) return null // Binding Success Response
        val msgLen = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        if (expectedTxId != null && expectedTxId.size == 12) {
            for (i in 0 until 12) {
                if (data[8 + i] != expectedTxId[i]) return null
            }
        }
        var offset = 20
        val end = (20 + msgLen).coerceAtMost(length)
        while (offset + 4 <= end) {
            val attrType = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            val attrLen = ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)
            val valStart = offset + 4
            if (valStart + attrLen > end) break

            if ((attrType == 0x0020 || attrType == 0x0001) && attrLen >= 8) {
                val family = data[valStart + 1].toInt() and 0xFF
                if (family == 0x01) { // IPv4
                    val rawPort = ((data[valStart + 2].toInt() and 0xFF) shl 8) or (data[valStart + 3].toInt() and 0xFF)
                    val port = if (attrType == 0x0020) rawPort xor (STUN_MAGIC_COOKIE ushr 16) else rawPort
                    val ipBytes = if (attrType == 0x0020) {
                        intArrayOf(
                            (data[valStart + 4].toInt() and 0xFF) xor 0x21,
                            (data[valStart + 5].toInt() and 0xFF) xor 0x12,
                            (data[valStart + 6].toInt() and 0xFF) xor 0xA4,
                            (data[valStart + 7].toInt() and 0xFF) xor 0x42
                        )
                    } else {
                        intArrayOf(
                            data[valStart + 4].toInt() and 0xFF,
                            data[valStart + 5].toInt() and 0xFF,
                            data[valStart + 6].toInt() and 0xFF,
                            data[valStart + 7].toInt() and 0xFF
                        )
                    }
                    return "${ipBytes[0]}.${ipBytes[1]}.${ipBytes[2]}.${ipBytes[3]}:$port"
                }
            }
            val paddedLen = (attrLen + 3) and 3.inv()
            offset = valStart + paddedLen
        }
        return null
    }

    suspend fun probeStunBinding(stunHostPort: String = "stun.l.google.com:19302"): StunProbeResult =
        withContext(Dispatchers.IO) {
            val clean = stunHostPort.trim().ifBlank { "stun.l.google.com:19302" }
            val (host, port) = when {
                clean.startsWith("[") && clean.contains("]") -> {
                    val closingIdx = clean.indexOf(']')
                    val ipv6Host = clean.substring(1, closingIdx)
                    val portStr = clean.substring(closingIdx + 1).removePrefix(":")
                    ipv6Host to (portStr.toIntOrNull()?.coerceIn(1, 65535) ?: 19302)
                }
                clean.count { it == ':' } > 1 -> clean to 19302
                clean.contains(":") -> clean.substringBefore(":") to (clean.substringAfter(":").toIntOrNull()?.coerceIn(1, 65535) ?: 19302)
                else -> clean to 19302
            }
            val start = System.currentTimeMillis()
            try {
                val address = InetAddress.getByName(host)
                val (requestBytes, txId) = buildStunBindingRequest()
                DatagramSocket().use { socket ->
                    socket.soTimeout = 2500
                    socket.send(DatagramPacket(requestBytes, requestBytes.size, address, port))
                    val buffer = ByteArray(512)
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val mapped = parseStunMappedAddress(response.data, response.length, txId)
                    if (mapped != null) {
                        StunProbeResult(
                            stunServer = "$host:$port",
                            success = true,
                            mappedPublicAddress = mapped,
                            rttMs = rtt,
                            detailMessage = "UDP open ($mapped)"
                        )
                    } else {
                        StunProbeResult(
                            stunServer = "$host:$port",
                            success = false,
                            mappedPublicAddress = null,
                            rttMs = rtt,
                            detailMessage = "Unexpected STUN response format"
                        )
                    }
                }
            } catch (e: Exception) {
                val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                StunProbeResult(
                    stunServer = "$host:$port",
                    success = false,
                    mappedPublicAddress = null,
                    rttMs = rtt,
                    detailMessage = "STUN unreachable: ${e.message ?: "Timeout"}"
                )
            }
        }
}
