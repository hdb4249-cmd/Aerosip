package com.example.voip

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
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
        private const val LEGACY_INCOMING_CALL_CHANNEL_ID = "aerosip_incoming_call_channel"
        const val INCOMING_CALL_CHANNEL_ID = "aerosip_incoming_call_channel_v2"
        const val ACTIVE_CALL_CHANNEL_ID = "aerosip_active_call_channel"

        const val NOTIFICATION_ID_KEEPALIVE = 2000
        const val NOTIFICATION_ID_CALL = 2001

        const val ACTION_START_KEEPALIVE = "com.example.voip.ACTION_START_KEEPALIVE"
        const val ACTION_STOP_KEEPALIVE = "com.example.voip.ACTION_STOP_KEEPALIVE"
        const val ACTION_PUSH_WAKEUP = "com.example.voip.ACTION_PUSH_WAKEUP"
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
        const val EXTRA_IS_PUSH_TRIGGERED = "extra_is_push_triggered"

        const val INCOMING_RING_TIMEOUT_MS = 35_000L
        const val PUSH_WAKEUP_TIMEOUT_MS = 35_000L
        const val ANSWER_HANDSHAKE_TIMEOUT_MS = 10_000L
        const val CALL_WAKELOCK_TIMEOUT_MS = 120 * 60 * 1000L

        /**
         * Resolves the Android 14+ (API 34+) compliant foreground service type bitmask.
         * Only includes [ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE] during active voice/video
         * calls when RECORD_AUDIO has already been granted, preventing SecurityException crashes.
         */
        internal fun resolveForegroundServiceType(
            needsMicrophone: Boolean,
            hasRecordAudioPermission: Boolean,
            sdkInt: Int = Build.VERSION.SDK_INT,
            isCallFlow: Boolean = true
        ): Int {
            if (!isCallFlow) {
                return if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                }
            }
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            if (needsMicrophone && hasRecordAudioPermission && sdkInt >= Build.VERSION_CODES.R) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            return type
        }

        @Volatile
        var isServiceActive: Boolean = false
            private set

        // Static action listener for notification button clicks (Answer / Decline / Hang Up)
        @Volatile
        var onCallActionListener: ((action: String) -> Unit)? = null

        // Dispatched every 25s while lines are registered to refresh SIP NAT bindings & WSS pings
        @Volatile
        var onKeepAliveTickListener: (() -> Unit)? = null

        // Dispatched when an FCM push arrives so active SIP drivers immediately refresh/receive the INVITE
        @Volatile
        var onPushWakeupListener: (() -> Unit)? = null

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

        fun triggerPushWakeup(context: Context) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_PUSH_WAKEUP
            }
            safeStartForegroundService(context, intent)
        }

        fun reportIncomingCall(
            context: Context,
            callerName: String,
            callerNumber: String,
            isVideo: Boolean = false,
            isPushTriggered: Boolean = false
        ) {
            val intent = Intent(context, VoipForegroundService::class.java).apply {
                action = ACTION_INCOMING_CALL
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_CALLER_NUMBER, callerNumber)
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_IS_PUSH_TRIGGERED, isPushTriggered)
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
    @Volatile
    private var isCallActive: Boolean = false
    @Volatile
    private var isIncomingRinging: Boolean = false
    @Volatile
    private var isKeepAliveActive: Boolean = false

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var keepAlivePingJob: Job? = null
    private var incomingRingTimeoutJob: Job? = null
    private var answerTimeoutJob: Job? = null
    private var pushWakeupTimeoutJob: Job? = null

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
                cancelPushWakeupTimeout()
                lastRegisteredCount = intent.getIntExtra(EXTRA_REGISTERED_COUNT, 1).coerceAtLeast(1)
                lastAccountName = intent.getStringExtra(EXTRA_ACCOUNT_NAME) ?: "SIP Line"
                if (!isCallActive && !isIncomingRinging) {
                    startForegroundWithKeepAlive()
                }
                startPeriodicKeepAlivePing()
            }

            ACTION_STOP_KEEPALIVE -> {
                cancelPushWakeupTimeout()
                lastRegisteredCount = 0
                if (!isCallActive && !isIncomingRinging) {
                    stopPeriodicKeepAlivePing()
                    releaseWakeLock()
                    stopForegroundSafely()
                    stopSelf()
                }
            }

            ACTION_PUSH_WAKEUP -> {
                if (!isCallActive && !isIncomingRinging && !isKeepAliveActive) {
                    promoteToForeground(
                        NOTIFICATION_ID_KEEPALIVE,
                        buildKeepAliveNotification(
                            lastRegisteredCount.coerceAtLeast(1),
                            lastAccountName.ifBlank { "SIP Line" }
                        ),
                        needsMicrophone = false,
                        isCallFlow = false
                    )
                    isKeepAliveActive = true
                    if (lastRegisteredCount == 0) {
                        startPushWakeupTimeout()
                    }
                }
                val listener = onPushWakeupListener
                listener?.invoke()
            }

            ACTION_INCOMING_CALL -> {
                if (intent.getBooleanExtra(EXTRA_IS_PUSH_TRIGGERED, false) && isCallActive) {
                    return START_STICKY
                }
                cancelPushWakeupTimeout()
                isIncomingRinging = true
                isCallActive = false
                cancelAnswerTimeout()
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
                if (intent.getBooleanExtra(EXTRA_IS_PUSH_TRIGGERED, false)) {
                    CallAlertManager.startIncomingCallAlert(this)
                }
                startIncomingRingTimeout()
            }

            ACTION_START_CALL -> {
                CallAlertManager.stopAlert()
                cancelPushWakeupTimeout()
                cancelIncomingRingTimeout()
                cancelAnswerTimeout()
                isIncomingRinging = false
                isCallActive = true
                currentCallerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Active Call"
                currentCallerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: ""
                currentCallIsVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
                acquireWakeLock()
                val callPrefix = if (currentCallIsVideo) "HD Video Connected" else "Connected"
                val notification = buildActiveCallNotification("$callPrefix (00:00)")
                promoteToForeground(NOTIFICATION_ID_CALL, notification, needsMicrophone = true)
            }

            ACTION_UPDATE_CALL -> {
                if (isCallActive) {
                    cancelAnswerTimeout()
                    if (wakeLock?.isHeld != true || wifiLock?.isHeld != true) {
                        acquireWakeLock()
                    }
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
                CallAlertManager.stopAlert()
                cancelIncomingRingTimeout()
                isIncomingRinging = false
                isCallActive = true
                acquireWakeLock()
                val listener = onCallActionListener
                listener?.invoke(ACTION_ANSWER_CALL)
                val notification = buildActiveCallNotification("Answering...")
                promoteToForeground(NOTIFICATION_ID_CALL, notification, needsMicrophone = true)
                startAnswerHandshakeTimeout()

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
                CallAlertManager.stopAlert()
                cancelIncomingRingTimeout()
                cancelAnswerTimeout()
                isIncomingRinging = false
                isCallActive = false
                onCallActionListener?.invoke(ACTION_DECLINE_CALL)
                handleCallEnded()
            }

            ACTION_END_CALL -> {
                CallAlertManager.stopAlert()
                cancelIncomingRingTimeout()
                cancelAnswerTimeout()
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
                cancelIncomingRingTimeout()
                cancelAnswerTimeout()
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

    private fun startIncomingRingTimeout(timeoutMs: Long = INCOMING_RING_TIMEOUT_MS) {
        incomingRingTimeoutJob?.cancel()
        incomingRingTimeoutJob = serviceScope.launch {
            delay(timeoutMs)
            withContext(Dispatchers.Main) {
                if (isIncomingRinging && !isCallActive) {
                    isIncomingRinging = false
                    SipDiagnosticsLogger.logSystemEvent(
                        "INCOMING_TIMEOUT",
                        "Incoming call alert timed out after ${timeoutMs / 1000}s without SIP connection — cleaning up notification and locks"
                    )
                    AeroSipTelecomBridge.notifyDisconnect()
                    handleCallEnded()
                }
            }
        }
    }

    private fun cancelIncomingRingTimeout() {
        incomingRingTimeoutJob?.cancel()
        incomingRingTimeoutJob = null
    }

    private fun startAnswerHandshakeTimeout(timeoutMs: Long = ANSWER_HANDSHAKE_TIMEOUT_MS) {
        answerTimeoutJob?.cancel()
        answerTimeoutJob = serviceScope.launch {
            delay(timeoutMs)
            withContext(Dispatchers.Main) {
                if (isCallActive) {
                    isCallActive = false
                    SipDiagnosticsLogger.logSystemEvent(
                        "ANSWER_TIMEOUT",
                        "No active SIP session confirmed within ${timeoutMs / 1000}s of Answer — clearing stale notification"
                    )
                    AeroSipTelecomBridge.notifyDisconnect()
                    handleCallEnded()
                }
            }
        }
    }

    private fun cancelAnswerTimeout() {
        answerTimeoutJob?.cancel()
        answerTimeoutJob = null
    }

    private fun startPushWakeupTimeout(timeoutMs: Long = PUSH_WAKEUP_TIMEOUT_MS) {
        pushWakeupTimeoutJob?.cancel()
        pushWakeupTimeoutJob = serviceScope.launch {
            delay(timeoutMs)
            withContext(Dispatchers.Main) {
                if (!isCallActive && !isIncomingRinging && lastRegisteredCount == 0) {
                    SipDiagnosticsLogger.logSystemEvent(
                        "PUSH_WAKEUP_TIMEOUT",
                        "Standalone push wake-up timed out after ${timeoutMs / 1000}s with no active lines or incoming call — stopping foreground service"
                    )
                    stopPeriodicKeepAlivePing()
                    releaseWakeLock()
                    stopForegroundSafely()
                    stopSelf()
                }
            }
        }
    }

    private fun cancelPushWakeupTimeout() {
        pushWakeupTimeoutJob?.cancel()
        pushWakeupTimeoutJob = null
    }

    private fun handleCallEnded() {
        CallAlertManager.stopAlert()
        cancelIncomingRingTimeout()
        cancelAnswerTimeout()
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
        isKeepAliveActive = false
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {}
    }

    private fun startForegroundWithKeepAlive() {
        val notification = buildKeepAliveNotification(lastRegisteredCount, lastAccountName)
        promoteToForeground(NOTIFICATION_ID_KEEPALIVE, notification, needsMicrophone = false, isCallFlow = false)
        isKeepAliveActive = true
    }

    private fun promoteToForeground(
        id: Int,
        notification: Notification,
        needsMicrophone: Boolean = false,
        isCallFlow: Boolean = true
    ) {
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val serviceType = resolveForegroundServiceType(
            needsMicrophone = needsMicrophone,
            hasRecordAudioPermission = hasMicPermission,
            isCallFlow = isCallFlow
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(id, notification, serviceType)
            } else {
                startForeground(id, notification)
            }
        } catch (_: SecurityException) {
            // Fall back to phoneCall-only (for call flows) or specialUse/plain notification if runtime permission is missing on API 34+
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !isCallFlow) {
                    startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isCallFlow) {
                    startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
                } else {
                    startForeground(id, notification)
                }
            } catch (_: Throwable) {
                try {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(id, notification)
                } catch (_: Throwable) {}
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
        val builder = NotificationCompat.Builder(this, INCOMING_CALL_CHANNEL_ID)
            .setContentTitle(callerName)
            .setContentText("$callTypeLabel: $callerNumber")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val caller = Person.Builder()
                .setName(callerName.ifBlank { callerNumber.ifBlank { "Incoming Caller" } })
                .setImportant(true)
                .build()
            builder.setStyle(
                NotificationCompat.CallStyle.forIncomingCall(caller, declinePendingIntent, answerPendingIntent)
                    .setIsVideo(isVideo)
            )
        } else {
            builder.addAction(android.R.drawable.ic_menu_call, "Answer", answerPendingIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePendingIntent)
        }
        return builder.build()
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

        val builder = NotificationCompat.Builder(this, ACTIVE_CALL_CHANNEL_ID)
            .setContentTitle(currentCallerName)
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(pendingIntent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val caller = Person.Builder()
                .setName(currentCallerName.ifBlank { currentCallerNumber.ifBlank { "Active Call" } })
                .setImportant(true)
                .build()
            builder.setStyle(
                NotificationCompat.CallStyle.forOngoingCall(caller, endCallPendingIntent)
                    .setIsVideo(currentCallIsVideo)
            )
        } else {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Call", endCallPendingIntent)
        }
        return builder.build()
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
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(CALL_WAKELOCK_TIMEOUT_MS)
            }
        } catch (_: Throwable) {}

        try {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "AeroSIP:VoipWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Throwable) {}
        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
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

            // Remove legacy channel that baked in system ringtone audio (Android caches channel sound forever)
            try {
                manager.deleteNotificationChannel(LEGACY_INCOMING_CALL_CHANNEL_ID)
            } catch (_: Throwable) {}

            // Keep channel silent/non-vibrating so CallAlertManager is the single authority for
            // custom ringtone, Ring Only, Vibrate Only, and Silent modes (no double-ringing).
            val incomingChannel = NotificationChannel(
                INCOMING_CALL_CHANNEL_ID,
                "Incoming VoIP Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for incoming VoIP voice and video calls over SIP and WSS"
                enableLights(true)
                enableVibration(false)
                setSound(null, null)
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
        CallAlertManager.stopAlert()
        stopPeriodicKeepAlivePing()
        cancelIncomingRingTimeout()
        cancelAnswerTimeout()
        cancelPushWakeupTimeout()
        releaseWakeLock()
        wakeLock = null
        wifiLock = null
        stopForegroundSafely()
        serviceScope.cancel()
        super.onDestroy()
    }
}
