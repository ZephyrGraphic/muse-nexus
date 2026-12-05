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
}
