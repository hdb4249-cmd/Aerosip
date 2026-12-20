package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SipAccountRepository(
    private val appDao: AppDao,
    private val callLogDao: CallLogDao
) {

    private fun encryptAccount(account: SipAccount): SipAccount =
        if (account.password.isEmpty() || SipCredentialCipher.isEncrypted(account.password)) {
            account
        } else {
            account.copy(password = SipCredentialCipher.encrypt(account.password))
        }

    private fun decryptAccount(account: SipAccount): SipAccount =
        if (SipCredentialCipher.isEncrypted(account.password)) {
            account.copy(password = SipCredentialCipher.decrypt(account.password))
        } else {
            account
        }

    val allAccounts: Flow<List<SipAccount>> =
        appDao.getAllAccountsFlow().map { list -> list.map(::decryptAccount) }
    val allContacts: Flow<List<Contact>> = appDao.getAllContactsFlow()
    val allCallLogs: Flow<List<CallLog>> = callLogDao.getAllCallLogs()

    fun getCallLogsByType(callType: String): Flow<List<CallLog>> =
        callLogDao.getCallLogsByType(callType)

    suspend fun getAccountById(id: Int): SipAccount? =
        appDao.getAccountById(id)?.let(::decryptAccount)

    suspend fun insertAccount(account: SipAccount): Long =
        appDao.insertAccount(encryptAccount(account))

    suspend fun updateAccount(account: SipAccount) {
        val safeAccount = if (account.password.isEmpty()) {
            val stored = appDao.getAccountById(account.id)
            if (stored != null && SipCredentialCipher.isEncrypted(stored.password) && SipCredentialCipher.decrypt(stored.password).isEmpty()) {
                account.copy(password = stored.password)
            } else {
                account
            }
        } else {
            account
        }
        appDao.updateAccount(encryptAccount(safeAccount))
    }

    suspend fun deleteAccount(account: SipAccount) = appDao.deleteAccount(account)

    suspend fun deleteAccountById(id: Int) = appDao.deleteAccountById(id)

    suspend fun resetTestingAccounts() = appDao.resetTestingAccounts()

    // --- Contacts operations ---
    suspend fun insertContact(contact: Contact): Long = appDao.insertContact(contact)
    suspend fun updateContact(contact: Contact) = appDao.updateContact(contact)
    suspend fun deleteContactById(id: Int) = appDao.deleteContactById(id)

    // --- Call Log operations ---
    suspend fun insertCallLog(log: CallLog): Long = callLogDao.insertCallLog(log)

    suspend fun deleteCallLogById(id: Int) {
        callLogDao.deleteCallLogById(id)
    }

    suspend fun clearCallLogs() = callLogDao.clearAllCallLogs()
}
