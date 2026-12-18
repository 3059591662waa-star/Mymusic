package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.ChannelCheckResult
import com.example.update.UpdateDownloadState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    updateState: AppUpdateUiState,
    onCheckUpdates: () -> Unit,
    onStartGithubUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenUnknownSourceSettings: () -> Unit,
    onResumeRefreshPermission: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showUpdateConfirmDialog by remember { mutableStateOf(false) }
    var pendingPromptAfterCheck by remember { mutableStateOf(false) }
    var showContactDialog by remember { mutableStateOf(false) }
    var pendingDownloadAfterPermission by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {
            if (pendingDownloadAfterPermission) {
                pendingDownloadAfterPermission = false
                onStartGithubUpdate()
            }
        },
    )

    fun launchGithubDownloadWithNotifCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingDownloadAfterPermission = true
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onStartGithubUpdate()
    }

    LaunchedEffect(Unit) {
        if (!updateState.isChecking) {
            onCheckUpdates()
        }
    }

    LaunchedEffect(updateState.isChecking, pendingPromptAfterCheck) {
        if (pendingPromptAfterCheck && !updateState.isChecking) {
            pendingPromptAfterCheck = false
            showUpdateConfirmDialog = true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumeRefreshPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("about_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                title = {
                    Text(
                        text = "关于我的音乐",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 顶部居中应用图标区
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.size(92.dp),
                    shape = RectangleShape,
                    color = Color.Black,
                    border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.45f)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_fg_custom),
                        contentDescription = "我的音乐图标",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(92.dp)
                        .height(14.dp)
                        .alpha(0.32f)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    BlushPink.copy(alpha = 0.35f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            // 第一组：当前版本 + 版本更新
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val newerRelease = updateState.newerRelease
                    val versionStatusText = when {
                        updateState.isChecking -> "检测中…"
                        newerRelease != null -> "发现新版本 v${newerRelease.versionName}"
                        updateState.isLatest -> "已是最新版本"
                        updateState.githubResult is ChannelCheckResult.Error -> "检测失败 · 点击重试"
                        else -> "点击检测更新"
                    }
                    val versionStatusColor = when {
                        newerRelease != null -> BlushPink
                        updateState.isLatest -> SignalTeal
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !updateState.isChecking, onClick = onCheckUpdates)
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("about_current_version_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "当前版本",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = BlushPink,
                                )
                            }
                            Text(
                                text = updateState.currentVersionName,
                                style = MonoTimeStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "· $versionStatusText",
                                style = MaterialTheme.typography.bodySmall,
                                color = versionStatusColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (updateState.newerRelease != null && !updateState.isChecking) {
                                    showUpdateConfirmDialog = true
                                } else {
                                    pendingPromptAfterCheck = true
                                    onCheckUpdates()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("about_version_update_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "版本更新",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "检查 GitHub 版本更新",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 下载 / 权限引导实时状态面板（仅在下载或安装阶段显示）
            when (val ds = updateState.downloadState) {
                is UpdateDownloadState.Resolving -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = BlushPink,
                            )
                            Text(
                                text = "正在从 GitHub 检索最新安装包…",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCancelDownload, shape = RectangleShape) {
                                Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                is UpdateDownloadState.Downloading -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_download_progress_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "正在后台静默下载 v${ds.release.versionName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = ds.release.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = onCancelDownload, shape = RectangleShape) {
                                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (ds.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { (ds.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = BlushPink,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = BlushPink,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val sizeInfo = if (ds.totalBytes > 0L) {
                                    "${formatBytesMb(ds.downloadedBytes)} / ${formatBytesMb(ds.totalBytes)}"
                                } else {
                                    "已下载 ${formatBytesMb(ds.downloadedBytes)}"
                                }
                                Text(sizeInfo, style = MonoTimeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${ds.progressPercent}%", style = MonoTimeStyle, color = BlushPink)
                            }
                        }
                    }
                }

                is UpdateDownloadState.AwaitingUnknownSourcePermission -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, BlushPink),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_unknown_source_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "安装包已下载完成，等待安装权限",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BlushPink,
                            )
                            Text(
                                text = "请在系统设置中开启“允许安装未知应用”，返回后将自动继续安装 v${ds.release.versionName}。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onOpenUnknownSourceSettings,
                                    shape = RectangleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BlushPink,
                                        contentColor = Color(0xFF3E101D),
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("打开安装未知来源")
                                }
                                OutlinedButton(
                                    onClick = onRetryInstall,
                                    shape = RectangleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                ) {
                                    Text("立即安装")
                                }
                            }
                        }
                    }
                }

                is UpdateDownloadState.ReadyToInstall -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, SignalTeal.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_ready_install_card"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                            ) {
                                Text(
                                    text = "v${ds.release.versionName} 已准备就绪",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SignalTeal,
                                )
                                Text(
                                    text = ds.release.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = onRetryInstall,
                                shape = RectangleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BlushPink,
                                    contentColor = Color(0xFF3E101D),
                                ),
                            ) {
                                Text("安装更新")
                            }
                        }
                    }
                }

                is UpdateDownloadState.Failed -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = ds.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                            )
                            TextButton(
                                onClick = { launchGithubDownloadWithNotifCheck() },
                                shape = RectangleShape,
                            ) {
                                Text("重试", color = BlushPink)
                            }
                        }
                    }
                }

                UpdateDownloadState.Idle -> Unit
            }

            // 第二组：联系我们 + 分享我的音乐
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showContactDialog = true }
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("about_contact_us_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "联系我们",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "联系我们",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val shareText = "推荐你使用「我的音乐」v${updateState.currentVersionName}，支持 DSD/无损直通与多平台音乐聚合：\n${AppUpdateManager.GITHUB_REPO_URL}"
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "分享我的音乐")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(sendIntent, "分享我的音乐"))
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("about_share_app_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "分享我的音乐",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "分享我的音乐",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showUpdateConfirmDialog) {
        val newerRelease = updateState.newerRelease
        val ghResult = updateState.githubResult
        AlertDialog(
            onDismissRequest = { showUpdateConfirmDialog = false },
            shape = RectangleShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.testTag("about_update_prompt_dialog"),
            title = {
                Text(
                    text = when {
                        newerRelease != null -> "发现新版本 v${newerRelease.versionName}"
                        ghResult is ChannelCheckResult.Error -> "检查更新失败"
                        else -> "版本更新"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val bodyText = when {
                        newerRelease != null ->
                            "检测到 GitHub 最新版本 v${newerRelease.versionName}（当前 v${updateState.currentVersionName}），是否立即更新？"
                        ghResult is ChannelCheckResult.Available ->
                            "当前 v${updateState.currentVersionName} 已是最新版本（GitHub 最新 v${ghResult.release.versionName}）。"
                        ghResult is ChannelCheckResult.NoApkFound ->
                            if (!ghResult.remoteVersionTag.isNullOrBlank()) {
                                "GitHub 最新标签为 ${ghResult.remoteVersionTag}，暂未发布可下载的 APK 安装包。"
                            } else {
                                "当前 v${updateState.currentVersionName} 已是最新版本。"
                            }
                        ghResult is ChannelCheckResult.Error -> ghResult.message
                        else -> "正在连接 GitHub 检查更新…"
                    }
                    Text(
                        text = bodyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (newerRelease?.releaseNotes?.isNotBlank() == true) {
                        Text(
                            text = newerRelease.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                when {
                    newerRelease != null -> {
                        Button(
                            onClick = {
                                showUpdateConfirmDialog = false
                                launchGithubDownloadWithNotifCheck()
                            },
                            shape = RectangleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BlushPink,
                                contentColor = Color(0xFF3E101D),
                            ),
                            modifier = Modifier.testTag("about_update_confirm_button"),
                        ) {
                            Text("立即更新")
                        }
                    }
                    ghResult is ChannelCheckResult.Error -> {
                        TextButton(
                            onClick = {
                                showUpdateConfirmDialog = false
                                pendingPromptAfterCheck = true
                                onCheckUpdates()
                            },
                            shape = RectangleShape,
                            modifier = Modifier.testTag("about_update_retry_button"),
                        ) {
                            Text("重试", color = BlushPink)
                        }
                    }
                    else -> {
                        TextButton(
                            onClick = { showUpdateConfirmDialog = false },
                            shape = RectangleShape,
                            modifier = Modifier.testTag("about_update_ok_button"),
                        ) {
                            Text("确定", color = BlushPink)
                        }
                    }
                }
            },
            dismissButton = {
                if (newerRelease != null || ghResult is ChannelCheckResult.Error) {
                    TextButton(
                        onClick = { showUpdateConfirmDialog = false },
                        shape = RectangleShape,
                        modifier = Modifier.testTag("about_update_dismiss_button"),
                    ) {
                        Text("暂不更新")
                    }
                }
            },
        )
    }

    if (showContactDialog) {
        val qqUrl = "https://qm.qq.com/q/kR4dhQiTgk"
        AlertDialog(
            onDismissRequest = { showContactDialog = false },
            shape = RectangleShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = "联系我们",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "如有问题反馈或功能建议，可前往项目开源主页提交 Issue：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = {
                            showContactDialog = false
                            val opened = runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateManager.GITHUB_REPO_URL)),
                                )
                            }.isSuccess
                            if (!opened) {
                                clipboard.setText(AnnotatedString(AppUpdateManager.GITHUB_REPO_URL))
                                Toast.makeText(context, "已复制项目地址", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("about_contact_github_row"),
                    ) {
                        Text(
                            text = "Github项目:Mymusic",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BlushPink,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Text(
                        text = "其他社交平台：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = {
                            showContactDialog = false
                            val opened = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(qqUrl)))
                            }.isSuccess
                            if (!opened) {
                                clipboard.setText(AnnotatedString("3059591662"))
                                Toast.makeText(context, "已复制 QQ 号：3059591662", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("about_contact_qq_row"),
                    ) {
                        Text(
                            text = "QQ账号:3059591662",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BlushPink,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showContactDialog = false },
                    shape = RectangleShape,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("about_contact_close_button"),
                ) {
                    Text("关闭", color = BlushPink)
                }
            },
        )
    }
}

private fun formatBytesMb(bytes: Long): String {
    return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
