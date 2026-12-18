package com.example.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class InstalledPackageVersion(
    val versionName: String,
    val versionCode: Long,
)

data class RemoteApkRelease(
    val versionName: String,
    val fileName: String,
    val downloadUrl: String,
    val releaseNotes: String? = null,
    val fileSizeBytes: Long = 0L,
    val sortTimestamp: Long = 0L,
)

sealed class ChannelCheckResult {
    data object Idle : ChannelCheckResult()
    data object Checking : ChannelCheckResult()
    data class Available(
        val release: RemoteApkRelease,
        val isNewer: Boolean,
    ) : ChannelCheckResult()

    data class NoApkFound(val remoteVersionTag: String? = null) : ChannelCheckResult()
    data class Error(val message: String) : ChannelCheckResult()
}

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data object Resolving : UpdateDownloadState()
    data class Downloading(
        val release: RemoteApkRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressPercent: Int,
    ) : UpdateDownloadState()

    data class AwaitingUnknownSourcePermission(
        val release: RemoteApkRelease,
        val apkFilePath: String,
    ) : UpdateDownloadState()

    data class ReadyToInstall(
        val release: RemoteApkRelease,
        val apkFilePath: String,
    ) : UpdateDownloadState()

    data class Failed(
        val message: String,
    ) : UpdateDownloadState()
}

data class AppUpdateUiState(
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
    val isChecking: Boolean = false,
    val hasCheckedOnce: Boolean = false,
    val githubResult: ChannelCheckResult = ChannelCheckResult.Idle,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val canRequestPackageInstalls: Boolean = true,
) {
    val newerRelease: RemoteApkRelease?
        get() = (githubResult as? ChannelCheckResult.Available)
            ?.takeIf { it.isNewer }
            ?.release

    val isLatest: Boolean
        get() {
            if (!hasCheckedOnce || isChecking) return false
            if (newerRelease != null) return false
            return githubResult is ChannelCheckResult.Available ||
                githubResult is ChannelCheckResult.NoApkFound
        }
}

object AppUpdateVersionUtils {
    private val SEMVER_REGEX = Regex("""v?(\d+(?:\.\d+){1,3})(?:[-_.]?(?:build|b|r)?(\d+))?""", RegexOption.IGNORE_CASE)
    private val SINGLE_V_REGEX = Regex("""\bv(\d+)\b""", RegexOption.IGNORE_CASE)
    private val GITHUB_DOWNLOAD_HREF_REGEX = Regex("""href\s*=\s*["']([^"']*/releases/download/[^"']+\.apk)["']""", RegexOption.IGNORE_CASE)
    private val GITHUB_TAG_HREF_REGEX = Regex("""href\s*=\s*["']([^"']*/releases/tag/([^"'/?#]+))["']""", RegexOption.IGNORE_CASE)

    fun extractVersionString(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
        val semver = SEMVER_REGEX.find(cleaned)
        if (semver != null) {
            val base = semver.groupValues[1]
            val build = semver.groupValues[2]
            return if (build.isNotBlank()) "$base.$build" else base
        }
        val singleV = SINGLE_V_REGEX.find(cleaned)
        if (singleV != null) {
            return singleV.groupValues[1]
        }
        return null
    }

    fun compareVersions(remote: String?, current: String?): Int {
        val rParts = parseVersionParts(remote)
        val cParts = parseVersionParts(current)
        if (rParts.isEmpty() && cParts.isEmpty()) return 0
        if (rParts.isEmpty()) return -1
        if (cParts.isEmpty()) return 1
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0L }
            val cv = cParts.getOrElse(i) { 0L }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    private fun parseVersionParts(raw: String?): List<Long> {
        val normalized = extractVersionString(raw) ?: raw?.trim().orEmpty()
        if (normalized.isBlank()) return emptyList()
        return normalized
            .removePrefix("v")
            .removePrefix("V")
            .split('.', '-', '_')
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toLongOrNull() }
    }

    fun parseGithubReleasesJson(rawJson: String): RemoteApkRelease? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null
        val releaseObjects = mutableListOf<JSONObject>()
        if (trimmed.startsWith("{")) {
            releaseObjects.add(JSONObject(trimmed))
        } else if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { releaseObjects.add(it) }
            }
        }
        val parsedReleases = mutableListOf<RemoteApkRelease>()
        for (obj in releaseObjects) {
            if (obj.optBoolean("draft", false)) continue
            val tagName = obj.optString("tag_name").trim()
            val releaseName = obj.optString("name").trim()
            val notes = obj.optString("body").trim().takeIf { it.isNotBlank() }
            val publishedTs = parseIsoTimestamp(obj.optString("published_at"))
            val assets = obj.optJSONArray("assets") ?: continue
            val apkAssets = mutableListOf<RemoteApkRelease>()
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val fileName = asset.optString("name").trim()
                val dlUrl = asset.optString("browser_download_url").trim()
                if (!fileName.endsWith(".apk", ignoreCase = true) || dlUrl.isBlank()) continue
                val ver = extractVersionString(tagName)
                    ?: extractVersionString(releaseName)
                    ?: extractVersionString(fileName)
                    ?: tagName.ifBlank { fileName }
                apkAssets.add(
                    RemoteApkRelease(
                        versionName = ver,
                        fileName = fileName,
                        downloadUrl = dlUrl,
                        releaseNotes = notes,
                        fileSizeBytes = asset.optLong("size", 0L),
                        sortTimestamp = publishedTs,
                    ),
                )
            }
            pickPreferredAbiApk(apkAssets)?.let { parsedReleases.add(it) }
        }
        return selectLatestApkCandidate(parsedReleases)
    }

    fun parseGithubReleasesHtml(html: String): RemoteApkRelease? {
        if (html.isBlank()) return null
        val candidates = mutableListOf<RemoteApkRelease>()
        for (match in GITHUB_DOWNLOAD_HREF_REGEX.findAll(html)) {
            val href = match.groupValues[1].trim()
            val fullUrl = if (href.startsWith("http")) href else "https://github.com$href"
            val fileName = decodeUrlSegment(fullUrl.substringAfterLast('/'))
            val tagFromPath = fullUrl.substringAfter("/releases/download/", "").substringBefore('/')
            val version = extractVersionString(tagFromPath)
                ?: extractVersionString(fileName)
                ?: tagFromPath.ifBlank { fileName }
            candidates.add(
                RemoteApkRelease(
                    versionName = version,
                    fileName = fileName,
                    downloadUrl = fullUrl,
                ),
            )
        }
        return selectLatestApkCandidate(candidates)
    }

    fun extractLatestGithubTagFromHtml(html: String): String? {
        return GITHUB_TAG_HREF_REGEX.findAll(html)
            .mapNotNull { match ->
                val rawTag = decodeUrlSegment(match.groupValues[2].trim())
                extractVersionString(rawTag) ?: rawTag.takeIf { it.isNotBlank() }
            }
            .maxWithOrNull { a, b -> compareVersions(a, b) }
    }

    fun selectLatestApkCandidate(candidates: List<RemoteApkRelease>): RemoteApkRelease? {
        if (candidates.isEmpty()) return null
        return candidates.maxWithOrNull { a, b ->
            val vCmp = compareVersions(a.versionName, b.versionName)
            if (vCmp != 0) return@maxWithOrNull vCmp
            val tCmp = a.sortTimestamp.compareTo(b.sortTimestamp)
            if (tCmp != 0) return@maxWithOrNull tCmp
            val abiCmp = abiPreferenceScore(a.fileName).compareTo(abiPreferenceScore(b.fileName))
            if (abiCmp != 0) return@maxWithOrNull abiCmp
            a.fileName.compareTo(b.fileName, ignoreCase = true)
        }
    }

    private fun pickPreferredAbiApk(assets: List<RemoteApkRelease>): RemoteApkRelease? {
        if (assets.isEmpty()) return null
        return assets.maxByOrNull { abiPreferenceScore(it.fileName) }
    }

    private fun abiPreferenceScore(fileName: String): Int {
        val lower = fileName.lowercase(Locale.US)
        var score = 0
        if ("release" in lower) score += 20
        if ("universal" in lower || ("arm64" !in lower && "armeabi" !in lower && "x86" !in lower)) score += 15
        if ("arm64" in lower || "v8a" in lower) score += 12
        if ("debug" in lower) score -= 50
        return score
    }

    private fun parseIsoTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        val digits = iso.filter { it.isDigit() }
        return digits.take(14).toLongOrNull() ?: 0L
    }

    private fun decodeUrlSegment(segment: String): String {
        return runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
    }
}

class AppUpdateManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(buildInitialUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    @Volatile
    private var pendingInstallApkFile: File? = null

    init {
        ensureSilentNotificationChannel()
    }

    private fun buildInitialUiState(): AppUpdateUiState {
        val installed = getInstalledPackageVersion()
        return AppUpdateUiState(
            currentVersionName = installed.versionName,
            currentVersionCode = installed.versionCode,
            canRequestPackageInstalls = canRequestPackageInstalls(),
        )
    }

    fun getInstalledPackageVersion(): InstalledPackageVersion {
        return runCatching {
            val pm = appContext.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(appContext.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appContext.packageName, 0)
            }
            val verName = info.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledPackageVersion(versionName = verName, versionCode = verCode)
        }.getOrDefault(
            InstalledPackageVersion(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE.toLong(),
            ),
        )
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun refreshInstallPermissionAndResumePending() {
        val canInstall = canRequestPackageInstalls()
        val installed = getInstalledPackageVersion()
        _state.update {
            it.copy(
                currentVersionName = installed.versionName,
                currentVersionCode = installed.versionCode,
                canRequestPackageInstalls = canInstall,
            )
        }
        val pending = pendingInstallApkFile
        if (canInstall && pending != null && pending.exists()) {
            pendingInstallApkFile = null
            val release = (_state.value.downloadState as? UpdateDownloadState.AwaitingUnknownSourcePermission)?.release
                ?: RemoteApkRelease(
                    versionName = installed.versionName,
                    fileName = pending.name,
                    downloadUrl = "",
                )
            launchApkInstaller(release, pending)
        }
    }

    fun checkForUpdates() {
        checkJob?.cancel()
        checkJob = scope.launch {
            val installed = getInstalledPackageVersion()
            _state.update {
                it.copy(
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    isChecking = true,
                    githubResult = ChannelCheckResult.Checking,
                    canRequestPackageInstalls = canRequestPackageInstalls(),
                )
            }
            val ghRes = checkGithubChannel(installed.versionName)
            _state.update {
                it.copy(
                    isChecking = false,
                    hasCheckedOnce = true,
                    githubResult = ghRes,
                )
            }
        }
    }

    fun startGithubUpdate() {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val installed = getInstalledPackageVersion()
            _state.update {
                it.copy(
                    currentVersionName = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    downloadState = UpdateDownloadState.Resolving,
                )
            }

            val cachedAvailable = (_state.value.githubResult as? ChannelCheckResult.Available)
                ?.takeIf { it.isNewer }
            val checkRes = cachedAvailable ?: checkGithubChannel(installed.versionName).also { res ->
                _state.update { it.copy(githubResult = res, hasCheckedOnce = true) }
            }

            val release = when (checkRes) {
                is ChannelCheckResult.Available -> checkRes.release
                is ChannelCheckResult.NoApkFound -> {
                    val msg = if (!checkRes.remoteVersionTag.isNullOrBlank()) {
                        "GitHub 发现版本 ${checkRes.remoteVersionTag}，但未找到可下载的 APK 文件"
                    } else {
                        "GitHub 仓库中未找到 APK 安装包"
                    }
                    _state.update { it.copy(downloadState = UpdateDownloadState.Failed(msg)) }
                    return@launch
                }
                is ChannelCheckResult.Error -> {
                    _state.update { it.copy(downloadState = UpdateDownloadState.Failed(checkRes.message)) }
                    return@launch
                }
                else -> return@launch
            }

            downloadAndAutoInstall(release)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        notificationManager.cancel(UPDATE_NOTIFICATION_ID)
        _state.update { it.copy(downloadState = UpdateDownloadState.Idle) }
    }

    fun openUnknownSourceSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun retryInstallNow() {
        val path = when (val ds = _state.value.downloadState) {
            is UpdateDownloadState.ReadyToInstall -> ds.apkFilePath
            is UpdateDownloadState.AwaitingUnknownSourcePermission -> ds.apkFilePath
            else -> pendingInstallApkFile?.absolutePath
        } ?: return
        val file = File(path)
        if (!file.exists()) return
        val release = when (val ds = _state.value.downloadState) {
            is UpdateDownloadState.ReadyToInstall -> ds.release
            is UpdateDownloadState.AwaitingUnknownSourcePermission -> ds.release
            else -> RemoteApkRelease(
                versionName = _state.value.currentVersionName,
                fileName = file.name,
                downloadUrl = "",
            )
        }
        if (canRequestPackageInstalls()) {
            launchApkInstaller(release, file)
        } else {
            pendingInstallApkFile = file
            _state.update {
                it.copy(
                    downloadState = UpdateDownloadState.AwaitingUnknownSourcePermission(release, file.absolutePath),
                    canRequestPackageInstalls = false,
                )
            }
            openUnknownSourceSettings()
        }
    }

    private fun checkGithubChannel(currentVersion: String): ChannelCheckResult {
        var latestTagWithoutApk: String? = null
        val apiEndpoints = listOf(
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest",
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=10",
        )
        var lastError: String? = null
        for (url in apiEndpoints) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", UPDATE_UA)
                .get()
                .build()
            val callRes = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code != 404) {
                            lastError = "GitHub 返回 HTTP ${resp.code}"
                        }
                        return@use null
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = AppUpdateVersionUtils.parseGithubReleasesJson(body)
                    if (parsed != null) return@use parsed
                    if (body.trim().startsWith("{")) {
                        val tag = JSONObject(body).optString("tag_name").trim()
                        if (tag.isNotBlank()) latestTagWithoutApk = tag
                    } else if (body.trim().startsWith("[")) {
                        val arr = JSONArray(body)
                        val firstTag = arr.optJSONObject(0)?.optString("tag_name")?.trim()
                        if (!firstTag.isNullOrBlank()) latestTagWithoutApk = firstTag
                    }
                    null
                }
            }
            callRes.onFailure { lastError = it.message ?: "无法连接 GitHub" }
            val release = callRes.getOrNull()
            if (release != null) {
                val isNewer = AppUpdateVersionUtils.compareVersions(release.versionName, currentVersion) > 0
                return ChannelCheckResult.Available(release = release, isNewer = isNewer)
            }
        }

        // GitHub Releases 网页兜底解析
        val htmlReq = Request.Builder()
            .url("https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases")
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()
        val htmlRes = runCatching {
            client.newCall(htmlReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    lastError = "GitHub 页面返回 HTTP ${resp.code}"
                    return@use null
                }
                val html = resp.body?.string().orEmpty()
                val parsedHtml = AppUpdateVersionUtils.parseGithubReleasesHtml(html)
                if (parsedHtml != null) return@use parsedHtml
                val tag = AppUpdateVersionUtils.extractLatestGithubTagFromHtml(html)
                if (!tag.isNullOrBlank()) latestTagWithoutApk = tag
                null
            }
        }
        htmlRes.onFailure { if (lastError == null) lastError = it.message ?: "无法连接 GitHub" }
        val htmlRelease = htmlRes.getOrNull()
        if (htmlRelease != null) {
            val isNewer = AppUpdateVersionUtils.compareVersions(htmlRelease.versionName, currentVersion) > 0
            return ChannelCheckResult.Available(release = htmlRelease, isNewer = isNewer)
        }

        if (!latestTagWithoutApk.isNullOrBlank()) {
            return ChannelCheckResult.NoApkFound(remoteVersionTag = latestTagWithoutApk)
        }

        // 检查 Tags 接口确认是否存在版本标签
        val tagsReq = Request.Builder()
            .url("https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/tags?per_page=10")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", UPDATE_UA)
            .get()
            .build()
        runCatching {
            client.newCall(tagsReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val firstTag = arr.optJSONObject(0)?.optString("name")?.trim()
                    if (!firstTag.isNullOrBlank()) {
                        return ChannelCheckResult.NoApkFound(remoteVersionTag = firstTag)
                    }
                }
            }
        }

        return if (lastError != null) {
            ChannelCheckResult.Error(lastError!!)
        } else {
            ChannelCheckResult.NoApkFound()
        }
    }

    private fun downloadAndAutoInstall(release: RemoteApkRelease) {
        ensureSilentNotificationChannel()
        val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                runCatching { old.delete() }
            }
        }
        val safeName = release.fileName
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "mymusic_update.apk" }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")
        if (tempFile.exists()) runCatching { tempFile.delete() }

        postSilentProgressNotification(
            title = "正在下载我的音乐 v${release.versionName}",
            content = "来自 GitHub 官方仓库",
            progress = 0,
            indeterminate = release.fileSizeBytes <= 0L,
        )

        val req = Request.Builder()
            .url(release.downloadUrl)
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = "下载失败：HTTP ${resp.code}"
                    postSilentStatusNotification("更新下载失败", msg, autoCancel = true)
                    _state.update { it.copy(downloadState = UpdateDownloadState.Failed(msg)) }
                    return
                }
                val body = resp.body ?: throw IllegalStateException("安装包响应为空")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.fileSizeBytes
                var downloaded = 0L
                var lastNotifyAtMs = 0L
                var lastPercent = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyAtMs >= 350L || pct != lastPercent) {
                                lastNotifyAtMs = now
                                lastPercent = pct
                                _state.update {
                                    it.copy(
                                        downloadState = UpdateDownloadState.Downloading(
                                            release = release,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                            progressPercent = pct,
                                        ),
                                    )
                                }
                                val sizeLabel = if (totalBytes > 0L) {
                                    "${formatMb(downloaded)} / ${formatMb(totalBytes)} ($pct%)"
                                } else {
                                    "已下载 ${formatMb(downloaded)}"
                                }
                                postSilentProgressNotification(
                                    title = "正在下载我的音乐 v${release.versionName}",
                                    content = sizeLabel,
                                    progress = pct,
                                    indeterminate = totalBytes <= 0L,
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!isValidApkFile(tempFile)) {
                runCatching { tempFile.delete() }
                val msg = "下载文件不是有效的 APK 安装包"
                postSilentStatusNotification("更新下载失败", msg, autoCancel = true)
                _state.update { it.copy(downloadState = UpdateDownloadState.Failed(msg)) }
                return
            }

            if (targetFile.exists()) runCatching { targetFile.delete() }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                runCatching { tempFile.delete() }
            }

            handleDownloadedApk(release, targetFile)
        } catch (e: CancellationException) {
            runCatching { tempFile.delete() }
            notificationManager.cancel(UPDATE_NOTIFICATION_ID)
            throw e
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            val msg = "下载失败：${e.message ?: "网络异常"}"
            postSilentStatusNotification("更新下载失败", msg, autoCancel = true)
            _state.update { it.copy(downloadState = UpdateDownloadState.Failed(msg)) }
        }
    }

    private fun handleDownloadedApk(release: RemoteApkRelease, apkFile: File) {
        if (!canRequestPackageInstalls()) {
            pendingInstallApkFile = apkFile
            _state.update {
                it.copy(
                    downloadState = UpdateDownloadState.AwaitingUnknownSourcePermission(
                        release = release,
                        apkFilePath = apkFile.absolutePath,
                    ),
                    canRequestPackageInstalls = false,
                )
            }
            val settingsIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}"),
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            } else {
                Intent(appContext, MainActivity::class.java)
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                201,
                settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            postSilentStatusNotification(
                title = "更新包已就绪 v${release.versionName}",
                content = "请开启“允许安装未知应用”以自动安装",
                contentIntent = pendingIntent,
                autoCancel = true,
            )
            openUnknownSourceSettings()
            return
        }

        launchApkInstaller(release, apkFile)
    }

    private fun launchApkInstaller(release: RemoteApkRelease, apkFile: File) {
        val apkUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val installPendingIntent = PendingIntent.getActivity(
            appContext,
            202,
            installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        postSilentStatusNotification(
            title = "我的音乐 v${release.versionName} 下载完成",
            content = "点击安装最新版本",
            contentIntent = installPendingIntent,
            autoCancel = true,
        )
        _state.update {
            it.copy(
                downloadState = UpdateDownloadState.ReadyToInstall(
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                ),
                canRequestPackageInstalls = true,
            )
        }
        runCatching { appContext.startActivity(installIntent) }
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 16_384L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(2)
                input.read(header) == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    private fun ensureSilentNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = notificationManager.getNotificationChannel(UPDATE_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    UPDATE_CHANNEL_ID,
                    "应用更新下载",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "后台静默显示应用更新下载进度与安装提示"
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    private fun postSilentProgressNotification(
        title: String,
        content: String,
        progress: Int,
        indeterminate: Boolean,
    ) {
        val openAppIntent = PendingIntent.getActivity(
            appContext,
            200,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_music)
            .setContentTitle(title)
            .setContentText(content)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(openAppIntent)
            .build()
        runCatching { notificationManager.notify(UPDATE_NOTIFICATION_ID, notification) }
    }

    private fun postSilentStatusNotification(
        title: String,
        content: String,
        contentIntent: PendingIntent? = null,
        autoCancel: Boolean = true,
    ) {
        val fallbackIntent = PendingIntent.getActivity(
            appContext,
            203,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_music)
            .setContentTitle(title)
            .setContentText(content)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .setAutoCancel(autoCancel)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent ?: fallbackIntent)
            .build()
        runCatching { notificationManager.notify(UPDATE_NOTIFICATION_ID, notification) }
    }

    private fun formatMb(bytes: Long): String {
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    companion object {
        const val GITHUB_OWNER = "3059591662waa-star"
        const val GITHUB_REPO = "Mymusic"
        const val GITHUB_REPO_URL = "https://github.com/3059591662waa-star/Mymusic/"
        private const val UPDATE_CHANNEL_ID = "mymusic_app_update_silent"
        private const val UPDATE_NOTIFICATION_ID = 4109
        private const val UPDATE_UA = "MyMusic-Android-Updater/1.0"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
