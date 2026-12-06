package com.zephyrgraphic.musenexus

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.accounts.DashboardScreen
import com.zephyrgraphic.musenexus.ui.groupchat.BroadcastScreen
import com.zephyrgraphic.musenexus.ui.groupchat.GroupChatScreen
import com.zephyrgraphic.musenexus.ui.groupchat.GroupChatViewModel
import com.zephyrgraphic.musenexus.ui.lock.BiometricGate
import com.zephyrgraphic.musenexus.ui.theme.MuseNexusTheme
import com.zephyrgraphic.musenexus.ui.webview.WebViewScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_OPEN_ACCOUNT = "open_account_id"
    }

    /** Account id requested by the home-screen widget (F-13), consumed by the NavHost. */
    private var pendingAccountId by androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAccountId = intent.getStringExtra(EXTRA_OPEN_ACCOUNT)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAccountId = intent?.getStringExtra(EXTRA_OPEN_ACCOUNT)
        com.zephyrgraphic.musenexus.data.notify.NotificationHelper.ensureChannel(this)
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: com.zephyrgraphic.musenexus.ui.lock.SettingsViewModel = hiltViewModel()
            val themeMode by settingsViewModel.themeMode.collectAsState()
            val dynamicColor by settingsViewModel.dynamicColor.collectAsState()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            MuseNexusTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
                BiometricGate {
                    val navController = rememberNavController()
                    val accountViewModel: AccountViewModel = hiltViewModel()
                    val groupChatViewModel: GroupChatViewModel = hiltViewModel()
                    val accountState by accountViewModel.uiState.collectAsState()
                    // F-12: ask for notification permission on Android 13+.
                    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                    ) { }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    // F-13: keep the widget fresh and honor widget taps.
                    val appContext = applicationContext
                    androidx.compose.runtime.LaunchedEffect(accountState.accounts) {
                        com.zephyrgraphic.musenexus.widget.AccountWidgetProvider.requestUpdate(appContext)
                    }
                    // AF-07: keep the periodic background session check in sync with its toggle.
                    val bgCheckEnabled by settingsViewModel.bgCheckEnabled.collectAsState()
                    androidx.compose.runtime.LaunchedEffect(bgCheckEnabled) {
                        com.zephyrgraphic.musenexus.workers.SessionCheckScheduler
                            .setEnabled(appContext, bgCheckEnabled)
                    }
                    androidx.compose.runtime.LaunchedEffect(pendingAccountId, accountState.accounts) {
                        val target = pendingAccountId
                        if (target != null && accountState.accounts.any { it.id == target }) {
                            navController.navigate("webview/$target")
                            pendingAccountId = null
                        }
                    }
                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                viewModel = accountViewModel,
                                onOpenAccount = { account ->
                                    navController.navigate("webview/${account.id}")
                                },
                                onOpenGroupChat = { navController.navigate("groupchat") }
                            )
                        }
                        composable(
                            route = "webview/{accountId}",
                            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                        ) { entry ->
                            val accountId = entry.arguments?.getString("accountId")
                            val account = accountState.accounts.firstOrNull { it.id == accountId }
                            if (account != null) {
                                WebViewScreen(
                                    account = account,
                                    accounts = accountState.accounts,
                                    onBack = { navController.popBackStack() },
                                    onSwitchAccount = { other ->
                                        accountViewModel.switchAccount(other.id)
                                        navController.navigate("webview/${other.id}") {
                                            popUpTo("webview/${account.id}") { inclusive = true }
                                        }
                                    },
                                    onEmailDetected = { acc, email ->
                                        accountViewModel.onEmailDetected(acc, email)
                                    },
                                    onQuotaDetected = { acc, quota ->
                                        accountViewModel.onQuotaDetected(acc, quota)
                                    },
                                    onPageFinished = { accountViewModel.onWebViewPageFinished(it) },
                                    onUrlChanged = { id, url -> accountViewModel.onWebViewUrlChanged(id, url) }
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Memuat akun…")
                                }
                            }
                        }
                        composable("groupchat") {
                            GroupChatScreen(
                                accounts = accountState.accounts,
                                viewModel = groupChatViewModel,
                                onBack = { navController.popBackStack() },
                                onStartBroadcast = { navController.navigate("broadcast") }
                            )
                        }
                        composable("broadcast") {
                            BroadcastScreen(
                                viewModel = groupChatViewModel,
                                onFinished = {
                                    navController.popBackStack("dashboard", inclusive = false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
