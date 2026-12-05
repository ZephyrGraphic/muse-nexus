package com.zephyrgraphic.musenexus.ui.lock

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * AF-03 Biometric App Lock. When the user enables it in Dashboard settings,
 * content stays hidden until biometric or device-credential auth succeeds.
 * Disabled by default; the setting itself is a non-sensitive toggle.
 */
@Composable
fun BiometricGate(
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val enabled by settingsViewModel.biometricLockEnabled.collectAsState()
    var unlocked by remember { mutableStateOf(false) }

    // Re-lock after the app spent >60s in the background (Sprint 5 gap fix:
    // previously the gate only applied at cold start).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var backgroundedAt by remember { mutableStateOf(0L) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, enabled) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP ->
                    backgroundedAt = System.currentTimeMillis()
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    if (enabled && backgroundedAt > 0 &&
                        System.currentTimeMillis() - backgroundedAt > 60_000
                    ) {
                        unlocked = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!enabled || unlocked) {
        content()
        return
    }

    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        val act = activity ?: run { error = "Aktivitas tidak tersedia"; return }
        val prompt = BiometricPrompt(
            act,
            ContextCompat.getMainExecutor(act),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    error = errString.toString()
                }
            }
        )
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Muse Nexus terkunci")
            .setSubtitle("Verifikasi untuk melanjutkan")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            infoBuilder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            infoBuilder.setDeviceCredentialAllowed(true)
        }
        prompt.authenticate(infoBuilder.build())
    }

    LaunchedEffect(Unit) { authenticate() }

    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.padding(bottom = 16.dp).size(64.dp),
                tint = androidx.compose.material3.MaterialTheme.colorScheme.primary
            )
            Text(
                "Muse Nexus terkunci",
                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall
            )
            Text(
                "Verifikasi biometrik atau PIN perangkat untuk melanjutkan.",
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
            error?.let {
                Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
            }
            Button(onClick = { authenticate() }) { Text("Buka Kunci") }
        }
    }
}
