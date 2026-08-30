package com.example.voip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity

class VoipForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "aerosip_active_call_channel"
        const val NOTIFICATION_ID = 2001

        const val ACTION_START_CALL = "com.example.voip.ACTION_START_CALL"
        const val ACTION_END_CALL = "com.example.voip.ACTION_END_CALL"
        const val ACTION_UPDATE_CALL = "com.example.voip.ACTION_UPDATE_CALL"

        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_CALLER_NUMBER = "extra_caller_number"
        const val EXTRA_CALL_DURATION = "extra_call_duration"

        fun startCallService(context: Context, callerName: String, callerNumber: String) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_START_CALL
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_CALLER_NUMBER, callerNumber)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopCallService(context: Context) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_END_CALL
            }
            context.startService(intent)
        }

        fun updateCallService(context: Context, durationSecs: Int) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_UPDATE_CALL
                putExtra(EXTRA_CALL_DURATION, durationSecs)
            }
            context.startService(intent)
        }
    }

    private var currentCallerName: String = "Active Call"
    private var currentCallerNumber: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_CALL -> {
                currentCallerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Active Call"
                currentCallerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: ""
                val notification = buildNotification("In Call ($currentCallerNumber)", 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                        } else {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                        }
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
            ACTION_UPDATE_CALL -> {
                val duration = intent.getIntExtra(EXTRA_CALL_DURATION, 0)
                val notification = buildNotification("In Call (${formatDuration(duration)})", duration)
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification)
            }
            ACTION_END_CALL -> {
                AeroSipTelecomBridge.notifyDisconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(statusText: String, duration: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endCallIntent = Intent(this, VoipForegroundService::class.java).apply {
            action = ACTION_END_CALL
        }
        val endCallPendingIntent = PendingIntent.getService(
            this,
            1,
            endCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(currentCallerName)
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Call", endCallPendingIntent)
            .build()
    }

    private fun formatDuration(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format("%02d:%02d", mins, secs)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active VoIP Calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing call audio session management"
                setSound(null, null)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
