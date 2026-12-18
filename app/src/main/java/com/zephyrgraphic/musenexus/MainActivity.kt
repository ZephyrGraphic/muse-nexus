package com.zephyrgraphic.musenexus

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.service.NexusKeepAliveService
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.contacts.ContactsMissionScreen
import com.zephyrgraphic.musenexus.ui.direct.DirectChatScreen
import com.zephyrgraphic.musenexus.ui.direct.DirectChatViewModel
import com.zephyrgraphic.musenexus.ui.lock.BiometricGate
import com.zephyrgraphic.musenexus.ui.lock.SettingsViewModel
import com.zephyrgraphic.musenexus.ui.messages.MessagesHubScreen
import com.zephyrgraphic.musenexus.ui.proxy.ProxyPoolScreen
import com.zephyrgraphic.musenexus.ui.proxy.ProxyPoolViewModel
import com.zephyrgraphic.musenexus.ui.rooms.ActiveGroupRoomScreen
import com.zephyrgraphic.musenexus.ui.rooms.CreateGroupRoomScreen
import com.zephyrgraphic.musenexus.ui.rooms.GroupRoomsViewModel
import com.zephyrgraphic.musenexus.ui.settings.SettingsAndInspectorScreen
import com.zephyrgraphic.musenexus.ui.theme.MuseNexusTheme
import com.zephyrgraphic.musenexus.ui.webview.WebViewScreen
import com.zephyrgraphic.musenexus.widget.AccountWidgetProvider
import com.zephyrgraphic.musenexus.workers.SessionCheckScheduler
import dagger.hilt.android.AndroidEntryPoint

private data class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

/** v3.0 WeChat/QQ-inspired 3-Tab Mobile Navigation on Obsidian Command-Center. */
private val TopTabs = listOf(
    TopTab("messages", "Pesan", Icons.Filled.Chat),
    TopTab("contacts", "Kontak", Icons.Filled.Contacts),
    TopTab("me", "Saya", Icons.Filled.Person)
)

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_OPEN_ACCOUNT = "open_account_id"
    }

    /** Account id requested by the home-screen widget (F-13), consumed by the NavHost. */
    private var pendingAccountId by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAccountId = intent.getStringExtra(EXTRA_OPEN_ACCOUNT)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAccountId = intent?.getStringExtra(EXTRA_OPEN_ACCOUNT)
        NotificationHelper.ensureChannel(this)
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val themeMode by settingsViewModel.themeMode.collectAsState()
            val dynamicColor by settingsViewModel.dynamicColor.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }

            MuseNexusTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
                BiometricGate {
                    val navController = rememberNavController()
                    val accountViewModel: AccountViewModel = hiltViewModel()
                    val groupRoomsViewModel: GroupRoomsViewModel = hiltViewModel()
                    val directChatViewModel: DirectChatViewModel = hiltViewModel()
                    val proxyPoolViewModel: ProxyPoolViewModel = hiltViewModel()

                    val accountState by accountViewModel.uiState.collectAsState()
                    val bgCheckEnabled by settingsViewModel.bgCheckEnabled.collectAsState()
                    val keepAliveEnabled by settingsViewModel.keepAliveEnabled.collectAsState()
                    var pendingInspectAccountId by remember { mutableStateOf<String?>(null) }

                    val permissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { }

                    LaunchedEffect(Unit) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }

                    val appContext = applicationContext
                    LaunchedEffect(accountState.accounts) {
                        AccountWidgetProvider.requestUpdate(appContext)
                    }
                    LaunchedEffect(bgCheckEnabled) {
                        SessionCheckScheduler.setEnabled(appContext, bgCheckEnabled)
                    }
                    LaunchedEffect(keepAliveEnabled) {
                        NexusKeepAliveService.syncState(appContext, keepAliveEnabled)
                    }

                    LaunchedEffect(pendingAccountId, accountState.accounts) {
                        val targetId = pendingAccountId
                        val acc = targetId?.let { id -> accountState.accounts.firstOrNull { it.id == id } }
                        if (acc != null) {
                            accountViewModel.switchAccount(acc.id)
                            val openNative = acc.parsedProvider() == ProviderType.OPENAI_API ||
                                (acc.parsedProvider() == ProviderType.MUSE && acc.lightweightMode)
                            if (openNative) {
                                navController.navigate("direct_chat/${acc.id}")
                            } else {
                                navController.navigate("webview/${acc.id}")
                            }
                            pendingAccountId = null
                        }
                    }

                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry?.destination?.route
                    val showBottomBar = TopTabs.any { it.route == currentRoute }

                    fun navigateTopTab(route: String) {
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }

                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (showBottomBar) {
                                NavigationBar {
                                    TopTabs.forEach { tab ->
                                        NavigationBarItem(
                                            selected = currentRoute == tab.route,
                                            onClick = { navigateTopTab(tab.route) },
                                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) }
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                        ) {
                            NavHost(navController = navController, startDestination = "messages") {
                                composable("messages") {
                                    MessagesHubScreen(
                                        accountViewModel = accountViewModel,
                                        groupRoomsViewModel = groupRoomsViewModel,
                                        onCreateRoom = { navController.navigate("create_room") },
                                        onOpenRoom = { roomId -> navController.navigate("room/$roomId") },
                                        onOpenDirectChat = { acc ->
                                            accountViewModel.switchAccount(acc.id)
                                            navController.navigate("direct_chat/${acc.id}")
                                        },
                                        onOpenWebView = { acc ->
                                            accountViewModel.switchAccount(acc.id)
                                            navController.navigate("webview/${acc.id}")
                                        },
                                        onOpenProxyPools = { navController.navigate("proxy_pools") }
                                    )
                                }
                                composable("contacts") {
                                    ContactsMissionScreen(
                                        accountViewModel = accountViewModel,
                                        groupRoomsViewModel = groupRoomsViewModel,
                                        onCreateRoom = { navController.navigate("create_room") },
                                        onOpenRoom = { roomId -> navController.navigate("room/$roomId") },
                                        onOpenDirectChat = { acc ->
                                            accountViewModel.switchAccount(acc.id)
                                            navController.navigate("direct_chat/${acc.id}")
                                        },
                                        onOpenWebView = { acc ->
                                            accountViewModel.switchAccount(acc.id)
                                            navController.navigate("webview/${acc.id}")
                                        },
                                        onOpenProxyPools = { navController.navigate("proxy_pools") }
                                    )
                                }
                                composable("me") {
                                    SettingsAndInspectorScreen(
                                        settingsViewModel = settingsViewModel,
                                        accountViewModel = accountViewModel,
                                        preselectedInspectAccountId = pendingInspectAccountId,
                                        onOpenProxyPools = { navController.navigate("proxy_pools") }
                                    )
                                }
                                composable("create_room") {
                                    CreateGroupRoomScreen(
                                        viewModel = groupRoomsViewModel,
                                        onQuickAddAccount = { name, role ->
                                            accountViewModel.addAccount(name, role)
                                        },
                                        onBack = { navController.popBackStack() },
                                        onRoomCreated = { roomId ->
                                            navController.navigate("room/$roomId") {
                                                popUpTo("create_room") { inclusive = true }
                                            }
                                        }
                                    )
                                }
                                composable(
                                    route = "room/{roomId}",
                                    arguments = listOf(navArgument("roomId") { type = NavType.StringType })
                                ) { entry ->
                                    val roomId = entry.arguments?.getString("roomId") ?: return@composable
                                    ActiveGroupRoomScreen(
                                        roomId = roomId,
                                        viewModel = groupRoomsViewModel,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable(
                                    route = "direct_chat/{accountId}",
                                    arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                                ) { entry ->
                                    val accountId = entry.arguments?.getString("accountId") ?: return@composable
                                    DirectChatScreen(
                                        accountId = accountId,
                                        viewModel = directChatViewModel,
                                        onBack = { navController.popBackStack() },
                                        onSwitchToWebView = { targetId ->
                                            accountViewModel.switchAccount(targetId)
                                            navController.navigate("webview/$targetId")
                                        }
                                    )
                                }
                                composable(
                                    route = "webview/{accountId}",
                                    arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                                ) { entry ->
                                    val accountId = entry.arguments?.getString("accountId") ?: return@composable
                                    val webAccounts = accountState.accounts.filter { it.parsedProvider() != ProviderType.OPENAI_API }
                                    // Jangan diam-diam membuka akun lain bila id
                                    // tidak ditemukan (terhapus/bertipe API):
                                    // WebViewScreen menampilkan state kosong.
                                    val target = webAccounts.firstOrNull { it.id == accountId }
                                    WebViewScreen(
                                        account = target,
                                        accounts = webAccounts,
                                        warmPool = accountViewModel.warmPool,
                                        showBackButton = true,
                                        onBack = { navController.popBackStack() },
                                        onSwitchAccount = { other ->
                                            accountViewModel.switchAccount(other.id)
                                            navController.navigate("webview/${other.id}") {
                                                popUpTo("webview/$accountId") { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        },
                                        onEmailDetected = { acc, email ->
                                            accountViewModel.onEmailDetected(acc, email)
                                        },
                                        onQuotaDetected = { acc, quota ->
                                            accountViewModel.onQuotaDetected(acc, quota)
                                        },
                                        onPageFinished = { accountViewModel.onWebViewPageFinished(it) },
                                        onUrlChanged = { id, url -> accountViewModel.onWebViewUrlChanged(id, url) },
                                        onOpenInspector = { acc ->
                                            pendingInspectAccountId = acc.id
                                            navigateTopTab("me")
                                        },
                                        onHibernateAccount = { accId ->
                                            accountViewModel.hibernateAccount(accId)
                                        }
                                    )
                                }
                                composable("proxy_pools") {
                                    ProxyPoolScreen(
                                        viewModel = proxyPoolViewModel,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
