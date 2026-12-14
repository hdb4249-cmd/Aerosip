package com.example.voip

import android.content.Context
import android.os.PowerManager

object ProximityManager {
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquireProximityWakeLock(context: Context) {
        if (wakeLock?.isHeld == true) return

        try {
            val appCtx = context.applicationContext ?: context
            val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val field = PowerManager::class.java.getField("PROXIMITY_SCREEN_OFF_WAKE_LOCK").getInt(null)
            if (powerManager?.isWakeLockLevelSupported(field) == true) {
                wakeLock = powerManager.newWakeLock(field, "AeroSip:ProximityWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(120 * 60 * 1000L) // Safe max timeout 2 hours
                }
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun releaseProximityWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}
        wakeLock = null
    }
}
