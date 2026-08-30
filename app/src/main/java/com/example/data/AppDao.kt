package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    // --- SIP Accounts ---
    @Query("SELECT * FROM sip_accounts ORDER BY isPrimary DESC, id ASC")
    fun getAllAccountsFlow(): Flow<List<SipAccount>>

    @Query("SELECT * FROM sip_accounts WHERE id = :id")
    suspend fun getAccountById(id: Int): SipAccount?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: SipAccount): Long

    @Update
    suspend fun updateAccount(account: SipAccount)

    @Delete
    suspend fun deleteAccount(account: SipAccount)

    @Query("DELETE FROM sip_accounts WHERE id = :id")
    suspend fun deleteAccountById(id: Int)

    @Query("UPDATE sip_accounts SET status = 'Unregistered', isActiveRegistration = 0 WHERE isPrimary = 0")
    suspend fun resetTestingAccounts()

    // --- Contacts ---
    @Query("SELECT * FROM contacts ORDER BY name ASC")
    fun getAllContactsFlow(): Flow<List<Contact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: Contact): Long

    @Update
    suspend fun updateContact(contact: Contact)

    @Delete
    suspend fun deleteContact(contact: Contact)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteContactById(id: Int)

    // --- Call Logs ---
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC")
    fun getAllCallLogsFlow(): Flow<List<CallLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: CallLog): Long

    @Query("DELETE FROM call_logs")
    suspend fun clearCallLogs()
}
