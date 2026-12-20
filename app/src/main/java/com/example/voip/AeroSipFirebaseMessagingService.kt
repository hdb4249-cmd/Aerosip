package com.example.voip

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AeroSipFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM", "Refreshed push token received")
        try {
            applicationContext
                .getSharedPreferences("aerosip_settings_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("fcm_push_token", token)
                .apply()
        } catch (_: Throwable) {}
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        if (remoteMessage.data.isEmpty()) return

        val callerNumber = remoteMessage.data["callerNumber"]?.trim().orEmpty().ifBlank { "Unknown" }
        val callerName = remoteMessage.data["callerName"]?.trim().orEmpty().ifBlank { callerNumber }
        val explicitUri = remoteMessage.data["callerUri"]?.trim().orEmpty()
        val domain = remoteMessage.data["domain"]?.trim().orEmpty().ifBlank { "sip.local" }
        val isVideo = remoteMessage.data["isVideo"]?.equals("true", ignoreCase = true) == true

        val targetUri = when {
            explicitUri.startsWith("sip:", ignoreCase = true) ||
                explicitUri.startsWith("sips:", ignoreCase = true) -> explicitUri
            callerNumber.startsWith("sip:", ignoreCase = true) ||
                callerNumber.startsWith("sips:", ignoreCase = true) -> callerNumber
            callerNumber.contains("@") -> "sip:$callerNumber"
            else -> "sip:$callerNumber@$domain"
        }

        // Immediately wake active SIP drivers so the PBX delivers the pending SIP INVITE
        SipDiagnosticsLogger.logSystemEvent(
            "FCM_PUSH_WAKEUP",
            "Waking SIP registration for incoming push call from $callerName ($targetUri)"
        )
        try {
            val pushListener = VoipForegroundService.onPushWakeupListener
                ?: VoipForegroundService.onKeepAliveTickListener
            if (pushListener != null) {
                pushListener.invoke()
            } else {
                BaresipProtocolDriver.refreshActiveRegistersAsync()
            }
        } catch (_: Throwable) {}

        TelecomHelper.registerPhoneAccount(applicationContext)
        TelecomHelper.reportIncomingCall(applicationContext, targetUri)
        VoipForegroundService.reportIncomingCall(
            context = applicationContext,
            callerName = callerName,
            callerNumber = callerNumber,
            isVideo = isVideo,
            isPushTriggered = true
        )
    }
}
