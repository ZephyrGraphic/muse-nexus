package com.zephyrgraphic.musenexus.ui.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.webview.EmailDetector
import com.zephyrgraphic.musenexus.data.webview.ProfileManager

/**
 * Full-screen WebView bound to one account's isolated profile (F-02/F-05).
 * WebView pooling (Advanced PRD 4.1): only this screen's WebView exists at a
 * time; it is destroyed when leaving the screen and recreated from the
 * profile + last URL when the user returns.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewScreen(
    account: AccountEntity,
    accounts: List<AccountEntity> = listOf(account),
    onBack: () -> Unit,
    onPageFinished: (AccountEntity) -> Unit,
    onUrlChanged: (String, String?) -> Unit,
    onSwitchAccount: (AccountEntity) -> Unit = {},
    onEmailDetected: (AccountEntity, String?) -> Unit = { _, _ -> },
    onQuotaDetected: (AccountEntity, String?) -> Unit = { _, _ -> }
) {
    var showSwitcher by remember { mutableStateOf(false) }
    // F-11: the account's proxy override must be in place before the WebView loads.
    val context = androidx.compose.ui.platform.LocalContext.current
    var proxyReady by remember(account.id) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(account.id) {
        com.zephyrgraphic.musenexus.data.webview.ProxyApplier.applyFor(context, account)
        proxyReady = true
    }
    // Web capability permissions (patch v1.2.1, Haikal): file upload, mic,
    // camera, downloads, tel:/mailto:, geolocation for the site inside.
    var pendingWebPermission by remember { mutableStateOf<android.webkit.PermissionRequest?>(null) }
    var pendingFileCallback by remember {
        mutableStateOf<android.webkit.ValueCallback<Array<android.net.Uri>>?>(null)
    }
    var pendingGeo by remember {
        mutableStateOf<Pair<String, android.webkit.GeolocationPermissions.Callback>?>(null)
    }
    fun hasPerm(permission: String): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    val appPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        pendingWebPermission?.let { req ->
            val granted = req.resources.filter { res ->
                when (res) {
                    android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                        grants[android.Manifest.permission.CAMERA] == true
                    android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                        grants[android.Manifest.permission.RECORD_AUDIO] == true
                    else -> false
                }
            }
            if (granted.isNotEmpty()) req.grant(granted.toTypedArray()) else req.deny()
            pendingWebPermission = null
        }
        pendingGeo?.let { (origin, callback) ->
            callback.invoke(
                origin,
                grants[android.Manifest.permission.ACCESS_FINE_LOCATION] == true,
                false
            )
            pendingGeo = null
        }
    }
    val fileChooserLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        pendingFileCallback = null
    }
    val multiProfileSupported = remember { ProfileManager.isMultiProfileSupported() }
    var progress by remember { mutableFloatStateOf(0f) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(account.displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { showSwitcher = true }) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = "Ganti akun cepat")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (!proxyReady) {
                Text(
                    "Menyiapkan koneksi akun…",
                    modifier = Modifier.align(Alignment.Center)
                )
            } else AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // Profile MUST be attached before any loadUrl call.
                        ProfileManager.attachProfile(this, account.profileId)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.setGeolocationEnabled(true)
                        settings.mediaPlaybackRequiresUserGesture = false
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress / 100f
                            }

                            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                                val needed = mutableListOf<String>()
                                request.resources.forEach { res ->
                                    when (res) {
                                        android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                                            if (!hasPerm(android.Manifest.permission.CAMERA)) {
                                                needed.add(android.Manifest.permission.CAMERA)
                                            }
                                        android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                                            if (!hasPerm(android.Manifest.permission.RECORD_AUDIO)) {
                                                needed.add(android.Manifest.permission.RECORD_AUDIO)
                                            }
                                    }
                                }
                                if (needed.isEmpty()) {
                                    request.grant(request.resources)
                                } else {
                                    pendingWebPermission = request
                                    appPermissionLauncher.launch(needed.toTypedArray())
                                }
                            }

                            override fun onPermissionRequestCanceled(request: android.webkit.PermissionRequest) {
                                if (pendingWebPermission == request) pendingWebPermission = null
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                pendingFileCallback?.onReceiveValue(null)
                                pendingFileCallback = filePathCallback
                                fileChooserLauncher.launch("*/*")
                                return true
                            }

                            override fun onGeolocationPermissionsShowPrompt(
                                origin: String,
                                callback: android.webkit.GeolocationPermissions.Callback
                            ) {
                                if (hasPerm(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
                                    callback.invoke(origin, true, false)
                                } else {
                                    pendingGeo = origin to callback
                                    appPermissionLauncher.launch(
                                        arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
                                    )
                                }
                            }
                        }
                        setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                            try {
                                val fileName = android.webkit.URLUtil.guessFileName(
                                    url, contentDisposition, mimeType
                                )
                                val request = android.app.DownloadManager.Request(
                                    android.net.Uri.parse(url)
                                )
                                    .setMimeType(mimeType)
                                    .setTitle(fileName)
                                    .setDescription("Muse Nexus — unduhan dari ${account.displayName}")
                                    .setNotificationVisibility(
                                        android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                                    )
                                    .setDestinationInExternalPublicDir(
                                        android.os.Environment.DIRECTORY_DOWNLOADS, fileName
                                    )
                                ProfileManager.cookiesFor(account.profileId, url)
                                    ?.let { request.addRequestHeader("Cookie", it) }
                                request.addRequestHeader("User-Agent", settings.userAgentString)
                                (context.getSystemService(
                                    android.content.Context.DOWNLOAD_SERVICE
                                ) as android.app.DownloadManager).enqueue(request)
                                android.widget.Toast.makeText(
                                    context, "Unduhan dimulai: $fileName",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } catch (_: Exception) {
                                android.widget.Toast.makeText(
                                    context, "Unduhan gagal dimulai",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                // tel:/mailto:/sms:/geo: links go to the real apps (v1.2.1).
                                val url = request?.url?.toString() ?: return false
                                val scheme = url.substringBefore(":", "")
                                if (scheme in listOf("tel", "mailto", "sms", "smsto", "geo")) {
                                    try {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(url)
                                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Exception) {
                                        // No handler app installed: swallow quietly.
                                    }
                                    return true
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                loadError = null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                onUrlChanged(account.id, url)
                                onPageFinished(account)
                                if (account.email == null) {
                                    view?.evaluateJavascript(EmailDetector.SCRIPT) { raw ->
                                        onEmailDetected(account, EmailDetector.parseResult(raw))
                                    }
                                }
                                view?.evaluateJavascript(
                                    com.zephyrgraphic.musenexus.data.webview.QuotaDetector.SCRIPT
                                ) { raw ->
                                    onQuotaDetected(
                                        account,
                                        com.zephyrgraphic.musenexus.data.webview.QuotaDetector.parseResult(raw)
                                    )
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loadError = error?.description?.toString() ?: "Halaman gagal dimuat"
                                }
                            }

                            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                                return true
                            }
                        }
                        webViewRef = this
                        loadUrl(account.lastUrl ?: ProfileManager.MUSE_URL)
                    }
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
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                )
            }

            loadError?.let { message ->
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(message)
                    Button(onClick = { webViewRef?.reload() }) { Text("Retry") }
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
                    ListItem(
                        headlineContent = { Text(other.displayName) },
                        supportingContent = {
                            Text(
                                when {
                                    other.id == account.id -> "Sedang aktif"
                                    other.isLoggedIn -> "● Online"
                                    else -> "○ Offline"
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

    DisposableEffect(account.id) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }
}
