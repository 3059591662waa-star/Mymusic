package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.MusicPlatform
import com.example.data.StreamingPlatformRepository
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.player.AppleCredentialStore
import com.example.player.AppleLoginPageDetector
import com.example.player.AppleMusicWebViewConfig
import com.example.ui.LibresodaLoginUiState
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun PlatformLoginScreen(
    platform: MusicPlatform,
    libresodaLoginState: LibresodaLoginUiState,
    onRequestLibresodaQr: (String) -> Unit,
    onCheckLibresodaQr: () -> Unit,
    onBack: () -> Unit,
    onCompleteWithCookies: (MusicPlatform, String) -> Unit,
    initialAppleStorefront: String = "cn",
) {
    BackHandler { onBack() }

    var selectedStorefront by remember(platform, initialAppleStorefront) {
        mutableStateOf(AppleMusicWebViewConfig.normalizeStorefront(initialAppleStorefront))
    }
    val initialUrl = remember(platform, initialAppleStorefront) {
        if (platform == MusicPlatform.APPLE_MUSIC) {
            AppleMusicWebViewConfig.buildStorefrontUrl(selectedStorefront)
        } else {
            platform.loginUrl
        }
    }

    var loadProgress by remember(platform) { mutableIntStateOf(0) }
    var currentUrl by remember(platform) { mutableStateOf(initialUrl) }
    var canGoBack by remember(platform) { mutableStateOf(false) }
    var webViewRef by remember(platform) { mutableStateOf<WebView?>(null) }

    // Default to Desktop Chrome UA for QQ/Kugou/NetEase/Apple so desktop login buttons & QR views show
    var useDesktopMode by remember(platform) { mutableStateOf(true) }

    // Soda Music supports libresoda QR login + Desktop web fallback
    var sodaUseApiMode by remember(platform) { mutableStateOf(true) }
    var sodaServerUrl by remember(platform) { mutableStateOf(libresodaLoginState.serverUrl) }

    val context = LocalContext.current
    val appleCredentialStore = remember(platform) {
        if (platform == MusicPlatform.APPLE_MUSIC) AppleCredentialStore(context) else null
    }
    var hasSavedAppleCreds by remember(platform) {
        mutableStateOf(appleCredentialStore?.hasCredentials() == true)
    }
    var showAppleCredDialog by remember { mutableStateOf(false) }
    var appleAutoFillNotice by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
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
                                    MusicPlatform.APPLE_MUSIC -> "网页端临时凭证自动同步"
                                    MusicPlatform.SODA -> if (sodaUseApiMode) "libresoda 扫码同步" else "桌面浏览器模式"
                                    else -> if (useDesktopMode) "桌面浏览器模式" else "手机浏览器模式"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (!(platform == MusicPlatform.SODA && sodaUseApiMode)) {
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
                            MusicPlatform.APPLE_MUSIC -> "网页登录 Apple ID 后点击「完成同步」提取临时凭证"
                            MusicPlatform.SODA -> if (sodaUseApiMode) "扫码确认后点击完成同步" else "网页登录后点击「完成同步」"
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
                                    extractAppleTempTokensAndComplete(
                                        webView = webViewRef,
                                        currentUrl = currentUrl,
                                        loginUrl = AppleMusicWebViewConfig.buildStorefrontUrl(selectedStorefront),
                                        cookieDomainHint = platform.cookieDomainHint,
                                        selectedStorefront = selectedStorefront,
                                        onResult = { payload ->
                                            onCompleteWithCookies(MusicPlatform.APPLE_MUSIC, payload)
                                        },
                                    )
                                }

                                MusicPlatform.SODA -> {
                                    if (sodaUseApiMode) {
                                        onCheckLibresodaQr()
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
                                    val urls = buildList {
                                        add(currentUrl)
                                        add(platform.loginUrl)
                                        add("https://${platform.cookieDomainHint}")
                                        if (platform == MusicPlatform.QQ_MUSIC) {
                                            add("https://y.qq.com/")
                                            add("https://c.y.qq.com/")
                                            add("https://u.y.qq.com/")
                                            add("https://qq.com/")
                                        }
                                    }
                                    val mergedCookies = linkedMapOf<String, String>()
                                    urls.forEach { url ->
                                        cm.getCookie(url)
                                            ?.split(";")
                                            ?.forEach { part ->
                                                val eq = part.indexOf('=')
                                                if (eq > 0) {
                                                    val k = part.substring(0, eq).trim()
                                                    val v = part.substring(eq + 1).trim()
                                                    if (k.isNotEmpty() && (v.isNotEmpty() || k !in mergedCookies)) {
                                                        mergedCookies[k] = v
                                                    }
                                                }
                                            }
                                    }
                                    val cookies = mergedCookies.entries
                                        .joinToString("; ") { "${it.key}=${it.value}" }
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
                        shape = RectangleShape,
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
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, platform.accentColor.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "请确保所选地区与 Apple ID 订阅地区一致（如美区选 US，国区选 CN），不一致会被强制降级为 30 秒试听。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = appleAutoFillNotice
                                        ?: if (hasSavedAppleCreds) {
                                            "已保存加密凭证（${appleCredentialStore?.getMaskedAppleId().orEmpty()}）"
                                        } else {
                                            "可选：加密保存账号以在过期时自动填充（验证码需手动输入）"
                                        },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (appleAutoFillNotice != null) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { showAppleCredDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("apple_autofill_config_button"),
                                ) {
                                    Text(
                                        text = if (hasSavedAppleCreds) "管理凭证" else "自动填充",
                                        color = BlushPink,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppleMusicWebViewConfig.STOREFRONT_OPTIONS.forEach { option ->
                                    val isSelected = selectedStorefront == option.code
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedStorefront = option.code
                                            val targetUrl = AppleMusicWebViewConfig.buildStorefrontUrl(option.code)
                                            currentUrl = targetUrl
                                            webViewRef?.loadUrl(targetUrl)
                                        },
                                        shape = RectangleShape,
                                        label = { Text(option.label, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                                            selectedLabelColor = BlushPink,
                                        ),
                                        modifier = Modifier.testTag("apple_storefront_chip_${option.code}"),
                                    )
                                }
                            }
                        }
                    }
                    DesktopAwareWebViewSection(
                        platform = platform,
                        initialUrl = initialUrl,
                        useDesktopMode = useDesktopMode,
                        onToggleDesktopMode = { desktop ->
                            useDesktopMode = desktop
                            webViewRef?.apply {
                                AppleMusicWebViewConfig.configureDrmWebView(this, desktopMode = desktop)
                                reload()
                            }
                        },
                        loadProgress = loadProgress,
                        onProgressChange = { loadProgress = it },
                        onPageStateChange = { url, back ->
                            currentUrl = url
                            canGoBack = back
                            AppleMusicWebViewConfig.flushCookies()
                            AppleMusicWebViewConfig.extractStorefrontFromUrl(url)?.let { detected ->
                                selectedStorefront = detected
                            }
                            val wv = webViewRef
                            val store = appleCredentialStore
                            if (wv != null && store != null && AppleLoginPageDetector.isAppleLoginUrl(url)) {
                                if (store.hasCredentials() && store.rateLimiter.tryAcquire()) {
                                    store.load()?.let { creds ->
                                        val emailJs = JSONObject.quote(creds.appleId)
                                        val pwdJs = JSONObject.quote(creds.password)
                                        val js = """
                                            (function(){
                                              try {
                                                var txt = (document.body && document.body.innerText || "").toLowerCase();
                                                var has2fa = !!document.querySelector('input[autocomplete="one-time-code"], input[id*="verify"], input[name*="securityCode"]');
                                                if (has2fa || txt.indexOf("验证码") >= 0 || txt.indexOf("two-factor") >= 0 || txt.indexOf("verification code") >= 0) {
                                                  return "TWO_FACTOR";
                                                }
                                                var e = document.querySelector('input[type="email"], input#account_name_text_field, input[autocomplete="username"]');
                                                var p = document.querySelector('input[type="password"], input#password_text_field');
                                                if (!e && !p) return "NO_FORM";
                                                function sv(el, v) {
                                                  var s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                                                  if (s) s.call(el, v); else el.value = v;
                                                  el.dispatchEvent(new Event("input", { bubbles: true }));
                                                  el.dispatchEvent(new Event("change", { bubbles: true }));
                                                }
                                                if (e && !e.value) sv(e, $emailJs);
                                                if (p && !p.value) sv(p, $pwdJs);
                                                return "FILLED";
                                              } catch (err) { return "ERR"; }
                                            })();
                                        """.trimIndent()
                                        wv.evaluateJavascript(js) { raw ->
                                            when (raw.orEmpty().replace("\"", "")) {
                                                "TWO_FACTOR" -> appleAutoFillNotice = "检测到验证码步骤，请手动输入验证码"
                                                "FILLED" -> appleAutoFillNotice = "已自动填充 Apple ID，请继续确认或输入验证码"
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onWebViewReady = { webViewRef = it },
                    )
                    if (showAppleCredDialog && appleCredentialStore != null) {
                        AppleCredentialsDialog(
                            hasExisting = hasSavedAppleCreds,
                            maskedId = appleCredentialStore.getMaskedAppleId(),
                            onSave = { email, password ->
                                val ok = appleCredentialStore.save(email, password)
                                hasSavedAppleCreds = ok
                                appleAutoFillNotice = if (ok) "凭证已通过 Android Keystore 加密保存" else "保存失败，请检查输入"
                                showAppleCredDialog = false
                            },
                            onClear = {
                                appleCredentialStore.clear()
                                hasSavedAppleCreds = false
                                appleAutoFillNotice = "已清除本地保存的 Apple ID 凭证"
                                showAppleCredDialog = false
                            },
                            onDismiss = { showAppleCredDialog = false },
                        )
                    }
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
                            shape = RectangleShape,
                            leadingIcon = {
                                Icon(AppIcons.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("libresoda 扫码登录") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BlushPink.copy(alpha = 0.2f),
                                selectedLabelColor = BlushPink,
                            ),
                        )
                        FilterChip(
                            selected = !sodaUseApiMode,
                            onClick = { sodaUseApiMode = false },
                            shape = RectangleShape,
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
                        LibresodaLoginContent(
                            serverUrl = sodaServerUrl,
                            onServerUrlChange = { sodaServerUrl = it },
                            state = libresodaLoginState,
                            onRequestQr = { onRequestLibresodaQr(sodaServerUrl) },
                            onCheckQr = onCheckLibresodaQr,
                        )
                    } else {
                        DesktopAwareWebViewSection(
                            platform = platform,
                            initialUrl = platform.loginUrl,
                            useDesktopMode = useDesktopMode,
                            onToggleDesktopMode = { desktop ->
                                useDesktopMode = desktop
                                webViewRef?.apply {
                                    AppleMusicWebViewConfig.configureDrmWebView(this, desktopMode = desktop)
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
                        initialUrl = platform.loginUrl,
                        useDesktopMode = useDesktopMode,
                        onToggleDesktopMode = { desktop ->
                            useDesktopMode = desktop
                            webViewRef?.apply {
                                AppleMusicWebViewConfig.configureDrmWebView(this, desktopMode = desktop)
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
private fun LibresodaLoginContent(
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    state: LibresodaLoginUiState,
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
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MusicPlatform.SODA.accentColor.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "libresoda 汽水音乐协议登录",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BlushPink,
                )
                Text(
                    text = "连接自部署或局域网内的 libresoda 服务（搭配 libmssdk 签名），扫码登录并同步汽水歌单与音源。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            singleLine = true,
            label = { Text("libresoda 服务地址") },
            placeholder = { Text("例如 http://192.168.1.10:3000") },
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onRequestQr,
                enabled = !state.isLoadingQr,
                shape = RectangleShape,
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
                shape = RectangleShape,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (state.isPolling) "验证中..." else "确认已扫码")
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            Surface(
                shape = RectangleShape,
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
            LibresodaQrPreview(qr = qr)
        }

        LibresodaDeploymentGuideCard()
    }
}

@Composable
private fun LibresodaDeploymentGuideCard() {
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(true) }
    var copiedTip by remember { mutableStateOf(false) }

    val deployCommands = remember {
        """
        # 1. 启动签名服务 libmssdk (默认 8081)
        git clone https://github.com/sodahub-org/libmssdk.git
        # 2. 启动 libresoda HTTP 服务
        git clone https://github.com/sodahub-org/libresoda.git
        cd libresoda && cargo run --release
        # USB调试直连手机: adb reverse tcp:3000 tcp:3000
        """.trimIndent()
    }

    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Computer,
                        contentDescription = null,
                        tint = SignalTeal,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "libresoda + libmssdk 本地部署",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = deployCommands,
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                        )
                    }
                    Text(
                        text = "• USB 调试：执行 adb reverse tcp:3000 tcp:3000 后填写 http://127.0.0.1:3000\n" +
                            "• 同 Wi-Fi 局域网：填写 http://电脑局域网IP:3000（如 http://192.168.1.10:3000）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(deployCommands))
                            copiedTip = true
                        },
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (copiedTip) AppIcons.Check else AppIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (copiedTip) SignalTeal else BlushPink,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (copiedTip) "已复制部署命令" else "复制部署命令",
                            color = if (copiedTip) SignalTeal else BlushPink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibresodaQrPreview(qr: StreamingPlatformRepository.LibresodaQrSession) {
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
        shape = RectangleShape,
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
                        .clip(RectangleShape),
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
private fun DesktopAwareWebViewSection(
    platform: MusicPlatform,
    initialUrl: String,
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
                shape = RectangleShape,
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
                shape = RectangleShape,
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
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        AppleMusicWebViewConfig.configureDrmWebView(
                            webView = this,
                            desktopMode = useDesktopMode,
                        )
                        settings.apply {
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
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

                            override fun onPermissionRequest(request: PermissionRequest?) {
                                if (!AppleMusicWebViewConfig.handlePermissionRequest(request, this@apply)) {
                                    super.onPermissionRequest(request)
                                }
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
                        loadUrl(initialUrl)
                        onWebViewReady(this)
                    }
                },
            )
        }
    }
}

private fun extractAppleTempTokensAndComplete(
    webView: WebView?,
    currentUrl: String,
    loginUrl: String,
    cookieDomainHint: String,
    selectedStorefront: String,
    onResult: (String) -> Unit,
) {
    val cm = CookieManager.getInstance()
    cm.flush()
    val urlStorefront = AppleMusicWebViewConfig.extractStorefrontFromUrl(currentUrl)
    val fallbackStorefront = AppleMusicWebViewConfig.normalizeStorefront(urlStorefront, fallback = selectedStorefront)
    val cookies = listOfNotNull(
        cm.getCookie(currentUrl),
        cm.getCookie(loginUrl),
        cm.getCookie("https://music.apple.com"),
        cm.getCookie("https://music.apple.com/$fallbackStorefront/"),
        cm.getCookie("https://$cookieDomainHint"),
    ).filter { it.isNotBlank() }.joinToString("; ")

    if (webView == null) {
        onResult("APPLE_WEB_TEMP_V2::::::$fallbackStorefront:::$cookies")
        return
    }

    val js = """
        (function() {
          try {
            var dev = "";
            var usr = "";
            var sf = "";
            if (window.MusicKit && typeof window.MusicKit.getInstance === "function") {
              var inst = window.MusicKit.getInstance();
              if (inst) {
                if (inst.developerToken) dev = String(inst.developerToken);
                if (inst.musicUserToken) usr = String(inst.musicUserToken);
                if (inst.storefrontId) sf = String(inst.storefrontId);
              }
            }
            if (!dev) {
              var meta = document.querySelector('meta[name="desktop-music-app/config/environment"]');
              if (meta && meta.content) {
                var cfg = JSON.parse(decodeURIComponent(meta.content));
                if (cfg && cfg.MEDIA_API && cfg.MEDIA_API.token) dev = String(cfg.MEDIA_API.token);
                if (!sf && cfg && cfg.APP && cfg.APP.defaultStorefront) sf = String(cfg.APP.defaultStorefront);
              }
            }
            if (!sf && window.location && window.location.pathname) {
              var seg = window.location.pathname.replace(/^\/+/, '').split('/')[0] || "";
              if (/^[a-zA-Z]{2}$/.test(seg)) sf = seg.toLowerCase();
            }
            if (!usr && window.localStorage) {
              for (var i = 0; i < window.localStorage.length; i++) {
                var k = window.localStorage.key(i) || "";
                var kl = k.toLowerCase();
                if (kl.indexOf("user-token") >= 0 || kl.indexOf("musickit") >= 0) {
                  var v = window.localStorage.getItem(k) || "";
                  if (v && v.length > 20 && v.charAt(0) !== "{") { usr = v; break; }
                }
              }
            }
            return JSON.stringify([dev, usr, sf]);
          } catch (e) {
            return JSON.stringify(["", "", ""]);
          }
        })();
    """.trimIndent()

    webView.evaluateJavascript(js) { rawJson ->
        var devTok = ""
        var userTok = ""
        var jsStorefront = ""
        if (!rawJson.isNullOrBlank() && rawJson != "null") {
            runCatching {
                val unwrapped = if (rawJson.startsWith("\"") && rawJson.endsWith("\"")) {
                    org.json.JSONTokener(rawJson).nextValue() as? String ?: rawJson
                } else {
                    rawJson
                }
                val arr = JSONArray(unwrapped)
                devTok = arr.optString(0).orEmpty().trim()
                userTok = arr.optString(1).orEmpty().trim()
                jsStorefront = arr.optString(2).orEmpty().trim()
            }
        }
        val finalStorefront = AppleMusicWebViewConfig.normalizeStorefront(
            jsStorefront.ifBlank { urlStorefront },
            fallback = fallbackStorefront,
        )
        AppleMusicWebViewConfig.flushCookies()
        onResult("APPLE_WEB_TEMP_V2:::$devTok:::$userTok:::$finalStorefront:::$cookies")
    }
}

@Composable
private fun AppleCredentialsDialog(
    hasExisting: Boolean,
    maskedId: String?,
    onSave: (String, String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var appleId by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        title = { Text("Apple ID 加密自动填充") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (hasExisting && !maskedId.isNullOrBlank()) {
                        "当前已加密保存：$maskedId。密码由 Android Keystore 加密存储，仅在检测到 Apple 登录页或会话过期时自动填充，验证码需由您手动输入。"
                    } else {
                        "密码将使用 Android Keystore（AES-GCM）加密保存，仅在检测到 Apple 登录页或会话过期时自动填充；普通播放失败不会自动重登，验证码需您手动输入。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = appleId,
                    onValueChange = { appleId = it },
                    singleLine = true,
                    label = { Text("Apple ID 邮箱/手机号") },
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apple_cred_email_input"),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text("密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apple_cred_password_input"),
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasExisting) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("apple_cred_clear_button"),
                    ) {
                        Text("清除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(appleId, password) },
                enabled = appleId.isNotBlank() && password.isNotEmpty(),
                shape = RectangleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlushPink,
                    contentColor = Color(0xFF3E101D),
                ),
                modifier = Modifier.testTag("apple_cred_save_button"),
            ) {
                Text("加密保存")
            }
        },
    )
}
