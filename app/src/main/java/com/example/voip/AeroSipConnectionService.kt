package com.example.voip

import android.content.Intent
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log

class AeroSipConnectionService : ConnectionService() {

    companion object {
        var currentConnection: AeroSipConnection? = null

        fun endCurrentConnection() {
            currentConnection?.setDisconnected(android.telecom.DisconnectCause(android.telecom.DisconnectCause.LOCAL))
            currentConnection?.destroy()
            currentConnection = null
        }
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        Log.d("AeroSipConnectionService", "onCreateIncomingConnection")
        val connection = AeroSipConnection()
        connection.connectionProperties = Connection.PROPERTY_SELF_MANAGED
        connection.setInitializing()
        currentConnection = connection
        return connection
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
        Log.e("AeroSipConnectionService", "onCreateIncomingConnectionFailed")
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        Log.d("AeroSipConnectionService", "onCreateOutgoingConnection")
        val connection = AeroSipConnection()
        connection.connectionProperties = Connection.PROPERTY_SELF_MANAGED
        connection.setDialing()
        currentConnection = connection
        return connection
    }

    override fun onCreateOutgoingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        super.onCreateOutgoingConnectionFailed(connectionManagerPhoneAccount, request)
        Log.e("AeroSipConnectionService", "onCreateOutgoingConnectionFailed")
    }
}
