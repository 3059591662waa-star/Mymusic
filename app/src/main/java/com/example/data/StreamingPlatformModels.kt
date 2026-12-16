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
        description = "MusicKit 授权同步 Apple 资料库与歌单",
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
)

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

