package com.example.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig
import java.security.MessageDigest

/**
 * Verifies APK signing-certificate SHA-256 (and optional Play Store installer source)
 * to block repackaged / re-signed builds.
 *
 * Configure `PLAY_APP_SIGNING_SHA256` with your Play App Signing certificate fingerprint
 * (from Play Console -> Setup -> App integrity), NOT your upload key.
 */
object AppIntegrityGuard {

    private const val PLAY_STORE_PACKAGE = "com.android.vending"
    private const val SHA256_BYTES = 32

    /**
     * True when a non-blank `PLAY_APP_SIGNING_SHA256` was supplied at build time.
     */
    val isCertPinConfigured: Boolean
        get() = BuildConfig.EXPECTED_PLAY_CERT_SHA256.isNotBlank()

    fun isGenuineBuild(context: Context, requirePlayStore: Boolean = false): Boolean {
        if (BuildConfig.DEBUG) return true
        val configuredHex = BuildConfig.EXPECTED_PLAY_CERT_SHA256
        if (configuredHex.isNotBlank()) {
            val expectedBytes = parseSha256Hex(configuredHex) ?: return false
            if (!isSignatureValid(context, expectedBytes)) return false
        }
        if (requirePlayStore && !isInstalledFromPlayStore(context)) return false
        return true
    }

    internal fun parseSha256Hex(raw: String): ByteArray? {
        val cleaned = raw.trim().lowercase().replace(":", "").replace(" ", "")
        if (cleaned.length != SHA256_BYTES * 2) return null
        return try {
            ByteArray(SHA256_BYTES) { index ->
                val offset = index * 2
                cleaned.substring(offset, offset + 2).toInt(16).toByte()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    internal fun verifySignatureBytes(signatureBytes: ByteArray, expectedSha256: ByteArray): Boolean {
        if (expectedSha256.size != SHA256_BYTES) return false
        return try {
            val actual = MessageDigest.getInstance("SHA-256").digest(signatureBytes)
            MessageDigest.isEqual(actual, expectedSha256)
        } catch (_: Throwable) {
            false
        }
    }

    private fun isSignatureValid(context: Context, expectedBytes: ByteArray): Boolean {
        return try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo ?: return false
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                ).signatures
            } ?: return false

            signatures.any { sig ->
                verifySignatureBytes(sig.toByteArray(), expectedBytes)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun isInstalledFromPlayStore(context: Context): Boolean {
        return try {
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager
                    .getInstallSourceInfo(context.packageName)
                    .installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
            installer == PLAY_STORE_PACKAGE
        } catch (_: Throwable) {
            false
        }
    }
}
