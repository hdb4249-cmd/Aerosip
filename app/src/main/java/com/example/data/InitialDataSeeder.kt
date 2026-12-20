package com.example.data

import kotlinx.coroutines.flow.first

/**
 * Populates clean first-launch sample directory contacts, call history,
 * and template SIP lines (without hardcoded credentials) when the database is empty.
 */
object InitialDataSeeder {

    suspend fun seedIfEmpty(repository: SipAccountRepository) {
        val currentAccounts = repository.allAccounts.first()
        if (currentAccounts.isEmpty()) {
            val defaultAccounts = listOf(
                SipAccount(
                    name = "Primary Line 1 (Template — Edit)",
                    username = "1001",
                    password = "",
                    domain = "sip.aerosip.com",
                    port = "5060",
                    transport = "UDP",
                    displayName = "Extension 1001",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "SIP (UDP/TCP)"
                ),
                SipAccount(
                    name = "Office Trunk WSS (Template — Edit)",
                    username = "2001",
                    password = "",
                    domain = "wss.aerosip.com",
                    port = "443",
                    transport = "WSS",
                    displayName = "WSS Extension 2001",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "WSS (WebRTC/SIP-over-WS)"
                ),
                SipAccount(
                    name = "Secure TLS Line (Template — Edit)",
                    username = "3001",
                    password = "",
                    domain = "tls.aerosip.com",
                    port = "5061",
                    transport = "TLS",
                    displayName = "TLS Extension 3001",
                    status = "Unregistered",
                    isPrimary = true,
                    isActiveRegistration = false,
                    accountType = "SIP (TLS)"
                )
            )
            defaultAccounts.forEach { repository.insertAccount(it) }
        }

        val currentContacts = repository.allContacts.first()
        if (currentContacts.isEmpty()) {
            val defaultContacts = listOf(
                Contact(name = "Echo Audio Test", phone = "*43", email = "echo@sip.aerosip.com", isFavorite = true, avatarColorHex = "E64A19"),
                Contact(name = "Voicemail Box", phone = "*97", email = "vm@office.local", isFavorite = true, avatarColorHex = "F57C00"),
                Contact(name = "Support Desk", phone = "100@aerosip.com", email = "support@aerosip.com", isFavorite = true, avatarColorHex = "00B4D8"),
                Contact(name = "Alice Extension", phone = "1002", email = "alice@office.local", isFavorite = false, avatarColorHex = "388E3C"),
                Contact(name = "Reception Desk", phone = "1005", email = "reception@office.local", isFavorite = false, avatarColorHex = "0288D1")
            )
            defaultContacts.forEach { repository.insertContact(it) }
        }
    }
}
