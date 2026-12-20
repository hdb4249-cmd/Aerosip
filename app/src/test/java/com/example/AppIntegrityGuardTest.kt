package com.example

import com.example.security.AppIntegrityGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class AppIntegrityGuardTest {

    @Test
    fun parseSha256HexAcceptsPlainAndColonSeparatedHex() {
        val sampleBytes = "aerosip-test-cert".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(sampleBytes)
        val plainHex = digest.joinToString("") { "%02x".format(it) }
        val colonHex = digest.joinToString(":") { "%02X".format(it) }

        val parsedPlain = AppIntegrityGuard.parseSha256Hex(plainHex)
        val parsedColon = AppIntegrityGuard.parseSha256Hex(colonHex)

        assertNotNull(parsedPlain)
        assertNotNull(parsedColon)
        assertEquals(32, parsedPlain!!.size)
        assertTrue(parsedPlain.contentEquals(digest))
        assertTrue(parsedColon!!.contentEquals(digest))
    }

    @Test
    fun parseSha256HexRejectsMalformedOrPlaceholderValues() {
        assertNull(AppIntegrityGuard.parseSha256Hex(""))
        assertNull(AppIntegrityGuard.parseSha256Hex("REPLACE_WITH_PLAY_APP_SIGNING_SHA256"))
        assertNull(AppIntegrityGuard.parseSha256Hex("abcd"))
        assertNull(AppIntegrityGuard.parseSha256Hex("zz".repeat(32)))
    }

    @Test
    fun verifySignatureBytesMatchesExpectedAndRejectsTampered() {
        val certBytes = "genuine-signing-certificate".toByteArray()
        val tamperedBytes = "repackaged-signing-certificate".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(certBytes)

        assertTrue(AppIntegrityGuard.verifySignatureBytes(certBytes, expected))
        assertFalse(AppIntegrityGuard.verifySignatureBytes(tamperedBytes, expected))
        assertFalse(AppIntegrityGuard.verifySignatureBytes(certBytes, ByteArray(16)))
    }
}
