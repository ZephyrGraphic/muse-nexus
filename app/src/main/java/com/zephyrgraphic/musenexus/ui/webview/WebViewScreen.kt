package com.zephyrgraphic.musenexus.ui.webview

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import com.zephyrgraphic.musenexus.engine.WebViewUiCallbacks

/**
 * Full-screen Direct WebView bound to [WarmWebViewPool] (v2.0).
 * Switching accounts or tabs detaches without destroying the warm WebView,
 * giving instant zero-reload switching while preserving full web capabilities
 * (upload, camera/mic, downloads, geolocation, tel:/mailto:).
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
    val warmIds by warmPool.warmAccountIds.collectAsState()
    var showSwitcher by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }
    val multiProfileSupported = remember { ProfileManager.isMultiProfileSupported() }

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
                onUrlChanged(account.id, url)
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
                if (needed.isEmpty()) {
                    request.grant(request.resources)
                } else {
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
                    pendingGeo = origin to callback
                    appPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
        }
    }

    LaunchedEffect(account.id, containerRef) {
        val container = containerRef ?: return@LaunchedEffect
        loadError = null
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
            warmPool.detachFromContainer(account.id, containerRef)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(account.displayName, maxLines = 1)
                        Text(
                            text = if (account.id in warmIds) "Warm Pool • Instan" else "Menyiapkan…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { warmPool.reload(account.id) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang")
                    }
                    IconButton(onClick = { onOpenInspector(account) }) {
                        Icon(Icons.Filled.BugReport, contentDescription = "Live Inspector")
                    }
                    IconButton(onClick = { showSwitcher = true }) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = "Ganti akun cepat")
                    }
                    if (account.id in warmIds) {
                        IconButton(onClick = {
                            onHibernateAccount(account.id)
                            if (showBackButton) onBack()
                        }) {
                            Icon(Icons.Filled.PowerSettingsNew, contentDescription = "Hibernate WebView")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).also { containerRef = it }
                },
                update = { frame ->
                    if (containerRef != frame) containerRef = frame
                }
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

    if (showSwitcher) {
        ModalBottomSheet(
            onDismissRequest = { showSwitcher = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(accounts, key = { it.id }) { other ->
                    val otherWarm = other.id in warmIds
                    ListItem(
                        headlineContent = { Text(other.displayName) },
                        supportingContent = {
                            Text(
                                buildString {
                                    append(
                                        when {
                                            other.id == account.id -> "Sedang dibuka"
                                            other.isLoggedIn -> "● Online"
                                            else -> "○ Offline"
                                        }
                                    )
                                    if (otherWarm) append(" • WARM")
                                }
                            )
                        },
                        modifier = Modifier.clickable {
                            showSwitcher = false
                            if (other.id != account.id) onSwitchAccount(other)
                        }
                    )
                }
            }
        }
    }
}
