package com.example.voip.pbx

import com.example.data.SipAccount
import java.io.BufferedReader
import java.io.StringReader

// Universal PBX Configuration Ingestor & Parser
// Supports Asterisk (pjsip.conf, pjsip_wizard.conf), FreeSWITCH (Sofia XML), and FusionPBX (Domain XML)
object PbxConfigParser {

    data class ParsedPbxResult(
        val pbxType: String,
        val serverHost: String,
        val accounts: List<SipAccount>,
        val dialplanFeatures: List<String> = emptyList(),
        val rawSectionsParsed: Int = 0,
        val domainName: String = "default"
    )

    fun parseAsteriskPjsipConf(confContent: String, defaultHost: String = "asterisk.local"): ParsedPbxResult {
        val reader = BufferedReader(StringReader(confContent))
        var currentSection = ""
        var currentSectionType = ""
        
        val endpoints = mutableMapOf<String, MutableMap<String, String>>()
        val auths = mutableMapOf<String, MutableMap<String, String>>()
        val aors = mutableMapOf<String, MutableMap<String, String>>()
        val transports = mutableMapOf<String, MutableMap<String, String>>()

        var line: String? = reader.readLine()
        var sectionCount = 0

        while (line != null) {
            val trimmed = line.trim()
            if (trimmed.startsWith(";") || trimmed.isBlank()) {
                line = reader.readLine()
                continue
            }

            val sectionMatch = Regex("""^\[([^\]]+)\](?:\([^)]*\))?(?:\s*;.*)?$""").matchEntire(trimmed)
            if (sectionMatch != null) {
                currentSection = sectionMatch.groupValues[1].trim()
                currentSectionType = "unknown"
                sectionCount++
            } else if (trimmed.contains("=")) {
                val parts = trimmed.split("=", limit = 2)
                val key = parts[0].trim().lowercase().removeSuffix("+")
                val rawVal = parts[1].trim()
                val value = if (rawVal.startsWith("\"")) {
                    rawVal
                } else {
                    rawVal.substringBefore(";").trim()
                }

                if (key == "type") {
                    currentSectionType = value.lowercase()
                }

                when (currentSectionType) {
                    "endpoint" -> {
                        val map = endpoints.getOrPut(currentSection) { mutableMapOf() }
                        map[key] = value
                    }
                    "auth" -> {
                        val map = auths.getOrPut(currentSection) { mutableMapOf() }
                        map[key] = value
                    }
                    "aor" -> {
                        val map = aors.getOrPut(currentSection) { mutableMapOf() }
                        map[key] = value
                    }
                    "transport" -> {
                        val map = transports.getOrPut(currentSection) { mutableMapOf() }
                        map[key] = value
                    }
                    else -> {
                        if (currentSection.contains("auth") || key == "password" || key == "secret") {
                            auths.getOrPut(currentSection) { mutableMapOf() }[key] = value
                        } else if (currentSection.startsWith("transport") || key == "protocol" || key == "bind") {
                            transports.getOrPut(currentSection) { mutableMapOf() }[key] = value
                        } else {
                            endpoints.getOrPut(currentSection) { mutableMapOf() }[key] = value
                        }
                    }
                }
            }
            line = reader.readLine()
        }

        val accounts = mutableListOf<SipAccount>()
        for ((endpointName, epProps) in endpoints) {
            val authName = epProps["auth"] ?: endpointName
            val authProps = auths[authName] ?: auths["auth_$endpointName"] ?: auths["$endpointName-auth"] ?: emptyMap()

            val callerIdRaw = epProps["callerid"]?.replace("\"", "")?.trim().orEmpty()
            val callerIdExt = Regex("""<([^>]+)>""").find(callerIdRaw)?.groupValues?.getOrNull(1)?.trim()
            val username = authProps["username"]?.takeIf { it.isNotBlank() }
                ?: endpointName.takeIf { it.isNotBlank() }
                ?: callerIdExt
                ?: "1001"
            val password = (authProps["password"] ?: authProps["secret"]).orEmpty().trim()
            val hasPassword = password.isNotBlank()
            val hasExistingActive = accounts.any { it.isActiveRegistration }

            val transportRef = epProps["transport"].orEmpty()
            val transportSection = transports[transportRef] ?: emptyMap()
            val rawProto = (transportSection["protocol"] ?: transportRef).uppercase()
            val normalizedTransport = when {
                rawProto.contains("WSS") || rawProto.contains("WS") -> "WSS"
                rawProto.contains("TLS") -> "TLS"
                rawProto.contains("TCP") -> "TCP"
                else -> "UDP"
            }
            val bindPort = transportSection["bind"]?.substringAfterLast(":", "")?.filter { it.isDigit() }.orEmpty()
            val port = when {
                bindPort.isNotBlank() -> bindPort
                normalizedTransport == "TLS" -> "5061"
                normalizedTransport == "WSS" -> "8089"
                else -> "5060"
            }
            val callerId = callerIdRaw.ifBlank { "Asterisk $endpointName" }
            val resolvedAccountType = when (normalizedTransport) {
                "WSS" -> "WSS (WebRTC/SIP-over-WS)"
                "TLS" -> "SIP (TLS)"
                else -> "SIP"
            }

            accounts.add(
                SipAccount(
                    name = callerId,
                    username = username,
                    password = password,
                    domain = defaultHost,
                    port = port,
                    transport = normalizedTransport,
                    displayName = callerId,
                    status = if (hasPassword) "Ready to Register" else "Password Required",
                    isPrimary = accounts.size < 3,
                    isActiveRegistration = !hasExistingActive && hasPassword,
                    accountType = resolvedAccountType
                )
            )
        }

        return ParsedPbxResult(
            pbxType = "Asterisk PJSIP",
            serverHost = defaultHost,
            accounts = accounts,
            dialplanFeatures = listOf("Echo Test (*43)", "Voicemail (*97)", "Conference (*80)", "Direct Inward Dialing"),
            rawSectionsParsed = sectionCount
        )
    }

    fun parseFreeSwitchDirectoryXml(xmlContent: String, defaultHost: String = "freeswitch.local"): ParsedPbxResult {
        val accounts = mutableListOf<SipAccount>()
        val userRegex = Regex("""<user\b[^>]*\bid\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/user>""", RegexOption.IGNORE_CASE)
        val paramRegex = Regex("""<param\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bvalue\s*=\s*["']([^"']+)["'][^>]*\/?>""", RegexOption.IGNORE_CASE)
        val variableRegex = Regex("""<variable\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bvalue\s*=\s*["']([^"']+)["'][^>]*\/?>""", RegexOption.IGNORE_CASE)

        var count = 0
        userRegex.findAll(xmlContent).forEach { match ->
            val extId = match.groupValues[1]
            val userBody = match.groupValues[2]

            var password = ""
            var effectiveCallerId = "FreeSWITCH $extId"
            var transport = "UDP"
            var port = "5060"

            paramRegex.findAll(userBody).forEach { pMatch ->
                val pName = pMatch.groupValues[1].lowercase()
                val pVal = pMatch.groupValues[2]
                when (pName) {
                    "password", "a1-hash" -> password = pVal.trim()
                    "sip-port" -> port = pVal.filter { it.isDigit() }.ifBlank { port }
                }
            }

            variableRegex.findAll(userBody).forEach { vMatch ->
                val vName = vMatch.groupValues[1].lowercase()
                val vVal = vMatch.groupValues[2]
                when (vName) {
                    "effective_caller_id_name" -> effectiveCallerId = vVal
                    "sip_transport", "transport" -> {
                        transport = when {
                            vVal.contains("wss", ignoreCase = true) || vVal.contains("ws", ignoreCase = true) -> "WSS"
                            vVal.contains("tls", ignoreCase = true) -> "TLS"
                            vVal.contains("tcp", ignoreCase = true) -> "TCP"
                            else -> "UDP"
                        }
                        if (transport == "TLS" && port == "5060") port = "5061"
                    }
                }
            }

            val hasPassword = password.isNotBlank()
            val hasExistingActive = accounts.any { it.isActiveRegistration }
            accounts.add(
                SipAccount(
                    name = effectiveCallerId,
                    username = extId,
                    password = password,
                    domain = defaultHost,
                    port = port,
                    transport = transport,
                    displayName = effectiveCallerId,
                    status = if (hasPassword) "Ready to Register" else "Password Required",
                    isPrimary = accounts.size < 3,
                    isActiveRegistration = !hasExistingActive && hasPassword,
                    accountType = if (transport == "TLS") "SIP (TLS)" else if (transport == "WSS") "WSS (WebRTC/SIP-over-WS)" else "SIP"
                )
            )
            count++
        }

        return ParsedPbxResult(
            pbxType = "FreeSWITCH Sofia",
            serverHost = defaultHost,
            accounts = accounts,
            dialplanFeatures = listOf("Echo (*9196)", "Conference (3000)", "MOH (*9664)", "Call Center Queue (8000)"),
            rawSectionsParsed = count
        )
    }

    fun parseFusionPbxXml(xmlContent: String, defaultHost: String = "fusionpbx.cloud"): ParsedPbxResult {
        val accounts = mutableListOf<SipAccount>()
        var domainName = defaultHost

        val domainRegex = Regex("""<domain\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
        domainRegex.find(xmlContent)?.let {
            domainName = it.groupValues[1]
        }

        val userRegex = Regex("""<user\b[^>]*\bid\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/user>""", RegexOption.IGNORE_CASE)
        val paramRegex = Regex("""<param\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bvalue\s*=\s*["']([^"']+)["'][^>]*\/?>""", RegexOption.IGNORE_CASE)
        val variableRegex = Regex("""<variable\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bvalue\s*=\s*["']([^"']+)["'][^>]*\/?>""", RegexOption.IGNORE_CASE)

        var count = 0
        userRegex.findAll(xmlContent).forEach { match ->
            val extId = match.groupValues[1]
            val userBody = match.groupValues[2]

            var password = ""
            var effectiveCallerId = "FusionPBX Ext $extId"
            var transport = "TLS"
            var port = "5061"

            paramRegex.findAll(userBody).forEach { pMatch ->
                val pName = pMatch.groupValues[1].lowercase()
                val pVal = pMatch.groupValues[2]
                when (pName) {
                    "password" -> password = pVal.trim()
                    "sip-port" -> port = pVal.filter { it.isDigit() }.ifBlank { port }
                }
            }

            variableRegex.findAll(userBody).forEach { vMatch ->
                val vName = vMatch.groupValues[1].lowercase()
                val vVal = vMatch.groupValues[2]
                when (vName) {
                    "effective_caller_id_name" -> effectiveCallerId = vVal
                    "sip_transport", "transport" -> {
                        transport = when {
                            vVal.contains("wss", ignoreCase = true) || vVal.contains("ws", ignoreCase = true) -> "WSS"
                            vVal.contains("udp", ignoreCase = true) -> "UDP"
                            vVal.contains("tcp", ignoreCase = true) -> "TCP"
                            else -> "TLS"
                        }
                        port = when (transport) {
                            "TLS" -> "5061"
                            "WSS" -> "8089"
                            else -> "5060"
                        }
                    }
                }
            }

            val hasPassword = password.isNotBlank()
            val hasExistingActive = accounts.any { it.isActiveRegistration }
            accounts.add(
                SipAccount(
                    name = effectiveCallerId,
                    username = extId,
                    password = password,
                    domain = domainName,
                    port = port,
                    transport = transport,
                    displayName = "$effectiveCallerId ($domainName)",
                    status = if (hasPassword) "Ready to Register" else "Password Required",
                    isPrimary = accounts.size < 3,
                    isActiveRegistration = !hasExistingActive && hasPassword,
                    accountType = if (transport == "TLS") "SIP (TLS)" else if (transport == "WSS") "WSS (WebRTC/SIP-over-WS)" else "SIP"
                )
            )
            count++
        }

        return ParsedPbxResult(
            pbxType = "FusionPBX Multi-Tenant",
            serverHost = domainName,
            accounts = accounts,
            dialplanFeatures = listOf("Ring Groups (*700)", "Call Park (*5900)", "IVR Menu (*500)", "Conference (*8000)"),
            rawSectionsParsed = count,
            domainName = domainName
        )
    }

    fun getSampleAsteriskPjsipConfig(): String {
        val sb = StringBuilder()
        sb.append("; Asterisk 20+ PJSIP Configuration Template\n\n")
        sb.append("[transport-udp]\ntype=transport\nprotocol=udp\nbind=0.0.0.0:5060\n\n")
        sb.append("[transport-tls]\ntype=transport\nprotocol=tls\nbind=0.0.0.0:5061\n\n")
        sb.append("[1001]\ntype=endpoint\ncontext=from-internal\ndisallow=all\nallow=opus,ulaw,alaw\nauth=auth_1001\naors=1001\ncallerid=\"CEO Office <1001>\"\ntransport=transport-udp\n\n")
        sb.append("[auth_1001]\ntype=auth\nauth_type=userpass\nusername=1001\npassword=ExecutiveSecure1001!\n\n")
        sb.append("[1001]\ntype=aor\nmax_contacts=5\n\n")
        sb.append("[1002]\ntype=endpoint\ncontext=from-internal\ndisallow=all\nallow=opus,ulaw,alaw\nauth=auth_1002\naors=1002\ncallerid=\"Lead Engineer <1002>\"\ntransport=transport-tls\n\n")
        sb.append("[auth_1002]\ntype=auth\nauth_type=userpass\nusername=1002\npassword=EngineerPass1002!\n\n")
        sb.append("[1002]\ntype=aor\nmax_contacts=5\n\n")
        sb.append("[2001]\ntype=endpoint\ncontext=call-center-queue\ndisallow=all\nallow=opus,ulaw\nauth=auth_2001\naors=2001\ncallerid=\"Queue Agent 01 <2001>\"\ntransport=transport-udp\n\n")
        sb.append("[auth_2001]\ntype=auth\nauth_type=userpass\nusername=2001\npassword=Agent2001Secret!\n\n")
        sb.append("[2001]\ntype=aor\nmax_contacts=2\n")
        return sb.toString()
    }

    fun getSampleFreeSwitchXml(): String {
        val sb = StringBuilder()
        sb.append("<include>\n")
        sb.append("  <user id=\"1000\">\n")
        sb.append("    <params>\n      <param name=\"password\" value=\"FreeSwitchPass1000!\"/>\n    </params>\n")
        sb.append("    <variables>\n      <variable name=\"effective_caller_id_name\" value=\"Support Lead 1000\"/>\n    </variables>\n")
        sb.append("  </user>\n")
        sb.append("  <user id=\"1001\">\n")
        sb.append("    <params>\n      <param name=\"password\" value=\"FreeSwitchPass1001!\"/>\n    </params>\n")
        sb.append("    <variables>\n      <variable name=\"effective_caller_id_name\" value=\"Operations Desk 1001\"/>\n    </variables>\n")
        sb.append("  </user>\n")
        sb.append("</include>")
        return sb.toString()
    }

    fun getSampleFusionPbxXml(): String {
        val sb = StringBuilder()
        sb.append("<domain name=\"tenant1.fusionpbx.cloud\">\n")
        sb.append("  <groups>\n    <group name=\"default\">\n      <users>\n")
        sb.append("        <user id=\"100\">\n")
        sb.append("          <params>\n            <param name=\"password\" value=\"Tenant1Pass100!\"/>\n          </params>\n")
        sb.append("          <variables>\n            <variable name=\"effective_caller_id_name\" value=\"Tenant 1 Reception\"/>\n          </variables>\n")
        sb.append("        </user>\n")
        sb.append("        <user id=\"101\">\n")
        sb.append("          <params>\n            <param name=\"password\" value=\"Tenant1Pass101!\"/>\n          </params>\n")
        sb.append("          <variables>\n            <variable name=\"effective_caller_id_name\" value=\"Billing Representative\"/>\n          </variables>\n")
        sb.append("        </user>\n")
        sb.append("      </users>\n    </group>\n  </groups>\n")
        sb.append("</domain>")
        return sb.toString()
    }
}
