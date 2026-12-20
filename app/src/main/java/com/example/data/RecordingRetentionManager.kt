package com.example.data

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Pure policy & filename helper for customizable call recordings:
 * - Quality tiers: Standard (8 kHz), Balanced (16 kHz), Studio HD (48 kHz)
 * - Auto-purge retention periods (7, 14, 30, 90 days, or 0 = Keep Forever)
 */
object RecordingRetentionManager {

    const val QUALITY_STANDARD_8K = "Standard (8 kHz WAV)"
    const val QUALITY_BALANCED_16K = "Balanced (16 kHz WAV)"
    const val QUALITY_STUDIO_HD_48K = "Studio HD (48 kHz WAV)"

    const val MS_PER_DAY = 86_400_000L

    val QUALITY_OPTIONS = listOf(
        QUALITY_STANDARD_8K,
        QUALITY_BALANCED_16K,
        QUALITY_STUDIO_HD_48K
    )

    val RETENTION_OPTIONS_DAYS = listOf(7, 14, 30, 90, 0)

    fun qualityTag(quality: String): String = when (quality) {
        QUALITY_STANDARD_8K -> "std8k"
        QUALITY_STUDIO_HD_48K -> "hd48k"
        else -> "wb16k"
    }

    fun buildRecordingFileName(quality: String, timestampMs: Long): String {
        val tag = qualityTag(quality)
        return "call_${tag}_${timestampMs}.wav"
    }

    fun sampleRateForQuality(quality: String): Int = when (quality) {
        QUALITY_STANDARD_8K -> 8000
        QUALITY_STUDIO_HD_48K -> 48000
        else -> 16000
    }

    fun parseQualityBadge(fileName: String): String {
        val lower = fileName.lowercase(Locale.US)
        return when {
            lower.contains("hd48k") -> "48 kHz HD"
            lower.contains("std8k") -> "8 kHz"
            else -> "16 kHz"
        }
    }

    /**
     * Reads exact recording duration from a PCM WAV file's RIFF header (`fmt ` byteRate and
     * `data` chunk size). Returns null if the file is missing, not a valid WAV, or incomplete.
     */
    fun readWavDurationSeconds(file: File): Int? {
        if (!file.isFile || file.length() <= 44L) return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val fileLength = raf.length()
                val header = ByteArray(12)
                raf.readFully(header)
                val riff = String(header, 0, 4, Charsets.US_ASCII)
                val wave = String(header, 8, 4, Charsets.US_ASCII)
                if (riff != "RIFF" || wave != "WAVE") return null

                var byteRate = 0L
                var dataSize = -1L
                var pos = 12L
                val chunkHeader = ByteArray(8)

                while (pos + 8L <= fileLength) {
                    raf.seek(pos)
                    raf.readFully(chunkHeader)
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = readUInt32LE(chunkHeader, 4)
                    val payloadStart = pos + 8L

                    when (chunkId) {
                        "fmt " -> {
                            if (chunkSize >= 16L && payloadStart + 12L <= fileLength) {
                                val fmtBytes = ByteArray(12)
                                raf.readFully(fmtBytes)
                                byteRate = readUInt32LE(fmtBytes, 8)
                            }
                        }
                        "data" -> {
                            dataSize = if (chunkSize > 0L) {
                                chunkSize.coerceAtMost((fileLength - payloadStart).coerceAtLeast(0L))
                            } else {
                                (fileLength - payloadStart).coerceAtLeast(0L)
                            }
                        }
                    }

                    if (byteRate > 0L && dataSize >= 0L) break
                    val paddedSize = chunkSize + (chunkSize and 1L)
                    if (paddedSize < 0L) break
                    pos = payloadStart + paddedSize
                }

                if (byteRate <= 0L) return null
                val effectiveDataBytes = if (dataSize >= 0L) dataSize else (fileLength - 44L).coerceAtLeast(0L)
                (effectiveDataBytes / byteRate).coerceIn(0L, 86_400L).toInt()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long {
        return (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
    }

    fun estimateDurationSeconds(fileName: String, sizeBytes: Long): Int {
        val lower = fileName.lowercase(Locale.US)
        val bytesPerSecond = when {
            lower.contains("hd48k") -> 96_000L
            lower.contains("wb16k") -> 32_000L
            else -> 16_000L
        }
        return (sizeBytes / bytesPerSecond).coerceIn(1L, 3600L).toInt()
    }

    fun isExpired(
        fileTimestampMs: Long,
        retentionDays: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (retentionDays <= 0) return false
        val maxAgeMs = retentionDays * MS_PER_DAY
        return (nowMs - fileTimestampMs) >= maxAgeMs
    }

    fun daysUntilPurge(
        fileTimestampMs: Long,
        retentionDays: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Int? {
        if (retentionDays <= 0) return null
        val expiryMs = fileTimestampMs + (retentionDays * MS_PER_DAY)
        val remainingMs = (expiryMs - nowMs).coerceAtLeast(0L)
        return ((remainingMs + MS_PER_DAY - 1L) / MS_PER_DAY).toInt()
    }

    fun formatRetentionLabel(days: Int): String = when {
        days <= 0 -> "Never Purge"
        else -> "$days Days"
    }
}
