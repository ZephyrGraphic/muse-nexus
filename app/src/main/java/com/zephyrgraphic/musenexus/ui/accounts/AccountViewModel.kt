package com.zephyrgraphic.musenexus.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class AccountUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val activeAccount: AccountEntity? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val repository: AccountRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    init {
        observeAccounts()
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            repository.getAllAccounts().collect { accounts ->
                _uiState.update { it.copy(accounts = accounts) }
            }
        }
    }

    fun addAccount(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.insertAccount(
                AccountEntity(
                    displayName = trimmed,
                    profileId = "muse_${UUID.randomUUID()}"
                )
            )
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            repository.updateLastUsed(accountId, System.currentTimeMillis())
            val account = repository.getAccountById(accountId)
            _uiState.update { it.copy(activeAccount = account) }
        }
    }

    fun onWebViewPageFinished(account: AccountEntity) {
        viewModelScope.launch {
            val nowLoggedIn = repository.checkLoginStatus(account)
            if (account.isLoggedIn && !nowLoggedIn) {
                // Session expired while the account was open (F-12, per-agent slot).
                com.zephyrgraphic.musenexus.data.notify.NotificationHelper
                    .notifySessionExpired(appContext, account)
            }
        }
    }

    fun setProxy(account: AccountEntity, host: String?, port: Int?) {
        viewModelScope.launch { repository.setProxy(account.id, host, port) }
    }

    fun setNotifyEnabled(account: AccountEntity, enabled: Boolean) {
        viewModelScope.launch { repository.setNotifyEnabled(account.id, enabled) }
    }

    fun onWebViewUrlChanged(accountId: String, url: String?) {
        viewModelScope.launch { repository.updateLastUrl(accountId, url) }
    }

    fun renameAccount(account: AccountEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == account.displayName) return
        viewModelScope.launch { repository.renameAccount(account.id, trimmed) }
    }

    fun onEmailDetected(account: AccountEntity, email: String?) {
        if (email.isNullOrBlank() || email == account.email) return
        viewModelScope.launch { repository.updateEmail(account.id, email) }
    }

    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch { repository.deleteAccount(account) }
    }

    fun logoutAccount(account: AccountEntity) {
        viewModelScope.launch { repository.logoutAccount(account) }
    }

    fun onQuotaDetected(account: AccountEntity, quota: String?) {
        if (quota.isNullOrBlank() || quota == account.quotaInfo) return
        viewModelScope.launch {
            repository.updateQuota(account.id, quota, System.currentTimeMillis())
        }
    }

    /** AF-06: encrypt the metadata export with a user passphrase (.muse file bytes). */
    fun exportEncrypted(passphrase: String): ByteArray =
        com.zephyrgraphic.musenexus.data.export.MuseFileCrypto.encrypt(exportJson(), passphrase)

    /** AF-06: decrypt a .muse backup and import its accounts. */
    fun importEncrypted(fileBytes: ByteArray, passphrase: String, onDone: (Int) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val json = com.zephyrgraphic.musenexus.data.export.MuseFileCrypto
                    .decrypt(fileBytes, passphrase)
                importAccounts(json, onDone)
            } catch (e: Exception) {
                onError(e.message ?: "File tidak bisa dibuka")
            }
        }
    }

    fun exportJson(): String =
        com.zephyrgraphic.musenexus.data.export.AccountConfigExporter.toJson(_uiState.value.accounts)

    /** Import accounts from an F-09 export; returns how many were added. */
    fun importAccounts(json: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val parsed = com.zephyrgraphic.musenexus.data.export.AccountConfigExporter.parseJson(json)
            val existing = _uiState.value.accounts
            var added = 0
            for (item in parsed) {
                val duplicate = existing.any {
                    it.displayName.equals(item.displayName, ignoreCase = true) &&
                        (it.email ?: "") == (item.email ?: "")
                }
                if (!duplicate) {
                    repository.insertAccount(
                        AccountEntity(
                            displayName = item.displayName,
                            email = item.email,
                            profileId = "muse_${UUID.randomUUID()}"
                        )
                    )
                    added++
                }
            }
            onDone(added)
        }
    }
}
