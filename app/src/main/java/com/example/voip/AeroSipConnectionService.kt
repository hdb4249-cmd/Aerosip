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
        @Volatile
        var currentConnection: AeroSipConnection? = null

        fun endCurrentConnection() {
            val conn = currentConnection
            currentConnection = null
            if (conn != null) {
                try {
                    conn.setDisconnected(android.telecom.DisconnectCause(android.telecom.DisconnectCause.LOCAL))
                } catch (_: Throwable) {}
                try {
                    conn.destroy()
                } catch (_: Throwable) {}
            }
        }
    }

    private fun configureSelfManagedConnection(
        connection: AeroSipConnection,
        request: ConnectionRequest?
    ) {
        connection.connectionProperties = Connection.PROPERTY_SELF_MANAGED
        connection.audioModeIsVoip = true
        connection.connectionCapabilities =
            Connection.CAPABILITY_HOLD or
                Connection.CAPABILITY_SUPPORT_HOLD or
                Connection.CAPABILITY_MUTE
        request?.address?.let { addr ->
            connection.setAddress(addr, TelecomManager.PRESENTATION_ALLOWED)
        }
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        Log.d("AeroSipConnectionService", "onCreateIncomingConnection")
        val connection = AeroSipConnection()
        configureSelfManagedConnection(connection, request)
        connection.setRinging()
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
        configureSelfManagedConnection(connection, request)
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
