package com.unkeys.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.unkeys.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val apkSha256: String = "",
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data object RepoPrivateOrUnavailable : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Checks GitHub Releases for a newer APK and downloads/launches the system installer.
 * Only runs when the user explicitly triggers an update check (or automatically in release builds)
 * — speech recognition stays 100% offline.
 */
object AppUpdater {
    const val REPO_URL = "https://github.com/unkeys-app/android"
    const val RELEASES_URL = "$REPO_URL/releases"
    private const val LATEST_API_URL = "https://api.github.com/repos/unkeys-app/android/releases/latest"
    private const val RELEASES_LIST_API_URL = "https://api.github.com/repos/unkeys-app/android/releases?per_page=3"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val firstAttempt = fetchLatestOnce(LATEST_API_URL, isList = false)
        if (firstAttempt is UpdateCheckResult.UpdateAvailable || firstAttempt is UpdateCheckResult.RepoPrivateOrUnavailable) {
            return@withContext firstAttempt
        }
        // Fallback to releases list (bypasses occasional CDN lag on /releases/latest)
        val fallback = fetchLatestOnce(RELEASES_LIST_API_URL, isList = true)
        if (fallback is UpdateCheckResult.UpdateAvailable) {
            fallback
        } else {
            firstAttempt
        }
    }

    private fun fetchLatestOnce(urlStr: String, isList: Boolean): UpdateCheckResult {
        return try {
            val request = Request.Builder()
                .url(urlStr)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "unKeys/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code == 404 || code == 401 || code == 403) {
                    return UpdateCheckResult.RepoPrivateOrUnavailable
                }
                if (!response.isSuccessful) {
                    return UpdateCheckResult.Error("HTTP $code")
                }

                val body = response.body.string()
                val json = if (isList) {
                    val arr = JSONArray(body)
                    var chosen: JSONObject? = null
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        if (item.optBoolean("draft", false) || item.optBoolean("prerelease", false)) continue
                        chosen = item
                        break
                    }
                    chosen ?: return UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                } else {
                    JSONObject(body)
                }

                val tag = json.optString("tag_name").trim()
                val remoteVersion = tag.removePrefix("v").removePrefix("V").trim()
                val releaseUrl = json.optString("html_url", RELEASES_URL)
                val notes = json.optString("body").trim()

                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                var apkName = ""
                var apkSize = 0L
                var apkSha256 = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url")
                            apkName = name
                            apkSize = a.optLong("size", 0L)
                            val rawDigest = a.optString("digest").trim()
                            if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                                apkSha256 = rawDigest.substringAfter(':').trim().lowercase()
                            }
                            break
                        }
                    }
                }

                if (remoteVersion.isNotEmpty() && isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME) && apkUrl.isNotEmpty()) {
                    UpdateCheckResult.UpdateAvailable(
                        ReleaseInfo(
                            tagName = tag,
                            versionName = remoteVersion,
                            releaseNotes = notes,
                            releaseUrl = releaseUrl,
                            apkUrl = apkUrl,
                            apkName = apkName,
                            apkSizeBytes = apkSize,
                            apkSha256 = apkSha256,
                        ),
                    )
                } else {
                    UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.localizedMessage ?: "Network error")
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean previous APKs
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, release.apkName.ifBlank { "unkeys-${release.versionName}.apk" })

        try {
            val request = Request.Builder()
                .url(release.apkUrl)
                .header("User-Agent", "unKeys/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val total = response.body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                val digest = if (release.apkSha256.length == 64) MessageDigest.getInstance("SHA-256") else null
                response.body.byteStream().use { input ->
                    FileOutputStream(target).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            digest?.update(buf, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }
                if (digest != null) {
                    val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHex.equals(release.apkSha256, ignoreCase = true)) {
                        throw SecurityException("APK SHA-256 checksum mismatch")
                    }
                }
            }
            target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /**
     * Returns true if the installer was launched, or false if the user was sent to enable
     * "Install unknown apps" permission first.
     */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = parseVersionParts(remote)
        val cParts = parseVersionParts(current)
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        val rPre = remote.substringAfter('-', "").trim()
        val cPre = current.substringAfter('-', "").trim()
        if (rPre == cPre) return false
        if (rPre.isEmpty()) return true // stable > prerelease
        if (cPre.isEmpty()) return false // prerelease < stable
        return rPre > cPre
    }

    private fun parseVersionParts(version: String): List<Int> {
        val clean = version.substringBefore('-').trim()
        return clean.split('.').map { it.toIntOrNull() ?: 0 }
    }
}
