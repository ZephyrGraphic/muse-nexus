package com.zephyrgraphic.musenexus.ui.accounts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.export.AccountConfigExporter
import com.zephyrgraphic.musenexus.data.export.MuseFileCrypto
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.DirectMessageEntity
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.repository.DirectChatRepository
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.data.webview.CalibrationStore
import com.zephyrgraphic.musenexus.engine.AccountHealthSweeper
import com.zephyrgraphic.musenexus.engine.AccountRuntimeRegistry
import com.zephyrgraphic.musenexus.engine.AccountRuntimeState
import com.zephyrgraphic.musenexus.engine.GroupOrchestrator
import com.zephyrgraphic.musenexus.engine.OrchestratorRunState
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import com.zephyrgraphic.musenexus.protocol.CookieStoreBridge
import com.zephyrgraphic.musenexus.protocol.OpenAiApiClient
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class AccountUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val activeAccount: AccountEntity? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val lastSweepBanner: String? = null
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val repository: AccountRepository,
    private val proxyPoolRepository: ProxyPoolRepository,
    private val directChatRepository: DirectChatRepository,
    private val openAiApiClient: OpenAiApiClient,
    val warmPool: WarmWebViewPool,
    private val runtimeRegistry: AccountRuntimeRegistry,
    private val healthSweeper: AccountHealthSweeper,
    private val calibrationStore: CalibrationStore,
    private val orchestrator: GroupOrchestrator,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    val runtimeStates: StateFlow<Map<String, AccountRuntimeState>> = runtimeRegistry.states
    val warmAccountIds: StateFlow<Set<String>> = warmPool.warmAccountIds
    val isSweeping: StateFlow<Boolean> = runtimeRegistry.isSweeping
    val keepAliveRunning: StateFlow<Boolean> = runtimeRegistry.keepAliveRunning
    val orchestratorState: StateFlow<OrchestratorRunState> = orchestrator.state
    val proxyPools: StateFlow<List<ProxyPoolEntity>> = proxyPoolRepository.observePools()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val latestDirectMessages: StateFlow<List<DirectMessageEntity>> =
        directChatRepository.observeLatestMessagePerAccount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        observeAccounts()
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            repository.getAllAccounts().collect { accounts ->
                _uiState.update { state ->
                    val active = state.activeAccount?.let { cur ->
                        accounts.firstOrNull { it.id == cur.id }
                    } ?: accounts.firstOrNull()
                    state.copy(accounts = accounts, activeAccount = active)
                }
            }
        }
    }

    fun addAccount(name: String, defaultRole: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.insertAccount(
                AccountEntity(
                    displayName = trimmed,
                    profileId = "muse_${UUID.randomUUID()}",
                    defaultRole = defaultRole?.trim()?.ifEmpty { null },
                    providerType = ProviderType.MUSE.name,
                    lightweightMode = true,
                    proxySessionSalt = ProxyPoolResolver.newSessionSalt()
                )
            )
        }
    }

    fun addApiAccount(
        name: String,
        baseUrl: String,
        apiKey: String?,
        model: String,
        defaultRole: String? = null
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || baseUrl.isBlank()) return
        viewModelScope.launch {
            repository.insertAccount(
                AccountEntity(
                    displayName = trimmed,
                    profileId = "api_${UUID.randomUUID()}",
                    isLoggedIn = true,
                    providerType = ProviderType.OPENAI_API.name,
                    apiBaseUrl = baseUrl.trim(),
                    apiKey = apiKey?.trim()?.ifEmpty { null },
                    apiModel = model.trim().ifEmpty { "gpt-4o-mini" },
                    quotaInfo = model.trim().ifEmpty { "API" },
                    quotaPercent = 100,
                    quotaResetText = "API Siap",
                    lightweightMode = true,
                    defaultRole = defaultRole?.trim()?.ifEmpty { null },
                    proxySessionSalt = ProxyPoolResolver.newSessionSalt()
                )
            )
        }
    }

    fun addCustomSiteAccount(
        name: String,
        siteUrl: String,
        defaultRole: String? = null
    ) {
        val trimmed = name.trim()
        val url = siteUrl.trim().let { if ("://" in it) it else "https://$it" }
        if (trimmed.isEmpty() || url.length < 10) return
        viewModelScope.launch {
            repository.insertAccount(
                AccountEntity(
                    displayName = trimmed,
                    profileId = "web_${UUID.randomUUID()}",
                    providerType = ProviderType.CUSTOM_SITE.name,
                    siteUrl = url,
                    lastUrl = url,
                    lightweightMode = false,
                    defaultRole = defaultRole?.trim()?.ifEmpty { null },
                    proxySessionSalt = ProxyPoolResolver.newSessionSalt()
                )
            )
        }
    }

    fun toggleLightweightMode(account: AccountEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setLightweightMode(account.id, enabled)
        }
    }

    fun setAdvancedProxy(account: AccountEntity, poolId: String?, urlOverride: String?) {
        viewModelScope.launch {
            val salt = account.proxySessionSalt ?: ProxyPoolResolver.newSessionSalt()
            repository.setAdvancedProxy(account.id, poolId, urlOverride, salt)
        }
    }

    fun rotateAccountIp(account: AccountEntity, onRotated: (String) -> Unit = {}) {
        viewModelScope.launch {
            val newSalt = ProxyPoolResolver.newSessionSalt()
            repository.rotateProxySessionSalt(account.id, newSalt)
            onRotated("IP sesi diputar (salt: $newSalt)")
        }
    }

    fun updateApiConfig(account: AccountEntity, baseUrl: String, apiKey: String?, model: String) {
        viewModelScope.launch {
            repository.updateApiConfig(account.id, baseUrl, apiKey, model)
            repository.updateRichQuota(account.id, model.trim(), 100, "API Siap", null)
        }
    }

    fun updateSiteUrl(account: AccountEntity, siteUrl: String) {
        val url = siteUrl.trim().let { if ("://" in it) it else "https://$it" }
        viewModelScope.launch {
            repository.updateSiteUrl(account.id, url)
            repository.updateLastUrl(account.id, url)
        }
    }

    fun fetchApiModels(
        baseUrl: String,
        apiKey: String?,
        onResult: (Result<List<String>>) -> Unit
    ) {
        viewModelScope.launch {
            val res = openAiApiClient.fetchModels(baseUrl, apiKey, proxy = null)
            onResult(res)
        }
    }

    fun importCookies(account: AccountEntity, rawText: String, onDone: (Int, List<String>) -> Unit) {
        viewModelScope.launch {
            val summary = CookieStoreBridge.importIntoAccount(account, rawText)
            if (summary.importedCount > 0) {
                repository.updateLoginStatus(account.id, true)
                healthSweeper.sweepAll()
            }
            onDone(summary.importedCount, summary.domains)
        }
    }

    fun exportAccountCookieHeader(account: AccountEntity): String =
        CookieStoreBridge.exportCookieHeader(account)

    fun findSmartSwitchTarget(excludeId: String? = null, onFound: (AccountEntity?) -> Unit) {
        viewModelScope.launch {
            onFound(repository.findSmartSwitchCandidate(excludeId))
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            repository.updateLastUsed(accountId, System.currentTimeMillis())
            val account = repository.getAccountById(accountId)
            _uiState.update { it.copy(activeAccount = account) }
        }
    }

    fun wakeAccount(account: AccountEntity) {
        viewModelScope.launch {
            warmPool.wake(account, account.lastUrl)
        }
    }

    fun hibernateAccount(accountId: String) {
        viewModelScope.launch {
            warmPool.hibernate(accountId)
        }
    }

    fun hibernateAll() {
        viewModelScope.launch {
            warmPool.hibernateAll()
        }
    }

    fun wakeOnlineAccounts() {
        viewModelScope.launch {
            val all = _uiState.value.accounts
            val prioritized = all.filter { it.isLoggedIn }.ifEmpty { all }
            warmPool.wakeBatch(prioritized)
        }
    }

    fun pauseActiveGroup() = orchestrator.pauseRun()
    fun resumeActiveGroup() = orchestrator.resumeRun()
    fun stopActiveGroup() = orchestrator.stopRun()

    fun runHealthSweep() {
        viewModelScope.launch {
            val summary = healthSweeper.sweepAll()
            _uiState.update {
                it.copy(
                    lastSweepBanner = "Cek selesai: ${summary.online}/${summary.total} online • " +
                        "${summary.warmProbed} warm di-ping" +
                        if (summary.expired > 0) " • ${summary.expired} expired" else ""
                )
            }
        }
    }

    fun clearSweepBanner() {
        _uiState.update { it.copy(lastSweepBanner = null) }
    }

    fun onWebViewPageFinished(account: AccountEntity) {
        viewModelScope.launch {
            val cfg = calibrationStore.current
            val nowLoggedIn = repository.checkLoginStatus(
                account = account,
                cookieMarkers = cfg.sessionCookieMarkers,
                baseUrl = cfg.baseUrl
            )
            if (account.isLoggedIn && !nowLoggedIn) {
                NotificationHelper.notifySessionExpired(appContext, account)
            }
        }
    }

    fun setProxy(account: AccountEntity, host: String?, port: Int?) {
        viewModelScope.launch { repository.setProxy(account.id, host, port) }
    }

    fun setNotifyEnabled(account: AccountEntity, enabled: Boolean) {
        viewModelScope.launch { repository.setNotifyEnabled(account.id, enabled) }
    }

    fun setDefaultRole(account: AccountEntity, role: String?) {
        viewModelScope.launch { repository.updateDefaultRole(account.id, role) }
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

    /** Evict any warm WebView BEFORE deleting the profile (AndroidX ProfileStore rule). */
    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            warmPool.evictAndDestroy(account.id)
            runtimeRegistry.remove(account.id)
            repository.deleteAccount(account)
        }
    }

    /** Evict any warm WebView BEFORE wiping profile cookies on logout. */
    fun logoutAccount(account: AccountEntity) {
        viewModelScope.launch {
            warmPool.evictAndDestroy(account.id)
            repository.logoutAccount(account)
        }
    }

    fun onQuotaDetected(account: AccountEntity, quota: String?) {
        if (quota.isNullOrBlank() || quota == account.quotaInfo) return
        viewModelScope.launch {
            repository.updateQuota(account.id, quota, System.currentTimeMillis())
        }
    }

    fun exportEncrypted(passphrase: String): ByteArray =
        MuseFileCrypto.encrypt(exportJson(), passphrase)

    fun importEncrypted(
        fileBytes: ByteArray,
        passphrase: String,
        onDone: (Int) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val json = MuseFileCrypto.decrypt(fileBytes, passphrase)
                importAccounts(json, onDone)
            } catch (e: Exception) {
                onError(e.message ?: "File tidak bisa dibuka")
            }
        }
    }

    fun exportJson(): String = AccountConfigExporter.toJson(_uiState.value.accounts)

    fun importAccounts(json: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val parsed = AccountConfigExporter.parseJson(json)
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
