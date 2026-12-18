package com.zephyrgraphic.musenexus.ui.webview

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import com.zephyrgraphic.musenexus.engine.WebViewUiCallbacks
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusSlate

/**
 * Direct WebView Pro bound to [WarmWebViewPool] (v2.1):
 * - Smart hardware BackHandler (calls webView.goBack() before exiting tab).
 * - Google OAuth-safe User-Agent (strips `; wv)` in WarmWebViewPool).
 * - 1-tap horizontal Account Pill Switcher, Desktop/Mobile toggle, Forward/Back,
 *   Reload, New Chat, and Live Inspector shortcut.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewScreen(
    account: AccountEntity?,
    accounts: List<AccountEntity>,
    warmPool: WarmWebViewPool,
    showBackButton: Boolean = true,
    onBack: () -> Unit = {},
    onPageFinished: (AccountEntity) -> Unit,
    onUrlChanged: (String, String?) -> Unit,
    onSwitchAccount: (AccountEntity) -> Unit,
    onEmailDetected: (AccountEntity, String?) -> Unit,
    onQuotaDetected: (AccountEntity, String?) -> Unit,
    onOpenInspector: (AccountEntity) -> Unit = {},
    onHibernateAccount: (String) -> Unit = {}
) {
    if (account == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Belum ada akun dipilih", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Tambahkan akun di tab Dashboard terlebih dahulu untuk membuka sesi Muse.ai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val warmIds by warmPool.warmAccountIds.collectAsState()
    var progress by remember(account.id) { mutableFloatStateOf(0f) }
    var loadError by remember(account.id) { mutableStateOf<String?>(null) }
    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }
    var canGoBack by remember(account.id) { mutableStateOf(warmPool.canGoBack(account.id)) }
    var canGoForward by remember(account.id) { mutableStateOf(false) }
    var currentUrl by remember(account.id) { mutableStateOf(account.lastUrl ?: ProfileManager.MUSE_URL) }
    var desktopMode by remember(account.id) { mutableStateOf(warmPool.isDesktopMode(account.id)) }
    val multiProfileSupported = remember { ProfileManager.isMultiProfileSupported() }

    // Smart Android Back button support inside WebView
    BackHandler(enabled = canGoBack) {
        warmPool.goBack(account.id)
    }

    var pendingWebPermission by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingGeo by remember { mutableStateOf<Pair<String, GeolocationPermissions.Callback>?>(null) }

    fun hasPerm(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val appPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        pendingWebPermission?.let { req ->
            val granted = req.resources.filter { res ->
                when (res) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> grants[Manifest.permission.CAMERA] == true
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> grants[Manifest.permission.RECORD_AUDIO] == true
                    else -> false
                }
            }
            if (granted.isNotEmpty()) req.grant(granted.toTypedArray()) else req.deny()
            pendingWebPermission = null
        }
        pendingGeo?.let { (origin, callback) ->
            callback.invoke(origin, grants[Manifest.permission.ACCESS_FINE_LOCATION] == true, false)
            pendingGeo = null
        }
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        pendingFileCallback = null
    }

    val callbacks = remember(account.id) {
        object : WebViewUiCallbacks {
            override fun onProgressChanged(progressValue: Float) {
                progress = progressValue
            }

            override fun onLoadError(message: String?) {
                loadError = message
            }

            override fun onPageFinished(url: String?) {
                onPageFinished(account)
            }

            override fun onUrlChanged(url: String?) {
                if (!url.isNullOrBlank()) currentUrl = url
                onUrlChanged(account.id, url)
            }

            override fun onNavigationStateChanged(back: Boolean, forward: Boolean, url: String?) {
                canGoBack = back
                canGoForward = forward
                if (!url.isNullOrBlank()) currentUrl = url
            }

            override fun onEmailDetected(email: String) {
                onEmailDetected(account, email)
            }

            override fun onQuotaDetected(quota: String) {
                onQuotaDetected(account, quota)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val needed = mutableListOf<String>()
                request.resources.forEach { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                            if (!hasPerm(Manifest.permission.CAMERA)) needed.add(Manifest.permission.CAMERA)
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                            if (!hasPerm(Manifest.permission.RECORD_AUDIO)) needed.add(Manifest.permission.RECORD_AUDIO)
                    }
                }
                if (needed.isEmpty()) request.grant(request.resources)
                else {
                    // Tolak request lama yang belum terjawab agar tidak menggantung.
                    pendingWebPermission?.deny()
                    pendingWebPermission = request
                    appPermissionLauncher.launch(needed.toTypedArray())
                }
            }

            override fun onShowFileChooser(callback: ValueCallback<Array<Uri>>): Boolean {
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = callback
                fileChooserLauncher.launch("*/*")
                return true
            }

            override fun onGeolocationPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                if (hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeo?.let { (oldOrigin, oldCallback) -> oldCallback.invoke(oldOrigin, false, false) }
                    pendingGeo = origin to callback
                    appPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
        }
    }

    LaunchedEffect(account.id, containerRef) {
        val container = containerRef ?: return@LaunchedEffect
        loadError = null
        desktopMode = warmPool.isDesktopMode(account.id)
        warmPool.attachToContainer(
            account = account,
            container = container,
            activityContext = context,
            callbacks = callbacks,
            targetUrl = account.lastUrl
        )
    }

    DisposableEffect(account.id) {
        onDispose {
            // Batalkan prompt WebView yang masih pending: tanpa ini input
            // file/permission/geolokasi halaman mati sampai reload.
            pendingWebPermission?.deny()
            pendingWebPermission = null
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingGeo?.let { (origin, callback) -> callback.invoke(origin, false, false) }
            pendingGeo = null
            warmPool.detachFromContainer(account.id, containerRef)
        }
    }

    // Keep focused web input visible when soft keyboard opens/resizes (100vh fallback)
    LaunchedEffect(imeBottomPx, containerRef) {
        if (imeBottomPx > 0) {
            val webView = containerRef?.getChildAt(0) as? android.webkit.WebView
            webView?.postDelayed({
                webView.evaluateJavascript(
                    "(function(){var el=document.activeElement;if(el&&el!==document.body&&el.scrollIntoView){el.scrollIntoView({block:'nearest',inline:'nearest'});}})();",
                    null
                )
            }, 120L)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(account.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = currentUrl.removePrefix("https://").removePrefix("http://"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        if (showBackButton || canGoBack) {
                            IconButton(
                                onClick = {
                                    if (!warmPool.goBack(account.id) && showBackButton) onBack()
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                            }
                        }
                    },
                    actions = {
                        if (canGoForward) {
                            IconButton(onClick = { warmPool.goForward(account.id) }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Maju")
                            }
                        }
                        IconButton(onClick = { warmPool.loadNewChat(account.id) }) {
                            Icon(Icons.Filled.AddComment, contentDescription = "Chat Baru")
                        }
                        IconButton(onClick = {
                            val next = !desktopMode
                            desktopMode = next
                            warmPool.setDesktopMode(account.id, next)
                        }) {
                            Icon(
                                imageVector = if (desktopMode) Icons.Filled.DesktopWindows else Icons.Filled.PhoneAndroid,
                                contentDescription = if (desktopMode) "Mode Desktop aktif" else "Mode Mobile aktif",
                                tint = if (desktopMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { warmPool.reload(account.id) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang")
                        }
                        IconButton(onClick = { onOpenInspector(account) }) {
                            Icon(Icons.Filled.BugReport, contentDescription = "Live Inspector")
                        }
                        if (account.id in warmIds) {
                            IconButton(onClick = { onHibernateAccount(account.id) }) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = "Hibernate")
                            }
                        }
                    }
                )

                // 1-Tap Horizontal Account Pill Switcher
                if (accounts.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(accounts, key = { "wv_pill_${it.id}" }) { acc ->
                            val isSelected = acc.id == account.id
                            val isWarm = acc.id in warmIds
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.clickable {
                                    if (!isSelected) onSwitchAccount(acc)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(if (acc.isLoggedIn) StatusEmerald else StatusSlate, CircleShape)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = acc.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                    if (isWarm) {
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "WARM",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx -> FrameLayout(ctx).also { containerRef = it } },
                update = { frame -> if (containerRef != frame) containerRef = frame }
            )

            if (progress in 0.01f..0.99f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                )
            }

            if (!multiProfileSupported) {
                Text(
                    "Peringatan: perangkat ini tidak mendukung MULTI_PROFILE, sesi antar akun TIDAK terisolasi.",
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            loadError?.let { message ->
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(message)
                    Button(onClick = {
                        loadError = null
                        warmPool.reload(account.id)
                    }) { Text("Muat Ulang") }
                }
            }
        }
    }
}
