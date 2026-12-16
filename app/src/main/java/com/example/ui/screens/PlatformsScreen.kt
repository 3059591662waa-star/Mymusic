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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.ui.components.AppIcons
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.theme.BlushPink

@Composable
fun PlatformsScreen(
    accountSessions: Map<MusicPlatform, PlatformAccountSession>,
    onLoginPlatform: (MusicPlatform) -> Unit,
    onSyncPlatform: (MusicPlatform) -> Unit,
    onLogoutPlatform: (MusicPlatform) -> Unit,
    onOpenPlatformPlaylists: (MusicPlatform) -> Unit = {},
    onCheckSessionsValidity: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val loggedInSessions = remember(accountSessions) {
        MusicPlatform.entries.mapNotNull { accountSessions[it]?.takeIf { s -> s.isLoggedIn } }
    }
    val primarySession = remember(loggedInSessions) {
        loggedInSessions.firstOrNull { !it.avatarUrl.isNullOrBlank() } ?: loggedInSessions.firstOrNull()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.28f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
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
                            text = "已连接 ${loggedInSessions.size}/${MusicPlatform.entries.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (loggedInSessions.isNotEmpty()) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (loggedInSessions.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onCheckSessionsValidity,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("check_platforms_validity_button"),
                        ) {
                            Text("检测有效性", style = MaterialTheme.typography.labelMedium, color = BlushPink)
                        }
                    }
                }
            }
        }

        items(MusicPlatform.entries, key = { it.name }) { platform ->
            val session = accountSessions[platform] ?: PlatformAccountSession(platform)
            CompactPlatformRow(
                platform = platform,
                session = session,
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
            )
        }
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
    onRowClick: () -> Unit,
    onLogin: () -> Unit,
    onSync: () -> Unit,
    onLogout: () -> Unit,
) {
    val isExpired = session.isLoggedIn && session.isSessionExpired

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isExpired -> Color(0xFFFF4757).copy(alpha = 0.65f)
                session.isLoggedIn -> platform.accentColor.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier.clickable(onClick = onRowClick),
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

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = platform.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (session.isLoggedIn) {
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
                            shape = RoundedCornerShape(50),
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
                    shape = RoundedCornerShape(50),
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
