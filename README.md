# AeroSIP Softphone

AeroSIP Softphone is a native Android SIP & VoIP client built with Kotlin, Jetpack Compose (Material 3), Room, Android Telecom, and the Linphone Android SDK.

## Key Capabilities

- **Multi-Account SIP & WSS Calling:** Process-wide shared Linphone native Core with thread-safe JNI dispatch, UDP/TCP/TLS/WSS transport support, SRTP/ZRTP/DTLS encryption options, Call Waiting (Hold & Answer / Swap Line), Blind Transfer (SIP REFER & SIP 302), and Call Recording.
- **PBX Provisioning:** Built-in parsers for Asterisk PJSIP (`pjsip.conf`), FreeSWITCH Directory XML, and FusionPBX Multi-Tenant XML without fabricating credentials.
- **Security & Reliability:** Android Keystore AES-256-GCM encryption at rest for SIP passwords, SQLite pre-open integrity verification with dynamic runtime recovery, 2-hour call WakeLock + WifiLock, and FCM push wake-up synchronization.
- **Monetization & Diagnostics:** Google Play Billing subscriptions with OAuth-verified account attribution, live SIP diagnostics logs, STUN/NAT diagnostics, and latency telemetry.

## Release Checklist

1. **AdMob Production IDs:** Replace the sample test IDs (`admob_app_id` and `admob_banner_unit_id`) in `app/src/main/res/values/strings.xml` before shipping to Google Play. `AdSdkRuntimePolicy` automatically blocks sample test IDs in all builds until real production IDs are configured.
2. **Release Signing:** Provide `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables (or place `my-upload-key.jks` at the repository root) when assembling signed release builds. R8 minification and resource shrinking are enabled for release builds.

## Building & Testing

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## License

Licensed under **GPL-3.0-or-later** due to linking `org.linphone:linphone-sdk-android` (unless a separate commercial license from Belledonne Communications applies). See [LICENSE](LICENSE).
