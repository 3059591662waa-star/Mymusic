package com.example.data

import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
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
    val hasBilingualTranslation: Boolean = false,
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
    const val TRANS_MARKER = "⟪TRANS⟫"
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val METADATA_LINE_REGEX = Regex(
        """^(作词|作曲|编曲|制作人|词|曲|混音|母带|和声|吉他|贝斯|鼓|监制|出品|策划|统筹|录音|OP|SP)\s*[:：]|^(Lyrics|Composed|Arranged|Produced|Mixed|Mastered)\s+by\b""",
        RegexOption.IGNORE_CASE,
    )

    private val INSTRUMENTAL_TITLE_HINT_REGEX = Regex(
        """(\(|\[|【|（|\s-\s)\s*(instrumental|off\s*vocal|inst\.?|karaoke|bgm|伴奏|纯音乐|无人声|消音版?)\s*(\)|\]|】|）|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val INSTRUMENTAL_LYRIC_NOTICE_REGEX = Regex(
        """^(纯音乐[，,\s。！!]*(请欣赏|请您欣赏)?|此歌曲为没有填词的纯音乐[，,\s。！!]*(请欣赏|请您欣赏)?|该歌曲为纯音乐[，,\s。！!]*(请欣赏|请您欣赏)?|没有填词的纯音乐|暂无歌词[，,\s。！!]*(纯音乐)?|instrumental(\s+music)?|music\s+only|no\s+lyrics?)$""",
        RegexOption.IGNORE_CASE,
    )

    fun isInstrumentalTitleHint(titleOrFileName: String?): Boolean {
        val trimmed = titleOrFileName?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return INSTRUMENTAL_TITLE_HINT_REGEX.containsMatchIn(trimmed)
    }

    fun isInstrumentalLyricText(rawLyrics: String?): Boolean {
        if (rawLyrics.isNullOrBlank()) return false
        val strippedLines = rawLyrics.lineSequence()
            .map { raw -> raw.replace(TIMESTAMP_REGEX, "").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") && it != "//" && it != "~" && it != "-" }
            .toList()
        if (strippedLines.isEmpty()) return false
        val nonMeta = strippedLines.filterNot { isMetadataOrPlaceholderLine(it) }
        if (nonMeta.isEmpty()) {
            return strippedLines.any {
                it.contains("纯音乐") || it.contains("没有填词") || it.contains("Instrumental", ignoreCase = true)
            }
        }
        return nonMeta.all { line ->
            INSTRUMENTAL_LYRIC_NOTICE_REGEX.matches(line) ||
                (line.length <= 28 && (line.contains("纯音乐") || line.contains("没有填词") || line.equals("instrumental", ignoreCase = true)))
        }
    }

    fun containsHan(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if ((code in 0x4E00..0x9FFF) || (code in 0x3400..0x4DBF)) return true
        }
        return false
    }

    fun containsJapaneseKana(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if ((code in 0x3040..0x30FF) || (code in 0x31F0..0x31FF)) return true
        }
        return false
    }

    fun containsKoreanHangul(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if ((code in 0xAC00..0xD7AF) || (code in 0x1100..0x11FF) || (code in 0x3130..0x318F)) return true
        }
        return false
    }

    fun countForeignLetters(text: String): Int {
        var count = 0
        for (ch in text) {
            val code = ch.code
            val isForeignLetter = (ch in 'A'..'Z') ||
                (ch in 'a'..'z') ||
                (code in 0x00C0..0x024F) || // Extended Latin
                (code in 0x0400..0x04FF) || // Cyrillic
                (code in 0x3040..0x30FF) || // Japanese Kana
                (code in 0x31F0..0x31FF) ||
                (code in 0xAC00..0xD7AF) || // Hangul
                (code in 0x1100..0x11FF) ||
                (code in 0x0E00..0x0E7F)    // Thai
            if (isForeignLetter) count++
        }
        return count
    }

    fun isMetadataOrPlaceholderLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed == "//" || trimmed == "~" || trimmed == "-") return true
        return METADATA_LINE_REGEX.containsMatchIn(trimmed)
    }

    fun isForeignLineNeedingTranslation(text: String): Boolean {
        val trimmed = text.trim()
        if (isMetadataOrPlaceholderLine(trimmed)) return false
        if (containsJapaneseKana(trimmed)) return true
        if (containsKoreanHangul(trimmed)) return true
        return !containsHan(trimmed) && countForeignLetters(trimmed) >= 2
    }

    fun isValidChineseTranslation(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed == "//" || trimmed == "~" || trimmed == "-") return false
        return containsHan(trimmed) && !containsJapaneseKana(trimmed) && !containsKoreanHangul(trimmed)
    }

    fun needsChineseTranslation(lines: List<LyricLine>): Boolean {
        val untranslatedForeign = lines.count { line ->
            isForeignLineNeedingTranslation(line.text) && line.translation.isNullOrBlank()
        }
        if (untranslatedForeign == 0) return false
        return untranslatedForeign >= 2 || lines.size <= 3
    }

    fun parse(lrcContent: String?): List<LyricLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()
        val rawEntries = mutableListOf<Pair<Long, String>>()

        lrcContent.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val lastMatchEnd = matches.last().range.last + 1
            val text = line.substring(lastMatchEnd).trim()
            if (text.isEmpty()) return@forEach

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
                rawEntries.add(totalMs to text)
            }
        }

        val sorted = rawEntries.sortedBy { it.first }
        val merged = mutableListOf<LyricLine>()
        for ((timeMs, rawText) in sorted) {
            if (rawText.startsWith(TRANS_MARKER)) {
                val cleanTrans = rawText.removePrefix(TRANS_MARKER).trim()
                if (cleanTrans.isNotEmpty() &&
                    cleanTrans != "//" &&
                    merged.isNotEmpty() &&
                    abs(timeMs - merged.last().timeMs) <= 120L &&
                    merged.last().translation.isNullOrBlank()
                ) {
                    merged[merged.lastIndex] = merged.last().copy(translation = cleanTrans)
                }
                continue
            }

            val prev = merged.lastOrNull()
            if (prev != null &&
                abs(timeMs - prev.timeMs) <= 80L &&
                prev.translation.isNullOrBlank() &&
                isForeignLineNeedingTranslation(prev.text) &&
                isValidChineseTranslation(rawText)
            ) {
                merged[merged.lastIndex] = prev.copy(translation = rawText)
            } else {
                merged.add(LyricLine(timeMs = timeMs, text = rawText, translation = null))
            }
        }
        return merged
    }

    fun mergeOriginalAndTranslation(
        origLines: List<LyricLine>,
        transLines: List<LyricLine>,
        maxToleranceMs: Long = 800L,
    ): List<LyricLine> {
        if (origLines.isEmpty() || transLines.isEmpty()) return origLines
        val cleanTrans = transLines.filter {
            it.text.isNotBlank() && it.text.trim() != "//"
        }
        if (cleanTrans.isEmpty()) return origLines

        val usedTransIndices = BooleanArray(cleanTrans.size)
        var cursor = 0

        return origLines.map { orig ->
            if (!orig.translation.isNullOrBlank()) return@map orig
            if (isMetadataOrPlaceholderLine(orig.text) && !isForeignLineNeedingTranslation(orig.text)) {
                return@map orig
            }

            while (cursor < cleanTrans.size && cleanTrans[cursor].timeMs < orig.timeMs - maxToleranceMs) {
                cursor++
            }

            var bestIdx = -1
            var bestDiff = Long.MAX_VALUE
            var scan = cursor
            while (scan < cleanTrans.size && cleanTrans[scan].timeMs <= orig.timeMs + maxToleranceMs) {
                if (!usedTransIndices[scan]) {
                    val diff = abs(cleanTrans[scan].timeMs - orig.timeMs)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        bestIdx = scan
                    }
                }
                scan++
            }

            if (bestIdx >= 0) {
                val candTrans = cleanTrans[bestIdx].text.trim()
                if (!candTrans.equals(orig.text.trim(), ignoreCase = true) &&
                    (isForeignLineNeedingTranslation(orig.text) || isValidChineseTranslation(candTrans))
                ) {
                    usedTransIndices[bestIdx] = true
                    orig.copy(translation = candTrans)
                } else {
                    orig
                }
            } else {
                orig
            }
        }
    }

    fun serializeBilingualLrc(lines: List<LyricLine>): String {
        val sb = StringBuilder()
        for (line in lines) {
            val totalMs = line.timeMs.coerceAtLeast(0L)
            val min = totalMs / 60_000L
            val sec = (totalMs / 1000L) % 60L
            val ms = totalMs % 1000L
            val tag = String.format(Locale.US, "[%02d:%02d.%03d]", min, sec, ms)
            sb.append(tag).append(line.text).append('\n')
            val trans = line.translation?.trim()
            if (!trans.isNullOrBlank()) {
                sb.append(tag).append(TRANS_MARKER).append(trans).append('\n')
            }
        }
        return sb.toString().trimEnd()
    }

    fun parsePlainBilingual(plainText: String?): List<Pair<String, String?>> {
        if (plainText.isNullOrBlank()) return emptyList()
        val out = mutableListOf<Pair<String, String?>>()
        plainText.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith(TRANS_MARKER)) {
                val trans = line.removePrefix(TRANS_MARKER).trim()
                if (trans.isNotEmpty() && out.isNotEmpty() && out.last().second.isNullOrBlank()) {
                    out[out.lastIndex] = out.last().first to trans
                }
            } else {
                out.add(line to null)
            }
        }
        return out
    }

    fun serializePlainBilingual(pairs: List<Pair<String, String?>>): String {
        val sb = StringBuilder()
        for ((orig, trans) in pairs) {
            sb.append(orig).append('\n')
            if (!trans.isNullOrBlank()) {
                sb.append(TRANS_MARKER).append(trans.trim()).append('\n')
            }
        }
        return sb.toString().trimEnd()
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
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    fun observeCachedLyrics(trackUri: String): Flow<DsfLyricsEntity?> =
        lyricsDao.observeLyrics(trackUri)

    suspend fun matchLyricsForTrack(
        track: DsfTrackEntity,
        customTitle: String? = null,
        customArtist: String? = null,
        forceRefresh: Boolean = false,
    ): LyricsUiState = withContext(Dispatchers.IO) {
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

        val trackMarkedInstrumental = customTitle == null &&
            (LrcParser.isInstrumentalTitleHint(track.title) || LrcParser.isInstrumentalTitleHint(track.fileName))

        if (!forceRefresh) {
            val cached = lyricsDao.getLyrics(track.uriString)
            if (cached != null) {
                if (trackMarkedInstrumental && !cached.isInstrumental) {
                    val healed = cached.copy(
                        syncedLyricsLrc = null,
                        plainLyrics = null,
                        isInstrumental = true,
                        sourceLabel = "纯音乐",
                        updatedAtMs = System.currentTimeMillis(),
                    )
                    lyricsDao.upsertLyrics(healed)
                    return@withContext healed.toLoadedState()
                }
                val enrichedCached = enrichCachedEntityIfNeeded(cached, queryTitle, queryArtist)
                if (enrichedCached != null) {
                    lyricsDao.upsertLyrics(enrichedCached)
                    return@withContext enrichedCached.toLoadedState()
                }
                return@withContext cached.toLoadedState()
            }
        }

        if (trackMarkedInstrumental) {
            val instrumentalEntity = DsfLyricsEntity(
                trackUri = track.uriString,
                matchedTitle = queryTitle.ifBlank { track.title },
                matchedArtist = queryArtist.ifBlank { track.artist },
                matchedAlbum = track.album,
                syncedLyricsLrc = null,
                plainLyrics = null,
                isInstrumental = true,
                sourceLabel = "纯音乐",
            )
            lyricsDao.upsertLyrics(instrumentalEntity)
            return@withContext instrumentalEntity.toLoadedState()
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
                val qqDirectDef = async {
                    if (track.platformSource == MusicPlatform.QQ_MUSIC.name &&
                        !track.platformTrackId.isNullOrBlank() &&
                        customTitle == null
                    ) {
                        runCatching {
                            fetchQqLyricByMid(track.platformTrackId, queryTitle, queryArtist)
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
                val neteaseSearchDef = async {
                    if (track.platformSource == MusicPlatform.NETEASE.name && customTitle == null) {
                        emptyList()
                    } else {
                        runCatching {
                            searchNeteaseLyricFallback(queryTitle, queryArtist)
                        }.getOrDefault(emptyList())
                    }
                }

                val neteaseDirect = neteaseDirectDef.await()?.let(::normalizeInstrumentalCandidate)
                val qqDirect = qqDirectDef.await()?.let(::normalizeInstrumentalCandidate)
                // 若所属平台精确曲目 ID 明确标注为纯音乐/无填词，直接信任官方结果，避免模糊匹配拉取他人歌词
                if (neteaseDirect?.instrumental == true) {
                    return@supervisorScope listOf(neteaseDirect)
                }
                if (qqDirect?.instrumental == true) {
                    return@supervisorScope listOf(qqDirect)
                }

                val merged = mutableListOf<OnlineLyricsCandidate>()
                neteaseDirect?.let { if (hasUsableContent(it)) merged.add(it) }
                qqDirect?.let { if (hasUsableContent(it)) merged.add(it) }
                merged.addAll(neteaseSearchDef.await().map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })
                lrclibExactDef.await()?.let(::normalizeInstrumentalCandidate)?.let { if (hasUsableContent(it)) merged.add(it) }
                merged.addAll(lrcMuxDef.await().map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })
                merged.addAll(lrclibSearchDef.await().map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })

                // 若主多引擎未命中逐行歌词且也非纯音乐，尝试去除括号/副标题二次检索
                if (merged.none { !it.syncedLyrics.isNullOrBlank() || it.instrumental }) {
                    val simplifiedTitle = simplifyParentheses(queryTitle)
                    if (simplifiedTitle.isNotBlank() && simplifiedTitle != queryTitle) {
                        val extraMux = runCatching { searchLrcMux(simplifiedTitle, queryArtist, null) }.getOrDefault(emptyList())
                        val extraLrcLib = runCatching { searchLrclibOnline(simplifiedTitle, queryArtist) }.getOrDefault(emptyList())
                        val extraNetease = runCatching { searchNeteaseLyricFallback(simplifiedTitle, queryArtist) }.getOrDefault(emptyList())
                        merged.addAll(extraNetease.map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })
                        merged.addAll(extraMux.map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })
                        merged.addAll(extraLrcLib.map(::normalizeInstrumentalCandidate).filter { hasUsableContent(it) })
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
                val enriched = enrichCandidateWithChineseTranslation(best, candidates)
                val entity = saveCandidate(track.uriString, enriched)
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
                val neteaseDef = async { runCatching { searchNeteaseLyricFallback(cleanT, cleanA) }.getOrDefault(emptyList()) }
                val lrcMuxDef = async { runCatching { searchLrcMux(cleanT, cleanA, null) }.getOrDefault(emptyList()) }
                val lrclibDef = async { runCatching { searchLrclibOnline(cleanT, cleanA) }.getOrDefault(emptyList()) }
                (neteaseDef.await() + lrcMuxDef.await() + lrclibDef.await())
                    .filter { hasUsableContent(it) }
                    .distinctBy { "${it.sourceName}:${it.trackName}:${it.artistName}:${it.syncedLyrics?.take(32)}" }
            }
        }
    }

    suspend fun applyCandidate(trackUri: String, candidate: OnlineLyricsCandidate): LyricsUiState.Loaded =
        withContext(Dispatchers.IO) {
            val normalized = normalizeInstrumentalCandidate(candidate)
            val enriched = enrichCandidateWithChineseTranslation(normalized, emptyList())
            saveCandidate(trackUri, enriched).toLoadedState()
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

    // ==================== 自动双语翻译匹配与补全 ====================

    private suspend fun enrichCachedEntityIfNeeded(
        cached: DsfLyricsEntity,
        queryTitle: String,
        queryArtist: String,
    ): DsfLyricsEntity? {
        if (cached.isInstrumental) return null
        if (LrcParser.isInstrumentalLyricText(cached.syncedLyricsLrc) ||
            LrcParser.isInstrumentalLyricText(cached.plainLyrics)
        ) {
            return cached.copy(
                syncedLyricsLrc = null,
                plainLyrics = null,
                isInstrumental = true,
                sourceLabel = "纯音乐",
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        val parsedSynced = LrcParser.parse(cached.syncedLyricsLrc)
        if (parsedSynced.isNotEmpty()) {
            if (!LrcParser.needsChineseTranslation(parsedSynced)) return null
            // 先尝试网易云人工双语匹配，再走在线自动翻译补全缺失行
            val neteaseCandidates = if (queryTitle.isNotBlank()) {
                runCatching { searchNeteaseLyricFallback(queryTitle, queryArtist) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val tempCandidate = OnlineLyricsCandidate(
                id = 0L,
                trackName = cached.matchedTitle.ifBlank { queryTitle },
                artistName = cached.matchedArtist.ifBlank { queryArtist },
                albumName = cached.matchedAlbum,
                durationSec = 0,
                instrumental = false,
                syncedLyrics = cached.syncedLyricsLrc,
                plainLyrics = cached.plainLyrics,
                sourceName = cached.sourceLabel,
                hasBilingualTranslation = false,
            )
            val enriched = enrichCandidateWithChineseTranslation(tempCandidate, neteaseCandidates)
            if (!enriched.hasBilingualTranslation && enriched.syncedLyrics == cached.syncedLyricsLrc) {
                return null
            }
            return cached.copy(
                syncedLyricsLrc = enriched.syncedLyrics ?: cached.syncedLyricsLrc,
                plainLyrics = enriched.plainLyrics ?: cached.plainLyrics,
                sourceLabel = enriched.sourceName,
                updatedAtMs = System.currentTimeMillis(),
            )
        }

        val plainPairs = LrcParser.parsePlainBilingual(cached.plainLyrics)
        val needsPlain = plainPairs.count { (orig, trans) ->
            trans.isNullOrBlank() && LrcParser.isForeignLineNeedingTranslation(orig)
        } > 0
        if (!needsPlain) return null

        val tempCandidate = OnlineLyricsCandidate(
            id = 0L,
            trackName = cached.matchedTitle.ifBlank { queryTitle },
            artistName = cached.matchedArtist.ifBlank { queryArtist },
            albumName = cached.matchedAlbum,
            durationSec = 0,
            instrumental = false,
            syncedLyrics = null,
            plainLyrics = cached.plainLyrics,
            sourceName = cached.sourceLabel,
            hasBilingualTranslation = false,
        )
        val enriched = enrichCandidateWithChineseTranslation(tempCandidate, emptyList())
        if (!enriched.hasBilingualTranslation && enriched.plainLyrics == cached.plainLyrics) {
            return null
        }
        return cached.copy(
            plainLyrics = enriched.plainLyrics ?: cached.plainLyrics,
            sourceLabel = enriched.sourceName,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    private suspend fun enrichCandidateWithChineseTranslation(
        candidate: OnlineLyricsCandidate,
        otherCandidates: List<OnlineLyricsCandidate>,
    ): OnlineLyricsCandidate {
        if (candidate.instrumental) return candidate

        var syncedLines = LrcParser.parse(candidate.syncedLyrics)
        if (syncedLines.isNotEmpty()) {
            if (!LrcParser.needsChineseTranslation(syncedLines)) {
                val hasBilingual = syncedLines.any { !it.translation.isNullOrBlank() }
                val serialized = if (hasBilingual) LrcParser.serializeBilingualLrc(syncedLines) else candidate.syncedLyrics
                return candidate.copy(
                    syncedLyrics = serialized,
                    hasBilingualTranslation = hasBilingual,
                )
            }

            // 1) 若其他候选（如网易云/QQ）自带人类校对中文翻译，优先按时间戳对齐到当前逐行歌词
            val bilingualDonor = otherCandidates.firstOrNull {
                it !== candidate && it.hasBilingualTranslation && !it.syncedLyrics.isNullOrBlank()
            }
            if (bilingualDonor != null) {
                val donorLines = LrcParser.parse(bilingualDonor.syncedLyrics)
                val donorTransAsLines = donorLines.mapNotNull { d ->
                    d.translation?.takeIf { it.isNotBlank() }?.let { t -> LyricLine(d.timeMs, t) }
                }
                if (donorTransAsLines.isNotEmpty()) {
                    syncedLines = LrcParser.mergeOriginalAndTranslation(
                        origLines = syncedLines,
                        transLines = donorTransAsLines,
                        maxToleranceMs = 1000L,
                    )
                }
            }

            // 2) 对仍缺少中文翻译的外语歌词行自动联网翻译
            val foreignTexts = syncedLines
                .filter { it.translation.isNullOrBlank() && LrcParser.isForeignLineNeedingTranslation(it.text) }
                .map { it.text.trim() }
                .distinct()

            if (foreignTexts.isNotEmpty()) {
                val translatedMap = translateLinesToChineseOnline(foreignTexts)
                if (translatedMap.isNotEmpty()) {
                    syncedLines = syncedLines.map { line ->
                        if (line.translation.isNullOrBlank() && LrcParser.isForeignLineNeedingTranslation(line.text)) {
                            val zh = translatedMap[line.text.trim()]
                            if (!zh.isNullOrBlank() && !zh.equals(line.text.trim(), ignoreCase = true)) {
                                line.copy(translation = zh)
                            } else {
                                line
                            }
                        } else {
                            line
                        }
                    }
                }
            }

            val hasBilingual = syncedLines.any { !it.translation.isNullOrBlank() }
            val nextSource = if (hasBilingual && !candidate.sourceName.contains("双语")) {
                "${candidate.sourceName} · 双语"
            } else {
                candidate.sourceName
            }
            return candidate.copy(
                syncedLyrics = LrcParser.serializeBilingualLrc(syncedLines),
                sourceName = nextSource,
                hasBilingualTranslation = hasBilingual,
            )
        }

        // 纯文本歌词双语匹配
        val plainRaw = candidate.plainLyrics
        if (!plainRaw.isNullOrBlank()) {
            val pairs = LrcParser.parsePlainBilingual(plainRaw)
            val foreignPlain = pairs
                .filter { (orig, trans) -> trans.isNullOrBlank() && LrcParser.isForeignLineNeedingTranslation(orig) }
                .map { it.first.trim() }
                .distinct()
            if (foreignPlain.size >= 2 || (foreignPlain.isNotEmpty() && pairs.size <= 3)) {
                val translatedMap = translateLinesToChineseOnline(foreignPlain)
                if (translatedMap.isNotEmpty()) {
                    val enrichedPairs = pairs.map { (orig, trans) ->
                        if (trans.isNullOrBlank() && LrcParser.isForeignLineNeedingTranslation(orig)) {
                            val zh = translatedMap[orig.trim()]
                            if (!zh.isNullOrBlank() && !zh.equals(orig.trim(), ignoreCase = true)) {
                                orig to zh
                            } else {
                                orig to null
                            }
                        } else {
                            orig to trans
                        }
                    }
                    val hasBilingual = enrichedPairs.any { !it.second.isNullOrBlank() }
                    val nextSource = if (hasBilingual && !candidate.sourceName.contains("双语")) {
                        "${candidate.sourceName} · 双语"
                    } else {
                        candidate.sourceName
                    }
                    return candidate.copy(
                        plainLyrics = LrcParser.serializePlainBilingual(enrichedPairs),
                        sourceName = nextSource,
                        hasBilingualTranslation = hasBilingual,
                    )
                }
            }
        }
        return candidate
    }

    private suspend fun translateLinesToChineseOnline(uniqueLines: List<String>): Map<String, String> {
        if (uniqueLines.isEmpty()) return emptyMap()
        val batches = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var charCount = 0
        for (line in uniqueLines) {
            if (current.size >= 18 || (current.isNotEmpty() && charCount + line.length > 1200)) {
                batches.add(current)
                current = mutableListOf()
                charCount = 0
            }
            current.add(line)
            charCount += line.length + 1
        }
        if (current.isNotEmpty()) batches.add(current)

        val result = mutableMapOf<String, String>()
        // 分批并发翻译（每组最多 3 个请求，避免拥堵）
        for (window in batches.chunked(3)) {
            val maps = supervisorScope {
                window.map { batch ->
                    async { translateBatchWithFallback(batch) }
                }.awaitAll()
            }
            maps.forEach { result.putAll(it) }
        }
        return result
    }

    private fun translateBatchWithFallback(batch: List<String>): Map<String, String> {
        if (batch.isEmpty()) return emptyMap()
        val direct = translateBatchViaGoogleGtx(batch)
        if (direct != null) return direct

        // 若批量行数未能 1:1 对齐，拆分为更小块保证外语与译文严格对应
        if (batch.size > 4) {
            val out = mutableMapOf<String, String>()
            batch.chunked(4).forEach { sub ->
                val subMap = translateBatchViaGoogleGtx(sub)
                if (subMap != null) {
                    out.putAll(subMap)
                } else {
                    sub.forEach { single ->
                        translateSingleLineWithFallback(single)?.let { out[single] = it }
                    }
                }
            }
            return out
        }

        val out = mutableMapOf<String, String>()
        batch.forEach { single ->
            translateSingleLineWithFallback(single)?.let { out[single] = it }
        }
        return out
    }

    private fun translateBatchViaGoogleGtx(batch: List<String>): Map<String, String>? {
        val joined = batch.joinToString("\n")
        val body = FormBody.Builder()
            .add("client", "gtx")
            .add("sl", "auto")
            .add("tl", "zh-CN")
            .add("dt", "t")
            .add("q", joined)
            .build()
        val req = Request.Builder()
            .url("https://translate.googleapis.com/translate_a/single")
            .header("User-Agent", DESKTOP_UA)
            .post(body)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string()?.trim().orEmpty()
                if (!raw.startsWith("[")) return@runCatching null
                val root = JSONArray(raw)
                val segments = root.optJSONArray(0) ?: return@runCatching null
                val sb = StringBuilder()
                for (i in 0 until segments.length()) {
                    val seg = segments.optJSONArray(i) ?: continue
                    val piece = seg.optString(0)
                    if (piece.isNotEmpty() && piece != "null") {
                        sb.append(piece)
                    }
                }
                val translatedLines = sb.toString()
                    .replace("\r\n", "\n")
                    .trimEnd('\n')
                    .split('\n')
                if (translatedLines.size != batch.size) return@runCatching null

                val map = HashMap<String, String>(batch.size)
                for (i in batch.indices) {
                    val src = batch[i].trim()
                    val dst = translatedLines[i].trim()
                    if (dst.isNotBlank() && !dst.equals(src, ignoreCase = true)) {
                        map[src] = dst
                    }
                }
                map
            }
        }.getOrNull()
    }

    private fun translateSingleLineWithFallback(line: String): String? {
        val gtx = translateBatchViaGoogleGtx(listOf(line))?.get(line.trim())
        if (!gtx.isNullOrBlank()) return gtx

        // 兜底 Lingva 公共翻译接口
        return runCatching {
            val encoded = URLEncoder.encode(line, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("https://lingva.ml/api/v1/auto/zh/$encoded")
                .header("User-Agent", DESKTOP_UA)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string() ?: return@runCatching null)
                json.optString("translation").trim().takeIf {
                    it.isNotBlank() && !it.equals(line.trim(), ignoreCase = true)
                }
            }
        }.getOrNull()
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
                        val parsed = LrcParser.parse(rawLrc)
                        val hasTimestamps = parsed.isNotEmpty()
                        val hasBilingual = parsed.any { !it.translation.isNullOrBlank() }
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
                                hasBilingualTranslation = hasBilingual,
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
                    val parsed = LrcParser.parse(rawLrc)
                    val hasTimestamps = parsed.isNotEmpty()
                    val hasBilingual = parsed.any { !it.translation.isNullOrBlank() }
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
                            hasBilingualTranslation = hasBilingual,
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
        val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val hasBilingual = LrcParser.parse(synced).any { !it.translation.isNullOrBlank() }
        return OnlineLyricsCandidate(
            id = obj.optLong("id", 0L),
            trackName = obj.optString("trackName", "").ifBlank { obj.optString("name", "") },
            artistName = obj.optString("artistName", ""),
            albumName = obj.optString("albumName", "").ifBlank { null },
            durationSec = obj.optDouble("duration", 0.0).toInt(),
            instrumental = obj.optBoolean("instrumental", false),
            syncedLyrics = synced,
            plainLyrics = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" },
            sourceName = "LRCLIB",
            hasBilingualTranslation = hasBilingual,
        )
    }

    // ==================== 网易云 / QQ 音乐双语歌词引擎 ====================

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
            val isNoLyric = json.optBoolean("nolyric", false) || json.optBoolean("uncollected", false)
            val rawLrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
            if (isNoLyric || LrcParser.isInstrumentalLyricText(rawLrc)) {
                return OnlineLyricsCandidate(
                    id = songId.toLongOrNull() ?: 0L,
                    trackName = title,
                    artistName = artist.ifBlank { "未知艺术家" },
                    albumName = null,
                    durationSec = 0,
                    instrumental = true,
                    syncedLyrics = null,
                    plainLyrics = null,
                    sourceName = "网易云音乐 · 纯音乐",
                    hasBilingualTranslation = false,
                )
            }
            if (rawLrc.isBlank()) return null
            val rawTrans = json.optJSONObject("tlyric")?.optString("lyric").orEmpty()

            return buildBilingualCandidate(
                id = songId.toLongOrNull() ?: 0L,
                title = title,
                artist = artist,
                rawLrc = rawLrc,
                rawTrans = rawTrans,
                instrumental = false,
                baseSourceName = "网易云歌词",
            )
        }
    }

    private fun fetchQqLyricByMid(
        songMid: String,
        title: String,
        artist: String,
    ): OnlineLyricsCandidate? {
        val req = Request.Builder()
            .url("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$songMid&format=json&nobase64=1")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val rawBody = resp.body?.string()?.trim().orEmpty()
            val jsonText = if (rawBody.startsWith("{")) {
                rawBody
            } else {
                val start = rawBody.indexOf('{')
                val end = rawBody.lastIndexOf('}')
                if (start >= 0 && end > start) rawBody.substring(start, end + 1) else return null
            }
            val json = JSONObject(jsonText)
            val rawLrc = decodeHtmlEntities(json.optString("lyric").orEmpty())
            val msg = json.optString("message").orEmpty()
            if (LrcParser.isInstrumentalLyricText(rawLrc) ||
                msg.contains("没有填词") ||
                msg.contains("纯音乐")
            ) {
                return OnlineLyricsCandidate(
                    id = songMid.hashCode().toLong().coerceAtLeast(1L),
                    trackName = title,
                    artistName = artist.ifBlank { "未知艺术家" },
                    albumName = null,
                    durationSec = 0,
                    instrumental = true,
                    syncedLyrics = null,
                    plainLyrics = null,
                    sourceName = "QQ音乐 · 纯音乐",
                    hasBilingualTranslation = false,
                )
            }
            if (rawLrc.isBlank()) return null
            val rawTrans = decodeHtmlEntities(json.optString("trans").orEmpty())
            return buildBilingualCandidate(
                id = songMid.hashCode().toLong().coerceAtLeast(1L),
                title = title,
                artist = artist,
                rawLrc = rawLrc,
                rawTrans = rawTrans,
                instrumental = false,
                baseSourceName = "QQ音乐歌词",
            )
        }
    }

    private fun buildBilingualCandidate(
        id: Long,
        title: String,
        artist: String,
        rawLrc: String,
        rawTrans: String,
        instrumental: Boolean,
        baseSourceName: String,
    ): OnlineLyricsCandidate {
        val origLines = LrcParser.parse(rawLrc)
        val transLines = LrcParser.parse(rawTrans)
        if (origLines.isNotEmpty()) {
            val merged = LrcParser.mergeOriginalAndTranslation(origLines, transLines)
            val hasBilingual = merged.any { !it.translation.isNullOrBlank() }
            return OnlineLyricsCandidate(
                id = id,
                trackName = title,
                artistName = artist.ifBlank { "未知艺术家" },
                albumName = null,
                durationSec = 0,
                instrumental = instrumental,
                syncedLyrics = LrcParser.serializeBilingualLrc(merged),
                plainLyrics = null,
                sourceName = if (hasBilingual) "$baseSourceName · 双语" else baseSourceName,
                hasBilingualTranslation = hasBilingual,
            )
        }

        // 纯文本配对回退
        val origPlain = rawLrc.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val transPlain = rawTrans.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (origPlain.isNotEmpty() && transPlain.size == origPlain.size) {
            val pairs = origPlain.indices.map { i -> origPlain[i] to transPlain[i] }
            return OnlineLyricsCandidate(
                id = id,
                trackName = title,
                artistName = artist.ifBlank { "未知艺术家" },
                albumName = null,
                durationSec = 0,
                instrumental = instrumental,
                syncedLyrics = null,
                plainLyrics = LrcParser.serializePlainBilingual(pairs),
                sourceName = "$baseSourceName · 双语",
                hasBilingualTranslation = true,
            )
        }

        return OnlineLyricsCandidate(
            id = id,
            trackName = title,
            artistName = artist.ifBlank { "未知艺术家" },
            albumName = null,
            durationSec = 0,
            instrumental = instrumental,
            syncedLyrics = null,
            plainLyrics = rawLrc,
            sourceName = baseSourceName,
            hasBilingualTranslation = false,
        )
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

    fun normalizeInstrumentalCandidate(candidate: OnlineLyricsCandidate): OnlineLyricsCandidate {
        val detected = candidate.instrumental ||
            LrcParser.isInstrumentalLyricText(candidate.syncedLyrics) ||
            LrcParser.isInstrumentalLyricText(candidate.plainLyrics)
        if (!detected) return candidate
        return candidate.copy(
            instrumental = true,
            syncedLyrics = null,
            plainLyrics = null,
            hasBilingualTranslation = false,
        )
    }

    private fun pickBestCandidate(
        candidates: List<OnlineLyricsCandidate>,
        targetTitle: String,
        targetArtist: String,
        targetDurationSec: Int,
    ): OnlineLyricsCandidate? {
        if (candidates.isEmpty()) return null
        val normTargetTitle = targetTitle.trim()
        val scored = candidates.mapNotNull { raw ->
            val c = normalizeInstrumentalCandidate(raw)
            val normCandTitle = cleanTitle(c.trackName)
            var titleMatched = false
            var score = 0.0

            if (normCandTitle.equals(normTargetTitle, ignoreCase = true)) {
                score += 220.0
                titleMatched = true
            } else if (normTargetTitle.isNotBlank() &&
                normCandTitle.isNotBlank() &&
                (normCandTitle.contains(normTargetTitle, ignoreCase = true) ||
                    normTargetTitle.contains(normCandTitle, ignoreCase = true))
            ) {
                score += 110.0
                titleMatched = true
            }

            var artistMatched = false
            if (targetArtist.isNotBlank()) {
                val primaryArtist = targetArtist.split("/", "、", ",").firstOrNull()?.trim().orEmpty()
                if (primaryArtist.isNotBlank() && c.artistName.contains(primaryArtist, ignoreCase = true)) {
                    score += 160.0
                    artistMatched = true
                }
            }

            // 防止歌名、歌手完全无关的模糊结果被命中并拉取错误歌词
            if (!titleMatched && !artistMatched) {
                return@mapNotNull null
            }

            when {
                c.instrumental -> {
                    // 精确命中纯音乐时优先保留纯音乐结论，防止被同名词的声乐翻唱抢占
                    score += if (titleMatched && (artistMatched || targetArtist.isBlank())) 1060.0 else 780.0
                }
                !c.syncedLyrics.isNullOrBlank() -> score += 1000.0
                !c.plainLyrics.isNullOrBlank() -> score += 450.0
            }

            // 歌名匹配时，优先采用自带人工双语翻译的源（网易云/QQ）
            if (!c.instrumental && c.hasBilingualTranslation && (titleMatched || targetArtist.isBlank())) {
                score += 320.0
            }

            if (targetDurationSec > 0 && c.durationSec > 0) {
                val diff = abs(targetDurationSec - c.durationSec)
                score -= diff.coerceAtMost(120) * 2.5
            }
            c to score
        }
        return scored.maxByOrNull { it.second }?.first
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
        // 保留纯音乐/伴奏标识，避免误匹配人声版歌词
        if (LrcParser.isInstrumentalTitleHint(title)) return title
        return title
            .replace(Regex("""\s*[(\[（【].*?[)\]）】]"""), "")
            .replace(Regex("""\s*-\s*(Live|Remix|Acoustic).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    fun cleanArtist(raw: String): String {
        return raw.trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        if (input.isBlank() || !input.contains('&')) return input
        return input
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#10;", "\n")
            .replace("&#13;", "")
            .replace("&#32;", " ")
            .replace("&#58;", ":")
            .replace("&nbsp;", " ")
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
