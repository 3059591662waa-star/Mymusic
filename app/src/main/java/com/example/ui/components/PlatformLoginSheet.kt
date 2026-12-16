package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.os.Message
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.MusicPlatform
import com.example.data.StreamingPlatformRepository
import com.example.ui.QishuiLoginUiState
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal

private const val DESKTOP_CHROME_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private class MusicKitJsBridge(
    private val onAuthorized: (String) -> Unit,
    private val onStatus: (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    @JavascriptInterface
    fun onMusicUserToken(userToken: String) {
        onAuthorized(userToken)
    }

    @JavascriptInterface
    fun onMusicKitStatus(message: String) {
        onStatus(message)
    }

    @JavascriptInterface
    fun onMusicKitError(err: String) {
        onError(err)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun PlatformLoginScreen(
    platform: MusicPlatform,
    qishuiLoginState: QishuiLoginUiState,
    onRequestQishuiQr: (String) -> Unit,
    onCheckQishuiQr: () -> Unit,
    onBack: () -> Unit,
    onCompleteWithCookies: (MusicPlatform, String) -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var loadProgress by remember(platform) { mutableIntStateOf(0) }
    var currentUrl by remember(platform) { mutableStateOf(platform.loginUrl) }
    var canGoBack by remember(platform) { mutableStateOf(false) }
    var webViewRef by remember(platform) { mutableStateOf<WebView?>(null) }
    var popupWebView by remember(platform) { mutableStateOf<WebView?>(null) }

    // Default to Desktop Chrome UA for QQ/Kugou/NetEase/Apple so desktop login buttons & QR views show
    var useDesktopMode by remember(platform) { mutableStateOf(true) }

    // Soda Music supports qishui-api (Node.js) QR login + Desktop web fallback
    var sodaUseApiMode by remember(platform) { mutableStateOf(true) }
    var sodaServerUrl by remember(platform) { mutableStateOf(qishuiLoginState.serverUrl) }

    // Apple Music MusicKit JS developer token & status
    val initialDevToken = remember {
        BuildConfig.APPLE_MUSIC_DEVELOPER_TOKEN
            .takeIf { it.isNotBlank() && !it.contains("PLACEHOLDER") }
            .orEmpty()
    }
    var appleDevTokenInput by remember(platform) { mutableStateOf(initialDevToken) }
    var appleMusicUserToken by remember(platform) { mutableStateOf("") }
    var appleKitStatus by remember(platform) {
        mutableStateOf(
            if (initialDevToken.isNotBlank()) "点击下方按钮启动 MusicKit JS 授权"
            else "请先配置或在下方粘贴 Apple Music Developer Token",
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (popupWebView != null) {
                                popupWebView?.destroy()
                                popupWebView = null
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PlatformBrandIcon(platform = platform, size = 28.dp)
                        Column {
                            Text(
                                text = "登录 ${platform.displayName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (platform) {
                                    MusicPlatform.APPLE_MUSIC -> "MusicKit JS 授权 (Music-User-Token)"
                                    MusicPlatform.SODA -> if (sodaUseApiMode) "qishui-api (Node.js) 扫码同步" else "桌面浏览器模式"
                                    else -> if (useDesktopMode) "桌面浏览器模式（已显示完整登录入口）" else "手机浏览器模式"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (platform != MusicPlatform.APPLE_MUSIC && !(platform == MusicPlatform.SODA && sodaUseApiMode)) {
                        if (canGoBack) {
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "网页后退")
                            }
                        }
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新网页")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        // Permanently pinned bottom bar with navigationBarsPadding + imePadding across ALL aspect ratios
        bottomBar = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = when (platform) {
                            MusicPlatform.APPLE_MUSIC ->
                                if (appleMusicUserToken.isNotBlank()) "已捕获 Music User Token"
                                else "授权完成后点击右侧「完成同步」"
                            MusicPlatform.SODA ->
                                if (sodaUseApiMode) "扫码确认后点击完成同步" else "网页登录后点击「完成同步」"
                            else -> "登录后点击右侧「完成同步」"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = {
                            when (platform) {
                                MusicPlatform.APPLE_MUSIC -> {
                                    val devTok = appleDevTokenInput.trim()
                                    if (appleMusicUserToken.isNotBlank()) {
                                        onCompleteWithCookies(
                                            platform,
                                            "MUSICKIT_AUTH:::$devTok:::$appleMusicUserToken",
                                        )
                                    } else {
                                        val cm = CookieManager.getInstance()
                                        cm.flush()
                                        val cookies = listOfNotNull(
                                            cm.getCookie(currentUrl),
                                            cm.getCookie(platform.loginUrl),
                                            cm.getCookie("https://${platform.cookieDomainHint}"),
                                        ).filter { it.isNotBlank() }.joinToString("; ")
                                        onCompleteWithCookies(platform, cookies)
                                    }
                                }

                                MusicPlatform.SODA -> {
                                    if (sodaUseApiMode) {
                                        onCheckQishuiQr()
                                    } else {
                                        val cm = CookieManager.getInstance()
                                        cm.flush()
                                        val cookies = listOfNotNull(
                                            cm.getCookie(currentUrl),
                                            cm.getCookie(platform.loginUrl),
                                            cm.getCookie("https://${platform.cookieDomainHint}"),
                                        ).filter { it.isNotBlank() }.joinToString("; ")
                                        onCompleteWithCookies(platform, cookies)
                                    }
                                }

                                else -> {
                                    val cm = CookieManager.getInstance()
                                    cm.flush()
                                    val cookies = listOfNotNull(
                                        cm.getCookie(currentUrl),
                                        cm.getCookie(platform.loginUrl),
                                        cm.getCookie("https://${platform.cookieDomainHint}"),
                                    ).filter { it.isNotBlank() }.joinToString("; ")
                                    onCompleteWithCookies(platform, cookies)
                                }
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("complete_platform_login_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("完成同步", maxLines = 1)
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (platform) {
                MusicPlatform.APPLE_MUSIC -> {
                    AppleMusicKitContent(
                        devTokenInput = appleDevTokenInput,
                        onDevTokenChange = { appleDevTokenInput = it },
                        statusMessage = appleKitStatus,
                        capturedUserToken = appleMusicUserToken,
                        onLaunchAuthorize = { devToken ->
                            if (devToken.isBlank()) {
                                appleKitStatus = "请输入有效的 Apple Music Developer Token (JWT)"
                            } else {
                                appleKitStatus = "正在初始化 MusicKit JS..."
                                webViewRef?.loadDataWithBaseURL(
                                    "https://music.apple.com",
                                    buildMusicKitHtml(devToken),
                                    "text/html",
                                    "UTF-8",
                                    null,
                                )
                            }
                        },
                        popupWebView = popupWebView,
                        onClosePopup = {
                            popupWebView?.destroy()
                            popupWebView = null
                        },
                        onWebViewCreated = { wv ->
                            wv.addJavascriptInterface(
                                MusicKitJsBridge(
                                    onAuthorized = { userToken ->
                                        wv.post {
                                            appleMusicUserToken = userToken
                                            appleKitStatus = "MusicKit 授权成功！正在保存 Music-User-Token..."
                                            onCompleteWithCookies(
                                                MusicPlatform.APPLE_MUSIC,
                                                "MUSICKIT_AUTH:::${appleDevTokenInput.trim()}:::$userToken",
                                            )
                                        }
                                    },
                                    onStatus = { msg ->
                                        wv.post { appleKitStatus = msg }
                                    },
                                    onError = { err ->
                                        wv.post { appleKitStatus = "MusicKit 提示：$err" }
                                    },
                                ),
                                "AndroidMusicKitBridge",
                            )
                            webViewRef = wv
                            if (appleDevTokenInput.isNotBlank()) {
                                wv.loadDataWithBaseURL(
                                    "https://music.apple.com",
                                    buildMusicKitHtml(appleDevTokenInput.trim()),
                                    "text/html",
                                    "UTF-8",
                                    null,
                                )
                            }
                        },
                        onCreatePopup = { msg ->
                            val transport = msg?.obj as? WebView.WebViewTransport ?: return@AppleMusicKitContent false
                            val child = WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = MOBILE_CHROME_UA
                                settings.setSupportMultipleWindows(true)
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCloseWindow(window: WebView?) {
                                        popupWebView?.destroy()
                                        popupWebView = null
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean = false
                                }
                            }
                            popupWebView = child
                            transport.webView = child
                            msg.sendToTarget()
                            true
                        },
                    )
                }

                MusicPlatform.SODA -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = sodaUseApiMode,
                            onClick = { sodaUseApiMode = true },
                            leadingIcon = {
                                Icon(AppIcons.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("qishui-api 扫码登录") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                                selectedLabelColor = BlushPink,
                            ),
                        )
                        FilterChip(
                            selected = !sodaUseApiMode,
                            onClick = { sodaUseApiMode = false },
                            leadingIcon = {
                                Icon(AppIcons.Computer, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("桌面网页登录") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                                selectedLabelColor = BlushPink,
                            ),
                        )
                    }

                    if (sodaUseApiMode) {
                        QishuiApiLoginContent(
                            serverUrl = sodaServerUrl,
                            onServerUrlChange = { sodaServerUrl = it },
                            state = qishuiLoginState,
                            onRequestQr = { onRequestQishuiQr(sodaServerUrl) },
                            onCheckQr = onCheckQishuiQr,
                        )
                    } else {
                        DesktopAwareWebViewSection(
                            platform = platform,
                            useDesktopMode = useDesktopMode,
                            onToggleDesktopMode = { desktop ->
                                useDesktopMode = desktop
                                webViewRef?.apply {
                                    settings.userAgentString = if (desktop) DESKTOP_CHROME_UA else MOBILE_CHROME_UA
                                    settings.useWideViewPort = desktop
                                    settings.loadWithOverviewMode = desktop
                                    reload()
                                }
                            },
                            loadProgress = loadProgress,
                            onProgressChange = { loadProgress = it },
                            onPageStateChange = { url, back ->
                                currentUrl = url
                                canGoBack = back
                            },
                            onWebViewReady = { webViewRef = it },
                        )
                    }
                }

                else -> {
                    DesktopAwareWebViewSection(
                        platform = platform,
                        useDesktopMode = useDesktopMode,
                        onToggleDesktopMode = { desktop ->
                            useDesktopMode = desktop
                            webViewRef?.apply {
                                settings.userAgentString = if (desktop) DESKTOP_CHROME_UA else MOBILE_CHROME_UA
                                settings.useWideViewPort = desktop
                                settings.loadWithOverviewMode = desktop
                                reload()
                            }
                        },
                        loadProgress = loadProgress,
                        onProgressChange = { loadProgress = it },
                        onPageStateChange = { url, back ->
                            currentUrl = url
                            canGoBack = back
                        },
                        onWebViewReady = { webViewRef = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun QishuiApiLoginContent(
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    state: QishuiLoginUiState,
    onRequestQr: () -> Unit,
    onCheckQr: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "通过 qishui-api (Node.js) 登录汽水音乐",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "连接自部署或局域网内的 qishui-api 服务，生成登录二维码并通过汽水音乐 / 抖音 App 扫码同步账号与自定义歌单。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            singleLine = true,
            label = { Text("qishui-api 服务地址") },
            placeholder = { Text("例如 http://192.168.1.10:3000") },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onRequestQr,
                enabled = !state.isLoadingQr,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlushPink,
                    contentColor = Color(0xFF3E101D),
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text(if (state.isLoadingQr) "获取中..." else "生成扫码二维码")
            }
            OutlinedButton(
                onClick = onCheckQr,
                enabled = state.qrSession != null && !state.isPolling,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(if (state.isPolling) "验证中..." else "确认已扫码")
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = BlushPink,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        state.qrSession?.let { qr ->
            QishuiQrPreview(qr = qr)
        }
    }
}

@Composable
private fun QishuiQrPreview(qr: StreamingPlatformRepository.QishuiQrSession) {
    val decodedBitmap = remember(qr.qrImageBase64OrUrl) {
        val raw = qr.qrImageBase64OrUrl
        if (raw.startsWith("data:image", ignoreCase = true) && raw.contains(",")) {
            runCatching {
                val b64 = raw.substringAfter(",")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = "汽水音乐登录二维码",
                    modifier = Modifier.size(210.dp),
                    contentScale = ContentScale.Fit,
                )
            } else if (qr.qrImageBase64OrUrl.startsWith("http")) {
                AsyncImage(
                    model = qr.qrImageBase64OrUrl,
                    contentDescription = "汽水音乐登录二维码",
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            Text(
                text = "使用抖音或汽水音乐 App 扫一扫确认登录",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF222222),
            )
            Text(
                text = "Token: ${qr.token.take(18)}...",
                style = MonoTimeStyle,
                color = Color(0xFF666666),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun AppleMusicKitContent(
    devTokenInput: String,
    onDevTokenChange: (String) -> Unit,
    statusMessage: String,
    capturedUserToken: String,
    onLaunchAuthorize: (String) -> Unit,
    popupWebView: WebView?,
    onClosePopup: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onCreatePopup: (Message?) -> Boolean,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = devTokenInput,
                onValueChange = onDevTokenChange,
                singleLine = true,
                label = { Text("Apple Music Developer Token (JWT)") },
                placeholder = { Text("配置 Secrets 或粘贴 Developer Token") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onLaunchAuthorize(devTokenInput.trim()) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlushPink,
                        contentColor = Color(0xFF3E101D),
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("启动 MusicKit 授权")
                }
                Text(
                    text = if (capturedUserToken.isNotBlank()) "已获取 Token" else statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (capturedUserToken.isNotBlank()) SignalTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            userAgentString = MOBILE_CHROME_UA
                            setSupportMultipleWindows(true)
                            javaScriptCanOpenWindowsAutomatically = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?,
                            ): Boolean = onCreatePopup(resultMsg)
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val u = request?.url?.toString().orEmpty()
                                return !(u.startsWith("http://") || u.startsWith("https://"))
                            }
                        }
                        onWebViewCreated(this)
                    }
                },
            )

            if (popupWebView != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { popupWebView },
                    )
                    Surface(
                        onClick = onClosePopup,
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭授权窗口", modifier = Modifier.size(16.dp))
                            Text("关闭弹窗", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun DesktopAwareWebViewSection(
    platform: MusicPlatform,
    useDesktopMode: Boolean,
    onToggleDesktopMode: (Boolean) -> Unit,
    loadProgress: Int,
    onProgressChange: (Int) -> Unit,
    onPageStateChange: (String, Boolean) -> Unit,
    onWebViewReady: (WebView) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Mode switcher bar ensuring desktop Chrome UA is clearly visible & toggleable
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = useDesktopMode,
                onClick = { onToggleDesktopMode(true) },
                leadingIcon = {
                    Icon(AppIcons.Computer, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("电脑桌面版 (推荐)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                    selectedLabelColor = BlushPink,
                ),
            )
            FilterChip(
                selected = !useDesktopMode,
                onClick = { onToggleDesktopMode(false) },
                leadingIcon = {
                    Icon(AppIcons.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("手机版") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                    selectedLabelColor = BlushPink,
                ),
            )
        }

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = BlushPink,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            userAgentString = if (useDesktopMode) DESKTOP_CHROME_UA else MOBILE_CHROME_UA
                            useWideViewPort = useDesktopMode
                            loadWithOverviewMode = useDesktopMode
                            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        isVerticalScrollBarEnabled = true
                        isHorizontalScrollBarEnabled = true
                        overScrollMode = View.OVER_SCROLL_ALWAYS
                        isFocusable = true
                        isFocusableInTouchMode = true
                        setOnTouchListener { v, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN,
                                MotionEvent.ACTION_MOVE,
                                -> v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            false
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                onProgressChange(newProgress)
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                return !(url.startsWith("http://") || url.startsWith("https://"))
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                onPageStateChange(url.orEmpty(), view?.canGoBack() == true)
                            }
                        }
                        loadUrl(platform.loginUrl)
                        onWebViewReady(this)
                    }
                },
            )
        }
    }
}

private fun buildMusicKitHtml(developerToken: String): String {
    val safeToken = developerToken.replace("'", "").replace("\"", "").trim()
    return """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <script src="https://js-cdn.music.apple.com/musickit/v3/musickit.js"></script>
          <style>
            body {
              margin: 0; padding: 24px; background: #101218; color: #f5f5f7;
              font-family: -apple-system, BlinkMacSystemFont, sans-serif;
              display: flex; flex-direction: column; align-items: center; justify-content: center;
              min-height: 75vh; text-align: center;
            }
            .card {
              background: #1a1d26; border: 1px solid rgba(255,255,255,0.1);
              border-radius: 18px; padding: 24px; max-width: 360px; width: 100%;
            }
            button {
              background: #fa243c; color: #fff; border: none; border-radius: 12px;
              padding: 14px 24px; font-size: 16px; font-weight: 600; margin-top: 16px; width: 100%;
            }
            p { color: #b0b3bd; font-size: 14px; line-height: 1.5; }
          </style>
        </head>
        <body>
          <div class="card">
            <h2>Apple Music MusicKit 授权</h2>
            <p id="status">正在加载 MusicKit JS 实例...</p>
            <button id="authBtn" onclick="startAuth()">使用 Apple ID 授权连接</button>
          </div>
          <script>
            async function initAndStatus() {
              try {
                if (typeof MusicKit === 'undefined') {
                  document.getElementById('status').innerText = 'MusicKit JS 正在加载或网络受限';
                  return;
                }
                await MusicKit.configure({
                  developerToken: '$safeToken',
                  app: { name: '我的音乐', build: '1.0' }
                });
                document.getElementById('status').innerText = 'MusicKit 已就绪，点击下方按钮完成 Apple ID 授权';
                if (window.AndroidMusicKitBridge) {
                  window.AndroidMusicKitBridge.onMusicKitStatus('MusicKit 已就绪，请点击页面中的授权按钮');
                }
              } catch (e) {
                document.getElementById('status').innerText = '配置失败: ' + (e.message || e);
                if (window.AndroidMusicKitBridge) {
                  window.AndroidMusicKitBridge.onMusicKitError(String(e));
                }
              }
            }
            async function startAuth() {
              try {
                const music = MusicKit.getInstance();
                const userToken = await music.authorize();
                if (userToken) {
                  document.getElementById('status').innerText = '授权成功，正在同步资料库...';
                  if (window.AndroidMusicKitBridge) {
                    window.AndroidMusicKitBridge.onMusicUserToken(userToken);
                  }
                }
              } catch (e) {
                document.getElementById('status').innerText = '授权取消或失败: ' + (e.message || e);
                if (window.AndroidMusicKitBridge) {
                  window.AndroidMusicKitBridge.onMusicKitError(String(e));
                }
              }
            }
            document.addEventListener('musickitloaded', initAndStatus);
            setTimeout(initAndStatus, 1200);
          </script>
        </body>
        </html>
    """.trimIndent()
}
