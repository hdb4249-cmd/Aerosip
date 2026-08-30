package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sip_accounts")
data class SipAccount(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val username: String,
    val password: String,
    val domain: String,
    val port: String = "5060",
    val transport: String = "UDP", // UDP, TCP, TLS
    val displayName: String = "",
    val status: String = "Unregistered", // Registered, Registering, Registration Failed, Unregistered
    val errorMessage: String = "",
    val isPrimary: Boolean = true, // Slots 1-3 are primary, 4-10 are testing/evaluation
    val isActiveRegistration: Boolean = false, // Whether registration switch is ON
    val accountType: String = "SIP" // SIP, IAX, XMPP
)

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val phone: String,
    val email: String = "",
    val isFavorite: Boolean = false,
    val avatarColorHex: String = "FF7043" // Default material orange shade
)

@Entity(tableName = "call_logs")
data class CallLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val phoneNumber: String,
    val contactName: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val durationSeconds: Int = 0,
    val callType: String = "Outgoing" // Incoming, Outgoing, Missed
)
