package com.example.dsf

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

interface DsfByteSource : Closeable {
    fun size(): Long
    fun readFully(offset: Long, buffer: ByteArray, destOffset: Int = 0, length: Int = buffer.size): Int
}

class FileChannelByteSource(
    private val channel: FileChannel,
    private val closer: Closeable,
    private val knownSize: Long = channel.size(),
) : DsfByteSource {
    override fun size(): Long = knownSize

    override fun readFully(offset: Long, buffer: ByteArray, destOffset: Int, length: Int): Int {
        var totalRead = 0
        val bb = ByteBuffer.wrap(buffer, destOffset, length)
        var pos = offset
        while (totalRead < length) {
            val read = channel.read(bb, pos)
            if (read <= 0) break
            totalRead += read
            pos += read
        }
        return totalRead
    }

    override fun close() {
        closer.close()
    }
}

class RandomAccessFileByteSource(file: File) : DsfByteSource {
    private val raf = RandomAccessFile(file, "r")
    private val length = raf.length()

    override fun size(): Long = length

    override fun readFully(offset: Long, buffer: ByteArray, destOffset: Int, length: Int): Int {
        raf.seek(offset)
        var total = 0
        while (total < length) {
            val r = raf.read(buffer, destOffset + total, length - total)
            if (r < 0) break
            total += r
        }
        return total
    }

    override fun close() = raf.close()
}

class ByteArrayByteSource(private val bytes: ByteArray) : DsfByteSource {
    override fun size(): Long = bytes.size.toLong()

    override fun readFully(offset: Long, buffer: ByteArray, destOffset: Int, length: Int): Int {
        if (offset >= bytes.size) return 0
        val available = (bytes.size - offset.toInt()).coerceAtMost(length)
        System.arraycopy(bytes, offset.toInt(), buffer, destOffset, available)
        return available
    }

    override fun close() = Unit
}

class DsfParseException(message: String) : Exception(message)

object DsfParser {

    private const val DSD_CHUNK_MAGIC = "DSD "
    private const val FMT_CHUNK_MAGIC = "fmt "
    private const val DATA_CHUNK_MAGIC = "data"
    private const val MAX_ID3_SIZE = 16 * 1024 * 1024 // 16 MB safety cap

    fun parse(source: DsfByteSource): ParsedDsfFile {
        val fileLength = source.size()
        if (fileLength < 92L) {
            throw DsfParseException("File too small to be a valid DSF file ($fileLength bytes).")
        }

        // 1. Read DSD Chunk (28 bytes)
        val dsdChunk = ByteArray(28)
        if (source.readFully(0L, dsdChunk) < 28) {
            throw DsfParseException("Failed to read DSD header chunk.")
        }
        if (ascii(dsdChunk, 0, 4) != DSD_CHUNK_MAGIC) {
            throw DsfParseException("Not a valid DSF file (missing 'DSD ' magic header).")
        }
        val dsdBb = ByteBuffer.wrap(dsdChunk).order(ByteOrder.LITTLE_ENDIAN)
        val dsdChunkSize = dsdBb.getLong(4)
        val totalFileSize = dsdBb.getLong(12)
        val metadataOffset = dsdBb.getLong(20)
        if (dsdChunkSize < 28L) {
            throw DsfParseException("Invalid DSD chunk size: $dsdChunkSize")
        }

        // 2. Read fmt Chunk (at dsdChunkSize)
        val fmtHeader = ByteArray(52)
        if (source.readFully(dsdChunkSize, fmtHeader) < 52) {
            throw DsfParseException("Failed to read DSF 'fmt ' chunk.")
        }
        if (ascii(fmtHeader, 0, 4) != FMT_CHUNK_MAGIC) {
            throw DsfParseException("Missing 'fmt ' chunk in DSF file.")
        }
        val fmtBb = ByteBuffer.wrap(fmtHeader).order(ByteOrder.LITTLE_ENDIAN)
        val fmtChunkSize = fmtBb.getLong(4)
        val formatVersion = fmtBb.getInt(12)
        val formatId = fmtBb.getInt(16)
        val channelType = fmtBb.getInt(20)
        val channelCount = fmtBb.getInt(24)
        val samplingFrequencyHz = fmtBb.getInt(28)
        val bitsPerSample = fmtBb.getInt(32)
        val sampleCountPerChannel = fmtBb.getLong(36)
        val blockSizePerChannel = fmtBb.getInt(44)

        if (formatId != 0) {
            throw DsfParseException("Unsupported DSF format ID: $formatId (only raw DSD = 0 supported).")
        }
        if (channelCount !in 1..6) {
            throw DsfParseException("Unsupported channel count: $channelCount")
        }
        if (samplingFrequencyHz <= 0) {
            throw DsfParseException("Invalid sampling frequency: $samplingFrequencyHz")
        }
        if (bitsPerSample != 1 && bitsPerSample != 8) {
            throw DsfParseException("Unsupported DSD bits per sample: $bitsPerSample")
        }
        if (blockSizePerChannel <= 0) {
            throw DsfParseException("Invalid block size per channel: $blockSizePerChannel")
        }

        // 3. Read data Chunk header (12 bytes at dsdChunkSize + fmtChunkSize)
        val dataChunkStart = dsdChunkSize + fmtChunkSize
        val dataHeader = ByteArray(12)
        if (source.readFully(dataChunkStart, dataHeader) < 12) {
            throw DsfParseException("Failed to read DSF 'data' chunk.")
        }
        if (ascii(dataHeader, 0, 4) != DATA_CHUNK_MAGIC) {
            throw DsfParseException("Missing 'data' chunk in DSF file.")
        }
        val dataBb = ByteBuffer.wrap(dataHeader).order(ByteOrder.LITTLE_ENDIAN)
        val dataChunkSize = dataBb.getLong(4)
        val dataOffset = dataChunkStart + 12L
        val availableDataBytes = (fileLength - dataOffset).coerceAtLeast(0L)
        val declaredPayloadBytes = (dataChunkSize - 12L).coerceAtLeast(0L)
        val dataByteSize = if (declaredPayloadBytes in 1..availableDataBytes) {
            declaredPayloadBytes
        } else {
            availableDataBytes
        }

        val header = DsfHeaderInfo(
            fileSize = if (totalFileSize > 0) totalFileSize else fileLength,
            metadataOffset = metadataOffset,
            formatVersion = formatVersion,
            formatId = formatId,
            channelType = channelType,
            channelCount = channelCount,
            samplingFrequencyHz = samplingFrequencyHz,
            bitsPerSample = bitsPerSample,
            sampleCountPerChannel = sampleCountPerChannel,
            blockSizePerChannel = blockSizePerChannel,
            dataOffset = dataOffset,
            dataByteSize = dataByteSize,
        )

        val id3 = if (metadataOffset in 92 until fileLength) {
            parseId3(source, metadataOffset, fileLength)
        } else {
            Id3Metadata()
        }

        return ParsedDsfFile(header = header, id3 = id3)
    }

    fun parseId3(source: DsfByteSource, offset: Long, fileLength: Long): Id3Metadata {
        if (offset + 10 > fileLength) return Id3Metadata()
        val id3Header = ByteArray(10)
        if (source.readFully(offset, id3Header) < 10) return Id3Metadata()
        if (ascii(id3Header, 0, 3) != "ID3") return Id3Metadata()

        val majorVersion = id3Header[3].toInt() and 0xFF
        val flags = id3Header[5].toInt() and 0xFF
        val tagSize = syncSafeInt(id3Header, 6)
        if (tagSize <= 0 || tagSize > MAX_ID3_SIZE) return Id3Metadata()

        val hasExtendedHeader = (flags and 0x40) != 0
        val readableSize = tagSize.toLong().coerceAtMost(fileLength - (offset + 10)).toInt()
        if (readableSize <= 0) return Id3Metadata()

        val tagPayload = ByteArray(readableSize)
        val actualRead = source.readFully(offset + 10, tagPayload)
        if (actualRead <= 0) return Id3Metadata()

        var pos = 0
        if (hasExtendedHeader && actualRead >= 4) {
            val extSize = if (majorVersion >= 4) {
                syncSafeInt(tagPayload, 0)
            } else {
                bigEndianInt(tagPayload, 0) + 4
            }
            if (extSize in 4..actualRead) {
                pos = extSize
            }
        }

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var albumArtist: String? = null
        var genre: String? = null
        var year: String? = null
        var trackNumber: Int? = null
        var artworkBytes: ByteArray? = null
        var artworkMime: String? = null

        val headerSize = if (majorVersion == 2) 6 else 10
        while (pos + headerSize <= actualRead) {
            if (tagPayload[pos].toInt() == 0) break // padding reached

            val frameId: String
            val frameSize: Int
            if (majorVersion == 2) {
                frameId = ascii(tagPayload, pos, 3)
                frameSize = ((tagPayload[pos + 3].toInt() and 0xFF) shl 16) or
                    ((tagPayload[pos + 4].toInt() and 0xFF) shl 8) or
                    (tagPayload[pos + 5].toInt() and 0xFF)
            } else {
                frameId = ascii(tagPayload, pos, 4)
                frameSize = if (majorVersion >= 4) {
                    syncSafeInt(tagPayload, pos + 4)
                } else {
                    bigEndianInt(tagPayload, pos + 4)
                }
            }

            pos += headerSize
            if (frameSize <= 0 || pos + frameSize > actualRead) break

            when (frameId) {
                "TIT2", "TT2" -> title = decodeTextFrame(tagPayload, pos, frameSize).ifBlank { null }
                "TPE1", "TP1" -> artist = decodeTextFrame(tagPayload, pos, frameSize).ifBlank { null }
                "TALB", "TAL" -> album = decodeTextFrame(tagPayload, pos, frameSize).ifBlank { null }
                "TPE2", "TP2" -> albumArtist = decodeTextFrame(tagPayload, pos, frameSize).ifBlank { null }
                "TCON", "TCO" -> genre = decodeTextFrame(tagPayload, pos, frameSize).ifBlank { null }
                "TYER", "TDRC", "TYE" -> year = decodeTextFrame(tagPayload, pos, frameSize).take(4).ifBlank { null }
                "TRCK", "TRK" -> {
                    val raw = decodeTextFrame(tagPayload, pos, frameSize)
                    trackNumber = raw.substringBefore('/').trim().toIntOrNull()
                }
                "APIC" -> {
                    if (artworkBytes == null) {
                        val parsedPic = decodeApicFrame(tagPayload, pos, frameSize)
                        if (parsedPic != null) {
                            artworkMime = parsedPic.first
                            artworkBytes = parsedPic.second
                        }
                    }
                }
            }
            pos += frameSize
        }

        return Id3Metadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            year = year,
            trackNumber = trackNumber,
            id3Version = "ID3v2.$majorVersion",
            artworkBytes = artworkBytes,
            artworkMimeType = artworkMime,
        )
    }

    private fun decodeTextFrame(data: ByteArray, offset: Int, length: Int): String {
        if (length <= 1) return ""
        val encoding = data[offset].toInt() and 0xFF
        val textOffset = offset + 1
        val textLen = length - 1
        return decodeEncodedString(data, textOffset, textLen, encoding)
            .trim('\u0000', ' ', '\r', '\n')
    }

    private fun decodeEncodedString(data: ByteArray, offset: Int, length: Int, encoding: Int): String {
        if (length <= 0) return ""
        return when (encoding) {
            0 -> String(data, offset, length, StandardCharsets.ISO_8859_1)
            1 -> {
                if (length >= 2) {
                    val b0 = data[offset].toInt() and 0xFF
                    val b1 = data[offset + 1].toInt() and 0xFF
                    when {
                        b0 == 0xFF && b1 == 0xFE -> String(data, offset + 2, length - 2, StandardCharsets.UTF_16LE)
                        b0 == 0xFE && b1 == 0xFF -> String(data, offset + 2, length - 2, StandardCharsets.UTF_16BE)
                        else -> String(data, offset, length, StandardCharsets.UTF_16)
                    }
                } else {
                    ""
                }
            }
            2 -> String(data, offset, length, StandardCharsets.UTF_16BE)
            3 -> String(data, offset, length, StandardCharsets.UTF_8)
            else -> String(data, offset, length, Charset.forName("UTF-8"))
        }
    }

    private fun decodeApicFrame(data: ByteArray, offset: Int, length: Int): Pair<String, ByteArray>? {
        if (length < 4) return null
        val encoding = data[offset].toInt() and 0xFF
        var cursor = offset + 1
        val end = offset + length

        val mimeStart = cursor
        while (cursor < end && data[cursor].toInt() != 0) cursor++
        val mime = String(data, mimeStart, (cursor - mimeStart).coerceAtLeast(0), StandardCharsets.ISO_8859_1)
            .ifBlank { "image/jpeg" }
        if (cursor >= end) return null
        cursor++ // skip null terminator after mime

        if (cursor >= end) return null
        cursor++ // skip picture type byte

        // Skip description (terminated by 0x00 or 0x00 0x00 for UTF-16)
        if (encoding == 1 || encoding == 2) {
            while (cursor + 1 < end) {
                if (data[cursor].toInt() == 0 && data[cursor + 1].toInt() == 0) {
                    cursor += 2
                    break
                }
                cursor += 2
            }
        } else {
            while (cursor < end && data[cursor].toInt() != 0) cursor++
            if (cursor < end) cursor++
        }

        val imgLen = end - cursor
        if (imgLen <= 16) return null
        val imageBytes = ByteArray(imgLen)
        System.arraycopy(data, cursor, imageBytes, 0, imgLen)
        return mime to imageBytes
    }

    private fun ascii(bytes: ByteArray, offset: Int, len: Int): String =
        String(bytes, offset, len, StandardCharsets.US_ASCII)

    private fun syncSafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
