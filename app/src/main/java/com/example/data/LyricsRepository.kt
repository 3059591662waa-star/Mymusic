package com.example.data

import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class OnlineLyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String?,
    val durationSec: Int,
    val instrumental: Boolean,
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val sourceName: String = "LRCLIB",
)

sealed class LyricsUiState {
    data object Idle : LyricsUiState()
    data object Loading : LyricsUiState()
    data class Loaded(
        val trackUri: String,
        val matchedTitle: String,
        val matchedArtist: String,
        val syncedLines: List<LyricLine>,
        val plainText: String?,
        val isInstrumental: Boolean,
        val sourceLabel: String,
    ) : LyricsUiState()

    data class NotFound(val queryUsed: String) : LyricsUiState()
    data class Error(val message: String) : LyricsUiState()
}

object LrcParser {
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrcContent: String?): List<LyricLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()

        lrcContent.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val lastMatchEnd = matches.last().range.last + 1
            val text = line.substring(lastMatchEnd).trim()

            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val msPart = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = min * 60_000L + sec * 1000L + msPart
                if (text.isNotEmpty()) {
                    result.add(LyricLine(timeMs = totalMs, text = text))
                }
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs + 150L) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}

class LyricsRepository(
    private val lyricsDao: DsfLyricsDao,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    fun observeCachedLyrics(trackUri: String): Flow<DsfLyricsEntity?> =
        lyricsDao.observeLyrics(trackUri)

    suspend fun matchLyricsForTrack(
        track: DsfTrackEntity,
        customTitle: String? = null,
        customArtist: String? = null,
        forceRefresh: Boolean = false,
    ): LyricsUiState = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            val cached = lyricsDao.getLyrics(track.uriString)
            if (cached != null) {
                return@withContext cached.toLoadedState()
            }
        }

        val queryTitle = cleanTitle(customTitle ?: track.title)
        val rawArtist = customArtist ?: track.artist
        val queryArtist = if (
            rawArtist.equals("Unknown Artist", ignoreCase = true) ||
            rawArtist == "未知艺术家"
        ) {
            ""
        } else {
            cleanArtist(rawArtist)
        }

        if (queryTitle.isBlank()) {
            return@withContext LyricsUiState.NotFound(track.fileName)
        }

        val durationSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)
        val albumHint = cleanTitle(track.album).takeIf {
            !it.equals("DSD Collection", ignoreCase = true) && it != "DSD 专辑"
        }

        try {
            val candidates = supervisorScope {
                val neteaseDirectDef = async {
                    if (track.platformSource == MusicPlatform.NETEASE.name &&
                        !track.platformTrackId.isNullOrBlank() &&
                        customTitle == null
                    ) {
                        runCatching {
                            fetchNeteaseLyricById(track.platformTrackId, queryTitle, queryArtist)
                        }.getOrNull()
                    } else {
                        null
                    }
                }
                val lrclibExactDef = async {
                    if (queryArtist.isNotBlank()) {
                        runCatching {
                            fetchLrclibExactCandidate(queryTitle, queryArtist, albumHint, durationSec)
                        }.getOrNull()
                    } else {
                        null
                    }
                }
                val lrcMuxDef = async {
                    runCatching {
                        searchLrcMux(queryTitle, queryArtist, albumHint)
                    }.getOrDefault(emptyList())
                }
                val lrclibSearchDef = async {
                    runCatching {
                        searchLrclibOnline(queryTitle, queryArtist)
                    }.getOrDefault(emptyList())
                }

                val merged = mutableListOf<OnlineLyricsCandidate>()
                neteaseDirectDef.await()?.let { if (hasUsableContent(it)) merged.add(it) }
                lrclibExactDef.await()?.let { if (hasUsableContent(it)) merged.add(it) }
                merged.addAll(lrcMuxDef.await().filter { hasUsableContent(it) })
                merged.addAll(lrclibSearchDef.await().filter { hasUsableContent(it) })

                // 若主双引擎未命中，自动再尝试简化歌名（去除副标题/括号）及网易云兜底歌词检索
                if (merged.none { !it.syncedLyrics.isNullOrBlank() }) {
                    val simplifiedTitle = simplifyParentheses(queryTitle)
                    if (simplifiedTitle.isNotBlank() && simplifiedTitle != queryTitle) {
                        val extraMux = runCatching { searchLrcMux(simplifiedTitle, queryArtist, null) }.getOrDefault(emptyList())
                        val extraLrcLib = runCatching { searchLrclibOnline(simplifiedTitle, queryArtist) }.getOrDefault(emptyList())
                        merged.addAll(extraMux.filter { hasUsableContent(it) })
                        merged.addAll(extraLrcLib.filter { hasUsableContent(it) })
                    }
                    if (merged.isEmpty()) {
                        val neteaseFallback = runCatching {
                            searchNeteaseLyricFallback(queryTitle, queryArtist)
                        }.getOrDefault(emptyList())
                        merged.addAll(neteaseFallback.filter { hasUsableContent(it) })
                    }
                }
                merged
            }

            val best = pickBestCandidate(
                candidates = candidates,
                targetTitle = queryTitle,
                targetArtist = queryArtist,
                targetDurationSec = durationSec,
            )
            if (best != null) {
                val entity = saveCandidate(track.uriString, best)
                return@withContext entity.toLoadedState()
            }

            val querySummary = if (queryArtist.isNotBlank()) "$queryArtist - $queryTitle" else queryTitle
            LyricsUiState.NotFound(querySummary)
        } catch (e: Exception) {
            LyricsUiState.Error(e.message ?: "无法连接歌词检索服务")
        }
    }

    suspend fun searchCandidateList(
        title: String,
        artist: String,
    ): Result<List<OnlineLyricsCandidate>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanT = cleanTitle(title)
            val cleanA = cleanArtist(artist)
            supervisorScope {
                val lrcMuxDef = async { runCatching { searchLrcMux(cleanT, cleanA, null) }.getOrDefault(emptyList()) }
                val lrclibDef = async { runCatching { searchLrclibOnline(cleanT, cleanA) }.getOrDefault(emptyList()) }
                val neteaseDef = async { runCatching { searchNeteaseLyricFallback(cleanT, cleanA) }.getOrDefault(emptyList()) }
                (lrcMuxDef.await() + lrclibDef.await() + neteaseDef.await())
                    .filter { hasUsableContent(it) }
                    .distinctBy { "${it.sourceName}:${it.trackName}:${it.artistName}:${it.syncedLyrics?.take(32)}" }
            }
        }
    }

    suspend fun applyCandidate(trackUri: String, candidate: OnlineLyricsCandidate): LyricsUiState.Loaded =
        withContext(Dispatchers.IO) {
            saveCandidate(trackUri, candidate).toLoadedState()
        }

    private suspend fun saveCandidate(trackUri: String, candidate: OnlineLyricsCandidate): DsfLyricsEntity {
        val entity = DsfLyricsEntity(
            trackUri = trackUri,
            matchedTitle = candidate.trackName,
            matchedArtist = candidate.artistName,
            matchedAlbum = candidate.albumName,
            syncedLyricsLrc = candidate.syncedLyrics?.takeIf { it.isNotBlank() },
            plainLyrics = candidate.plainLyrics?.takeIf { it.isNotBlank() },
            isInstrumental = candidate.instrumental,
            sourceLabel = candidate.sourceName,
        )
        lyricsDao.upsertLyrics(entity)
        return entity
    }

    // ==================== LrcMux / LrcApi 双引擎 ====================

    private fun searchLrcMux(
        title: String,
        artist: String,
        album: String?,
    ): List<OnlineLyricsCandidate> {
        val out = mutableListOf<OnlineLyricsCandidate>()
        // 1) LrcMux / LrcApi JSON API
        val jsonUrl = "https://api.lrc.cx/jsonapi".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .apply {
                if (artist.isNotBlank()) addQueryParameter("artist", artist)
                if (!album.isNullOrBlank()) addQueryParameter("album", album)
            }
            .build()
        val jsonReq = Request.Builder()
            .url(jsonUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        runCatching {
            client.newCall(jsonReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.startsWith("[")) {
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length().coerceAtMost(8)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawLrc = obj.optString("lyrics").ifBlank { obj.optString("lrc") }
                        if (rawLrc.isBlank()) continue
                        val hasTimestamps = LrcParser.parse(rawLrc).isNotEmpty()
                        out.add(
                            OnlineLyricsCandidate(
                                id = (obj.optString("id").hashCode().toLong()).coerceAtLeast(1L),
                                trackName = obj.optString("title").ifBlank { title },
                                artistName = obj.optString("artist").ifBlank { artist.ifBlank { "未知艺术家" } },
                                albumName = obj.optString("album").ifBlank { null },
                                durationSec = 0,
                                instrumental = false,
                                syncedLyrics = if (hasTimestamps) rawLrc else null,
                                plainLyrics = if (hasTimestamps) null else rawLrc,
                                sourceName = "LrcMux",
                            ),
                        )
                    }
                }
            }
        }
        if (out.isNotEmpty()) return out

        // 2) LrcMux direct LRC text endpoint fallback
        val directUrl = "https://api.lrc.cx/lyrics".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .apply {
                if (artist.isNotBlank()) addQueryParameter("artist", artist)
                if (!album.isNullOrBlank()) addQueryParameter("album", album)
            }
            .build()
        val directReq = Request.Builder()
            .url(directUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        runCatching {
            client.newCall(directReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val rawLrc = resp.body?.string()?.trim().orEmpty()
                if (rawLrc.isNotBlank() && !rawLrc.startsWith("{") && rawLrc.length > 20) {
                    val hasTimestamps = LrcParser.parse(rawLrc).isNotEmpty()
                    out.add(
                        OnlineLyricsCandidate(
                            id = (title + artist).hashCode().toLong(),
                            trackName = title,
                            artistName = artist.ifBlank { "未知艺术家" },
                            albumName = album,
                            durationSec = 0,
                            instrumental = false,
                            syncedLyrics = if (hasTimestamps) rawLrc else null,
                            plainLyrics = if (hasTimestamps) null else rawLrc,
                            sourceName = "LrcMux",
                        ),
                    )
                }
            }
        }
        return out
    }

    // ==================== LRCLIB 引擎 ====================

    private fun fetchLrclibExactCandidate(
        title: String,
        artist: String,
        album: String?,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
        if (!album.isNullOrBlank()) {
            urlBuilder.addQueryParameter("album_name", album)
        }
        if (durationSec > 0) {
            urlBuilder.addQueryParameter("duration", durationSec.toString())
        }

        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            return parseLrclibCandidateJson(JSONObject(body))
        }
    }

    private fun searchLrclibOnline(
        title: String,
        artist: String,
    ): List<OnlineLyricsCandidate> {
        val urlBuilder = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
        if (artist.isNotBlank()) {
            urlBuilder.addQueryParameter("track_name", title)
            urlBuilder.addQueryParameter("artist_name", artist)
        } else {
            urlBuilder.addQueryParameter("q", title)
        }

        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string() ?: return emptyList()
            val arr = JSONArray(body)
            val list = mutableListOf<OnlineLyricsCandidate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val candidate = parseLrclibCandidateJson(obj)
                if (hasUsableContent(candidate)) {
                    list.add(candidate)
                }
            }
            return list
        }
    }

    private fun parseLrclibCandidateJson(obj: JSONObject): OnlineLyricsCandidate {
        return OnlineLyricsCandidate(
            id = obj.optLong("id", 0L),
            trackName = obj.optString("trackName", "").ifBlank { obj.optString("name", "") },
            artistName = obj.optString("artistName", ""),
            albumName = obj.optString("albumName", "").ifBlank { null },
            durationSec = obj.optDouble("duration", 0.0).toInt(),
            instrumental = obj.optBoolean("instrumental", false),
            syncedLyrics = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" },
            plainLyrics = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" },
            sourceName = "LRCLIB",
        )
    }

    // ==================== 网易云歌词兜底检索 ====================

    private fun fetchNeteaseLyricById(
        songId: String,
        title: String,
        artist: String,
    ): OnlineLyricsCandidate? {
        val req = Request.Builder()
            .url("https://music.163.com/api/song/lyric?id=$songId&lv=1&tv=1")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val json = JSONObject(resp.body?.string() ?: return null)
            val rawLrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
            if (rawLrc.isBlank()) return null
            val hasTimestamps = LrcParser.parse(rawLrc).isNotEmpty()
            return OnlineLyricsCandidate(
                id = songId.toLongOrNull() ?: 0L,
                trackName = title,
                artistName = artist.ifBlank { "未知艺术家" },
                albumName = null,
                durationSec = 0,
                instrumental = json.optBoolean("nolyric", false),
                syncedLyrics = if (hasTimestamps) rawLrc else null,
                plainLyrics = if (hasTimestamps) null else rawLrc,
                sourceName = "网易云歌词",
            )
        }
    }

    private fun searchNeteaseLyricFallback(
        title: String,
        artist: String,
    ): List<OnlineLyricsCandidate> {
        val q = "$title $artist".trim()
        val url = "https://music.163.com/api/cloudsearch/pc".toHttpUrl().newBuilder()
            .addQueryParameter("s", q)
            .addQueryParameter("type", "1")
            .addQueryParameter("limit", "3")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()
        val songIds = mutableListOf<Triple<String, String, String>>()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val json = JSONObject(resp.body?.string() ?: return@use)
                val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return@use
                for (i in 0 until songs.length()) {
                    val obj = songs.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
                    val name = obj.optString("name").ifBlank { title }
                    val ar = obj.optJSONArray("ar")?.optJSONObject(0)?.optString("name") ?: artist
                    songIds.add(Triple(id, name, ar))
                }
            }
        }
        return songIds.mapNotNull { (id, t, a) ->
            runCatching { fetchNeteaseLyricById(id, t, a) }.getOrNull()
        }
    }

    private fun pickBestCandidate(
        candidates: List<OnlineLyricsCandidate>,
        targetTitle: String,
        targetArtist: String,
        targetDurationSec: Int,
    ): OnlineLyricsCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { c ->
            var score = 0.0
            if (!c.syncedLyrics.isNullOrBlank()) score += 1000.0
            else if (!c.plainLyrics.isNullOrBlank()) score += 450.0
            if (c.trackName.equals(targetTitle, ignoreCase = true)) score += 160.0
            else if (c.trackName.contains(targetTitle, ignoreCase = true)) score += 80.0
            if (targetArtist.isNotBlank()) {
                val primaryArtist = targetArtist.split("/", "、", ",").firstOrNull()?.trim().orEmpty()
                if (primaryArtist.isNotBlank() && c.artistName.contains(primaryArtist, ignoreCase = true)) {
                    score += 120.0
                }
            }
            if (targetDurationSec > 0 && c.durationSec > 0) {
                val diff = abs(targetDurationSec - c.durationSec)
                score -= diff.coerceAtMost(120) * 2.0
            }
            score
        }
    }

    private fun hasUsableContent(c: OnlineLyricsCandidate): Boolean =
        !c.syncedLyrics.isNullOrBlank() || !c.plainLyrics.isNullOrBlank() || c.instrumental

    fun cleanTitle(raw: String): String {
        return raw
            .replace(Regex("""\.(dsf|dff|mp3|flac|wav|m4a|ogg|opus)$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[[^\]]*(dsd|sacd|flac|hi-res|24bit|1bit)[^\]]*]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\([^)]*(dsd|sacd|2\.8mhz|5\.6mhz|11\.2mhz)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^\d{1,2}\s*[-._]\s*"""), "")
            .trim()
    }

    private fun simplifyParentheses(title: String): String {
        return title
            .replace(Regex("""\s*[(\[（【].*?[)\]）】]"""), "")
            .replace(Regex("""\s*-\s*(Live|Remix|Acoustic|Instrumental).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    fun cleanArtist(raw: String): String {
        return raw.trim()
    }

    private fun DsfLyricsEntity.toLoadedState(): LyricsUiState.Loaded {
        return LyricsUiState.Loaded(
            trackUri = trackUri,
            matchedTitle = matchedTitle,
            matchedArtist = matchedArtist,
            syncedLines = LrcParser.parse(syncedLyricsLrc),
            plainText = plainLyrics,
            isInstrumental = isInstrumental,
            sourceLabel = sourceLabel,
        )
    }

    companion object {
        private const val USER_AGENT = "MyMusic/1.0 (Android Multi-Format Music Player)"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
