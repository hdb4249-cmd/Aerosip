package com.example.voip

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.SettingsPreferences

object CallAlertManager {
    private var ringtone: Ringtone? = null
    private var previewRingtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var isAlerting = false

    fun resolveRingtoneUri(context: Context, prefs: SettingsPreferences = SettingsPreferences(context)): Uri? {
        if (prefs.ringtoneMode == "Custom" && prefs.customRingtoneUri.isNotBlank()) {
            try {
                val parsed = Uri.parse(prefs.customRingtoneUri)
                if (parsed != null && parsed != Uri.EMPTY) return parsed
            } catch (_: Exception) {}
        }
        return RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
    }

    fun getRingtoneDisplayTitle(context: Context, uri: Uri?): String {
        if (uri == null || uri == Uri.EMPTY) return "Silent / None"
        return try {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: "Custom Ringtone"
        } catch (_: Exception) {
            "Custom Ringtone"
        }
    }

    @Synchronized
    fun startIncomingCallAlert(context: Context) {
        if (isAlerting) return
        stopPreview()

        val prefs = SettingsPreferences(context)
        val mode = prefs.callNotificationMode
        if (mode == "Silent") return

        isAlerting = true
        val shouldPlayRing = mode == "Ring + Vibrate" || mode == "Ring Only"
        val shouldVibrate = mode == "Ring + Vibrate" || mode == "Vibrate Only"

        try {
            if (shouldPlayRing) {
                val alertUri = resolveRingtoneUri(context, prefs)
                if (alertUri != null && alertUri != Uri.EMPTY) {
                    ringtone = RingtoneManager.getRingtone(context, alertUri)?.apply {
                        audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            isLooping = true
                        }
                        play()
                    }
                }
            }

            if (shouldVibrate) {
                vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }

                val pattern = longArrayOf(0, 1000, 1000)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun previewRingtone(context: Context): Boolean {
        stopPreview()
        val prefs = SettingsPreferences(context)
        if (prefs.callNotificationMode == "Silent" || prefs.callNotificationMode == "Vibrate Only") {
            return false
        }
        return try {
            val uri = resolveRingtoneUri(context, prefs) ?: return false
            val r = RingtoneManager.getRingtone(context, uri) ?: return false
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            r.play()
            previewRingtone = r
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun stopPreview() {
        try {
            previewRingtone?.stop()
        } catch (_: Exception) {}
        previewRingtone = null
    }

    @Synchronized
    fun stopAlert() {
        stopPreview()
        if (!isAlerting) return
        isAlerting = false

        try {
            ringtone?.stop()
            ringtone = null
        } catch (_: Exception) {}

        try {
            vibrator?.cancel()
            vibrator = null
        } catch (_: Exception) {}
    }
}
