package com.zephyrgraphic.musenexus.ui.lock

import androidx.lifecycle.ViewModel
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore
) : ViewModel() {
    val biometricLockEnabled: StateFlow<Boolean> = settings.biometricLockEnabled
    fun setBiometricLockEnabled(enabled: Boolean) = settings.setBiometricLockEnabled(enabled)

    val themeMode: StateFlow<Int> = settings.themeMode
    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)

    val dynamicColor: StateFlow<Boolean> = settings.dynamicColor
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)

    val bgCheckEnabled: StateFlow<Boolean> = settings.bgCheckEnabled
    fun setBgCheckEnabled(enabled: Boolean) = settings.setBgCheckEnabled(enabled)
}
