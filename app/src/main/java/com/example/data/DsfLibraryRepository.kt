package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.dsf.AudioFormatSupport
import com.example.dsf.DffParser
import com.example.dsf.DsfByteSource
import com.example.dsf.DsfParser
import com.example.dsf.FileChannelByteSource
import com.example.dsf.RandomAccessFileByteSource
import com.example.dsf.StandardAudioInspector
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class ImportResult(
    val importedCount: Int,
    val skippedCount: Int,
    val firstImportedTrack: DsfTrackEntity? = null,
)

enum class CacheCategory(val label: String) {
    AUDIO_STREAM("在线试听与音频缓存"),
    IMAGE_ARTWORK("封面与图片缓存"),
    LYRICS_DB("歌词缓存"),
    UPDATE_PACKAGES("更新安装包缓存"),
    OTHER_TEMP("其他临时缓存"),
}

data class CacheBreakdown(
    val sizesByCategory: Map<CacheCategory, Long> = CacheCategory.entries.associateWith { 0L },
) {
    val totalBytes: Long
        get() = sizesByCategory.values.sum()

    fun bytesFor(category: CacheCategory): Long = sizesByCategory[category] ?: 0L
}

class DsfLibraryRepository(
    private val context: Context,
    private val trackDao: DsfTrackDao,
) {
    val allTracks: Flow<List<DsfTrackEntity>> = trackDao.observeAllTracks()
    val favoriteTracks: Flow<List<DsfTrackEntity>> = trackDao.observeFavorites()

    fun openByteSource(uriString: String): DsfByteSource {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val file = File(uri.path ?: throw IllegalArgumentException("Invalid file URI"))
            return RandomAccessFileByteSource(file)
        }
        val resolver = context.contentResolver
        val pfd = resolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Unable to open file descriptor for $uriString")
        val fis = FileInputStream(pfd.fileDescriptor)
        val channel = fis.channel
        return try {
            val size = channel.size()
            if (size <= 0L) throw IllegalStateException("Non-seekable stream")
            FileChannelByteSource(
                channel = channel,
                closer = java.io.Closeable {
                    runCatching { fis.close() }
                    runCatching { pfd.close() }
                },
                knownSize = size,
            )
        } catch (_: Exception) {
            runCatching { fis.close() }
            runCatching { pfd.close() }
            val cacheDir = File(context.cacheDir, "dsf_stream_cache").apply { mkdirs() }
            val cached = File(cacheDir, "${sha1Hex(uriString)}.audio")
            if (!cached.exists() || cached.length() == 0L) {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(cached).use { output ->
                        input.copyTo(output, bufferSize = 65536)
                    }
                } ?: throw IllegalStateException("Cannot open input stream for $uriString")
            }
            RandomAccessFileByteSource(cached)
        }
    }

    suspend fun importDocumentUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val imported = mutableListOf<DsfTrackEntity>()
        var skipped = 0

        for (uri in uris) {
            takePersistablePermission(uri)
            val entity = parseAndBuildEntity(uri)
            if (entity != null) {
                imported.add(entity)
            } else {
                skipped++
            }
        }

        if (imported.isNotEmpty()) {
            trackDao.upsertTracks(imported)
        }
        ImportResult(
            importedCount = imported.size,
            skippedCount = skipped,
            firstImportedTrack = imported.firstOrNull(),
        )
    }

    suspend fun importFolderTree(treeUri: Uri): ImportResult = withContext(Dispatchers.IO) {
        takePersistablePermission(treeUri)
        val discoveredUris = mutableListOf<Uri>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        collectAudioDocuments(treeUri, rootDocId, discoveredUris)

        val imported = mutableListOf<DsfTrackEntity>()
        var skipped = 0
        for (docUri in discoveredUris) {
            val entity = parseAndBuildEntity(docUri)
            if (entity != null) {
                imported.add(entity)
            } else {
                skipped++
            }
        }
        if (imported.isNotEmpty()) {
            trackDao.upsertTracks(imported)
        }
        ImportResult(
            importedCount = imported.size,
            skippedCount = skipped,
            firstImportedTrack = imported.firstOrNull(),
        )
    }

    suspend fun downloadOnlineTrack(
        track: DsfTrackEntity,
        resolved: ResolvedStreamInfo,
        httpClient: OkHttpClient,
    ): DsfTrackEntity = withContext(Dispatchers.IO) {
        val ext = when (resolved.codecFormat.uppercase()) {
            "FLAC" -> "flac"
            "M4A", "AAC", "ALAC" -> "m4a"
            "OGG" -> "ogg"
            "OPUS" -> "opus"
            "WAV" -> "wav"
            "APE" -> "ape"
            else -> resolved.url.substringBefore('?').substringAfterLast('.', "mp3")
                .lowercase()
                .takeIf { it in setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "dsf", "dff") }
                ?: "mp3"
        }
        val mimeType = when (ext) {
            "flac" -> "audio/flac"
            "m4a", "aac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "ape" -> "audio/x-ape"
            "dsf" -> "audio/x-dsf"
            "dff" -> "audio/x-dff"
            else -> "audio/mpeg"
        }
        val safeTitle = "${track.title}_${track.artist}"
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "track" }
        val hashKey = sha1Hex("${track.platformSource.orEmpty()}:${track.platformTrackId ?: track.uriString}")
            .take(10)
        val displayFileName = "${safeTitle}_${hashKey}.$ext"

        val tempDir = File(context.cacheDir, "download_tmp").apply { mkdirs() }
        val tmpFile = File(tempDir, "${safeTitle}_${hashKey}.tmp")

        try {
            val reqBuilder = Request.Builder().url(resolved.url)
            resolved.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("下载失败（HTTP ${resp.code}）")
                }
                val contentType = resp.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true) ||
                    contentType.contains("application/json", ignoreCase = true)
                ) {
                    throw IllegalStateException("音源链接无效或受版权限制，无法下载")
                }
                val body = resp.body ?: throw IllegalStateException("响应体为空")
                FileOutputStream(tmpFile).use { out ->
                    body.byteStream().use { input ->
                        input.copyTo(out, bufferSize = 65536)
                    }
                }
                if (tmpFile.length() < 8_192L) {
                    throw IllegalStateException("下载到的音频数据不完整")
                }
            }

            val fileSize = tmpFile.length()
            val finalUri: Uri = saveAudioFileToSystemDownloads(
                tmpFile = tmpFile,
                displayFileName = displayFileName,
                mimeType = mimeType,
            )

            // Cache artwork locally if remote
            var localArtwork = track.artworkPath
            val art = track.artworkPath
            if (!art.isNullOrBlank() && (art.startsWith("http://") || art.startsWith("https://"))) {
                runCatching {
                    httpClient.newCall(Request.Builder().url(art).build()).execute().use { artResp ->
                        if (artResp.isSuccessful) {
                            val bytes = artResp.body?.bytes()
                            if (bytes != null && bytes.size > 256) {
                                localArtwork = saveArtworkToInternal(
                                    uriString = finalUri.toString(),
                                    bytes = bytes,
                                    mimeType = artResp.header("Content-Type"),
                                )
                            }
                        }
                    }
                }
            }

            val existing = parseAndBuildEntity(finalUri)
            val finalEntity = if (existing != null) {
                existing.copy(
                    title = track.title.ifBlank { existing.title },
                    artist = track.artist.ifBlank { existing.artist },
                    album = track.album.ifBlank { existing.album },
                    artworkPath = localArtwork ?: existing.artworkPath,
                    durationMs = existing.durationMs.coerceAtLeast(track.durationMs),
                    platformSource = track.platformSource,
                    platformTrackId = track.platformTrackId,
                    platformExtraId = track.platformExtraId,
                )
            } else {
                track.copy(
                    uriString = finalUri.toString(),
                    fileName = displayFileName,
                    fileSizeBytes = fileSize,
                    artworkPath = localArtwork,
                    containerFormat = ext.uppercase(),
                    dsdRateLabel = resolved.codecFormat.ifBlank { ext.uppercase() },
                    bitrateBps = resolved.bitrateBps,
                    addedAtMs = System.currentTimeMillis(),
                )
            }
            trackDao.upsertTracks(listOf(finalEntity))
            finalEntity
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    private fun saveAudioFileToSystemDownloads(
        tmpFile: File,
        displayFileName: String,
        mimeType: String,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayFileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val inserted = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (inserted != null) {
                val wrote = runCatching {
                    resolver.openOutputStream(inserted)?.use { out ->
                        FileInputStream(tmpFile).use { input ->
                            input.copyTo(out, bufferSize = 65536)
                        }
                    } ?: error("无法写入系统 Download 文件夹")
                    val ready = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(inserted, ready, null, null)
                }.isSuccess
                if (wrote) {
                    return inserted
                }
                runCatching { resolver.delete(inserted, null, null) }
            }
        }

        val publicDownloadDir = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                ?.apply { if (!exists()) mkdirs() }
                ?.takeIf { it.exists() && it.canWrite() }
        }.getOrNull()

        val targetDir = publicDownloadDir
            ?: context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.apply { mkdirs() }
            ?: File(context.filesDir, "downloads").apply { mkdirs() }

        val destFile = File(targetDir, displayFileName)
        if (destFile.exists()) destFile.delete()
        tmpFile.copyTo(destFile, overwrite = true)

        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(destFile.absolutePath),
                arrayOf(mimeType),
                null,
            )
        }
        return Uri.fromFile(destFile)
    }

    suspend fun setFavorite(uriString: String, isFavorite: Boolean) {
        trackDao.setFavorite(uriString, isFavorite)
    }

    suspend fun removeTrack(uriString: String) {
        trackDao.deleteByUri(uriString)
        val parsed = Uri.parse(uriString)
        if (parsed.scheme == "file" && parsed.path != null) {
            val f = File(parsed.path!!)
            if (f.absolutePath.contains("/downloads/")) {
                runCatching { f.delete() }
            }
        }
    }

    private fun collectAudioDocuments(treeUri: Uri, parentDocId: String, out: MutableList<Uri>) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectAudioDocuments(treeUri, docId, out)
                    } else if (AudioFormatSupport.isSupportedAudioFile(name, mime)) {
                        out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                    }
                }
            }
        }
    }

    private fun parseAndBuildEntity(uri: Uri): DsfTrackEntity? {
        return runCatching {
            val uriStr = uri.toString()
            val displayName = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Unknown Audio"
            val mimeHint = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { displayName }

            val magic = readMagicBytes(uri, 16)
            val magic0 = if (magic.size >= 4) String(magic, 0, 4, StandardCharsets.US_ASCII) else ""
            val magic12 = if (magic.size >= 16) String(magic, 12, 4, StandardCharsets.US_ASCII) else ""

            if (magic0 == "DSD " || (magic0 == "FRM8" && magic12 == "DSD ")) {
                val isDff = magic0 == "FRM8"
                openByteSource(uriStr).use { source ->
                    val parsed = if (isDff) DffParser.parse(source) else DsfParser.parse(source)
                    val header = parsed.header
                    val id3 = parsed.id3
                    val artworkPath = id3.artworkBytes?.let { bytes ->
                        saveArtworkToInternal(uriStr, bytes, id3.artworkMimeType)
                    }
                    val container = if (isDff) "DFF" else "DSF"
                    DsfTrackEntity(
                        uriString = uriStr,
                        fileName = displayName,
                        title = id3.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                        artist = id3.artist?.takeIf { it.isNotBlank() } ?: "未知艺术家",
                        album = id3.album?.takeIf { it.isNotBlank() } ?: "DSD 专辑",
                        genre = id3.genre,
                        year = id3.year,
                        trackNumber = id3.trackNumber,
                        durationMs = header.durationMs,
                        fileSizeBytes = header.fileSize,
                        dsdRateLabel = header.dsdRateLabel,
                        samplingFrequencyHz = header.samplingFrequencyHz,
                        channelCount = header.channelCount,
                        channelLabel = header.channelLabel,
                        bitsPerSample = header.bitsPerSample,
                        blockSizePerChannel = header.blockSizePerChannel,
                        sampleCountPerChannel = header.sampleCountPerChannel,
                        dataOffset = header.dataOffset,
                        dataByteSize = header.dataByteSize,
                        id3Version = id3.id3Version,
                        artworkPath = artworkPath,
                        isDsd = true,
                        containerFormat = container,
                        mimeType = mimeHint ?: if (isDff) "audio/x-dff" else "audio/x-dsf",
                        bitrateBps = header.samplingFrequencyHz * header.channelCount,
                    )
                }
            } else {
                val meta = StandardAudioInspector.inspect(
                    context = context,
                    uri = uri,
                    displayName = displayName,
                    mimeHint = mimeHint,
                ) ?: return@runCatching null

                val artworkPath = meta.artworkBytes?.let { bytes ->
                    saveArtworkToInternal(uriStr, bytes, meta.artworkMimeType)
                }
                DsfTrackEntity(
                    uriString = uriStr,
                    fileName = displayName,
                    title = meta.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                    artist = meta.artist?.takeIf { it.isNotBlank() } ?: "未知艺术家",
                    album = meta.album?.takeIf { it.isNotBlank() } ?: "本地音乐",
                    genre = meta.genre,
                    year = meta.year,
                    trackNumber = meta.trackNumber,
                    durationMs = meta.durationMs,
                    fileSizeBytes = meta.fileSizeBytes,
                    dsdRateLabel = meta.badgeLabel,
                    samplingFrequencyHz = meta.sampleRateHz,
                    channelCount = meta.channelCount,
                    channelLabel = meta.channelLabel,
                    bitsPerSample = meta.bitsPerSample,
                    blockSizePerChannel = 0,
                    sampleCountPerChannel = 0L,
                    dataOffset = 0L,
                    dataByteSize = meta.fileSizeBytes,
                    id3Version = meta.containerFormat,
                    artworkPath = artworkPath,
                    isDsd = false,
                    containerFormat = meta.containerFormat,
                    mimeType = meta.mimeType,
                    bitrateBps = meta.bitrateBps,
                )
            }
        }.getOrNull()
    }

    private fun readMagicBytes(uri: Uri, count: Int): ByteArray {
        return runCatching {
            val buf = ByteArray(count)
            val stream = if (uri.scheme == "file" && uri.path != null) {
                FileInputStream(File(uri.path!!))
            } else {
                context.contentResolver.openInputStream(uri)
            } ?: return ByteArray(0)
            stream.use { input ->
                var total = 0
                while (total < count) {
                    val r = input.read(buf, total, count - total)
                    if (r <= 0) break
                    total += r
                }
                if (total == count) buf else buf.copyOf(total)
            }
        }.getOrDefault(ByteArray(0))
    }

    private fun saveArtworkToInternal(uriString: String, bytes: ByteArray, mimeType: String?): String? {
        return runCatching {
            val ext = when {
                mimeType?.contains("png", ignoreCase = true) == true -> "png"
                mimeType?.contains("webp", ignoreCase = true) == true -> "webp"
                else -> "jpg"
            }
            val dir = File(context.filesDir, "artwork").apply { mkdirs() }
            val file = File(dir, "${sha1Hex(uriString)}.$ext")
            FileOutputStream(file).use { it.write(bytes) }
            file.absolutePath
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).name }
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun takePersistablePermission(uri: Uri) {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun calculateCacheBreakdown(lyricsDao: DsfLyricsDao? = null): CacheBreakdown = withContext(Dispatchers.IO) {
        val audioDirs = listOf("stream_cache", "dsf_stream_cache", "download_tmp")
        val imageDirs = listOf("image_cache", "notif_art_cache")
        val updateDirs = listOf("updates")
        val knownDirNames = (audioDirs + imageDirs + updateDirs).toSet()

        val audioBytes = audioDirs.sumOf { directorySizeBytes(File(context.cacheDir, it)) }
        val imageBytes = imageDirs.sumOf { directorySizeBytes(File(context.cacheDir, it)) }
        val updateBytes = updateDirs.sumOf { directorySizeBytes(File(context.cacheDir, it)) }
        val lyricsBytes = runCatching { lyricsDao?.getTotalLyricsBytes() ?: 0L }.getOrDefault(0L)

        val otherInternalBytes = context.cacheDir?.listFiles()
            ?.filter { it.name !in knownDirNames }
            ?.sumOf { child -> if (child.isDirectory) directorySizeBytes(child) else child.length() }
            ?: 0L
        val otherExternalBytes = directorySizeBytes(context.externalCacheDir)

        CacheBreakdown(
            sizesByCategory = mapOf(
                CacheCategory.AUDIO_STREAM to audioBytes,
                CacheCategory.IMAGE_ARTWORK to imageBytes,
                CacheCategory.LYRICS_DB to lyricsBytes,
                CacheCategory.UPDATE_PACKAGES to updateBytes,
                CacheCategory.OTHER_TEMP to (otherInternalBytes + otherExternalBytes),
            ),
        )
    }

    suspend fun clearSelectedCaches(
        categories: Set<CacheCategory>,
        lyricsDao: DsfLyricsDao? = null,
    ): Long = withContext(Dispatchers.IO) {
        if (categories.isEmpty()) return@withContext 0L
        val before = calculateCacheBreakdown(lyricsDao).totalBytes
        val audioDirs = setOf("stream_cache", "dsf_stream_cache", "download_tmp")
        val imageDirs = setOf("image_cache", "notif_art_cache")
        val updateDirs = setOf("updates")
        val knownDirNames = audioDirs + imageDirs + updateDirs

        if (CacheCategory.AUDIO_STREAM in categories) {
            audioDirs.forEach { clearDirectoryContents(File(context.cacheDir, it)) }
        }
        if (CacheCategory.IMAGE_ARTWORK in categories) {
            imageDirs.forEach { clearDirectoryContents(File(context.cacheDir, it)) }
        }
        if (CacheCategory.LYRICS_DB in categories) {
            runCatching { lyricsDao?.deleteAll() }
        }
        if (CacheCategory.UPDATE_PACKAGES in categories) {
            updateDirs.forEach { clearDirectoryContents(File(context.cacheDir, it)) }
        }
        if (CacheCategory.OTHER_TEMP in categories) {
            context.cacheDir?.listFiles()
                ?.filter { it.name !in knownDirNames }
                ?.forEach { child -> runCatching { child.deleteRecursively() } }
            clearDirectoryContents(context.externalCacheDir)
        }
        val after = calculateCacheBreakdown(lyricsDao).totalBytes
        (before - after).coerceAtLeast(0L)
    }

    private fun directorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += if (child.isDirectory) directorySizeBytes(child) else child.length()
        }
        return sum
    }

    private fun clearDirectoryContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }
}
