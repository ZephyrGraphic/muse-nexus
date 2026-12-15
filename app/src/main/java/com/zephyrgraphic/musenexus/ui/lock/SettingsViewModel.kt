package com.zephyrgraphic.musenexus.ui.lock

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import com.zephyrgraphic.musenexus.data.webview.CalibrationStore
import com.zephyrgraphic.musenexus.engine.AccountRuntimeRegistry
import com.zephyrgraphic.musenexus.engine.InspectorSnapshot
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import com.zephyrgraphic.musenexus.service.NexusKeepAliveService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val calibrationStore: CalibrationStore,
    private val warmPool: WarmWebViewPool,
    runtimeRegistry: AccountRuntimeRegistry,
    @ApplicationContext private val appContext: Context
) : ViewModel() {
    val biometricLockEnabled: StateFlow<Boolean> = settings.biometricLockEnabled
    fun setBiometricLockEnabled(enabled: Boolean) = settings.setBiometricLockEnabled(enabled)

    val themeMode: StateFlow<Int> = settings.themeMode
    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)

    val dynamicColor: StateFlow<Boolean> = settings.dynamicColor
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)

    val bgCheckEnabled: StateFlow<Boolean> = settings.bgCheckEnabled
    fun setBgCheckEnabled(enabled: Boolean) = settings.setBgCheckEnabled(enabled)

    val keepAliveEnabled: StateFlow<Boolean> = settings.keepAliveEnabled
    fun setKeepAliveEnabled(enabled: Boolean) {
        settings.setKeepAliveEnabled(enabled)
        NexusKeepAliveService.syncState(appContext, enabled)
    }

    val warmPoolMaxSize: StateFlow<Int> = settings.warmPoolMaxSize
    fun setWarmPoolMaxSize(size: Int) = settings.setWarmPoolMaxSize(size)

    val healthSweepIntervalMin: StateFlow<Int> = settings.healthSweepIntervalMin
    fun setHealthSweepIntervalMin(minutes: Int) = settings.setHealthSweepIntervalMin(minutes)

    val protocolAccelEnabled: StateFlow<Boolean> = settings.protocolAccelEnabled
    fun setProtocolAccelEnabled(enabled: Boolean) = settings.setProtocolAccelEnabled(enabled)

    val autoApproveSafeEnabled: StateFlow<Boolean> = settings.autoApproveSafeEnabled
    fun setAutoApproveSafeEnabled(enabled: Boolean) = settings.setAutoApproveSafeEnabled(enabled)

    val keepAliveRunning: StateFlow<Boolean> = runtimeRegistry.keepAliveRunning
    val warmAccountIds: StateFlow<Set<String>> = warmPool.warmAccountIds
    val calibrationConfig: StateFlow<CalibrationConfig> = calibrationStore.config
    val inspectorSnapshot: StateFlow<InspectorSnapshot?> = runtimeRegistry.inspectorSnapshot

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    fun saveCalibration(config: CalibrationConfig) {
        calibrationStore.save(config)
        viewModelScope.launch { warmPool.broadcastCalibrationUpdate() }
    }

    fun resetCalibration() {
        calibrationStore.resetToDefault()
        viewModelScope.launch { warmPool.broadcastCalibrationUpdate() }
    }

    fun captureInspector(account: AccountEntity) {
        viewModelScope.launch {
            _isCapturing.value = true
            try {
                warmPool.captureInspectorSnapshot(account)
            } finally {
                _isCapturing.value = false
            }
        }
    }

    fun hibernateAllWarm() {
        viewModelScope.launch { warmPool.hibernateAll() }
    }
}
