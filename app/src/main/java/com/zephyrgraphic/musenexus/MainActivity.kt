package com.zephyrgraphic.musenexus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.accounts.DashboardScreen
import com.zephyrgraphic.musenexus.ui.groupchat.GroupChatScreen
import com.zephyrgraphic.musenexus.ui.theme.MuseNexusTheme
import com.zephyrgraphic.musenexus.ui.webview.WebViewScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MuseNexusTheme {
                val navController = rememberNavController()
                val accountViewModel: AccountViewModel = hiltViewModel()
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
                        val state by accountViewModel.uiState.collectAsState()
                        val account = state.accounts.firstOrNull { it.id == accountId }
                        if (account != null) {
                            WebViewScreen(
                                account = account,
                                accounts = state.accounts,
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
                        GroupChatScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }
}
