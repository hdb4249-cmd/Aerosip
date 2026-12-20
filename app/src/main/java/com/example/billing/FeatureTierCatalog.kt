package com.example.billing

/**
 * Classifies all AeroSIP capabilities across the Dual-Track Monetization model:
 * - FREE_UNLIMITED: Core softphone features available in Free ad-supported mode
 * - FREE_LIMITED: Major modules usable with daily/lifetime quotas in Free mode
 * - PRO_ONLY: Exclusive high-end enterprise & automation capabilities
 */
enum class FeatureTier(val badgeLabel: String) {
    FREE_UNLIMITED("FREE"),
    FREE_LIMITED("LIMITED"),
    PRO_ONLY("PRO")
}

data class MonetizedFeatureSpec(
    val id: String,
    val title: String,
    val description: String,
    val freeRule: String,
    val proRule: String,
    val tier: FeatureTier
)

object FeatureTierCatalog {

    const val FREE_MAX_PRIMARY_LINES = 3
    const val PRO_MAX_LINES = 10
    const val FREE_DAILY_PROBES_LIMIT = 5
    const val FREE_DAILY_INSPECTOR_LIMIT = 5
    const val FREE_LIFETIME_PBX_IMPORTS_LIMIT = 2

    val features: List<MonetizedFeatureSpec> = listOf(
        // Free Unlimited (Ad-Supported)
        MonetizedFeatureSpec(
            id = "primary_lines",
            title = "Primary SIP / TLS / WSS Lines",
            description = "Core multi-carrier SIP and encrypted WebRTC registration slots.",
            freeRule = "Up to 3 lines",
            proRule = "Up to 10 lines",
            tier = FeatureTier.FREE_UNLIMITED
        ),
        MonetizedFeatureSpec(
            id = "voice_calls",
            title = "HD VoIP Voice Calls & Dialer",
            description = "Unlimited 1-to-1 inbound & outbound SIP calling, DTMF, Hold & Mute.",
            freeRule = "Unlimited",
            proRule = "Unlimited",
            tier = FeatureTier.FREE_UNLIMITED
        ),
        MonetizedFeatureSpec(
            id = "call_logs_ringtones",
            title = "Call History, Contacts & Ringtones",
            description = "Room-persisted call logs, favorites, custom ringtones & alert modes.",
            freeRule = "Included",
            proRule = "Included",
            tier = FeatureTier.FREE_UNLIMITED
        ),
        MonetizedFeatureSpec(
            id = "standard_recordings",
            title = "Manual Call Recording (8 / 16 kHz)",
            description = "Record active calls with configurable 7–90 day auto-purge retention.",
            freeRule = "8 / 16 kHz • Auto-Purge",
            proRule = "Up to 48 kHz + Never Purge",
            tier = FeatureTier.FREE_UNLIMITED
        ),

        // Major Modules with Limited Free Quotas
        MonetizedFeatureSpec(
            id = "extended_lines",
            title = "Extended Multi-Line Slots (4–10)",
            description = "Run 4 to 10 simultaneous trunk or office extension lines.",
            freeRule = "45-min timed pass",
            proRule = "Permanent 10 lines",
            tier = FeatureTier.FREE_LIMITED
        ),
        MonetizedFeatureSpec(
            id = "sip_inspector",
            title = "SIP Packet Inspector",
            description = "Real-time RX/TX signaling headers & SDP payload trace analyzer.",
            freeRule = "$FREE_DAILY_INSPECTOR_LIMIT sessions / day",
            proRule = "Unlimited",
            tier = FeatureTier.FREE_LIMITED
        ),
        MonetizedFeatureSpec(
            id = "network_probes",
            title = "Latency RTT & STUN NAT Probes",
            description = "Live SIP reachability checks and STUN mapped public endpoint lookup.",
            freeRule = "$FREE_DAILY_PROBES_LIMIT probes / day",
            proRule = "Unlimited",
            tier = FeatureTier.FREE_LIMITED
        ),
        MonetizedFeatureSpec(
            id = "pbx_provisioning",
            title = "PBX Auto-Provision & INI/XML Import",
            description = "Bulk extension discovery and INI / XML configuration ingestion.",
            freeRule = "$FREE_LIFETIME_PBX_IMPORTS_LIMIT imports total",
            proRule = "Unlimited",
            tier = FeatureTier.FREE_LIMITED
        ),

        // Pro Subscription Exclusives
        MonetizedFeatureSpec(
            id = "ad_free",
            title = "Ad-Free Workspace",
            description = "Removes all banner advertisements across every screen.",
            freeRule = "Banner ads shown",
            proRule = "100% Ad-Free",
            tier = FeatureTier.PRO_ONLY
        ),
        MonetizedFeatureSpec(
            id = "studio_recording_automation",
            title = "Auto-Record & Studio HD 48 kHz",
            description = "Automatically record calls upon answer in Studio HD & Keep Forever.",
            freeRule = "Locked",
            proRule = "Unlocked",
            tier = FeatureTier.PRO_ONLY
        ),
        MonetizedFeatureSpec(
            id = "call_forwarding_custom_ua",
            title = "Call Forwarding & Custom User-Agent",
            description = "Automatic incoming SIP 302 Moved Temporarily forwarding and custom header branding.",
            freeRule = "Locked",
            proRule = "Unlocked",
            tier = FeatureTier.PRO_ONLY
        )
    )
}
