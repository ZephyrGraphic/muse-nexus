package com.zephyrgraphic.musenexus

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
