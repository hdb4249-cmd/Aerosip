package com.example.voip.test

enum class TestDomain(val displayName: String, val description: String) {
    REGISTRATION("Registration", "SIP registration across UDP, TCP, TLS & Digest Auth"),
    TELEPHONY("Telephony Signaling", "Call setup, Hold/Resume, REFER transfer, Conference & DTMF"),
    MEDIA("Media & Codecs", "Opus, PCMU, PCMA audio pipelines & jitter buffer constraints"),
    NAT_TRAVERSAL("NAT & STUN/ICE", "STUN address discovery, ICE candidates & NAT keep-alives"),
    PBX_PROVISIONING("PBX Auto-Provision", "ICTPBX REST discovery, token auth & SIPBXGO dialplans"),
    PBX_PARSER("PBX Repos", "Asterisk PJSIP, FreeSWITCH Sofia XML & FusionPBX Ingestion"),
    WEBRTC_WSS("WebRTC & WSS Gate", "Janus WebRTC gateway, LiveKit SFU & Kamailio WSS Bridge"),
    AI_VOICE("AI Voice IVR", "Pipecat frame processor, Vocode actions & Bolna pipelines"),
    CALL_CENTER("ACD & Wallboards", "Vicidial wallboard metrics, OpenACD skill routing & Queue dispatch")
}

enum class TestStatus {
    IDLE,
    RUNNING,
    PASSED,
    FAILED,
    SKIPPED
}

data class VoipTestCase(
    val id: String,
    val domain: TestDomain,
    val title: String,
    val description: String,
    val transportOrProtocol: String = "SIP / UDP",
    val expectedOutcome: String
)

data class VoipTestResult(
    val testId: String,
    val status: TestStatus = TestStatus.IDLE,
    val durationMs: Long = 0L,
    val assertionSummary: String = "",
    val capturedPackets: List<String> = emptyList(),
    val errorMessage: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class TestSuiteSummary(
    val totalTests: Int = 0,
    val passedTests: Int = 0,
    val failedTests: Int = 0,
    val runningTests: Int = 0,
    val pendingTests: Int = 0,
    val totalDurationMs: Long = 0L
) {
    val passRatePercentage: Int
        get() = if (totalTests > 0) ((passedTests.toFloat() / totalTests.toFloat()) * 100).toInt() else 0
}
