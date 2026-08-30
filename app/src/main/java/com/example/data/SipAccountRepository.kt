package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class SipAccountRepository(private val appDao: AppDao) {

    val allAccounts: Flow<List<SipAccount>> = appDao.getAllAccountsFlow()
    val allContacts: Flow<List<Contact>> = appDao.getAllContactsFlow()
    val allCallLogs: Flow<List<CallLog>> = appDao.getAllCallLogsFlow()

    suspend fun getAccountById(id: Int): SipAccount? = appDao.getAccountById(id)

    suspend fun insertAccount(account: SipAccount): Long = appDao.insertAccount(account)

    suspend fun updateAccount(account: SipAccount) = appDao.updateAccount(account)

    suspend fun deleteAccount(account: SipAccount) = appDao.deleteAccount(account)

    suspend fun deleteAccountById(id: Int) = appDao.deleteAccountById(id)

    suspend fun resetTestingAccounts() = appDao.resetTestingAccounts()

    // --- Contacts operations ---
    suspend fun insertContact(contact: Contact): Long = appDao.insertContact(contact)
    suspend fun updateContact(contact: Contact) = appDao.updateContact(contact)
    suspend fun deleteContactById(id: Int) = appDao.deleteContactById(id)

    // --- Call Log operations ---
    suspend fun insertCallLog(log: CallLog): Long = appDao.insertCallLog(log)
    suspend fun clearCallLogs() = appDao.clearCallLogs()

    // Prepopulate DB if completely empty to give user a rich initial experience
    suspend fun prepopulateIfEmpty() {
        // Collect accounts to check if empty
        // We'll run a quick block
    }

    suspend fun prepopulateDefaultData() {
        // We will do this inside the ViewModel or application startup safely
    }
}
