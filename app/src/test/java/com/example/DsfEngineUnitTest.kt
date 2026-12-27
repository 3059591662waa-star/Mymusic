package com.example

import com.example.data.LrcParser
import com.example.dsf.DsdToPcmConverter
import com.example.dsf.DspSettings
import com.example.dsf.DsfParser
import com.example.dsf.FirWindowType
import com.example.dsf.RandomAccessFileByteSource
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsfEngineUnitTest {

    private fun writeSyntheticDsf64File(
        outputFile: File,
        durationSeconds: Int,
        title: String,
        artist: String,
        album: String,
    ) {
        val sampleRate = 2_822_400
        val channels = 2
        val blockSize = 4096
        val sampleCountPerChannel = sampleRate.toLong() * durationSeconds
        val totalBytesPerChannel = ((sampleCountPerChannel / 8L + blockSize - 1) / blockSize) * blockSize
        val blockCount = (totalBytesPerChannel / blockSize).toInt()
        val dataPayloadSize = totalBytesPerChannel * channels
        val dataChunkSize = 12L + dataPayloadSize
        val metadataOffset = 28L + 52L + dataChunkSize

        fun makeTextFrame(id: String, text: String): ByteArray {
            val utf8 = text.toByteArray(StandardCharsets.UTF_8)
            val bodySize = 1 + utf8.size
            val bb = ByteBuffer.allocate(10 + bodySize).order(ByteOrder.BIG_ENDIAN)
            bb.put(id.toByteArray(StandardCharsets.US_ASCII))
            bb.putInt(bodySize)
            bb.putShort(0)
            bb.put(3.toByte()) // UTF-8
            bb.put(utf8)
            return bb.array()
        }

        val framesOut = ByteArrayOutputStream().apply {
            write(makeTextFrame("TIT2", title))
            write(makeTextFrame("TPE1", artist))
            write(makeTextFrame("TALB", album))
        }.toByteArray()
        val tagSize = framesOut.size
        val id3Tag = ByteArray(10 + tagSize)
        System.arraycopy("ID3".toByteArray(StandardCharsets.US_ASCII), 0, id3Tag, 0, 3)
        id3Tag[3] = 3 // ID3v2.3
        id3Tag[4] = 0
        id3Tag[5] = 0
        id3Tag[6] = ((tagSize shr 21) and 0x7F).toByte()
        id3Tag[7] = ((tagSize shr 14) and 0x7F).toByte()
        id3Tag[8] = ((tagSize shr 7) and 0x7F).toByte()
        id3Tag[9] = (tagSize and 0x7F).toByte()
        System.arraycopy(framesOut, 0, id3Tag, 10, tagSize)

        val totalFileSize = metadataOffset + id3Tag.size

        outputFile.outputStream().buffered().use { out ->
            val dsdHeader = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("DSD ".toByteArray(StandardCharsets.US_ASCII))
                putLong(28L)
                putLong(totalFileSize)
                putLong(metadataOffset)
            }
            out.write(dsdHeader.array())

            val fmtHeader = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("fmt ".toByteArray(StandardCharsets.US_ASCII))
                putLong(52L)
                putInt(1)
                putInt(0)
                putInt(2)
                putInt(channels)
                putInt(sampleRate)
                putInt(1)
                putLong(sampleCountPerChannel)
                putInt(blockSize)
                putInt(0)
            }
            out.write(fmtHeader.array())

            val dataHeader = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("data".toByteArray(StandardCharsets.US_ASCII))
                putLong(dataChunkSize)
            }
            out.write(dataHeader.array())

            var errL = 0.0
            var errR = 0.0
            val bufL = ByteArray(blockSize)
            val bufR = ByteArray(blockSize)
            var bitIdx = 0L
            for (b in 0 until blockCount) {
                for (i in 0 until blockSize) {
                    var byteL = 0
                    var byteR = 0
                    for (bit in 0 until 8) {
                        val t = bitIdx.toDouble() / sampleRate.toDouble()
                        val targetL = 0.35 * sin(2.0 * PI * 440.0 * t)
                        val targetR = 0.35 * sin(2.0 * PI * 554.37 * t)
                        val outL = if (targetL - errL >= 0.0) 1.0 else -1.0
                        val outR = if (targetR - errR >= 0.0) 1.0 else -1.0
                        errL += (outL - targetL) * 0.5
                        errR += (outR - targetR) * 0.5
                        if (outL > 0) byteL = byteL or (1 shl bit)
                        if (outR > 0) byteR = byteR or (1 shl bit)
                        bitIdx++
                    }
                    bufL[i] = byteL.toByte()
                    bufR[i] = byteR.toByte()
                }
                out.write(bufL)
                out.write(bufR)
            }
            out.write(id3Tag)
        }
    }

    @Test
    fun dsfGenerationParseAndAllFirWindowsDecodeCleanly() {
        val tempFile = File.createTempFile("puredsf_test_", ".dsf")
        try {
            writeSyntheticDsf64File(
                outputFile = tempFile,
                durationSeconds = 2,
                title = "Unit Test DSD64",
                artist = "Test Artist",
                album = "Test Album",
            )

            RandomAccessFileByteSource(tempFile).use { source ->
                val parsed = DsfParser.parse(source)
                assertEquals("DSD64", parsed.header.dsdRateLabel)
                assertEquals(2_822_400, parsed.header.samplingFrequencyHz)
                assertEquals(2, parsed.header.channelCount)
                assertEquals(1, parsed.header.bitsPerSample)
                assertEquals(4096, parsed.header.blockSizePerChannel)
                assertEquals(2000L, parsed.header.durationMs)
                assertEquals("Unit Test DSD64", parsed.id3.title)
                assertEquals("Test Artist", parsed.id3.artist)
                assertEquals("Test Album", parsed.id3.album)

                val blockSize = parsed.header.blockSizePerChannel
                val raw = ByteArray(blockSize * 2)
                val read = source.readFully(parsed.header.dataOffset + 10L * blockSize * 2, raw)
                assertEquals(blockSize * 2, read)

                val ch0 = raw.copyOfRange(0, blockSize)
                val ch1 = raw.copyOfRange(blockSize, blockSize * 2)

                for (window in FirWindowType.entries) {
                    val converter = DsdToPcmConverter(
                        dsdSampleRateHz = parsed.header.samplingFrequencyHz,
                        channelCount = parsed.header.channelCount,
                        isLsbFirst = parsed.header.isLsbFirst,
                        targetRateSetting = TargetSampleRateSetting.PCM_88_2,
                        lpfCutoffHz = 30_000,
                        firWindowType = window,
                        sacdGainBoost6Db = true,
                        softLimiterEnabled = true,
                    )
                    assertEquals(88_200, converter.outputSampleRateHz)

                    val outPcm = FloatArray((blockSize / converter.bytesPerStep) * 2)
                    val count = converter.convertInterleavedBlock(
                        channelBlocks = arrayOf(ch0, ch1),
                        validBytesPerChannel = blockSize,
                        outPcm = outPcm,
                        preampGainDb = 1.5f,
                    )
                    assertTrue(count > 0)

                    var sumSq = 0.0
                    for (i in 0 until count) {
                        val sample = outPcm[i]
                        assertFalse("PCM sample must not be NaN ($window)", sample.isNaN())
                        assertTrue("PCM sample out of range ($window): $sample", sample in -1.0f..1.0f)
                        sumSq += sample * sample
                    }
                    val rms = sqrt(sumSq / count)
                    assertTrue("Expected audible PCM RMS > 0.02 for $window, got $rms", rms > 0.02)

                    // Test stereo crossfeed + balance + 16-bit TPDF quantization
                    converter.applyStereoPostProcessing(
                        stereoBuffer = outPcm,
                        floatCount = count,
                        outputChannels = 2,
                        stereoMode = StereoOutputMode.HEADPHONE_CROSSFEED,
                        channelBalance = -0.25f,
                    )
                    val pcm16 = ShortArray(count)
                    converter.quantizeTo16BitTpdf(outPcm, count, pcm16)
                    assertTrue(pcm16.any { it.toInt() != 0 })
                }
            }
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun lrcParserParsesSyncedTimestampsAndFindsActiveLine() {
        val sampleLrc = """
            [ti:Test Song]
            [00:05.50] First lyric line
            [00:12.25][00:45.00] Chorus line
            [00:20.00] Final line
        """.trimIndent()

        val lines = LrcParser.parse(sampleLrc)
        assertEquals(4, lines.size)
        assertEquals(5_500L, lines[0].timeMs)
        assertEquals("First lyric line", lines[0].text)
        assertEquals(12_250L, lines[1].timeMs)
        assertEquals(45_000L, lines[3].timeMs)

        assertEquals(-1, LrcParser.findActiveLineIndex(lines, 1_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 6_000L))
        assertEquals(1, LrcParser.findActiveLineIndex(lines, 15_000L))
        assertEquals(3, LrcParser.findActiveLineIndex(lines, 50_000L))
    }

    @Test
    fun dffParserParsesBigEndianDsdiffContainerCorrectly() {
        val out = java.io.ByteArrayOutputStream()
        val dos = java.io.DataOutputStream(out)

        // Build PROP chunk payload: "SND " + "FS  " + "CHNL" + "CMPR"
        val propOut = java.io.ByteArrayOutputStream()
        val propDos = java.io.DataOutputStream(propOut)
        propDos.writeBytes("SND ")
        propDos.writeBytes("FS  ")
        propDos.writeLong(4L)
        propDos.writeInt(2_822_400)
        propDos.writeBytes("CHNL")
        propDos.writeLong(10L)
        propDos.writeShort(2)
        propDos.writeBytes("SLFTSRGT")
        propDos.writeBytes("CMPR")
        propDos.writeLong(4L)
        propDos.writeBytes("DSD ")
        val propBytes = propOut.toByteArray()

        // Build DIIN chunk payload with DITI ("Test DFF") & DIAR ("Anan")
        val diinOut = java.io.ByteArrayOutputStream()
        val diinDos = java.io.DataOutputStream(diinOut)
        val titleBytes = "Test DFF".toByteArray()
        diinDos.writeBytes("DITI")
        diinDos.writeLong((4 + titleBytes.size).toLong())
        diinDos.writeInt(titleBytes.size)
        diinDos.write(titleBytes)
        val artistBytes = "Anan".toByteArray()
        diinDos.writeBytes("DIAR")
        diinDos.writeLong((4 + artistBytes.size).toLong())
        diinDos.writeInt(artistBytes.size)
        diinDos.write(artistBytes)
        val diinBytes = diinOut.toByteArray()

        val dsdPayload = ByteArray(1024) { 0x69.toByte() }
        val formBodySize = 4L +
            (12L + propBytes.size) +
            (12L + diinBytes.size) +
            (12L + dsdPayload.size)

        dos.writeBytes("FRM8")
        dos.writeLong(formBodySize)
        dos.writeBytes("DSD ")

        dos.writeBytes("PROP")
        dos.writeLong(propBytes.size.toLong())
        dos.write(propBytes)

        dos.writeBytes("DIIN")
        dos.writeLong(diinBytes.size.toLong())
        dos.write(diinBytes)

        dos.writeBytes("DSD ")
        dos.writeLong(dsdPayload.size.toLong())
        dos.write(dsdPayload)

        val parsed = com.example.dsf.DffParser.parse(com.example.dsf.ByteArrayByteSource(out.toByteArray()))
        assertEquals("DSD64", parsed.header.dsdRateLabel)
        assertEquals(2_822_400, parsed.header.samplingFrequencyHz)
        assertEquals(2, parsed.header.channelCount)
        assertEquals(8, parsed.header.bitsPerSample)
        assertEquals(1024L, parsed.header.dataByteSize)
        assertEquals("Test DFF", parsed.id3.title)
        assertEquals("Anan", parsed.id3.artist)
    }

    @Test
    fun audioFormatSupportRecognizesCommonFormatsAndPostProcessorWorks() {
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("song.mp3", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("master.flac", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.wav", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.m4a", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.ogg", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.opus", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.dff", null))
        assertTrue(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("track.mid", null))
        assertFalse(com.example.dsf.AudioFormatSupport.isSupportedAudioFile("photo.jpg", "image/jpeg"))

        assertEquals("FLAC 96k", com.example.dsf.AudioFormatSupport.formatBadge("FLAC", 96_000, 0))
        assertEquals("MP3 320k", com.example.dsf.AudioFormatSupport.formatBadge("MP3", 44_100, 320_000))

        val proc = com.example.dsf.PcmPostProcessor(48_000)
        val buf = floatArrayOf(0.5f, -0.5f, 0.8f, -0.8f)
        proc.applyGainAndLimiter(buf, buf.size, preampGainDb = 3.0f, softLimiterEnabled = true)
        proc.applyStereoPostProcessing(buf, buf.size, 2, StereoOutputMode.HEADPHONE_CROSSFEED, 0f)
        val out16 = ShortArray(4)
        proc.quantizeTo16BitTpdf(buf, buf.size, out16)
        assertTrue(out16.any { it.toInt() != 0 })
    }

    @Test
    fun streamingPlatformModelsAndFavoriteMappingWorkCorrectly() {
        val platforms = com.example.data.MusicPlatform.entries
        assertEquals(5, platforms.size)
        assertTrue(platforms.any { it.displayName == "网易云音乐" })
        assertTrue(platforms.any { it.displayName == "Apple Music" })
        assertTrue(platforms.any { it.displayName == "QQ音乐" })
        assertTrue(platforms.any { it.displayName == "酷狗音乐" })
        assertTrue(platforms.any { it.displayName == "汽水音乐" })
        assertFalse(platforms.any { it.name.equals("SPOTIFY", ignoreCase = true) })

        val item = com.example.data.OnlineTrackItem(
            id = "123456",
            platform = com.example.data.MusicPlatform.NETEASE,
            title = "道别是一件难事",
            artist = "上海彩虹室内合唱团",
            album = "星河旅馆",
            coverUrl = "https://example.com/cover.jpg",
            durationMs = 215_000L,
            streamUrl = "https://example.com/song.mp3",
            platformUri = "platform://netease/123456",
            tagLabel = "网易云",
            extraId = "ex1",
        )
        val playable = item.toPlayableTrackEntity()
        assertEquals("NETEASE", playable.platformSource)
        assertEquals("123456", playable.platformTrackId)
        assertEquals("ex1", playable.platformExtraId)
        assertEquals("https://example.com/song.mp3", playable.uriString)
        assertEquals(0, playable.bitrateBps)
        assertFalse(playable.isDsd)

        val fav = com.example.data.PlatformFavoriteEntity(
            idKey = "NETEASE:123456",
            platformName = "NETEASE",
            trackId = "123456",
            title = item.title,
            artist = item.artist,
            album = item.album,
            coverUrl = item.coverUrl,
            durationMs = item.durationMs,
            streamUrl = item.streamUrl,
            extraId = "ex1",
            tagLabel = "网易云",
        )
        val restored = fav.toOnlineTrackItem()
        assertEquals(com.example.data.MusicPlatform.NETEASE, restored.platform)
        assertEquals("123456", restored.id)
        assertEquals("ex1", restored.extraId)

        assertTrue(com.example.data.MusicPlatform.QQ_MUSIC.loginUrl.contains("y.qq.com"))
        assertTrue(com.example.data.MusicPlatform.KUGOU.loginUrl.contains("www.kugou.com"))

        val defaultDsp = DspSettings()
        assertFalse(defaultDsp.softLimiterEnabled)
        assertTrue(defaultDsp.antiStutterBufferEnabled)
        assertTrue(defaultDsp.backgroundThreadBoost)
        assertFalse(defaultDsp.usbExclusiveMode)
        assertEquals(com.example.dsf.AudioFocusMode.NONE, defaultDsp.audioFocusMode)

        val defaultEq = com.example.dsf.EocoEqSettings()
        assertTrue(defaultEq.enabled)
        assertEquals(com.example.dsf.EocoEqPreset.EOCO_HARMAN, defaultEq.preset)
        assertEquals(10, defaultEq.bandGainsDb.size)
        assertTrue(com.example.dsf.PlaybackQualityPreference.entries.size >= 4)

        val chart = com.example.data.ChartGridItem(
            id = "toplist_60198",
            title = "美国Billboard榜",
            subtitle = "每周五更新",
            coverUrl = "https://example.com/billboard.jpg",
            badge = "Billboard",
            playlistId = "60198",
        )
        assertEquals("60198", chart.playlistId)

        val quickPlaylist = com.example.data.PlatformQuickPlaylist(
            id = "3778678",
            title = "网易云热歌榜",
            subtitle = "全网热门",
            coverUrl = null,
            trackCount = 50,
            platform = com.example.data.MusicPlatform.NETEASE,
            tracks = listOf(item),
        )
        assertEquals(1, quickPlaylist.tracks.size)

        val discoverState = com.example.data.SearchDiscoverState(
            isLoading = false,
            globalCharts = listOf(chart),
            platformCharts = listOf(quickPlaylist),
        )
        assertEquals(1, discoverState.platformCharts.size)
        assertEquals("网易云热歌榜", discoverState.platformCharts.first().title)
    }

    @Test
    fun platformStreamQualityParserMapsAuthenticPlatformFormats() {
        val (neMasterLabel, neMasterCodec) = com.example.data.PlatformStreamQualityParser.parseNetease(
            bitrateBps = 1_850_000,
            fileType = "flac",
            level = "jymaster",
        )
        assertTrue(neMasterLabel.contains("超清母带"))
        assertEquals("FLAC", neMasterCodec)

        val (neExhighLabel, neExhighCodec) = com.example.data.PlatformStreamQualityParser.parseNetease(
            bitrateBps = 320_000,
            fileType = "mp3",
            level = "exhigh",
        )
        assertTrue(neExhighLabel.contains("320kbps"))
        assertEquals("MP3", neExhighCodec)

        val (qqFlacLabel, qqFlacCodec, qqFlacBps) =
            com.example.data.PlatformStreamQualityParser.parseQqPurl("F0000012345.flac?guid=1")
        assertTrue(qqFlacLabel.contains("SQ 无损 FLAC"))
        assertEquals("FLAC", qqFlacCodec)
        assertEquals(0, qqFlacBps)

        val (qq320Label, qq320Codec, qq320Bps) =
            com.example.data.PlatformStreamQualityParser.parseQqPurl("M8000012345.mp3")
        assertTrue(qq320Label.contains("320kbps"))
        assertEquals("MP3", qq320Codec)
        assertEquals(320_000, qq320Bps)

        val (qq128Label, qq128Codec, qq128Bps) =
            com.example.data.PlatformStreamQualityParser.parseQqPurl("M5000012345.mp3")
        assertTrue(qq128Label.contains("128kbps"))
        assertEquals("MP3", qq128Codec)
        assertEquals(128_000, qq128Bps)

        val (qqM4aLabel, qqM4aCodec, _) =
            com.example.data.PlatformStreamQualityParser.parseQqPurl("C4000012345.m4a")
        assertTrue(qqM4aLabel.contains("M4A"))
        assertEquals("M4A", qqM4aCodec)

        val (kgFlacLabel, kgFlacCodec) =
            com.example.data.PlatformStreamQualityParser.parseKugou(bitrateKbps = 960, extName = "flac")
        assertTrue(kgFlacLabel.contains("SQ 无损 FLAC"))
        assertEquals("FLAC", kgFlacCodec)

        val customPlaylist = com.example.data.UserCustomPlaylist(
            id = "custom_1",
            title = "深夜收藏",
            description = "测试歌单",
            trackKeys = listOf("NETEASE:123456"),
        )
        assertEquals("深夜收藏", customPlaylist.title)
        assertEquals(1, customPlaylist.trackKeys.size)
    }

    @Test
    fun appleWebTempPayloadEqualizerAndSessionExpiryWork() {
        val (dev1, usr1, raw1) = com.example.data.StreamingPlatformRepository.parseAppleWebAuthPayload(
            "APPLE_WEB_TEMP:::eyJdev:::usr_tok_123:::media-user-token=cookie_tok; foo=bar",
        )
        assertEquals("eyJdev", dev1)
        assertEquals("usr_tok_123", usr1)
        assertTrue(raw1.contains("media-user-token=cookie_tok"))

        val (dev2, usr2, _) = com.example.data.StreamingPlatformRepository.parseAppleWebAuthPayload(
            "APPLE_WEB_TEMP:::eyJdev::::::foo=1; media-user-token=cookie_fallback_456; bar=2",
        )
        assertEquals("eyJdev", dev2)
        assertEquals("cookie_fallback_456", usr2)

        val (_, usr3, _) = com.example.data.StreamingPlatformRepository.parseAppleWebAuthPayload(
            "media-user-token=raw_cookie_789; other=1",
        )
        assertEquals("raw_cookie_789", usr3)

        val session = com.example.data.PlatformAccountSession(com.example.data.MusicPlatform.APPLE_MUSIC)
        assertFalse(session.isSessionExpired)
        assertTrue(session.copy(isSessionExpired = true).isSessionExpired)

        val eq = com.example.dsf.EocoEqProcessor(48_000)
        val pcm = FloatArray(128) { i -> 0.4f * sin(2.0 * PI * 1000.0 * (i / 2) / 48_000.0).toFloat() }
        val eqSettings = com.example.dsf.EocoEqSettings(
            enabled = true,
            preset = com.example.dsf.EocoEqPreset.VOCAL_CRYSTAL,
            bandGainsDb = com.example.dsf.EocoEqPreset.VOCAL_CRYSTAL.bandGainsDb,
            bassBoost = 0.25f,
            clarityBoost = 0.3f,
            spatialWidening = 0.2f,
        )
        eq.process(pcm, pcm.size, 2, eqSettings)
        assertFalse(pcm.any { it.isNaN() || it.isInfinite() })
        assertTrue(pcm.any { kotlin.math.abs(it) > 0.01f })
        val curveDb = com.example.dsf.EocoEqProcessor.evaluateCurveDb(eqSettings, 1000.0)
        assertFalse(curveDb.isNaN() || curveDb.isInfinite())

        assertEquals("jymaster", com.example.dsf.PlaybackQualityPreference.MASTER.neteaseLevel)
        assertEquals("lossless", com.example.dsf.PlaybackQualityPreference.LOSSLESS.neteaseLevel)
        assertEquals("exhigh", com.example.dsf.PlaybackQualityPreference.HIGH.neteaseLevel)
        assertEquals("standard", com.example.dsf.PlaybackQualityPreference.STANDARD.neteaseLevel)
    }

    @Test
    fun purePeakLimiterIsTransparentBelowCeilingAndSanitizesOverload() {
        val processor = com.example.dsf.PcmPostProcessor(48_000)

        // 1. Strictly 1:1 unity transparency for all samples within ceiling (no waveshaping/compression)
        val cleanInput = FloatArray(190) { idx -> (idx - 95) * 0.0099f } // max |x| = 0.9405 < 0.950
        val cleanCopy = cleanInput.copyOf()
        processor.applyGainAndLimiter(cleanCopy, cleanCopy.size, preampGainDb = 0.0f, softLimiterEnabled = true)
        processor.applyFinalSafetyCeiling(cleanCopy, cleanCopy.size, softLimiterEnabled = true, channels = 2)
        for (i in cleanInput.indices) {
            assertEquals("Pure peak limiter must be 1:1 transparent below ceiling at $i", cleanInput[i], cleanCopy[i], 1e-6f)
        }

        // 2. Verify extreme overload + NaN/Infinity sanitization stays cleanly bounded within <= 0.999f
        val overload = floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 4.5f, -4.5f, 1.4f, -1.4f)
        processor.applyGainAndLimiter(overload, overload.size, preampGainDb = 6.0f, softLimiterEnabled = false)
        processor.applyFinalSafetyCeiling(overload, overload.size, softLimiterEnabled = false, channels = 1)
        for (sample in overload) {
            assertFalse(sample.isNaN() || sample.isInfinite())
            assertTrue("Sample exceeded safe DAC headroom: $sample", sample in -0.999f..0.999f)
        }

        // 3. Verify EocoEQ + PurePeakLimiter stay finite and bounded under heavy boost
        val eq = com.example.dsf.EocoEqProcessor(48_000)
        val eqBuffer = FloatArray(512) { idx ->
            val phase = idx / 2
            0.95f * sin(2.0 * PI * 60.0 * phase / 48_000.0).toFloat()
        }
        eqBuffer[0] = Float.NaN
        eqBuffer[1] = Float.NEGATIVE_INFINITY
        val hotSettings = com.example.dsf.EocoEqSettings(
            enabled = true,
            preset = com.example.dsf.EocoEqPreset.DEEP_BASS,
            bandGainsDb = List(10) { 10.0f },
            preampDb = 6.0f,
            bassBoost = 1.0f,
            clarityBoost = 1.0f,
            spatialWidening = 0.5f,
        )
        eq.process(eqBuffer, eqBuffer.size, 2, hotSettings)
        processor.applyFinalSafetyCeiling(eqBuffer, eqBuffer.size, softLimiterEnabled = true, channels = 2)
        for (sample in eqBuffer) {
            assertFalse(sample.isNaN() || sample.isInfinite())
            assertTrue("Post-EQ sample exceeded safe headroom: $sample", sample in -0.999f..0.999f)
        }

        // 4. Verify 16-bit quantization clamps cleanly without integer wraparound
        val pcm16 = ShortArray(4)
        val hotFloat = floatArrayOf(2.5f, -2.5f, 0.99f, -0.99f)
        processor.quantizeTo16BitTpdf(hotFloat, hotFloat.size, pcm16)
        assertTrue(pcm16[0] > 30_000)
        assertTrue(pcm16[1] < -30_000)
    }

    @Test
    fun eocoEqTrueBypassSmoothingAndLowQWorkCorrectly() {
        val sampleRate = 48_000
        val eq = com.example.dsf.EocoEqProcessor(sampleRate)

        // All-zero enabled EQ must report bypassed and leave PCM bit-identical
        val flatEnabled = com.example.dsf.EocoEqSettings(
            enabled = true,
            preset = com.example.dsf.EocoEqPreset.CUSTOM,
            bandGainsDb = List(10) { 0f },
            preampDb = 0f,
            bassBoost = 0f,
            clarityBoost = 0f,
            spatialWidening = 0f,
        )
        assertTrue(flatEnabled.isFlatZero())
        assertTrue(flatEnabled.isEffectivelyBypassed())

        val source = FloatArray(1024) { idx ->
            0.6f * sin(2.0 * PI * 440.0 * (idx / 2) / sampleRate.toDouble()).toFloat()
        }
        val bypassBuf = source.copyOf()
        eq.process(bypassBuf, bypassBuf.size, 2, flatEnabled)
        assertTrue("Flat zero EQ must be bit-perfect bypass", source.contentEquals(bypassBuf))

        // Engage heavy boost and sweep parameters live without step-click jumps
        val activeEq = com.example.dsf.EocoEqSettings(
            enabled = true,
            preset = com.example.dsf.EocoEqPreset.CUSTOM,
            bandGainsDb = listOf(8f, 6f, 0f, 0f, 0f, 0f, 0f, 0f, 4f, 6f),
            preampDb = 0f,
            bassBoost = 0.5f,
            clarityBoost = 0.4f,
            spatialWidening = 0.25f,
        )
        assertFalse(activeEq.isEffectivelyBypassed())

        val block1 = FloatArray(1024) { idx ->
            val frame = idx / 2
            0.5f * sin(2.0 * PI * 440.0 * frame / sampleRate.toDouble()).toFloat()
        }
        val block2 = FloatArray(1024) { idx ->
            val frame = 512 + (idx / 2)
            0.5f * sin(2.0 * PI * 440.0 * frame / sampleRate.toDouble()).toFloat()
        }

        val liveBuf1 = block1.copyOf()
        eq.process(liveBuf1, liveBuf1.size, 2, activeEq)
        val lastLeftBeforeChange = liveBuf1[liveBuf1.size - 2]

        val switchedEq = activeEq.copy(
            bandGainsDb = listOf(-6f, -4f, 3f, 2f, 0f, 0f, 0f, 0f, -2f, 0f),
            spatialWidening = 0f,
        )
        val liveBuf2 = block2.copyOf()
        eq.process(liveBuf2, liveBuf2.size, 2, switchedEq)
        val firstLeftAfterChange = liveBuf2[0]
        assertTrue(
            "Smoothed transition should prevent sharp click discontinuity (delta=${kotlin.math.abs(firstLeftAfterChange - lastLeftBeforeChange)})",
            kotlin.math.abs(firstLeftAfterChange - lastLeftBeforeChange) < 0.25f,
        )

        // Switching back to flat-zero settles cleanly back into bit-identical true bypass (~250ms fade-out)
        val settleBuf = FloatArray(24_000) { idx ->
            0.5f * sin(2.0 * PI * 440.0 * (idx / 2) / sampleRate.toDouble()).toFloat()
        }
        eq.process(settleBuf, settleBuf.size, 2, flatEnabled)
        val postSettled = source.copyOf()
        eq.process(postSettled, postSettled.size, 2, flatEnabled)
        assertTrue("EQ should return to bit-perfect true bypass once settled", source.contentEquals(postSettled))
    }

    @Test
    fun interleavedLinearResamplerMaintainsContinuity() {
        val inRate = 44_100
        val outRate = 48_000
        val resampler = com.example.dsf.InterleavedLinearResampler(inRate, outRate, channels = 2)
        val inFrames = 1024
        val input = FloatArray(inFrames * 2) { idx ->
            val frame = idx / 2
            0.5f * sin(2.0 * PI * 1000.0 * frame / inRate.toDouble()).toFloat()
        }
        var outBuf = FloatArray(4096)
        val outCount = resampler.resample(input, input.size) { needed ->
            if (outBuf.size < needed) outBuf = FloatArray(needed)
            outBuf
        }
        val outFrames = outCount / 2
        assertTrue("Resampled output frames ($outFrames) should reflect 48k/44.1k ratio", outFrames in 1080..1130)
        for (i in 0 until outCount) {
            assertFalse(outBuf[i].isNaN() || outBuf[i].isInfinite())
            assertTrue(outBuf[i] in -0.55f..0.55f)
        }
    }

    @Test
    fun lrcParserDetectsForeignLyricsAcrossLanguagesWithoutFalsePositives() {
        assertTrue(LrcParser.isForeignLineNeedingTranslation("Hello darkness, my old friend"))
        assertTrue(LrcParser.isForeignLineNeedingTranslation("君が好きだと叫びたい")) // Japanese Kanji + Kana
        assertTrue(LrcParser.isForeignLineNeedingTranslation("사랑을 했다 우리가 만나")) // Korean Hangul
        assertTrue(LrcParser.isForeignLineNeedingTranslation("C'est la vie"))
        assertFalse(LrcParser.isForeignLineNeedingTranslation("夜空中最亮的星"))
        assertFalse(LrcParser.isForeignLineNeedingTranslation("作词 : 张三"))
        assertFalse(LrcParser.isForeignLineNeedingTranslation("Lyrics by John Doe"))
        assertFalse(LrcParser.isForeignLineNeedingTranslation("//"))

        assertTrue(LrcParser.isValidChineseTranslation("你好，旧友"))
        assertFalse(LrcParser.isValidChineseTranslation("君が好きだと叫びたい")) // Contains Kana -> not Chinese translation
        assertFalse(LrcParser.isValidChineseTranslation("사랑을 했다"))
        assertFalse(LrcParser.isValidChineseTranslation("Hello world"))
    }

    @Test
    fun lrcParserPairsUnifiedBilingualLinesAndRoundTrips() {
        val rawMarkerLrc = """
            [00:10.000]Hello darkness, my old friend
            [00:10.000]${LrcParser.TRANS_MARKER}你好，我的老朋友
            [00:15.500]I've come to talk with you again
            [00:15.500]${LrcParser.TRANS_MARKER}我又来与你倾谈
        """.trimIndent()

        val parsed = LrcParser.parse(rawMarkerLrc)
        assertEquals(2, parsed.size)
        assertEquals("Hello darkness, my old friend", parsed[0].text)
        assertEquals("你好，我的老朋友", parsed[0].translation)
        assertEquals("I've come to talk with you again", parsed[1].text)
        assertEquals("我又来与你倾谈", parsed[1].translation)
        assertEquals(1, LrcParser.findActiveLineIndex(parsed, 15_500L))
        assertFalse(LrcParser.needsChineseTranslation(parsed))

        val reserialized = LrcParser.serializeBilingualLrc(parsed)
        val reparsed = LrcParser.parse(reserialized)
        assertEquals(parsed, reparsed)

        // Adjacent same-timestamp foreign + Chinese lines without marker also pair as one unit
        val externalBilingualLrc = """
            [00:20.00]君が好きだと叫びたい
            [00:20.00]好想大声说爱你
            [00:24.50]明日を変えてみよう
            [00:24.50]试着改变明天吧
        """.trimIndent()
        val externalParsed = LrcParser.parse(externalBilingualLrc)
        assertEquals(2, externalParsed.size)
        assertEquals("君が好きだと叫びたい", externalParsed[0].text)
        assertEquals("好想大声说爱你", externalParsed[0].translation)
        assertEquals("明日を変えてみよう", externalParsed[1].text)
        assertEquals("试着改变明天吧", externalParsed[1].translation)
    }

    @Test
    fun lrcParserMergesOriginalAndTranslationWithOffsetAndPlainRoundTrips() {
        val orig = LrcParser.parse(
            """
            [00:05.00]First line
            [00:12.00]Second line
            """.trimIndent(),
        )
        val trans = LrcParser.parse(
            """
            [00:05.32]第一行
            [00:11.85]第二行
            """.trimIndent(),
        )
        assertTrue(LrcParser.needsChineseTranslation(orig))
        val merged = LrcParser.mergeOriginalAndTranslation(orig, trans)
        assertEquals(2, merged.size)
        assertEquals("第一行", merged[0].translation)
        assertEquals("第二行", merged[1].translation)
        assertFalse(LrcParser.needsChineseTranslation(merged))

        val pairs = listOf(
            "Line one" to "第一句",
            "Line two" to null,
        )
        val serializedPlain = LrcParser.serializePlainBilingual(pairs)
        assertEquals(pairs, LrcParser.parsePlainBilingual(serializedPlain))
    }

    @Test
    fun instrumentalDetectionCatchesHintsAndInstrumentalNotices() {
        assertTrue(LrcParser.isInstrumentalTitleHint("Canon in D (Instrumental)"))
        assertTrue(LrcParser.isInstrumentalTitleHint("千本樱 (Off Vocal)"))
        assertTrue(LrcParser.isInstrumentalTitleHint("告白气球 - 伴奏"))
        assertTrue(LrcParser.isInstrumentalTitleHint("Track 01 [纯音乐].dsf"))
        assertFalse(LrcParser.isInstrumentalTitleHint("夜空中最亮的星"))
        assertFalse(LrcParser.isInstrumentalTitleHint("Bohemian Rhapsody"))

        assertTrue(LrcParser.isInstrumentalLyricText("[00:00.00]纯音乐，请欣赏"))
        assertTrue(
            LrcParser.isInstrumentalLyricText(
                "[00:00.00] 作曲 : 久石让\n[00:04.00]此歌曲为没有填词的纯音乐，请您欣赏",
            ),
        )
        assertTrue(LrcParser.isInstrumentalLyricText("Instrumental"))
        assertFalse(
            LrcParser.isInstrumentalLyricText(
                "[00:10.00]夜空中最亮的星\n[00:15.00]能否听清",
            ),
        )
    }

    @Test
    fun appUpdateVersionComparisonAndGithubHtmlParserPickLatestApk() {
        assertTrue(com.example.update.AppUpdateVersionUtils.compareVersions("1.2.10", "1.2.2") > 0)
        assertTrue(com.example.update.AppUpdateVersionUtils.compareVersions("v2.0.0", "1.9.9") > 0)
        assertEquals(0, com.example.update.AppUpdateVersionUtils.compareVersions("v1.0", "1.0.0"))
        assertTrue(com.example.update.AppUpdateVersionUtils.compareVersions("1.0", "1.1.0") < 0)

        val releasesHtml = """
            <html><body>
            <a href="/3059591662waa-star/Mymusic/releases/download/v1.0.1/MyMusic_1.0.1.apk">MyMusic_1.0.1.apk</a>
            <a href="/3059591662waa-star/Mymusic/releases/download/v1.3.4/MyMusic_v1.3.4_release.apk">MyMusic_v1.3.4_release.apk</a>
            <a href="/3059591662waa-star/Mymusic/releases/tag/v1.4.0">v1.4.0</a>
            </body></html>
        """.trimIndent()
        val bestRelease = com.example.update.AppUpdateVersionUtils.parseGithubReleasesHtml(releasesHtml)
        assertEquals("1.3.4", bestRelease?.versionName)
        assertEquals("MyMusic_v1.3.4_release.apk", bestRelease?.fileName)
        assertEquals(
            "https://github.com/3059591662waa-star/Mymusic/releases/download/v1.3.4/MyMusic_v1.3.4_release.apk",
            bestRelease?.downloadUrl,
        )
        assertEquals(
            "1.4.0",
            com.example.update.AppUpdateVersionUtils.extractLatestGithubTagFromHtml(releasesHtml),
        )
    }

    @Test
    fun dsdExtendedDspModesDecodeAndInvertPolarityCleanly() {
        val tempFile = File.createTempFile("puredsf_ext_dsd_", ".dsf")
        try {
            writeSyntheticDsf64File(
                outputFile = tempFile,
                durationSeconds = 1,
                title = "Extended DSD Test",
                artist = "DSP",
                album = "Lab",
            )
            RandomAccessFileByteSource(tempFile).use { source ->
                val parsed = DsfParser.parse(source)
                val blockSize = parsed.header.blockSizePerChannel
                val raw = ByteArray(blockSize * 2)
                source.readFully(parsed.header.dataOffset + 4L * blockSize * 2, raw)
                val ch0 = raw.copyOfRange(0, blockSize)
                val ch1 = raw.copyOfRange(blockSize, blockSize * 2)

                // Verify 352.8 kHz target rate + Ultra FIR order + DC blocker + De-emphasis
                val extConv = DsdToPcmConverter(
                    dsdSampleRateHz = parsed.header.samplingFrequencyHz,
                    channelCount = parsed.header.channelCount,
                    isLsbFirst = parsed.header.isLsbFirst,
                    targetRateSetting = TargetSampleRateSetting.PCM_352_8,
                    lpfCutoffHz = 50_000,
                    firWindowType = FirWindowType.BLACKMAN_HARRIS,
                    sacdGainBoost6Db = true,
                    softLimiterEnabled = false,
                    firOrder = com.example.dsf.DsdFirOrder.ULTRA,
                    dcBlockerEnabled = true,
                    deEmphasisEnabled = true,
                    phaseInvert = false,
                )
                assertEquals(352_800, extConv.outputSampleRateHz)
                val outNormal = FloatArray((blockSize / extConv.bytesPerStep) * 2)
                val countNormal = extConv.convertInterleavedBlock(arrayOf(ch0, ch1), blockSize, outNormal)
                assertTrue(countNormal > 0)
                for (i in 0 until countNormal) {
                    assertFalse(outNormal[i].isNaN())
                    assertTrue(outNormal[i] in -1.5f..1.5f)
                }

                // Verify phase inversion flips exact sample sign
                val invConv = DsdToPcmConverter(
                    dsdSampleRateHz = parsed.header.samplingFrequencyHz,
                    channelCount = parsed.header.channelCount,
                    isLsbFirst = parsed.header.isLsbFirst,
                    targetRateSetting = TargetSampleRateSetting.PCM_352_8,
                    lpfCutoffHz = 50_000,
                    firWindowType = FirWindowType.BLACKMAN_HARRIS,
                    sacdGainBoost6Db = true,
                    softLimiterEnabled = false,
                    firOrder = com.example.dsf.DsdFirOrder.ULTRA,
                    dcBlockerEnabled = true,
                    deEmphasisEnabled = true,
                    phaseInvert = true,
                )
                val outInverted = FloatArray(outNormal.size)
                val countInv = invConv.convertInterleavedBlock(arrayOf(ch0, ch1), blockSize, outInverted)
                assertEquals(countNormal, countInv)
                for (i in 0 until countNormal) {
                    assertEquals(-outNormal[i], outInverted[i], 1e-5f)
                }
            }
        } finally {
            tempFile.delete()
        }
    }
}

