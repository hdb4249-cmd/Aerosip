package com.example.voip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.*
import java.util.Locale

/**
 * VoipForegroundService keeps the AeroSIP process, network sockets (UDP, TCP, TLS, WSS),
 * and NAT pinholes alive in the background when SIP accounts are registered, manages
 * high-priority full-screen incoming call alerts with Answer/Decline actions, and maintains
 * active call audio/video sessions.
 */
class VoipForegroundService : Service() {

    companion object {
        const val KEEPALIVE_CHANNEL_ID = "aerosip_registration_keepalive_channel"
        const val INCOMING_CALL_CHANNEL_ID = "aerosip_incoming_call_channel"
        const val ACTIVE_CALL_CHANNEL_ID = "aerosip_active_call_channel"

        const val NOTIFICATION_ID_KEEPALIVE = 2000
        const val NOTIFICATION_ID_CALL = 2001

        const val ACTION_START_KEEPALIVE = "com.example.voip.ACTION_START_KEEPALIVE"
        const val ACTION_STOP_KEEPALIVE = "com.example.voip.ACTION_STOP_KEEPALIVE"
        const val ACTION_INCOMING_CALL = "com.example.voip.ACTION_INCOMING_CALL"
        const val ACTION_START_CALL = "com.example.voip.ACTION_START_CALL"
        const val ACTION_UPDATE_CALL = "com.example.voip.ACTION_UPDATE_CALL"
        const val ACTION_END_CALL = "com.example.voip.ACTION_END_CALL"
        const val ACTION_STOP_CALL_SERVICE = "com.example.voip.ACTION_STOP_CALL_SERVICE"

        const val ACTION_ANSWER_CALL = "com.example.voip.ACTION_ANSWER_CALL"
        const val ACTION_DECLINE_CALL = "com.example.voip.ACTION_DECLINE_CALL"

        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_CALLER_NUMBER = "extra_caller_number"
        const val EXTRA_CALL_DURATION = "extra_call_duration"
        const val EXTRA_REGISTERED_COUNT = "extra_registered_count"
        const val EXTRA_ACCOUNT_NAME = "extra_account_name"
        const val EXTRA_IS_VIDEO = "extra_is_video"

        @Volatile
        var isServiceActive: Boolean = false
            private set

        // Static action listener for notification button clicks (Answer / Decline / Hang Up)
        var onCallActionListener: ((action: String) -> Unit)? = null

        // Dispatched every 25s while lines are registered to refresh SIP NAT bindings & WSS pings
        var onKeepAliveTickListener: (() -> Unit)? = null

        private fun safeStartForegroundService(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                try {
                    context.startService(intent)
                } catch (_: Throwable) {}
            }
        }

        private fun safeDispatchToRunningService(context: Context, intent: Intent) {
            if (!isServiceActive) return
            try {
                context.startService(intent)
            } catch (_: Throwable) {}
        }

        fun startKeepAlive(context: Context, registeredCount: Int, primaryAccountName: String) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_START_KEEPALIVE
                putExtra(EXTRA_REGISTERED_COUNT, registeredCount)
                putExtra(EXTRA_ACCOUNT_NAME, primaryAccountName)
            }
            safeStartForegroundService(context, intent)
        }

        fun stopKeepAlive(context: Context) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_STOP_KEEPALIVE
            }
            safeDispatchToRunningService(context, intent)
        }

        fun reportIncomingCall(
            context: Context,
            callerName: String,
            callerNumber: String,
            isVideo: Boolean = false
        ) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_INCOMING_CALL
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_CALLER_NUMBER, callerNumber)
                putExtra(EXTRA_IS_VIDEO, isVideo)
            }
            safeStartForegroundService(context, intent)
        }

        fun startCallService(
            context: Context,
            callerName: String,
            callerNumber: String,
            isVideo: Boolean = false
        ) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_START_CALL
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_CALLER_NUMBER, callerNumber)
                putExtra(EXTRA_IS_VIDEO, isVideo)
            }
            safeStartForegroundService(context, intent)
        }

        fun stopCallService(context: Context) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_STOP_CALL_SERVICE
            }
            safeDispatchToRunningService(context, intent)
        }

        fun updateCallService(context: Context, durationSecs: Int, isVideo: Boolean = false) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_UPDATE_CALL
                putExtra(EXTRA_CALL_DURATION, durationSecs)
                putExtra(EXTRA_IS_VIDEO, isVideo)
            }
            safeDispatchToRunningService(context, intent)
        }
    }

    private var currentCallerName: String = "VoIP Call"
    private var currentCallerNumber: String = ""
    private var currentCallIsVideo: Boolean = false
    private var lastRegisteredCount: Int = 0
    private var lastAccountName: String = ""
    private var isCallActive: Boolean = false
    private var isIncomingRinging: Boolean = false

    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var keepAlivePingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceActive = true
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isServiceActive = true
        when (intent?.action) {
            ACTION_START_KEEPALIVE -> {
                lastRegisteredCount = intent.getIntExtra(EXTRA_REGISTERED_COUNT, 1).coerceAtLeast(1)
                lastAccountName = intent.getStringExtra(EXTRA_ACCOUNT_NAME) ?: "SIP Line"
                if (!isCallActive && !isIncomingRinging) {
                    startForegroundWithKeepAlive()
                }
                startPeriodicKeepAlivePing()
            }

            ACTION_STOP_KEEPALIVE -> {
                lastRegisteredCount = 0
                if (!isCallActive && !isIncomingRinging) {
                    stopPeriodicKeepAlivePing()
                    releaseWakeLock()
                    stopForegroundSafely()
                    stopSelf()
                }
            }

            ACTION_INCOMING_CALL -> {
                isIncomingRinging = true
                isCallActive = false
                currentCallerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Incoming VoIP Call"
                currentCallerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: ""
                currentCallIsVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
                acquireWakeLock()
                val notification = buildIncomingCallNotification(
                    callerName = currentCallerName,
                    callerNumber = currentCallerNumber,
                    isVideo = currentCallIsVideo
                )
                promoteToForeground(NOTIFICATION_ID_CALL, notification)
            }

            ACTION_START_CALL -> {
                isIncomingRinging = false
                isCallActive = true
                currentCallerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Active Call"
                currentCallerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: ""
                currentCallIsVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
                acquireWakeLock()
                val callPrefix = if (currentCallIsVideo) "HD Video Connected" else "Connected"
                val notification = buildActiveCallNotification("$callPrefix (00:00)")
                promoteToForeground(NOTIFICATION_ID_CALL, notification)
            }

            ACTION_UPDATE_CALL -> {
                if (isCallActive) {
                    val duration = intent.getIntExtra(EXTRA_CALL_DURATION, 0)
                    currentCallIsVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, currentCallIsVideo)
                    val label = if (currentCallIsVideo) "Video Call" else "In Call"
                    val notification = buildActiveCallNotification("$label (${formatDuration(duration)})")
                    try {
                        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        manager.notify(NOTIFICATION_ID_CALL, notification)
                    } catch (_: Throwable) {}
                }
            }

            ACTION_ANSWER_CALL -> {
                isIncomingRinging = false
                isCallActive = true
                val listener = onCallActionListener
                listener?.invoke(ACTION_ANSWER_CALL)
                val notification = buildActiveCallNotification("Answering...")
                promoteToForeground(NOTIFICATION_ID_CALL, notification)

                try {
                    val launchIntent = Intent(this, MainActivity::class.java).apply {
                        this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        // Only pass action extra when no active ViewModel listener handled it (cold start)
                        if (listener == null) {
                            putExtra("action", ACTION_ANSWER_CALL)
                        }
                    }
                    startActivity(launchIntent)
                } catch (_: Throwable) {}
            }

            ACTION_DECLINE_CALL -> {
                isIncomingRinging = false
                isCallActive = false
                onCallActionListener?.invoke(ACTION_DECLINE_CALL)
                handleCallEnded()
            }

            ACTION_END_CALL -> {
                val hadCall = isCallActive || isIncomingRinging
                isIncomingRinging = false
                isCallActive = false
                if (hadCall) {
                    AeroSipTelecomBridge.notifyDisconnect()
                    onCallActionListener?.invoke(ACTION_END_CALL)
                }
                handleCallEnded()
            }

            ACTION_STOP_CALL_SERVICE -> {
                // Internal teardown triggered by MainViewModel.handleCallTermination — never re-emit user hangup callbacks
                isIncomingRinging = false
                isCallActive = false
                handleCallEnded()
            }

            else -> {
                // Sticky restart with null intent
                if (lastRegisteredCount > 0) {
                    startForegroundWithKeepAlive()
                    startPeriodicKeepAlivePing()
                } else {
                    stopForegroundSafely()
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private fun handleCallEnded() {
        releaseWakeLock()
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID_CALL)
        } catch (_: Throwable) {}
        if (lastRegisteredCount > 0) {
            startForegroundWithKeepAlive()
        } else {
            stopPeriodicKeepAlivePing()
            stopForegroundSafely()
            stopSelf()
        }
    }

    private fun stopForegroundSafely() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {}
    }

    private fun startForegroundWithKeepAlive() {
        val notification = buildKeepAliveNotification(lastRegisteredCount, lastAccountName)
        promoteToForeground(NOTIFICATION_ID_KEEPALIVE, notification)
    }

    private fun promoteToForeground(id: Int, notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    id,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                )
            } else {
                startForeground(id, notification)
            }
        } catch (_: Throwable) {
            try {
                startForeground(id, notification)
            } catch (_: Throwable) {}
        }
    }

    private fun buildKeepAliveNotification(count: Int, account: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lineText = if (count == 1) "1 Line Ready ($account)" else "$count Active SIP Lines"
        return NotificationCompat.Builder(this, KEEPALIVE_CHANNEL_ID)
            .setContentTitle("AeroSIP Softphone • Registered")
            .setContentText("$lineText • Listening for background calls")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun buildIncomingCallNotification(
        callerName: String,
        callerNumber: String,
        isVideo: Boolean
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            10,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(this, VoipForegroundService::class.java).apply {
            action = ACTION_ANSWER_CALL
        }
        val answerPendingIntent = PendingIntent.getService(
            this,
            11,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(this, VoipForegroundService::class.java).apply {
            action = ACTION_DECLINE_CALL
        }
        val declinePendingIntent = PendingIntent.getService(
            this,
            12,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callTypeLabel = if (isVideo) "Incoming HD Video Call" else "Incoming VoIP Call"
        return NotificationCompat.Builder(this, INCOMING_CALL_CHANNEL_ID)
            .setContentTitle(callerName)
            .setContentText("$callTypeLabel: $callerNumber")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(android.R.drawable.ic_menu_call, "Answer", answerPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePendingIntent)
            .build()
    }

    private fun buildActiveCallNotification(statusText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            20,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endCallIntent = Intent(this, VoipForegroundService::class.java).apply {
            action = ACTION_END_CALL
        }
        val endCallPendingIntent = PendingIntent.getService(
            this,
            21,
            endCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, ACTIVE_CALL_CHANNEL_ID)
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

    private fun startPeriodicKeepAlivePing() {
        if (keepAlivePingJob?.isActive == true) return
        keepAlivePingJob = serviceScope.launch {
            while (isActive) {
                delay(25_000L)
                if (lastRegisteredCount > 0) {
                    try {
                        onKeepAliveTickListener?.invoke()
                        SipDiagnosticsLogger.logSystemEvent(
                            "KEEPALIVE",
                            "NAT Keep-Alive Ping dispatched ($lastRegisteredCount active line(s))"
                        )
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    private fun stopPeriodicKeepAlivePing() {
        keepAlivePingJob?.cancel()
        keepAlivePingJob = null
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AeroSIP:VoipCallWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(10 * 60 * 1000L)
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Throwable) {}
    }

    private fun formatDuration(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val keepAliveChannel = NotificationChannel(
                KEEPALIVE_CHANNEL_ID,
                "SIP Registration Keep-Alive",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps VoIP connection alive in background for incoming calls"
                setShowBadge(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(keepAliveChannel)

            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .build()

            val incomingChannel = NotificationChannel(
                INCOMING_CALL_CHANNEL_ID,
                "Incoming VoIP Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for incoming VoIP voice and video calls over SIP and WSS"
                enableLights(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 500, 800, 500, 800)
                setSound(ringtoneUri, audioAttributes)
            }
            manager.createNotificationChannel(incomingChannel)

            val activeCallChannel = NotificationChannel(
                ACTIVE_CALL_CHANNEL_ID,
                "Active VoIP Calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing call audio/video session management"
                setSound(null, null)
            }
            manager.createNotificationChannel(activeCallChannel)
        }
    }

    override fun onDestroy() {
        isServiceActive = false
        stopPeriodicKeepAlivePing()
        releaseWakeLock()
        wakeLock = null
        stopForegroundSafely()
        serviceScope.cancel()
        super.onDestroy()
    }
}
