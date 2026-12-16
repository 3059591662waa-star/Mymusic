package com.example.dsf

data class DsfHeaderInfo(
    val fileSize: Long,
    val metadataOffset: Long,
    val formatVersion: Int,
    val formatId: Int,
    val channelType: Int,
    val channelCount: Int,
    val samplingFrequencyHz: Int,
    val bitsPerSample: Int,
    val sampleCountPerChannel: Long,
    val blockSizePerChannel: Int,
    val dataOffset: Long,
    val dataByteSize: Long,
) {
    val durationMs: Long
        get() = if (samplingFrequencyHz > 0) {
            (sampleCountPerChannel * 1000L) / samplingFrequencyHz
        } else {
            0L
        }

    val isLsbFirst: Boolean
        get() = bitsPerSample == 1

    val dsdRateLabel: String
        get() = when (samplingFrequencyHz) {
            2_822_400, 3_072_000 -> "DSD64"
            5_644_800, 6_144_000 -> "DSD128"
            11_289_600, 12_288_000 -> "DSD256"
            22_579_200, 24_576_000 -> "DSD512"
            45_158_400, 49_152_000 -> "DSD1024"
            else -> "DSD"
        }

    val samplingFrequencyMhzLabel: String
        get() = String.format(java.util.Locale.US, "%.4f MHz", samplingFrequencyHz / 1_000_000.0)

    val channelLabel: String
        get() = when (channelType) {
            1 -> "单声道"
            2 -> "立体声"
            3 -> "3.0 声道"
            4 -> "四声道"
            5 -> "4.0 声道"
            6 -> "5.0 环绕"
            7 -> "5.1 环绕"
            else -> "${channelCount}声道"
        }

    val bitOrderLabel: String
        get() = if (isLsbFirst) "1-bit LSB 优先" else "8-bit MSB 优先"
}

data class Id3Metadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val trackNumber: Int? = null,
    val id3Version: String? = null,
    val artworkBytes: ByteArray? = null,
    val artworkMimeType: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Id3Metadata) return false
        return title == other.title &&
            artist == other.artist &&
            album == other.album &&
            albumArtist == other.albumArtist &&
            genre == other.genre &&
            year == other.year &&
            trackNumber == other.trackNumber &&
            id3Version == other.id3Version &&
            artworkMimeType == other.artworkMimeType &&
            artworkBytes.contentEquals(other.artworkBytes)
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (albumArtist?.hashCode() ?: 0)
        result = 31 * result + (genre?.hashCode() ?: 0)
        result = 31 * result + (year?.hashCode() ?: 0)
        result = 31 * result + (trackNumber ?: 0)
        result = 31 * result + (id3Version?.hashCode() ?: 0)
        result = 31 * result + (artworkMimeType?.hashCode() ?: 0)
        result = 31 * result + (artworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class ParsedDsfFile(
    val header: DsfHeaderInfo,
    val id3: Id3Metadata,
)
