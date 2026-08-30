package com.example.voip

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.net.Uri

object TelecomHelper {
    private const val ACCOUNT_ID = "AeroSip_Telecom_Account"

    fun getPhoneAccountHandle(context: Context): PhoneAccountHandle {
        val componentName = ComponentName(context, AeroSipConnectionService::class.java)
        return PhoneAccountHandle(componentName, ACCOUNT_ID)
    }

    fun registerPhoneAccount(context: Context) {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val handle = getPhoneAccountHandle(context)

        val phoneAccount = PhoneAccount.builder(handle, "AeroSIP Calling")
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
            .setShortDescription("AeroSIP VoIP Calls")
            .build()

        telecomManager.registerPhoneAccount(phoneAccount)
    }

    fun startOutgoingCall(context: Context, uri: String) {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val handle = getPhoneAccountHandle(context)
        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
        }
        try {
            telecomManager.placeCall(Uri.parse(uri), extras)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    fun reportIncomingCall(context: Context, uri: String) {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val handle = getPhoneAccountHandle(context)
        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.parse(uri))
        }
        try {
            telecomManager.addNewIncomingCall(handle, extras)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
}
