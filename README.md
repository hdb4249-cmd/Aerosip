# AeroSIP Softphone

AeroSIP Softphone is a native Android SIP & VoIP client built with Kotlin, Jetpack Compose (Material 3), Room, Android Telecom, and a **100% permissive (zero-GPL / zero-LGPL) Baresip + libre native SIP/RTP engine**.

## Key Capabilities

- **Permissive Native SIP & Media Engine (BSD-3-Clause / Apache-2.0):** Process-wide `BaresipCoreHost` + thread-safe C11 JNI bridge (`libaerosip_baresip.so`) linking `baresip`, `libre`, `libopus`, and `OpenSSL 3.x` with Android 15/16 16KB ELF page-size alignment. Supports multi-account UDP/TCP/TLS, SRTP/DTLS-SRTP, STUN/TURN/ICE, Call Waiting (Hold & Answer / Swap Line), Blind Transfer (`REFER`), RFC 3261 `302 Moved Temporarily` unanswered call forwarding, live RTCP metrics, and proprietary pure-C WAV `aufilt` call recording (zero LGPL `libsndfile`).
- **PBX Provisioning:** Built-in parsers for Asterisk PJSIP (`pjsip.conf`), FreeSWITCH Directory XML, and FusionPBX Multi-Tenant XML without fabricating credentials.
- **Security & Reliability:** Android Keystore AES-256-GCM encryption at rest for SIP passwords, SQLite pre-open integrity verification with dynamic runtime recovery, 2-hour call WakeLock + WifiLock, `AudioFocusRequest` voice communication routing, Digest hash redaction in SIP logs, and FCM push wake-up synchronization.
- **Monetization & Diagnostics:** Google Play Billing subscriptions with OAuth-verified account attribution, live SIP diagnostics logs, STUN/NAT diagnostics, and latency telemetry.

## Building Native BSD/Apache Libraries (One-Time Setup)

Install Android NDK r26+ (r27+ recommended for 16KB page alignment) and CMake 3.22+, then run:

```bash
export ANDROID_NDK_HOME=/path/to/android-ndk
./scripts/build_baresip_android.sh
```

This compiles `libssl.a`, `libcrypto.a`, `libopus.a`, `libre.a`, and `libbaresip.a` (strictly BSD/Apache static modules — no `bcg729`, `ffmpeg`, `libsndfile`, or `zrtpcpp`) into `app/src/main/cpp/prebuilt/<abi>/`. Once prebuilts exist, Gradle automatically enables the native CMake build for `libaerosip_baresip.so`.

## Building & Testing

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## Release Checklist

1. **AdMob Production IDs:** Replace the sample test IDs (`admob_app_id` and `admob_banner_unit_id`) in `app/src/main/res/values/strings.xml` before shipping to Google Play. `AdSdkRuntimePolicy` automatically blocks sample test IDs in all builds until real production IDs are configured.
2. **Release Signing:** Provide `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables (or place `my-upload-key.jks` at the repository root) when assembling signed release builds. R8 minification and resource shrinking are enabled for release builds.

## License

Proprietary / Closed-Source compatible — links only permissive **BSD-3-Clause** (`baresip`, `libre`, `libopus`) and **Apache-2.0** (`OpenSSL 3.x`, AndroidX, OkHttp) libraries. See [LICENSE](LICENSE).
