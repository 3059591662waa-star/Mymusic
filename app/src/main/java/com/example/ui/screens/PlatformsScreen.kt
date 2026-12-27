package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MusicPlatform
import com.example.data.PlatformAccountSession
import com.example.player.AppleMusicWebViewConfig
import com.example.ui.components.AppIcons
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.theme.BlushPink

@Composable
fun PlatformsScreen(
    accountSessions: Map<MusicPlatform, PlatformAccountSession>,
    enabledPlatforms: Set<MusicPlatform> = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    onTogglePlatformEnabled: (MusicPlatform, Boolean) -> Unit = { _, _ -> },
    onLoginPlatform: (MusicPlatform) -> Unit,
    onSyncPlatform: (MusicPlatform) -> Unit,
    onLogoutPlatform: (MusicPlatform) -> Unit,
    onOpenPlatformPlaylists: (MusicPlatform) -> Unit = {},
    onCheckSessionsValidity: () -> Unit = {},
    onChangeAppleStorefront: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val loggedInSessions = remember(accountSessions) {
        MusicPlatform.entries.mapNotNull { accountSessions[it]?.takeIf { s -> s.isLoggedIn } }
    }
    val vipSessions = remember(loggedInSessions) {
        loggedInSessions.filter { !it.isSessionExpired && it.isVip }
    }
    val primarySession = remember(loggedInSessions) {
        loggedInSessions.firstOrNull { !it.avatarUrl.isNullOrBlank() } ?: loggedInSessions.firstOrNull()
    }
    var showEditSourcesDialog by remember { mutableStateOf(false) }
    var showAppleRegionDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.28f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SyncedUserAvatar(
                            avatarUrl = primarySession?.avatarUrl,
                            modifier = Modifier.size(48.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = primarySession?.displayName ?: "未登录",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "已连接 ${loggedInSessions.size}/${MusicPlatform.entries.size} · 会员 ${vipSessions.size} · 启用 ${enabledPlatforms.size}/${MusicPlatform.entries.size} 音源",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (loggedInSessions.isNotEmpty()) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onCheckSessionsValidity,
                            shape = RectangleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("check_platforms_validity_button"),
                        ) {
                            Text(
                                text = "检测有效性",
                                style = MaterialTheme.typography.labelMedium,
                                color = BlushPink,
                                maxLines = 1,
                            )
                        }
                        OutlinedButton(
                            onClick = { showEditSourcesDialog = true },
                            shape = RectangleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("edit_enabled_platforms_button"),
                        ) {
                            Text(
                                text = "编辑启用音源",
                                style = MaterialTheme.typography.labelMedium,
                                color = BlushPink,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        items(MusicPlatform.entries, key = { it.name }) { platform ->
            val session = accountSessions[platform] ?: PlatformAccountSession(platform)
            val isSourceEnabled = platform in enabledPlatforms
            Box(modifier = Modifier.animateItem()) {
                CompactPlatformRow(
                    platform = platform,
                    session = session,
                    isSourceEnabled = isSourceEnabled,
                    onRowClick = {
                        if (session.isLoggedIn && !session.isSessionExpired) {
                            onOpenPlatformPlaylists(platform)
                        } else {
                            onLoginPlatform(platform)
                        }
                    },
                    onLogin = { onLoginPlatform(platform) },
                    onSync = { onSyncPlatform(platform) },
                    onLogout = { onLogoutPlatform(platform) },
                    onOpenAppleRegionPicker = { showAppleRegionDialog = true },
                )
            }
        }
    }

    if (showAppleRegionDialog) {
        val currentSf = accountSessions[MusicPlatform.APPLE_MUSIC]?.effectiveStorefront() ?: "cn"
        AlertDialog(
            onDismissRequest = { showAppleRegionDialog = false },
            shape = RectangleShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = "Apple Music 订阅地区",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "请与 Apple ID 订阅所在国家/地区一致（否则会被强制降级为 30 秒试听）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    AppleMusicWebViewConfig.STOREFRONT_OPTIONS.forEach { option ->
                        val selected = currentSf == option.code
                        Surface(
                            shape = RectangleShape,
                            color = if (selected) BlushPink.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) BlushPink else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onChangeAppleStorefront(option.code)
                                    showAppleRegionDialog = false
                                },
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) BlushPink else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppleRegionDialog = false }) {
                    Text("关闭", color = BlushPink, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (showEditSourcesDialog) {
        AlertDialog(
            onDismissRequest = { showEditSourcesDialog = false },
            shape = RectangleShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = "编辑启用音源",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    MusicPlatform.entries.forEachIndexed { index, platform ->
                        val isEnabled = platform in enabledPlatforms
                        val canTurnOff = enabledPlatforms.size > 1 || !isEnabled
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PlatformBrandIcon(platform = platform, size = 28.dp)
                            Text(
                                text = platform.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = isEnabled,
                                enabled = canTurnOff,
                                onCheckedChange = { checked ->
                                    onTogglePlatformEnabled(platform, checked)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF3E101D),
                                    checkedTrackColor = BlushPink,
                                ),
                                modifier = Modifier.testTag("toggle_source_${platform.name.lowercase()}"),
                            )
                        }
                        if (index < MusicPlatform.entries.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEditSourcesDialog = false }) {
                    Text("完成", color = BlushPink, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
internal fun SyncedUserAvatar(
    avatarUrl: String?,
    modifier: Modifier = Modifier,
) {
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = "用户头像",
            placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
            error = painterResource(id = R.drawable.img_sacd_default_cover),
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(CircleShape),
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.img_sacd_default_cover),
            contentDescription = "默认头像",
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(CircleShape),
        )
    }
}

@Composable
private fun CompactPlatformRow(
    platform: MusicPlatform,
    session: PlatformAccountSession,
    isSourceEnabled: Boolean,
    onRowClick: () -> Unit,
    onLogin: () -> Unit,
    onSync: () -> Unit,
    onLogout: () -> Unit,
    onOpenAppleRegionPicker: () -> Unit = {},
) {
    val isExpired = session.isLoggedIn && session.isSessionExpired

    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                !isSourceEnabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                isExpired -> Color(0xFFFF4757).copy(alpha = 0.65f)
                session.isLoggedIn -> platform.accentColor.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .alpha(if (isSourceEnabled) 1f else 0.58f)
            .clickable(onClick = onRowClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(46.dp)) {
                PlatformBrandIcon(
                    platform = platform,
                    size = 44.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
                if (session.isLoggedIn && !session.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = session.avatarUrl,
                        contentDescription = "${platform.displayName}头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = platform.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!isSourceEnabled) {
                        Text(
                            text = "已停用",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (session.isLoggedIn) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isExpired) Color(0xFFFF4757) else Color(0xFF2ED573)),
                        )
                    }
                }
                Text(
                    text = when {
                        isExpired -> "登录已失效"
                        session.isLoggedIn -> if (session.syncedFavoriteCount > 0) {
                            "${session.displayName} · ${session.syncedFavoriteCount} 个歌单"
                        } else {
                            session.displayName
                        }
                        else -> "未登录"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isExpired) Color(0xFFFF6B81) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session.isLoggedIn && !isExpired) {
                    val vipBadge = session.formatVipBadgeText()
                    val isVipActive = vipBadge != null
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RectangleShape,
                            color = if (isVipActive) {
                                Color(0xFFFFC107).copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                width = 0.8.dp,
                                color = if (isVipActive) {
                                    Color(0xFFFFB300).copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                },
                            ),
                            modifier = Modifier.testTag("platform_vip_badge_${platform.name.lowercase()}"),
                        ) {
                            Text(
                                text = vipBadge ?: "未开通会员",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isVipActive) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isVipActive) {
                                    Color(0xFFD98200)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        if (platform == MusicPlatform.APPLE_MUSIC) {
                            Surface(
                                shape = RectangleShape,
                                color = BlushPink.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, BlushPink.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable(onClick = onOpenAppleRegionPicker)
                                    .testTag("apple_storefront_badge"),
                            ) {
                                Text(
                                    text = session.formatAppleStorefrontBadge(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = BlushPink,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (session.isLoggedIn) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isExpired) {
                        Button(
                            onClick = onLogin,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFF4757),
                                contentColor = Color.White,
                            ),
                            shape = RectangleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("relogin_platform_${platform.name.lowercase()}"),
                        ) {
                            Text("重新登录", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        IconButton(
                            onClick = onSync,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sync_platform_${platform.name.lowercase()}"),
                        ) {
                            Icon(
                                imageVector = AppIcons.Sync,
                                contentDescription = "同步${platform.displayName}自定义歌单",
                                tint = BlushPink,
                            )
                        }
                    }
                    IconButton(
                        onClick = onLogout,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("logout_platform_${platform.name.lowercase()}"),
                    ) {
                        Icon(
                            imageVector = AppIcons.Logout,
                            contentDescription = "退出${platform.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Button(
                    onClick = onLogin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlushPink,
                        contentColor = Color(0xFF3E101D),
                    ),
                    shape = RectangleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("login_platform_${platform.name.lowercase()}"),
                ) {
                    Text("登录", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
