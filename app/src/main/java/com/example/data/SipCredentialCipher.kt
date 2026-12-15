package com.example.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts SIP account passwords at rest using an Android Keystore-backed
 * 256-bit AES/GCM/NoPadding secret key.
 *
 * Ciphertext formats:
 * - Real Android devices (AndroidKeyStore): `"enc:v1:ks:<base64(iv_12_bytes || ciphertext_with_128bit_tag)>"`
 * - JVM / Robolectric unit tests only:      `"enc:v1:jvm:<base64(iv_12_bytes || ciphertext_with_128bit_tag)>"`
 * - Legacy v1 rows (read-compatible):       `"enc:v1:<base64(...)>"`
 *
 * Security guarantees:
 * - Thread-safe Keystore key provisioning via `@Synchronized` [getOrCreateAndroidKeyStoreKey] so
 *   concurrent first-launch coroutines never overwrite a freshly generated key.
 * - Never silently falls back to a hardcoded/static key on real Android devices when AndroidKeyStore
 *   throws a transient exception (preventing permanent credential corruption on subsequent launches).
 * - Idempotent: strings already encrypted are never double-encrypted.
 * - Backward-compatible: legacy plaintext rows decrypt transparently and upgrade on next save.
 */
object SipCredentialCipher {
    internal const val KEYSTORE_PREFIX = "enc:v1:ks:"
    internal const val JVM_TEST_PREFIX = "enc:v1:jvm:"
    internal const val LEGACY_PREFIX = "enc:v1:"

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "aerosip_sip_credential_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128

    private val secureRandom = SecureRandom()

    @Volatile
    private var jvmFallbackKey: SecretKey? = null

    private fun isJvmOrRobolectricTestEnv(): Boolean = try {
        val fp = Build.FINGERPRINT
        fp == null || fp.equals("robolectric", ignoreCase = true)
    } catch (_: Throwable) {
        true
    }

    fun isEncrypted(value: String): Boolean =
        value.startsWith(KEYSTORE_PREFIX) ||
            value.startsWith(JVM_TEST_PREFIX) ||
            value.startsWith(LEGACY_PREFIX)

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty() || isEncrypted(plaintext)) return plaintext
        return if (isJvmOrRobolectricTestEnv()) {
            encryptInternal(
                plaintext = plaintext,
                key = getOrCreateJvmTestKey(),
                isAndroidKeyStoreKey = false,
                prefix = JVM_TEST_PREFIX
            )
        } else {
            // Never silently fall back to a hardcoded/ephemeral key on real Android devices
            val key = getOrCreateAndroidKeyStoreKey()
            encryptInternal(
                plaintext = plaintext,
                key = key,
                isAndroidKeyStoreKey = true,
                prefix = KEYSTORE_PREFIX
            )
        }
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!isEncrypted(stored)) return stored // Legacy plaintext row
        return when {
            stored.startsWith(JVM_TEST_PREFIX) -> {
                if (!isJvmOrRobolectricTestEnv()) return ""
                decryptWithKey(stored, getOrCreateJvmTestKey())
            }
            stored.startsWith(KEYSTORE_PREFIX) -> {
                val key = if (isJvmOrRobolectricTestEnv()) {
                    getOrCreateJvmTestKey()
                } else {
                    try {
                        getOrCreateAndroidKeyStoreKey()
                    } catch (_: Throwable) {
                        return ""
                    }
                }
                decryptWithKey(stored, key)
            }
            else -> {
                // Backward-compatible legacy "enc:v1:" prefix
                val key = if (isJvmOrRobolectricTestEnv()) {
                    getOrCreateJvmTestKey()
                } else {
                    try {
                        getOrCreateAndroidKeyStoreKey()
                    } catch (_: Throwable) {
                        return ""
                    }
                }
                decryptWithKey(stored, key)
            }
        }
    }

    internal fun encryptWithKey(plaintext: String, key: SecretKey): String {
        if (plaintext.isEmpty() || isEncrypted(plaintext)) return plaintext
        return encryptInternal(
            plaintext = plaintext,
            key = key,
            isAndroidKeyStoreKey = false,
            prefix = JVM_TEST_PREFIX
        )
    }

    internal fun decryptWithKey(stored: String, key: SecretKey): String {
        if (stored.isEmpty()) return ""
        if (!isEncrypted(stored)) return stored
        val encoded = when {
            stored.startsWith(KEYSTORE_PREFIX) -> stored.removePrefix(KEYSTORE_PREFIX)
            stored.startsWith(JVM_TEST_PREFIX) -> stored.removePrefix(JVM_TEST_PREFIX)
            else -> stored.removePrefix(LEGACY_PREFIX)
        }
        val payload = encoded.decodeBase64()?.toByteArray() ?: return ""
        val minLength = GCM_IV_LENGTH_BYTES + (GCM_TAG_LENGTH_BITS / 8)
        if (payload.size <= minLength) return ""
        return try {
            val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val cipherBytes = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun encryptInternal(
        plaintext: String,
        key: SecretKey,
        isAndroidKeyStoreKey: Boolean,
        prefix: String
    ): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv: ByteArray
        if (isAndroidKeyStoreKey) {
            // AndroidKeyStore requires randomized encryption (provider generates fresh 12-byte IV)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            iv = cipher.iv
        } else {
            iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        }
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return prefix + combined.toByteString().base64()
    }

    @Synchronized
    private fun getOrCreateAndroidKeyStoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                return existing
            }
        }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    @Synchronized
    private fun getOrCreateJvmTestKey(): SecretKey {
        val existingFallback = jvmFallbackKey
        if (existingFallback != null) {
            return existingFallback
        }
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256, secureRandom)
        val generated = keyGen.generateKey()
        jvmFallbackKey = generated
        return generated
    }
}
