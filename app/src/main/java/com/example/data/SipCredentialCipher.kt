package com.example.data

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
 * Ciphertext format: `"enc:v1:<base64(iv_12_bytes || ciphertext_with_128bit_tag)>"`
 *
 * - Idempotent: strings already prefixed with `"enc:v1:"` are never double-encrypted.
 * - Backward-compatible: legacy plaintext rows stored before encryption was introduced
 *   decrypt transparently and are upgraded to AES-GCM on next save.
 */
object SipCredentialCipher {
    internal const val CIPHER_PREFIX = "enc:v1:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "aerosip_sip_credential_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128

    private val lock = Any()
    private val secureRandom = SecureRandom()

    @Volatile
    private var jvmFallbackKey: SecretKey? = null

    fun isEncrypted(value: String): Boolean = value.startsWith(CIPHER_PREFIX)

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty() || isEncrypted(plaintext)) return plaintext
        val (key, isAndroidKeyStoreKey) = getOrCreateSecretKey()
        return encryptInternal(plaintext, key, isAndroidKeyStoreKey)
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!isEncrypted(stored)) return stored // Legacy plaintext row
        val (key, _) = getOrCreateSecretKey()
        return decryptWithKey(stored, key)
    }

    internal fun encryptWithKey(plaintext: String, key: SecretKey): String {
        if (plaintext.isEmpty() || isEncrypted(plaintext)) return plaintext
        return encryptInternal(plaintext, key, isAndroidKeyStoreKey = false)
    }

    internal fun decryptWithKey(stored: String, key: SecretKey): String {
        if (stored.isEmpty()) return ""
        if (!isEncrypted(stored)) return stored
        val encoded = stored.removePrefix(CIPHER_PREFIX)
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
        isAndroidKeyStoreKey: Boolean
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
        return CIPHER_PREFIX + combined.toByteString().base64()
    }

    private fun getOrCreateSecretKey(): Pair<SecretKey, Boolean> {
        synchronized(lock) {
            try {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                if (existing != null) {
                    return existing to true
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
                return keyGenerator.generateKey() to true
            } catch (_: Throwable) {
                // Non-Android JVM test environment fallback: ephemeral in-memory AES-256 key
                val existingFallback = jvmFallbackKey
                if (existingFallback != null) {
                    return existingFallback to false
                }
                val keyGen = KeyGenerator.getInstance("AES")
                keyGen.init(256, secureRandom)
                val generated = keyGen.generateKey()
                jvmFallbackKey = generated
                return generated to false
            }
        }
    }
}
