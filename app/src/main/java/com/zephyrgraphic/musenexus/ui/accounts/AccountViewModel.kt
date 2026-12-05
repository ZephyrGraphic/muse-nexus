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
    private val repository: AccountRepository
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
            repository.checkLoginStatus(account)
        }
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
}
