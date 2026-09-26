# Comprehensive Telephony Upgrades & Repository Integration Plan

This plan organizes the sequential upgrade of all four telecommunications modules and the client engine based on the open-source repositories provided (**Linphone Android, Asterisk, FreeSWITCH, FusionPBX, Janus Gateway, LiveKit, Kamailio, Pipecat, Vocode, Bolna, OpenACD, and Vicidial WS Wallboard**).

---

## User Review & Critical Decisions

> [!IMPORTANT]
> **Sequential Multi-Repo Upgrade Strategy**
> - **Execution Approach**: Upgrade each module one-by-one with full schema ingestion, live protocol connectors, and automated test coverage.
> - **Unified Universal Ingestor**: Expand `PbxConfigParser.kt` to natively recognize configuration formats and schemas from **all 12 repositories**.
> - **Integrated AI & WebRTC Bridges**:
>   - **Pipecat / Vocode / Bolna**: Frame-based real-time conversational voice pipelines (`AudioFrame`, `TranscriptionFrame`, `BotSpeechFrame`).
>   - **Janus / LiveKit / Kamailio**: WSS SIP gateway and WebRTC SDP/ICE candidate interchange schemas.
>   - **Vicidial / OpenACD**: Real-time WebSocket agent telemetry and queue skill dispatchers.

---

## 1. Repository-to-Module Upgrade Specifications

```
┌──────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                  REFERENCE REPOSITORIES MAPPING                                  │
├───────────────────────────────┬──────────────────────────────────┬───────────────────────────────┤
│ Module Domain                 │ Target Repositories              │ Upgrades & Engine Additions   │
├───────────────────────────────┼──────────────────────────────────┼───────────────────────────────┤
│ Client Engine                 │ • belledonne/linphone-android    │ Low-latency Opus jitter buf,  │
│                               │                                  │ background TLS keepalives     │
├───────────────────────────────┼──────────────────────────────────┼───────────────────────────────┤
│ Module 1: PBX Core            │ • asterisk/asterisk              │ AMI / ARI event connector,    │
│                               │ • signalwire/freeswitch          │ FreeSWITCH ESL socket schema, │
│                               │ • fusionpbx/fusionpbx            │ FusionPBX XML domain parser,  │
│                               │ • freepbx/freepbx                │ FreePBX REST/GraphQL schema   │
├───────────────────────────────┼──────────────────────────────────┼───────────────────────────────┤
│ Module 2: WebRTC / WSS Media  │ • meetecho/janus-gateway         │ Janus SIP plugin (janus.js),  │
│                               │ • livekit/livekit                │ LiveKit RTC room token parser,│
│                               │ • kamailio/kamailio              │ Kamailio WSS dispatch rules   │
├───────────────────────────────┼──────────────────────────────────┼───────────────────────────────┤
│ Module 3: AI Voice IVR        │ • pipecat-ai/pipecat             │ Pipecat pipeline frame events,│
│                               │ • vocodedev/vocode-core          │ Vocode conversational actions,│
│                               │ • bolna-ai/bolna                 │ Bolna VoiceBot state machine, │
│                               │ • livekit/agents                 │ LiveKit Agent worker frames   │
├───────────────────────────────┼──────────────────────────────────┼───────────────────────────────┤
│ Module 4: Call Center ACD     │ • OpenACD/OpenACD                │ Skill-based agent queuing,    │
│                               │ • iamacarpet/vicidial-ws-wall    │ Vicidial WS telemetry stream, │
│                               │ • fusionpbx/fusionpbx            │ FusionPBX ACD queue monitor   │
└───────────────────────────────┴──────────────────────────────────┴───────────────────────────────┘
```

---

## 2. Phase-by-Phase Upgrade Roadmap

```
  ┌──────────────────────────────────────────────────────────────────────────────────┐
  │                           SEQUENTIAL UPGRADE WORKFLOW                            │
  └──────────────────────────────────────────────────────────────────────────────────┘
     [Phase 1: PBX Core & FreePBX / FusionPBX Ingestion]
        ├── Ingest FusionPBX XML & FreePBX JSON schemas into PbxConfigParser
        └── Add Asterisk ARI & FreeSWITCH ESL event schemas
                         │
                         ▼
     [Phase 2: WebRTC Gateway & Kamailio / Janus / LiveKit Connectors]
        ├── Add Janus SIP plugin WSS transaction protocol parser
        └── Add LiveKit Room & Token SDP negotiation bridge
                         │
                         ▼
     [Phase 3: AI Voice IVR Frame Pipelines (Pipecat / Vocode / Bolna)]
        ├── Build Pipecat frame processor (AudioFrame, TextFrame, Interruption)
        └── Connect Bolna conversational state engine to CallScreen overlay
                         │
                         ▼
     [Phase 4: Call Center Wallboard & Vicidial WS Telemetry]
        ├── Ingest Vicidial WebSocket agent state packet parser
        └── Implement OpenACD skill routing & real-time queue graphs
                         │
                         ▼
     [Phase 5: Automated Test Suite Expansion & Compilation]
        ├── Add Robolectric tests for all new schemas & stream handlers
        └── Run compile_applet and test suites (100% pass target)
```

---

## 3. Detailed Component Architecture

### 1. `PbxConfigParser.kt` Universal Expansion
- Ingest Asterisk `pjsip.conf`, FreeSWITCH XML, **FusionPBX XML domains**, **FreePBX JSON extensions**, and **Kamailio dispatcher routing lists**.
- Expose ready-to-run presets for all 12 repositories.

### 2. `WebRtcGatewayBridge.kt` (Janus & LiveKit Connector)
- Parse Janus SIP plugin JSON messages (`register`, `call`, `accept`, `hangup`).
- Generate LiveKit room connection parameters and DTLS-SRTP cryptographic fingerprints.

### 3. `PipecatVoicePipeline.kt` (Pipecat, Vocode & Bolna Engine)
- Frame-based streaming pipeline:
  - `InputAudioRawFrame` (PCM 16-bit 16kHz / Opus 48kHz).
  - `TranscriptionFrame` (STT output from Whisper / Deepgram).
  - `LLMResponseFrame` (Conversational output from GPT / Gemini / Claude).
  - `TTSAudioFrame` (Synthesized voice audio).
  - `UserInterruptionFrame` (Barge-in / speech cut-off handler).

### 4. `VicidialWallboardConnector.kt` (Vicidial & OpenACD ACD)
- Parse Vicidial WebSocket wallboard streams (`LIVE_AGENTS`, `CALLS_WAITING`, `DROP_PERCENTAGE`, `CAMPAIGN_STATS`).
- Live agent status updates integrated with `AcdQueueScreen.kt`.

---

## 4. Verification Plan

1. **Unit & Protocol Tests**:
   - `PipecatVoicePipelineTest.kt`: Verifies audio frame processing and barge-in interruption.
   - `WebRtcGatewayTest.kt`: Verifies Janus and LiveKit token/SDP negotiation.
   - `VicidialWallboardTest.kt`: Verifies WebSocket wallboard packet parsing.
   - `ExpandedPbxParserTest.kt`: Verifies FusionPBX, FreePBX, and Kamailio configs.
2. **Build Verification**:
   - Run `gradle :app:testDebugUnitTest`.
   - Run `compile_applet` to ensure error-free compilation.
