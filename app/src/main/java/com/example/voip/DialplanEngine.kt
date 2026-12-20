package com.example.voip

/**
 * Dialplan configuration applied to dialed destinations before building SIP URIs.
 */
data class DialplanConfig(
    val countryCode: String = "",
    val outboundPrefix: String = "",
    val stripDigitsCount: Int = 0,
    val stripLeadingPlus: Boolean = false,
    val normalizeFormatting: Boolean = true
)

/**
 * Pure Kotlin dialplan normalizer and RFC 3261 SIP/SIPS URI builder.
 * Preserves feature codes (*43, *97, #31#), SIP/SIPS URIs, and user@domain addresses,
 * while cleaning formatted PSTN numbers and applying dialplan rewrites.
 */
object DialplanEngine {

    fun normalizeNumber(rawInput: String, config: DialplanConfig = DialplanConfig()): String {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return ""

        // Preserve full SIP / SIPS URIs; strip tel: scheme so numbers normalize through dialplan
        val lower = trimmed.lowercase()
        if (lower.startsWith("sip:") || lower.startsWith("sips:")) {
            return trimmed
        }
        val inputAfterScheme = if (lower.startsWith("tel:")) {
            trimmed.substringAfter(":").substringBefore(";").trim()
        } else {
            trimmed
        }
        if (inputAfterScheme.isBlank()) return ""

        // Preserve user@domain addresses (normalize local whitespace only)
        if (inputAfterScheme.contains("@")) {
            val userPart = inputAfterScheme.substringBefore("@").replace(Regex("\\s+"), "")
            val hostPart = inputAfterScheme.substringAfter("@").trim()
            return "$userPart@$hostPart"
        }

        // Preserve PBX feature codes (e.g. *43, *97, *721002, #31#)
        if (inputAfterScheme.startsWith("*") || inputAfterScheme.startsWith("#")) {
            return inputAfterScheme.replace(Regex("[\\s()-]"), "")
        }

        var working = if (config.normalizeFormatting) {
            // Keep leading '+' and digits; drop spaces, parentheses, hyphens, dots
            val hasPlus = inputAfterScheme.startsWith("+")
            val digits = inputAfterScheme.filter { it.isDigit() || it == '*' || it == '#' }
            if (hasPlus) "+$digits" else digits
        } else {
            inputAfterScheme.replace(Regex("\\s+"), "")
        }

        if (config.stripLeadingPlus && working.startsWith("+")) {
            working = working.drop(1)
        }

        if (config.stripDigitsCount > 0 && working.length > config.stripDigitsCount) {
            val leadPlus = working.startsWith("+")
            val body = if (leadPlus) working.drop(1) else working
            if (body.length > config.stripDigitsCount) {
                working = body.drop(config.stripDigitsCount)
            }
        }

        val cleanCountry = config.countryCode.trim().filter { it.isDigit() || it == '+' }
        if (cleanCountry.isNotEmpty() && !working.startsWith("+") && !working.startsWith("00") && working.length in 7..11) {
            val withoutZero = if (working.startsWith("0")) working.drop(1) else working
            val ccDigits = cleanCountry.removePrefix("+")
            val ccNormalized = if (cleanCountry.startsWith("+")) cleanCountry else "+$cleanCountry"
            working = if (ccDigits.isNotEmpty() && withoutZero.length == 10 + ccDigits.length && withoutZero.startsWith(ccDigits)) {
                "+$withoutZero"
            } else {
                "$ccNormalized$withoutZero"
            }
        }

        val cleanPrefix = config.outboundPrefix.trim().filter { it.isDigit() || it == '*' || it == '#' }
        if (cleanPrefix.isNotEmpty() && !working.startsWith(cleanPrefix)) {
            working = "$cleanPrefix$working"
        }

        return working
    }

    fun buildTargetUri(
        rawInput: String,
        domain: String,
        port: String = "5060",
        transport: String = "UDP",
        config: DialplanConfig = DialplanConfig()
    ): String {
        val normalized = normalizeNumber(rawInput, config)
        if (normalized.isBlank()) return ""

        val lower = normalized.lowercase()
        if (lower.startsWith("sip:") || lower.startsWith("sips:")) {
            return normalized
        }

        val cleanTransport = transport.trim().uppercase()
        val scheme = if (cleanTransport == "TLS") "sips" else "sip"
        val cleanDomain = domain.trim()
        val defaultPort = if (cleanTransport == "TLS") "5061" else if (cleanTransport == "WSS") "443" else "5060"
        val cleanPort = port.trim()

        val baseUri = if (normalized.contains("@")) {
            "$scheme:$normalized"
        } else {
            val isRawIpv6 = cleanDomain.count { it == ':' } > 1 && !cleanDomain.startsWith("[")
            val hasExplicitPort = cleanDomain.contains("]:") || (cleanDomain.count { it == ':' } == 1 && !isRawIpv6)
            val hostWithPort = when {
                hasExplicitPort -> cleanDomain
                isRawIpv6 && cleanPort.isNotBlank() && cleanPort != defaultPort -> "[$cleanDomain]:$cleanPort"
                isRawIpv6 -> "[$cleanDomain]"
                cleanPort.isNotBlank() && cleanPort != defaultPort -> "$cleanDomain:$cleanPort"
                else -> cleanDomain
            }
            "$scheme:$normalized@$hostWithPort"
        }

        return when (cleanTransport) {
            "TCP" -> if (baseUri.contains("transport=")) baseUri else "$baseUri;transport=tcp"
            "TLS" -> if (baseUri.contains("transport=")) baseUri else "$baseUri;transport=tls"
            "WSS", "WS" -> if (baseUri.contains("transport=")) baseUri else "$baseUri;transport=wss"
            else -> baseUri
        }
    }
}
