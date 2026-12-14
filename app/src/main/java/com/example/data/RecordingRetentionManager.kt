package com.example.data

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
