package com.example.voip

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class SipDirection {
    TX, // Outgoing transmission from device
    RX, // Incoming reception to device
    SYS // Internal SIP core / media system event
}

data class SipPacketLog(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val formattedTime: String = SipDiagnosticsLogger.formatTime(timestampMs),
    val direction: SipDirection,
    val methodOrStatus: String,
    val callId: String = "",
    val cseq: String = "",
    val fromUri: String = "",
    val toUri: String = "",
    val summary: String,
    val rawMessage: String,
    val transport: String = "UDP",
    val hasSdp: Boolean = false
)

object SipDiagnosticsLogger {
    private const val MAX_LOG_CAPACITY = 250
    private val DIGEST_RESPONSE_REGEX = Regex("""(response\s*=\s*")[^"]+(")""", RegexOption.IGNORE_CASE)
    private val BEARER_REGEX = Regex("""(Authorization\s*:\s*Bearer\s+)\S+""", RegexOption.IGNORE_CASE)
    private val AUTH_PASS_REGEX = Regex("""(auth_pass\s*=\s*")[^"]*(")""", RegexOption.IGNORE_CASE)
    private val _logs = MutableStateFlow<List<SipPacketLog>>(emptyList())
    val logs: StateFlow<List<SipPacketLog>> = _logs.asStateFlow()

    internal fun sanitizeSipPayload(raw: String): String {
        var sanitized = DIGEST_RESPONSE_REGEX.replace(raw.trim(), "$1[REDACTED]$2")
        sanitized = BEARER_REGEX.replace(sanitized, "$1[REDACTED]")
        sanitized = AUTH_PASS_REGEX.replace(sanitized, "$1[REDACTED]$2")
        return sanitized
    }

    private val threadLocalTimeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    fun formatTime(timestampMs: Long): String {
        return try {
            threadLocalTimeFormat.get()?.format(Date(timestampMs)) ?: "00:00:00.000"
        } catch (_: Throwable) {
            "00:00:00.000"
        }
    }

    fun log(packet: SipPacketLog) {
        _logs.update { current ->
            val updated = ArrayList<SipPacketLog>(minOf(current.size + 1, MAX_LOG_CAPACITY))
            updated.add(packet)
            val copyCount = minOf(current.size, MAX_LOG_CAPACITY - 1)
            for (i in 0 until copyCount) {
                updated.add(current[i])
            }
            updated
        }
    }

    fun logRawSip(raw: String, direction: SipDirection, transport: String = "UDP") {
        if (raw.isBlank()) return

        var methodOrStatus = "SIP"
        var callId = ""
        var cseq = ""
        var from = ""
        var to = ""
        val hasSdp = raw.contains("v=0") || raw.contains("c=IN IP4") || raw.contains("m=audio")

        val lines = raw.lines()
        val firstLine = lines.firstOrNull { it.isNotBlank() }?.trim() ?: ""

        when {
            firstLine.startsWith("SIP/2.0 ") -> {
                methodOrStatus = firstLine.removePrefix("SIP/2.0 ").trim()
            }
            firstLine.contains(" SIP/2.0") -> {
                methodOrStatus = firstLine.substringBefore(" SIP/2.0").substringBefore(" ").trim()
            }
            else -> {
                // Fallback search in text
                for (m in listOf("REGISTER", "INVITE", "ACK", "BYE", "CANCEL", "OPTIONS", "REFER", "NOTIFY", "200 OK", "401 Unauthorized", "407 Proxy Auth Required", "180 Ringing", "100 Trying")) {
                    if (raw.contains(m, ignoreCase = true)) {
                        methodOrStatus = m
                        break
                    }
                }
            }
        }

        for (line in lines) {
            val lower = line.lowercase(Locale.ROOT)
            when {
                lower.startsWith("call-id:") || lower.startsWith("i:") -> {
                    callId = line.substringAfter(":").trim()
                }
                lower.startsWith("cseq:") -> {
                    cseq = line.substringAfter(":").trim()
                }
                lower.startsWith("from:") || lower.startsWith("f:") -> {
                    from = line.substringAfter(":").trim()
                }
                lower.startsWith("to:") || lower.startsWith("t:") -> {
                    to = line.substringAfter(":").trim()
                }
            }
        }

        val summary = buildString {
            append("[$transport] $methodOrStatus")
            if (cseq.isNotBlank()) append(" | CSeq: $cseq")
            if (hasSdp) append(" (SDP Media Included)")
        }

        val nowMs = System.currentTimeMillis()
        val logItem = SipPacketLog(
            timestampMs = nowMs,
            formattedTime = formatTime(nowMs),
            direction = direction,
            methodOrStatus = methodOrStatus,
            callId = callId,
            cseq = cseq,
            fromUri = from,
            toUri = to,
            summary = summary,
            rawMessage = sanitizeSipPayload(raw),
            transport = transport,
            hasSdp = hasSdp
        )

        log(logItem)
    }

    fun logSystemEvent(category: String, message: String) {
        val logItem = SipPacketLog(
            direction = SipDirection.SYS,
            methodOrStatus = category,
            summary = "[$category] $message",
            rawMessage = message,
            transport = "INTERNAL"
        )
        log(logItem)
    }

    fun clear() {
        _logs.value = emptyList()
    }

    fun exportAsPlainText(): String {
        return _logs.value.reversed().joinToString("\n\n" + "-".repeat(60) + "\n\n") { log ->
            """
            [${log.formattedTime}] [${log.direction}] ${log.transport} - ${log.methodOrStatus}
            Call-ID: ${log.callId}
            CSeq:    ${log.cseq}
            From:    ${log.fromUri}
            To:      ${log.toUri}
            
            ${sanitizeSipPayload(log.rawMessage)}
            """.trimIndent()
        }
    }
}
