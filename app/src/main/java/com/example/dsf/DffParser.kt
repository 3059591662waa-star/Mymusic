package com.example.dsf

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Big-Endian DSDIFF (.dff) parser supporting uncompressed DSD streams, PROP chunk
 * metadata, DIIN artist/title fallback, and embedded ID3v2 tags.
 */
object DffParser {

    fun parse(source: DsfByteSource): ParsedDsfFile {
        val fileLength = source.size()
        if (fileLength < 48L) {
            throw DsfParseException("文件过小，无法作为有效的 DFF (DSDIFF) 音频读取。")
        }

        val formHeader = ByteArray(16)
        if (source.readFully(0L, formHeader) < 16) {
            throw DsfParseException("无法读取 DFF 文件头。")
        }
        if (ascii(formHeader, 0, 4) != "FRM8" || ascii(formHeader, 12, 4) != "DSD ") {
            throw DsfParseException("不是有效的 DSDIFF (.dff) 容器格式。")
        }

        val formSize = ByteBuffer.wrap(formHeader, 4, 8).order(ByteOrder.BIG_ENDIAN).getLong()
        val formEnd = (12L + formSize).coerceAtMost(fileLength)

        var samplingFrequencyHz = 0
        var channelCount = 0
        var compressionId = "DSD "
        var dataOffset = 0L
        var dataByteSize = 0L
        var id3 = Id3Metadata()
        var diinTitle: String? = null
        var diinArtist: String? = null

        var cursor = 16L
        val chunkHeader = ByteArray(12)
        while (cursor + 12L <= formEnd) {
            if (source.readFully(cursor, chunkHeader) < 12) break
            val chunkId = ascii(chunkHeader, 0, 4)
            val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 8).order(ByteOrder.BIG_ENDIAN).getLong()
            if (chunkSize < 0L) break
            val payloadStart = cursor + 12L
            val payloadEnd = (payloadStart + chunkSize).coerceAtMost(fileLength)

            when (chunkId) {
                "PROP" -> {
                    val propBytesLen = chunkSize.coerceAtMost(64 * 1024L).toInt()
                    if (propBytesLen >= 4) {
                        val propBuf = ByteArray(propBytesLen)
                        val read = source.readFully(payloadStart, propBuf)
                        if (read >= 4 && ascii(propBuf, 0, 4) == "SND ") {
                            var p = 4
                            while (p + 12 <= read) {
                                val subId = ascii(propBuf, p, 4)
                                val subSize = ByteBuffer.wrap(propBuf, p + 4, 8)
                                    .order(ByteOrder.BIG_ENDIAN).getLong().toInt()
                                val subPayload = p + 12
                                if (subSize < 0 || subPayload + subSize > read) break
                                when (subId) {
                                    "FS  " -> if (subSize >= 4) {
                                        samplingFrequencyHz = ByteBuffer.wrap(propBuf, subPayload, 4)
                                            .order(ByteOrder.BIG_ENDIAN).getInt()
                                    }
                                    "CHNL" -> if (subSize >= 2) {
                                        channelCount = ByteBuffer.wrap(propBuf, subPayload, 2)
                                            .order(ByteOrder.BIG_ENDIAN).getShort().toInt() and 0xFFFF
                                    }
                                    "CMPR" -> if (subSize >= 4) {
                                        compressionId = ascii(propBuf, subPayload, 4)
                                    }
                                }
                                val paddedSub = subSize + (subSize and 1)
                                p = subPayload + paddedSub
                            }
                        }
                    }
                }

                "DSD " -> {
                    dataOffset = payloadStart
                    dataByteSize = (payloadEnd - payloadStart).coerceAtLeast(0L)
                }

                "DST " -> {
                    throw DsfParseException("暂不支持 DST 无损压缩的 DFF 文件，请使用未压缩 DFF/DSF。")
                }

                "ID3 " -> {
                    id3 = DsfParser.parseId3(source, payloadStart, payloadEnd)
                }

                "DIIN" -> {
                    if (chunkSize in 12L..65536L) {
                        val diinBuf = ByteArray(chunkSize.toInt())
                        val read = source.readFully(payloadStart, diinBuf)
                        var p = 0
                        while (p + 12 <= read) {
                            val subId = ascii(diinBuf, p, 4)
                            val subSize = ByteBuffer.wrap(diinBuf, p + 4, 8)
                                .order(ByteOrder.BIG_ENDIAN).getLong().toInt()
                            val subPayload = p + 12
                            if (subSize < 0 || subPayload + subSize > read) break
                            if (subId == "DITI" && subSize > 4) {
                                val count = ByteBuffer.wrap(diinBuf, subPayload, 4)
                                    .order(ByteOrder.BIG_ENDIAN).getInt().coerceIn(0, subSize - 4)
                                diinTitle = String(diinBuf, subPayload + 4, count, StandardCharsets.UTF_8)
                                    .trim('\u0000', ' ')
                                    .ifBlank { null }
                            } else if (subId == "DIAR" && subSize > 4) {
                                val count = ByteBuffer.wrap(diinBuf, subPayload, 4)
                                    .order(ByteOrder.BIG_ENDIAN).getInt().coerceIn(0, subSize - 4)
                                diinArtist = String(diinBuf, subPayload + 4, count, StandardCharsets.UTF_8)
                                    .trim('\u0000', ' ')
                                    .ifBlank { null }
                            }
                            p = subPayload + subSize + (subSize and 1)
                        }
                    }
                }
            }

            val paddedSize = chunkSize + (chunkSize and 1L)
            cursor = payloadStart + paddedSize
        }

        if (compressionId != "DSD ") {
            throw DsfParseException("不支持的 DFF 压缩编码: $compressionId")
        }
        if (channelCount !in 1..6) {
            throw DsfParseException("不支持的 DFF 声道数: $channelCount")
        }
        if (samplingFrequencyHz <= 0) {
            throw DsfParseException("无效的 DFF 采样率: $samplingFrequencyHz")
        }
        if (dataOffset <= 0L || dataByteSize <= 0L) {
            throw DsfParseException("DFF 文件缺少有效的 DSD 音频数据块。")
        }

        val sampleCountPerChannel = (dataByteSize / channelCount.toLong()) * 8L
        val mergedId3 = if (id3.title.isNullOrBlank() && id3.artist.isNullOrBlank() && (diinTitle != null || diinArtist != null)) {
            id3.copy(title = diinTitle, artist = diinArtist)
        } else {
            id3
        }

        val header = DsfHeaderInfo(
            fileSize = fileLength,
            metadataOffset = 0L,
            formatVersion = 1,
            formatId = 0,
            channelType = if (channelCount == 1) 1 else 2,
            channelCount = channelCount,
            samplingFrequencyHz = samplingFrequencyHz,
            bitsPerSample = 8, // DFF uses 8-bit MSB-first byte-interleaved DSD stream
            sampleCountPerChannel = sampleCountPerChannel,
            blockSizePerChannel = 1,
            dataOffset = dataOffset,
            dataByteSize = dataByteSize,
        )
        return ParsedDsfFile(header = header, id3 = mergedId3)
    }

    private fun ascii(bytes: ByteArray, offset: Int, len: Int): String =
        String(bytes, offset, len, StandardCharsets.US_ASCII)
}
