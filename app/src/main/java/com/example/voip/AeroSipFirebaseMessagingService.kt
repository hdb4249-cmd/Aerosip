package com.example.voip

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AeroSipFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM", "Refreshed token: $token")
        // Send the token to your SIP server for push notifications
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d("FCM", "From: ${remoteMessage.from}")

        // Check if message contains a data payload with call info
        if (remoteMessage.data.isNotEmpty()) {
            Log.d("FCM", "Message data payload: ${remoteMessage.data}")
            val callerNumber = remoteMessage.data["callerNumber"] ?: "Unknown"
            val targetUri = "sip:$callerNumber@domain.com"
            
            // Register PhoneAccount and report incoming call to wake up app
            TelecomHelper.registerPhoneAccount(applicationContext)
            TelecomHelper.reportIncomingCall(applicationContext, targetUri)
        }
    }
}
