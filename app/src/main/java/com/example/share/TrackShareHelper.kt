package com.example.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.DsfTrackEntity
import com.example.data.ResolvedStreamInfo
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class PreparedTrackShare(
    val contentUri: Uri,
    val mimeType: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val noticeMessage: String? = null,
    val localCacheFile: File? = null,
)

object TrackShareHelper {
    private const val SHARED_AUDIO_DIR = "shared_audio"
    private const val STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    private const val MIN_AUDIO_BYTES = 4_096L
    private val pendingDeleteSubDirs = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var shareLeftForeground = false

    fun sanitizeFileName(title: String, artist: String, ext: String): String {
        val cleanExt = ext.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
        val base = listOf(title, artist)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '_', '.')
            .take(56)
            .ifBlank { "track" }
        return "$base.$cleanExt"
    }

    fun inferMimeType(ext: String, fallbackMime: String? = null): String {
        return when (ext.lowercase().trimStart('.')) {
            "flac" -> "audio/flac"
            "m4a", "aac", "mp4" -> "audio/mp4"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "ape" -> "audio/x-ape"
            "dsf" -> "audio/x-dsf"
            "dff" -> "audio/x-dff"
            "mp3" -> "audio/mpeg"
            else -> fallbackMime?.takeIf { it.startsWith("audio/") } ?: "audio/*"
        }
    }

    fun inferExtensionFromStream(resolved: ResolvedStreamInfo): String {
        val codec = resolved.codecFormat.uppercase()
        return when (codec) {
            "FLAC" -> "flac"
            "M4A", "AAC", "ALAC" -> "m4a"
            "OGG" -> "ogg"
            "OPUS" -> "opus"
            "WAV" -> "wav"
            "APE" -> "ape"
            "DSF" -> "dsf"
            "DFF" -> "dff"
            else -> resolved.url.substringBefore('?').substringAfterLast('.', "mp3")
                .lowercase()
                .takeIf { it in setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "dsf", "dff") }
                ?: "mp3"
        }
    }

    fun buildShareAudioIntent(
        audioUri: Uri,
        mimeType: String,
        subject: String,
        shareText: String,
        targetPackage: String? = null,
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "audio/*" }
            putExtra(Intent.EXTRA_STREAM, audioUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, shareText)
            clipData = ClipData.newRawUri(subject.ifBlank { "audio" }, audioUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
    }

    suspend fun prepareLocalTrackShare(
        context: Context,
        track: DsfTrackEntity,
    ): Result<PreparedTrackShare> = withContext(Dispatchers.IO) {
        runCatching {
            val rawUri = Uri.parse(track.uriString)
            val ext = track.containerFormat.lowercase()
                .takeIf { it in setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "ape", "dsf", "dff") }
                ?: track.fileName.substringAfterLast('.', "mp3").lowercase()
            val fileName = sanitizeFileName(track.title, track.artist, ext)
            val mimeType = inferMimeType(ext, track.mimeType)
            val cacheKey = shortHash(track.uriString)
            // Keep the clean filename without any hash prefix by isolating inside a hash subdirectory
            val outFile = createConfinedOutputFile(context, subDir = cacheKey, rawLeafName = fileName)

            if (!outFile.exists() || outFile.length() == 0L) {
                when (rawUri.scheme?.lowercase()) {
                    "content" -> {
                        context.contentResolver.openInputStream(rawUri)?.use { input ->
                            FileOutputStream(outFile).use { output ->
                                input.copyTo(output, bufferSize = 65536)
                            }
                        } ?: throw IllegalStateException("无法读取本地音频文件")
                    }
                    "file" -> {
                        val srcPath = rawUri.path ?: throw IllegalStateException("本地文件路径无效")
                        val srcFile = File(srcPath)
                        if (!srcFile.exists() || !srcFile.canRead()) {
                            throw IllegalStateException("本地音频文件不存在或不可读")
                        }
                        srcFile.inputStream().use { input ->
                            FileOutputStream(outFile).use { output ->
                                input.copyTo(output, bufferSize = 65536)
                            }
                        }
                    }
                    else -> throw IllegalStateException("不支持的本地音频 URI 类型")
                }
            }
            if (outFile.length() == 0L) {
                outFile.delete()
                throw IllegalStateException("本地音频文件为空")
            }

            cleanupOldShareDirs(context, keepSubDir = cacheKey)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
            PreparedTrackShare(
                contentUri = contentUri,
                mimeType = mimeType,
                fileName = fileName,
                fileSizeBytes = outFile.length(),
                localCacheFile = outFile,
            )
        }
    }

    suspend fun downloadOnlineTrackForShare(
        context: Context,
        track: DsfTrackEntity,
        resolved: ResolvedStreamInfo,
        httpClient: OkHttpClient,
        noticeMessage: String? = null,
    ): Result<PreparedTrackShare> = withContext(Dispatchers.IO) {
        runCatching {
            val streamUrl = resolved.url.trim()
            if (streamUrl.startsWith("applemusic-drm://", ignoreCase = true)) {
                throw IllegalStateException("Apple Music 完整音源受 DRM 保护，无法直接抓取导出")
            }
            if (resolved.isTrialPreview) {
                throw IllegalStateException("仅检测到 30 秒试听流，已跳过下载以免发出试听片段")
            }
            if (!streamUrl.startsWith("http://", ignoreCase = true) &&
                !streamUrl.startsWith("https://", ignoreCase = true)
            ) {
                throw IllegalStateException("该曲目暂无可下载的直链音频")
            }

            val ext = inferExtensionFromStream(resolved)
            val mimeType = inferMimeType(ext, track.mimeType)
            val fileName = sanitizeFileName(track.title, track.artist, ext)
            val cacheKey = shortHash("${track.platformSource.orEmpty()}:${track.platformTrackId ?: track.uriString}:$ext")
            val outFile = createConfinedOutputFile(context, subDir = cacheKey, rawLeafName = fileName)
            val tmpFile = createConfinedOutputFile(context, subDir = cacheKey, rawLeafName = "$fileName.part")

            try {
                val reqBuilder = Request.Builder().url(streamUrl)
                resolved.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("音频下载失败（HTTP ${resp.code}）")
                    }
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", ignoreCase = true) ||
                        contentType.contains("application/json", ignoreCase = true)
                    ) {
                        throw IllegalStateException("音源受限制或链接已失效，无法导出音频文件")
                    }
                    val body = resp.body ?: throw IllegalStateException("音频响应为空")
                    FileOutputStream(tmpFile).use { out ->
                        body.byteStream().use { input ->
                            input.copyTo(out, bufferSize = 65536)
                        }
                    }
                }
                if (tmpFile.length() < MIN_AUDIO_BYTES) {
                    throw IllegalStateException("下载到的音频文件不完整")
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
            } finally {
                if (tmpFile.exists()) tmpFile.delete()
            }

            cleanupOldShareDirs(context, keepSubDir = cacheKey)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
            PreparedTrackShare(
                contentUri = contentUri,
                mimeType = mimeType,
                fileName = fileName,
                fileSizeBytes = outFile.length(),
                noticeMessage = noticeMessage,
                localCacheFile = outFile,
            )
        }
    }

    internal fun createConfinedOutputFile(context: Context, subDir: String, rawLeafName: String): File {
        val rootCanonical = File(context.cacheDir, SHARED_AUDIO_DIR).apply { mkdirs() }.canonicalFile
        val safeSub = subDir.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "default" }
        val subCanonical = File(rootCanonical, safeSub).apply { mkdirs() }.canonicalFile
        require(subCanonical.path.startsWith(rootCanonical.path + File.separator)) {
            "Invalid share subdirectory"
        }
        val safeLeaf = rawLeafName.replace(Regex("[\\\\/:*?\"<>|]+"), "_").ifBlank { "track.mp3" }
        val target = File(subCanonical, safeLeaf).canonicalFile
        require(target.path.startsWith(subCanonical.path + File.separator)) {
            "Invalid share file path"
        }
        return target
    }

    fun markPendingDeleteAfterShare(file: File?) {
        val subDirName = file?.parentFile?.name ?: return
        if (subDirName.isNotBlank()) {
            pendingDeleteSubDirs.add(subDirName)
            shareLeftForeground = false
        }
    }

    fun onHostPaused() {
        if (pendingDeleteSubDirs.isNotEmpty()) {
            shareLeftForeground = true
        }
    }

    fun consumeAndDeletePendingShares(context: Context): Int {
        if (!shareLeftForeground || pendingDeleteSubDirs.isEmpty()) return 0
        val toDelete = pendingDeleteSubDirs.toList()
        pendingDeleteSubDirs.removeAll(toDelete.toSet())
        shareLeftForeground = false
        return deleteShareSubDirs(context, toDelete)
    }

    fun deleteShareSubDirs(context: Context, subDirs: Collection<String>): Int {
        if (subDirs.isEmpty()) return 0
        return runCatching {
            val rootCanonical = File(context.cacheDir, SHARED_AUDIO_DIR).canonicalFile
            if (!rootCanonical.exists()) return@runCatching 0
            var removed = 0
            for (sub in subDirs) {
                val safeSub = sub.replace(Regex("[^a-zA-Z0-9_-]"), "")
                if (safeSub.isBlank()) continue
                val target = File(rootCanonical, safeSub).canonicalFile
                if (target.path.startsWith(rootCanonical.path + File.separator) && target.exists()) {
                    if (target.deleteRecursively()) {
                        removed++
                    }
                }
            }
            removed
        }.getOrDefault(0)
    }

    fun cleanupAllSharedAudio(context: Context) {
        pendingDeleteSubDirs.clear()
        shareLeftForeground = false
        runCatching {
            val root = File(context.cacheDir, SHARED_AUDIO_DIR)
            if (root.exists()) {
                root.deleteRecursively()
            }
        }
    }

    private fun cleanupOldShareDirs(context: Context, keepSubDir: String) {
        runCatching {
            val root = File(context.cacheDir, SHARED_AUDIO_DIR)
            val cutoff = System.currentTimeMillis() - STALE_MAX_AGE_MS
            root.listFiles()?.forEach { child ->
                if (child.name != keepSubDir && child.lastModified() < cutoff) {
                    child.deleteRecursively()
                } else if (child.isFile && child.name.endsWith(".part")) {
                    child.delete()
                }
            }
        }
    }

    private fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(5).joinToString("") { "%02x".format(it) }
    }
}
