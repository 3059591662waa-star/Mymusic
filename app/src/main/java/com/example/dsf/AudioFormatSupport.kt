package com.example.dsf

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale

data class StandardAudioMetadata(
    val containerFormat: String,
    val badgeLabel: String,
    val mimeType: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val genre: String?,
    val year: String?,
    val trackNumber: Int?,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val sampleRateHz: Int,
    val channelCount: Int,
    val channelLabel: String,
    val bitsPerSample: Int,
    val bitrateBps: Int,
    val artworkBytes: ByteArray?,
    val artworkMimeType: String?,
)

object AudioFormatSupport {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "dsf", "dff",
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus",
        "wma", "alac", "ape", "aiff", "aif", "amr", "3gp",
        "mid", "midi", "webm", "mka",
    )

    val LOSSLESS_CONTAINERS: Set<String> = setOf(
        "FLAC", "WAV", "ALAC", "APE", "AIFF", "DSF", "DFF",
    )

    fun isSupportedAudioFile(displayName: String, mimeType: String?): Boolean {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in SUPPORTED_EXTENSIONS) return true
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return mime.startsWith("audio/") ||
            mime == "application/ogg" ||
            mime == "application/x-flac" ||
            mime == "application/dsf" ||
            mime == "application/x-dsf"
    }

    fun inferContainerFormat(fileName: String, mimeType: String?): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "dsf" -> "DSF"
            "dff" -> "DFF"
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "wav" -> "WAV"
            "aac" -> "AAC"
            "m4a" -> if (mimeType?.contains("alac", ignoreCase = true) == true) "ALAC" else "M4A"
            "alac" -> "ALAC"
            "ogg" -> "OGG"
            "opus" -> "OPUS"
            "wma" -> "WMA"
            "ape" -> "APE"
            "aiff", "aif" -> "AIFF"
            "amr" -> "AMR"
            "3gp" -> "3GP"
            "mid", "midi" -> "MIDI"
            "webm" -> "WEBM"
            "mka" -> "MKA"
            else -> {
                val m = mimeType.orEmpty().lowercase(Locale.US)
                when {
                    m.contains("flac") -> "FLAC"
                    m.contains("mpeg") || m.contains("mp3") -> "MP3"
                    m.contains("wav") || m.contains("x-wav") -> "WAV"
                    m.contains("alac") -> "ALAC"
                    m.contains("mp4a") || m.contains("aac") -> "AAC"
                    m.contains("opus") -> "OPUS"
                    m.contains("vorbis") || m.contains("ogg") -> "OGG"
                    m.contains("midi") -> "MIDI"
                    m.contains("webm") -> "WEBM"
                    m.contains("matroska") -> "MKA"
                    m.contains("amr") -> "AMR"
                    else -> "AUDIO"
                }
            }
        }
    }

    fun formatBadge(
        containerFormat: String,
        sampleRateHz: Int,
        bitrateBps: Int,
    ): String {
        return when (containerFormat) {
            "MIDI" -> "MIDI"
            "FLAC", "WAV", "ALAC", "APE", "AIFF" -> {
                if (sampleRateHz >= 88_200) {
                    val khz = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000}k" else String.format(Locale.US, "%.1fk", sampleRateHz / 1000.0)
                    "$containerFormat $khz"
                } else {
                    containerFormat
                }
            }
            "MP3", "AAC", "M4A", "OGG", "OPUS", "WMA" -> {
                val kbps = bitrateBps / 1000
                if (kbps in 32..1500) "$containerFormat ${kbps}k" else containerFormat
            }
            else -> containerFormat
        }
    }

    fun channelLabelForCount(channels: Int): String = when (channels) {
        1 -> "单声道"
        2 -> "立体声"
        6 -> "5.1 环绕"
        8 -> "7.1 环绕"
        else -> "${channels}声道"
    }
}

object StandardAudioInspector {

    fun inspect(
        context: Context,
        uri: Uri,
        displayName: String,
        mimeHint: String?,
    ): StandardAudioMetadata? {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var genre: String? = null
        var year: String? = null
        var trackNumber: Int? = null
        var durationMs = 0L
        var bitrateBps = 0
        var sampleRateHz = 0
        var channelCount = 0
        var bitsPerSample = 16
        var detectedMime: String? = mimeHint?.takeIf { it.isNotBlank() }
        var artworkBytes: ByteArray? = null

        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.ifBlank { null }
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.ifBlank { null }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()?.ifBlank { null }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.ifBlank { null }
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim()?.ifBlank { null }
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.trim()?.take(4)?.ifBlank { null }
            trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull()
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            detectedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() } ?: detectedMime
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
                bitsPerSample = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 16
            }
            artworkBytes = runCatching { retriever.embeddedPicture }.getOrNull()
        } catch (_: Throwable) {
            // Fall through to MediaExtractor & extension check
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        var hasExtractorAudioTrack = false
        try {
            if (uri.scheme == "file" && uri.path != null) {
                extractor.setDataSource(uri.path!!)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    hasExtractorAudioTrack = true
                    if (detectedMime.isNullOrBlank() || detectedMime == "application/octet-stream") {
                        detectedMime = mime
                    }
                    if (sampleRateHz <= 0 && fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (channelCount <= 0 && fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                    if (bitrateBps <= 0 && fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrateBps = fmt.getInteger(MediaFormat.KEY_BIT_RATE)
                    }
                    break
                }
            }
        } catch (_: Throwable) {
            // Some containers like MIDI aren't handled by MediaExtractor, handled via MediaPlayer fallback
        } finally {
            runCatching { extractor.release() }
        }

        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        val looksLikeAudio = hasExtractorAudioTrack ||
            durationMs > 0L ||
            ext in AudioFormatSupport.SUPPORTED_EXTENSIONS ||
            detectedMime.orEmpty().startsWith("audio/")
        if (!looksLikeAudio) return null

        val container = AudioFormatSupport.inferContainerFormat(displayName, detectedMime)
        val resolvedFormat = if (detectedMime?.contains("alac", ignoreCase = true) == true && container == "M4A") {
            "ALAC"
        } else {
            container
        }

        val finalSampleRate = if (sampleRateHz > 0) sampleRateHz else 44_100
        val finalChannels = if (channelCount > 0) channelCount else 2
        val fileSizeBytes = queryFileSize(context, uri)

        val badge = AudioFormatSupport.formatBadge(
            containerFormat = resolvedFormat,
            sampleRateHz = finalSampleRate,
            bitrateBps = bitrateBps,
        )

        return StandardAudioMetadata(
            containerFormat = resolvedFormat,
            badgeLabel = badge,
            mimeType = detectedMime,
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            year = year,
            trackNumber = trackNumber,
            durationMs = durationMs.coerceAtLeast(0L),
            fileSizeBytes = fileSizeBytes,
            sampleRateHz = finalSampleRate,
            channelCount = finalChannels,
            channelLabel = AudioFormatSupport.channelLabelForCount(finalChannels),
            bitsPerSample = bitsPerSample,
            bitrateBps = bitrateBps,
            artworkBytes = artworkBytes,
            artworkMimeType = detectImageMime(artworkBytes),
        )
    }

    private fun detectImageMime(bytes: ByteArray?): String? {
        if (bytes == null || bytes.size < 4) return null
        return if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) {
            "image/png"
        } else if (bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte()) {
            "image/webp"
        } else {
            "image/jpeg"
        }
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file" && uri.path != null) {
            return runCatching { File(uri.path!!).length() }.getOrDefault(0L)
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) c.getLong(idx) else 0L
                } else {
                    0L
                }
            } ?: 0L
        }.getOrDefault(0L)
    }
}
