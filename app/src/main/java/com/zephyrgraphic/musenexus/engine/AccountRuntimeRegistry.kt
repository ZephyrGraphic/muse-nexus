package com.zephyrgraphic.musenexus.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Real-time runtime status displayed on the Live Command-Center Dashboard (v2.0). */
enum class RuntimeStatus(val label: String) {
    OFFLINE("Offline"),
    ONLINE_IDLE("Siap"),
    WARM_LOADING("Memuat…"),
    THINKING("Memproses…"),
    STREAMING("Mengetik…"),
    IN_GROUP_TURN("Aktif di Grup"),
    RATE_LIMITED("Limit / Kuota"),
    SESSION_EXPIRED("Sesi Berakhir"),
    ERROR("Bermasalah")
}

data class AccountRuntimeState(
    val accountId: String,
    val status: RuntimeStatus = RuntimeStatus.OFFLINE,
    val isWarm: Boolean = false,
    val liveSnippet: String? = null,
    val activeRoomId: String? = null,
    val activeRoomName: String? = null,
    val currentUrl: String? = null,
    val lastPingMs: Long? = null,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val errorNote: String? = null
)

data class InspectorSnapshot(
    val accountId: String,
    val accountName: String,
    val pageUrl: String,
    val cookieNames: List<String>,
    val detectedInputs: List<String>,
    val detectedButtons: List<String>,
    val detectedMessages: List<String>,
    val recentNetworkUrls: List<String>,
    val capturedAt: Long = System.currentTimeMillis()
)

/**
 * Application-wide live telemetry hub shared between WarmWebViewPool,
 * MuseJsBridge, GroupOrchestrator, NexusKeepAliveService, and Dashboard UI.
 */
@Singleton
class AccountRuntimeRegistry @Inject constructor() {

    private val _states = MutableStateFlow<Map<String, AccountRuntimeState>>(emptyMap())
    val states: StateFlow<Map<String, AccountRuntimeState>> = _states.asStateFlow()

    private val _inspectorSnapshot = MutableStateFlow<InspectorSnapshot?>(null)
    val inspectorSnapshot: StateFlow<InspectorSnapshot?> = _inspectorSnapshot.asStateFlow()

    private val _keepAliveRunning = MutableStateFlow(false)
    val keepAliveRunning: StateFlow<Boolean> = _keepAliveRunning.asStateFlow()

    private val _isSweeping = MutableStateFlow(false)
    val isSweeping: StateFlow<Boolean> = _isSweeping.asStateFlow()

    fun get(accountId: String): AccountRuntimeState =
        _states.value[accountId] ?: AccountRuntimeState(accountId = accountId)

    fun update(accountId: String, transform: (AccountRuntimeState) -> AccountRuntimeState) {
        _states.update { map ->
            val current = map[accountId] ?: AccountRuntimeState(accountId = accountId)
            map + (accountId to transform(current).copy(lastUpdatedAt = System.currentTimeMillis()))
        }
    }

    fun remove(accountId: String) {
        _states.update { it - accountId }
    }

    fun setInspectorSnapshot(snapshot: InspectorSnapshot?) {
        _inspectorSnapshot.value = snapshot
    }

    fun setKeepAliveRunning(running: Boolean) {
        _keepAliveRunning.value = running
    }

    fun setSweeping(sweeping: Boolean) {
        _isSweeping.value = sweeping
    }
}
