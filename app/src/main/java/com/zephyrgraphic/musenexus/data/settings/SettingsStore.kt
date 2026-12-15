package com.zephyrgraphic.musenexus.data.settings

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Non-sensitive app settings (no credentials, no cookies - just toggles). */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("muse_nexus_settings", Context.MODE_PRIVATE)

    private val _biometricLockEnabled = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC, false))
    val biometricLockEnabled: StateFlow<Boolean> = _biometricLockEnabled.asStateFlow()

    fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC, enabled).apply()
        _biometricLockEnabled.value = enabled
    }

    // F-10 theme: 0 = follow system, 1 = light, 2 = dark (v2.1 default: dark Obsidian Command-Center)
    private val _themeMode = MutableStateFlow(prefs.getInt(KEY_THEME_MODE, 2))
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply()
        _themeMode.value = mode
    }

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC_COLOR, false))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _dynamicColor.value = enabled
    }

    private val _bgCheckEnabled = MutableStateFlow(prefs.getBoolean(KEY_BG_CHECK, true))
    val bgCheckEnabled: StateFlow<Boolean> = _bgCheckEnabled.asStateFlow()

    fun setBgCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BG_CHECK, enabled).apply()
        _bgCheckEnabled.value = enabled
    }

    // v2.0 Always-On Persistent Keep-Alive Service (default ON per architecture decision).
    private val _keepAliveEnabled = MutableStateFlow(prefs.getBoolean(KEY_KEEP_ALIVE, true))
    val keepAliveEnabled: StateFlow<Boolean> = _keepAliveEnabled.asStateFlow()

    fun setKeepAliveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
        _keepAliveEnabled.value = enabled
    }

    // v2.0 Bounded Warm WebView Pool size (2..4 slots, default 3).
    private val _warmPoolMaxSize = MutableStateFlow(prefs.getInt(KEY_WARM_POOL_SIZE, 3).coerceIn(2, 4))
    val warmPoolMaxSize: StateFlow<Int> = _warmPoolMaxSize.asStateFlow()

    fun setWarmPoolMaxSize(size: Int) {
        val clamped = size.coerceIn(2, 4)
        prefs.edit().putInt(KEY_WARM_POOL_SIZE, clamped).apply()
        _warmPoolMaxSize.value = clamped
    }

    // v2.0 Periodic active health sweep interval while Keep-Alive runs (minutes).
    private val _healthSweepIntervalMin = MutableStateFlow(prefs.getInt(KEY_SWEEP_INTERVAL, 15).coerceIn(5, 120))
    val healthSweepIntervalMin: StateFlow<Int> = _healthSweepIntervalMin.asStateFlow()

    fun setHealthSweepIntervalMin(minutes: Int) {
        val clamped = minutes.coerceIn(5, 120)
        prefs.edit().putInt(KEY_SWEEP_INTERVAL, clamped).apply()
        _healthSweepIntervalMin.value = clamped
    }

    // v3.0 Native Muse protocol acceleration & auto-approve safe tool permissions
    private val _protocolAccelEnabled = MutableStateFlow(prefs.getBoolean(KEY_PROTOCOL_ACCEL, true))
    val protocolAccelEnabled: StateFlow<Boolean> = _protocolAccelEnabled.asStateFlow()

    fun setProtocolAccelEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROTOCOL_ACCEL, enabled).apply()
        _protocolAccelEnabled.value = enabled
    }

    private val _autoApproveSafeEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_APPROVE, true))
    val autoApproveSafeEnabled: StateFlow<Boolean> = _autoApproveSafeEnabled.asStateFlow()

    fun setAutoApproveSafeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_APPROVE, enabled).apply()
        _autoApproveSafeEnabled.value = enabled
    }

    private companion object {
        const val KEY_BIOMETRIC = "biometric_lock_enabled"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_BG_CHECK = "bg_session_check_enabled"
        const val KEY_KEEP_ALIVE = "keep_alive_service_enabled"
        const val KEY_WARM_POOL_SIZE = "warm_pool_max_size"
        const val KEY_SWEEP_INTERVAL = "health_sweep_interval_min"
        const val KEY_PROTOCOL_ACCEL = "protocol_accel_enabled"
        const val KEY_AUTO_APPROVE = "auto_approve_safe_enabled"
    }
}
