package com.example.data

import androidx.compose.ui.graphics.Color

enum class MusicPlatform(
    val displayName: String,
    val shortName: String,
    val accentColor: Color,
    val loginUrl: String,
    val cookieDomainHint: String,
    val description: String,
) {
    NETEASE(
        displayName = "网易云音乐",
        shortName = "网易云",
        accentColor = Color(0xFFE60026),
        loginUrl = "https://music.163.com/",
        cookieDomainHint = "music.163.com",
        description = "每日推荐、私人雷达与个人歌单同步",
    ),
    APPLE_MUSIC(
        displayName = "Apple Music",
        shortName = "Apple",
        accentColor = Color(0xFFFA243C),
        loginUrl = "https://music.apple.com/cn",
        cookieDomainHint = "music.apple.com",
        description = "网页登录后自动同步资料库与自定义歌单",
    ),
    QQ_MUSIC(
        displayName = "QQ音乐",
        shortName = "QQ音乐",
        accentColor = Color(0xFF12B76A),
        loginUrl = "https://y.qq.com/",
        cookieDomainHint = "qq.com",
        description = "流行热歌榜、自建歌单与账号收藏同步",
    ),
    KUGOU(
        displayName = "酷狗音乐",
        shortName = "酷狗",
        accentColor = Color(0xFF0099FF),
        loginUrl = "https://www.kugou.com/",
        cookieDomainHint = "kugou.com",
        description = "酷狗 TOP500、曲库搜索与账号同步",
    ),
    SODA(
        displayName = "汽水音乐",
        shortName = "汽水",
        accentColor = Color(0xFF00E5B0),
        loginUrl = "https://www.qishui.com/",
        cookieDomainHint = "qishui.com",
        description = "抖音热歌推荐、心动歌单与账号登录",
    ),
    ;

    companion object {
        val DEFAULT_ENABLED_PLATFORMS: Set<MusicPlatform> =
            entries.filter { it != SODA }.toSet()
    }
}

data class PlatformAccountSession(
    val platform: MusicPlatform,
    val isLoggedIn: Boolean = false,
    val displayName: String = "未登录",
    val accountUid: String = "",
    val avatarUrl: String? = null,
    val authCookieOrToken: String = "",
    val refreshToken: String = "",
    val lastSyncedAtMs: Long = 0L,
    val syncedFavoriteCount: Int = 0,
    val isSessionExpired: Boolean = false,
    val isVip: Boolean = false,
    val vipLevelLabel: String = "",
    val vipCheckedAtMs: Long = 0L,
    val storefrontCode: String = "",
) {
    fun effectiveStorefront(): String {
        val cleaned = storefrontCode.trim().lowercase()
        return if (cleaned.length == 2 && cleaned.all { it in 'a'..'z' }) cleaned else "cn"
    }

    fun formatAppleStorefrontBadge(): String {
        val code = effectiveStorefront()
        return when (code) {
            "cn" -> "国区 CN"
            "us" -> "美区 US"
            "hk" -> "港区 HK"
            "tw" -> "台区 TW"
            "jp" -> "日区 JP"
            "gb" -> "英区 UK"
            else -> "${code.uppercase()}区"
        }
    }

    fun formatVipBadgeText(): String? {
        if (!isLoggedIn || isSessionExpired || !isVip) return null
        val raw = vipLevelLabel.trim().ifBlank { "${platform.shortName}VIP" }
        return when {
            raw.startsWith("已开通") && raw.endsWith("会员") -> raw
            raw.startsWith("已开通") -> "${raw}会员"
            raw.endsWith("会员") -> "已开通$raw"
            else -> "已开通${raw}会员"
        }
    }

    fun vipStatusSummaryText(): String {
        return when {
            !isLoggedIn -> "未登录"
            isSessionExpired -> "登录已失效"
            isVip -> formatVipBadgeText() ?: "已开通${platform.shortName}VIP会员"
            else -> "未开通会员"
        }
    }
}

data class PlatformVipInfo(
    val isVip: Boolean = false,
    val vipLevelLabel: String = "",
)

enum class PlatformLikeSyncStatus {
    SYNCED,
    NOT_LOGGED_IN,
    FAILED,
}

data class PlatformLikeSyncResult(
    val status: PlatformLikeSyncStatus,
    val message: String = "",
)

data class OnlineTrackItem(
    val id: String,
    val platform: MusicPlatform,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
    val durationMs: Long,
    val streamUrl: String,
    val platformUri: String,
    val tagLabel: String = "",
    val extraId: String = "",
) {
    fun toPlayableTrackEntity(): DsfTrackEntity = DsfTrackEntity(
        uriString = streamUrl.ifBlank { platformUri },
        fileName = "${title}_${platform.shortName}",
        title = title,
        artist = artist,
        album = album,
        genre = platform.displayName,
        year = null,
        trackNumber = null,
        durationMs = durationMs.coerceAtLeast(30_000L),
        fileSizeBytes = 0L,
        dsdRateLabel = tagLabel.ifBlank { platform.shortName },
        samplingFrequencyHz = 44_100,
        channelCount = 2,
        channelLabel = "立体声",
        bitsPerSample = 16,
        blockSizePerChannel = 0,
        sampleCountPerChannel = 0L,
        dataOffset = 0L,
        dataByteSize = 0L,
        id3Version = platform.displayName,
        artworkPath = coverUrl,
        isFavorite = false,
        isDsd = false,
        containerFormat = platform.shortName,
        mimeType = null,
        bitrateBps = 0,
        platformSource = platform.name,
        platformTrackId = id,
        platformExtraId = extraId,
    )
}

data class ResolvedStreamInfo(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val qualityLabel: String = "",
    val codecFormat: String = "",
    val bitrateBps: Int = 0,
    val isTrialPreview: Boolean = false,
    val trialReason: String? = null,
    val sourcePlatform: MusicPlatform? = null,
)

data class VipSwitchCandidate(
    val track: OnlineTrackItem,
    val streamInfo: ResolvedStreamInfo,
    val vipBadgeText: String,
    val qualityLabel: String,
    val matchScore: Int,
)

data class VipSwitchPromptState(
    val promptId: Long,
    val originalTrack: DsfTrackEntity,
    val reasonText: String,
    val candidates: List<VipSwitchCandidate>,
    val selectedIndex: Int = 0,
    val secondsRemaining: Int = 5,
    val fallbackTrialStream: ResolvedStreamInfo? = null,
)

sealed interface PlaybackResolutionOutcome {
    data class Playable(val stream: ResolvedStreamInfo) : PlaybackResolutionOutcome
    data class NeedsVipSwitch(
        val reasonText: String,
        val candidates: List<VipSwitchCandidate>,
        val fallbackTrialStream: ResolvedStreamInfo? = null,
    ) : PlaybackResolutionOutcome
    data class Failed(val message: String) : PlaybackResolutionOutcome
}

object PlatformStreamQualityParser {
    fun parseNetease(
        bitrateBps: Int,
        fileType: String,
        level: String,
        platformPrefix: String = "网易云音乐",
    ): Pair<String, String> {
        val ext = fileType.trim().lowercase()
        val lvl = level.trim().lowercase()
        val kbps = (bitrateBps / 1000).coerceAtLeast(0)
        return when {
            lvl == "jymaster" -> "$platformPrefix · 超清母带 ${ext.uppercase().ifBlank { "FLAC" }}" to ext.uppercase().ifBlank { "FLAC" }
            lvl == "hires" -> "$platformPrefix · Hi-Res ${ext.uppercase().ifBlank { "FLAC" }}" to ext.uppercase().ifBlank { "FLAC" }
            ext == "flac" || lvl == "lossless" -> {
                val rateHint = if (kbps > 0) " ${kbps}kbps" else ""
                "$platformPrefix · SQ 无损 FLAC$rateHint" to "FLAC"
            }
            kbps >= 300 || lvl == "exhigh" -> {
                val codec = ext.uppercase().ifBlank { "MP3" }
                val rate = if (kbps > 0) "${kbps}kbps" else "320kbps"
                "$platformPrefix · 极高 $codec $rate" to codec
            }
            kbps in 160..299 || lvl == "higher" -> {
                val codec = ext.uppercase().ifBlank { "MP3" }
                "$platformPrefix · 较高 $codec ${kbps}kbps" to codec
            }
            kbps > 0 -> {
                val codec = ext.uppercase().ifBlank { "MP3" }
                "$platformPrefix · 标准 $codec ${kbps}kbps" to codec
            }
            else -> "$platformPrefix · 标准在线音频" to ext.uppercase().ifBlank { "MP3" }
        }
    }

    fun parseQqPurl(purl: String): Triple<String, String, Int> {
        val fileName = purl.substringAfterLast('/').substringBefore('?')
        val upper = fileName.uppercase()
        return when {
            upper.startsWith("F000") || upper.endsWith(".FLAC") ->
                Triple("QQ音乐 · SQ 无损 FLAC", "FLAC", 0)
            upper.startsWith("A000") || upper.endsWith(".APE") ->
                Triple("QQ音乐 · 无损 APE", "APE", 0)
            upper.startsWith("M800") ->
                Triple("QQ音乐 · HQ 高品质 MP3 320kbps", "MP3", 320_000)
            upper.startsWith("M500") ->
                Triple("QQ音乐 · 标准 MP3 128kbps", "MP3", 128_000)
            upper.startsWith("C400") || upper.startsWith("C200") || upper.endsWith(".M4A") ->
                Triple("QQ音乐 · 标准 AAC M4A", "M4A", 96_000)
            upper.startsWith("O600") || upper.startsWith("O400") || upper.endsWith(".OGG") ->
                Triple("QQ音乐 · OGG 音频", "OGG", 192_000)
            else -> Triple("QQ音乐 · 在线音频流", "STREAM", 0)
        }
    }

    fun parseKugou(bitrateKbps: Int, extName: String): Pair<String, String> {
        val ext = extName.trim().uppercase().ifBlank { "MP3" }
        val label = when {
            ext == "FLAC" -> "酷狗音乐 · SQ 无损 FLAC" + if (bitrateKbps > 0) " ${bitrateKbps}kbps" else ""
            bitrateKbps >= 300 -> "酷狗音乐 · 高品质 $ext ${bitrateKbps}kbps"
            bitrateKbps > 0 -> "酷狗音乐 · 标准 $ext ${bitrateKbps}kbps"
            else -> "酷狗音乐 · 在线 $ext"
        }
        return label to ext
    }
}

data class UserCustomPlaylist(
    val id: String,
    val title: String,
    val description: String = "",
    val trackKeys: List<String> = emptyList(), // "${platform.name}:${trackId}" or local uriString
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class FavoritePlaylistCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val trackCount: Int,
    val isCustom: Boolean,
    val customPlaylistId: String? = null,
    val platform: MusicPlatform? = null,
    val isPlatformSynced: Boolean = false,
    val tracks: List<DsfTrackEntity>,
)

data class HomePlaylistCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val playCountLabel: String,
    val coverUrl: String?,
    val platform: MusicPlatform,
    val tracks: List<OnlineTrackItem>,
)

data class HomeFeedUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val radarPlaylists: List<HomePlaylistCard> = emptyList(),
    val recommendedTracks: List<OnlineTrackItem> = emptyList(),
    val dailyTracks: List<OnlineTrackItem> = emptyList(),
    val activeFeedPlatform: MusicPlatform? = null,
    val lastUpdatedMs: Long = 0L,
)

data class ChartGridItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val badge: String,
    val playlistId: String,
    val platform: MusicPlatform = MusicPlatform.NETEASE,
)

data class SearchDiscoverState(
    val isLoading: Boolean = false,
    val globalCharts: List<ChartGridItem> = emptyList(),
    val languageGenres: List<ChartGridItem> = emptyList(),
    val platformCharts: List<PlatformQuickPlaylist> = emptyList(),
    val errorMessage: String? = null,
)

data class PlatformQuickPlaylist(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val trackCount: Int,
    val platform: MusicPlatform,
    val tracks: List<OnlineTrackItem> = emptyList(),
)

data class PlatformDownloadQualityOption(
    val preference: com.example.dsf.PlaybackQualityPreference,
    val title: String,
    val badge: String,
    val subtitle: String,
)

fun downloadQualityOptionsForPlatform(platform: MusicPlatform?): List<PlatformDownloadQualityOption> {
    return when (platform) {
        MusicPlatform.NETEASE -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.MASTER,
                title = "超清母带 / Hi-Res",
                badge = "HR",
                subtitle = "优先下载母带或 Hi-Res 最高规格无损 FLAC",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "SQ 无损音质",
                badge = "FLAC",
                subtitle = "CD 级无损 FLAC（16-bit / 44.1kHz+）",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "极高音质",
                badge = "320K",
                subtitle = "320 kbps 高码率 MP3 音频",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准音质",
                badge = "128K",
                subtitle = "128 kbps 省流 MP3 音频",
            ),
        )

        MusicPlatform.QQ_MUSIC -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "SQ 无损音质",
                badge = "FLAC",
                subtitle = "F000 无损 FLAC / APE（需对应会员权限）",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "HQ 高品质",
                badge = "320K",
                subtitle = "M800 320 kbps 高品质 MP3",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准音质",
                badge = "128K",
                subtitle = "M500 MP3 / AAC 标准压缩音频",
            ),
        )

        MusicPlatform.KUGOU -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "SQ 无损音质",
                badge = "FLAC",
                subtitle = "无损 FLAC 原声文件（视曲目版权可用性）",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "高品质",
                badge = "320K",
                subtitle = "320 kbps 高码率 MP3 音频",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准音质",
                badge = "128K",
                subtitle = "128 kbps 标准 MP3 音频",
            ),
        )

        MusicPlatform.APPLE_MUSIC -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "高解析无损优先",
                badge = "ALAC/SQ",
                subtitle = "优先匹配无损音源，试听曲目自动回退 AAC",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "Apple AAC 256k",
                badge = "M4A",
                subtitle = "256 kbps AAC M4A 高品质试听与下载",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准流畅",
                badge = "STD",
                subtitle = "标准压缩 M4A 音频，节省空间",
            ),
        )

        MusicPlatform.SODA -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "无损 FLAC",
                badge = "FLAC",
                subtitle = "通过 libresoda / 匹配源获取无损音轨",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "极高音质",
                badge = "320K",
                subtitle = "320 kbps 高码率流媒体音轨",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准音质",
                badge = "128K",
                subtitle = "128 kbps 标准压缩音频",
            ),
        )

        null -> listOf(
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.LOSSLESS,
                title = "SQ 无损音质",
                badge = "FLAC",
                subtitle = "无损 FLAC 原声文件",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.HIGH,
                title = "极高 320k",
                badge = "320K",
                subtitle = "320 kbps 高码率音频",
            ),
            PlatformDownloadQualityOption(
                preference = com.example.dsf.PlaybackQualityPreference.STANDARD,
                title = "标准 128k",
                badge = "128K",
                subtitle = "128 kbps 标准音频",
            ),
        )
    }
}


