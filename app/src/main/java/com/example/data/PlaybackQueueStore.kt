package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PersistedPlaybackQueue(
    val tracks: List<DsfTrackEntity>,
    val currentIndex: Int,
    val positionMs: Long,
)

/**
 * Persists the active playback queue across process death / app swipe-away.
 * Sanitizes transient stream / DRM URLs for remote tracks so cold-start always
 * rebuilds fresh playback sessions (especially Apple Music WebView DRM).
 */
class PlaybackQueueStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(queue: List<DsfTrackEntity>, currentIndex: Int, positionMs: Long) {
        if (queue.isEmpty()) {
            clear()
            return
        }
        val clampedIdx = currentIndex.coerceIn(0, queue.lastIndex)
        val payload = encodeQueue(
            PersistedPlaybackQueue(
                tracks = queue.map { sanitizeTrackForPersistence(it) },
                currentIndex = clampedIdx,
                positionMs = positionMs.coerceAtLeast(0L),
            ),
        )
        prefs.edit().putString(KEY_QUEUE_JSON, payload).apply()
    }

    fun load(): PersistedPlaybackQueue? {
        val raw = prefs.getString(KEY_QUEUE_JSON, null) ?: return null
        return decodeQueue(raw)
    }

    fun clear() {
        prefs.edit().remove(KEY_QUEUE_JSON).apply()
    }

    companion object {
        private const val PREFS_NAME = "playback_queue_store"
        private const val KEY_QUEUE_JSON = "persisted_queue_v1"

        internal fun sanitizeTrackForPersistence(track: DsfTrackEntity): DsfTrackEntity {
            val platformName = track.platformSource
            val trackId = track.platformTrackId
            if (!platformName.isNullOrBlank() && !trackId.isNullOrBlank()) {
                val uri = track.uriString
                val isLocalFile = uri.startsWith("file://") || uri.startsWith("content://")
                if (!isLocalFile) {
                    val isApple = platformName == MusicPlatform.APPLE_MUSIC.name
                    val isTransientHttp = uri.startsWith("http://") || uri.startsWith("https://") ||
                        uri.startsWith("applemusic-drm://")
                    if (isApple || isTransientHttp) {
                        val schemePlatform = if (isApple) "apple" else platformName.lowercase()
                        return track.copy(uriString = "platform://$schemePlatform/$trackId")
                    }
                }
            }
            return track
        }

        internal fun encodeQueue(state: PersistedPlaybackQueue): String {
            val arr = JSONArray()
            for (t in state.tracks) {
                arr.put(
                    JSONObject().apply {
                        put("uriString", t.uriString)
                        put("fileName", t.fileName)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("album", t.album)
                        put("genre", t.genre ?: "")
                        put("year", t.year ?: "")
                        put("trackNumber", t.trackNumber ?: -1)
                        put("durationMs", t.durationMs)
                        put("fileSizeBytes", t.fileSizeBytes)
                        put("dsdRateLabel", t.dsdRateLabel)
                        put("samplingFrequencyHz", t.samplingFrequencyHz)
                        put("channelCount", t.channelCount)
                        put("channelLabel", t.channelLabel)
                        put("bitsPerSample", t.bitsPerSample)
                        put("blockSizePerChannel", t.blockSizePerChannel)
                        put("sampleCountPerChannel", t.sampleCountPerChannel)
                        put("dataOffset", t.dataOffset)
                        put("dataByteSize", t.dataByteSize)
                        put("id3Version", t.id3Version ?: "")
                        put("artworkPath", t.artworkPath ?: "")
                        put("isFavorite", t.isFavorite)
                        put("addedAtMs", t.addedAtMs)
                        put("isDsd", t.isDsd)
                        put("containerFormat", t.containerFormat)
                        put("mimeType", t.mimeType ?: "")
                        put("bitrateBps", t.bitrateBps)
                        put("platformSource", t.platformSource ?: "")
                        put("platformTrackId", t.platformTrackId ?: "")
                        put("platformExtraId", t.platformExtraId ?: "")
                    },
                )
            }
            return JSONObject().apply {
                put("currentIndex", state.currentIndex)
                put("positionMs", state.positionMs.coerceAtLeast(0L))
                put("tracks", arr)
            }.toString()
        }

        internal fun decodeQueue(raw: String): PersistedPlaybackQueue? {
            if (raw.isBlank()) return null
            return runCatching {
                val root = JSONObject(raw)
                val arr = root.optJSONArray("tracks") ?: return null
                val tracks = mutableListOf<DsfTrackEntity>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val uri = o.optString("uriString").ifBlank { continue }
                    val entity = DsfTrackEntity(
                        uriString = uri,
                        fileName = o.optString("fileName"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        genre = o.optString("genre").ifBlank { null },
                        year = o.optString("year").ifBlank { null },
                        trackNumber = o.optInt("trackNumber", -1).takeIf { it >= 0 },
                        durationMs = o.optLong("durationMs", 0L),
                        fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                        dsdRateLabel = o.optString("dsdRateLabel"),
                        samplingFrequencyHz = o.optInt("samplingFrequencyHz", 0),
                        channelCount = o.optInt("channelCount", 2),
                        channelLabel = o.optString("channelLabel"),
                        bitsPerSample = o.optInt("bitsPerSample", 16),
                        blockSizePerChannel = o.optInt("blockSizePerChannel", 0),
                        sampleCountPerChannel = o.optLong("sampleCountPerChannel", 0L),
                        dataOffset = o.optLong("dataOffset", 0L),
                        dataByteSize = o.optLong("dataByteSize", 0L),
                        id3Version = o.optString("id3Version").ifBlank { null },
                        artworkPath = o.optString("artworkPath").ifBlank { null },
                        isFavorite = o.optBoolean("isFavorite", false),
                        addedAtMs = o.optLong("addedAtMs", 0L),
                        isDsd = o.optBoolean("isDsd", false),
                        containerFormat = o.optString("containerFormat", "MP3"),
                        mimeType = o.optString("mimeType").ifBlank { null },
                        bitrateBps = o.optInt("bitrateBps", 0),
                        platformSource = o.optString("platformSource").ifBlank { null },
                        platformTrackId = o.optString("platformTrackId").ifBlank { null },
                        platformExtraId = o.optString("platformExtraId").ifBlank { null },
                    )
                    tracks.add(sanitizeTrackForPersistence(entity))
                }
                if (tracks.isEmpty()) return null
                val idx = root.optInt("currentIndex", 0).coerceIn(0, tracks.lastIndex)
                val pos = root.optLong("positionMs", 0L).coerceAtLeast(0L)
                PersistedPlaybackQueue(
                    tracks = tracks,
                    currentIndex = idx,
                    positionMs = pos,
                )
            }.getOrNull()
        }
    }
}
