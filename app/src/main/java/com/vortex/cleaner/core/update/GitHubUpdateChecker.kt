package com.vortex.cleaner.core.update

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vortex.cleaner.BuildConfig
import com.vortex.cleaner.MainActivity
import com.vortex.cleaner.R
import com.vortex.cleaner.VortexCleanerApp
import com.vortex.cleaner.core.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class GitHubReleaseUpdate(
    val tagName: String,
    val cleanVersion: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkAssetName: String?,
    val publishedAt: String
)

sealed interface UpdateCheckResult {
    data class UpdateRequired(val release: GitHubReleaseUpdate) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Failed(val reason: String) : UpdateCheckResult
}

@Singleton
class GitHubUpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    companion object {
        const val GITHUB_OWNER = "DvnPpy"
        const val GITHUB_REPO = "VortexCleaner"
        const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        const val REPO_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
        const val REPO_RELEASES_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
        private const val UPDATE_NOTIFICATION_ID = 7099
    }

    private val _mandatoryUpdate = MutableStateFlow<GitHubReleaseUpdate?>(null)
    val mandatoryUpdate: StateFlow<GitHubReleaseUpdate?> = _mandatoryUpdate.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    suspend fun checkForUpdate(notifyIfAvailable: Boolean = true): UpdateCheckResult = withContext(ioDispatcher) {
        if (_isChecking.value) {
            val existing = _mandatoryUpdate.value
            return@withContext if (existing != null) {
                UpdateCheckResult.UpdateRequired(existing)
            } else {
                UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
        }

        _isChecking.value = true
        try {
            val connection = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "VortexCleaner-Android/${BuildConfig.VERSION_NAME}")
            }

            try {
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    // Belum ada Release yang dipublikasikan di GitHub
                    return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Failed("GitHub mengembalikan kode HTTP $code")
                }

                val responseBody = BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                    reader.readText()
                }

                val json = JSONObject(responseBody)
                val isDraft = json.optBoolean("draft", false)
                val isPrerelease = json.optBoolean("prerelease", false)
                if (isDraft || isPrerelease) {
                    return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }

                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isBlank()) {
                    return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }

                val cleanRemote = normalizeVersionString(tagName)
                val cleanLocal = normalizeVersionString(BuildConfig.VERSION_NAME)

                if (!isRemoteVersionNewer(cleanRemote, cleanLocal)) {
                    _mandatoryUpdate.value = null
                    return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }

                val title = json.optString("name", "").trim().ifEmpty { "VortexCleaner $tagName" }
                val body = json.optString("body", "").trim().ifEmpty {
                    "Pembaruan versi terbaru ($tagName) tersedia di GitHub. Harap perbarui aplikasi untuk melanjutkan."
                }
                val htmlUrl = json.optString("html_url", REPO_RELEASES_WEB_URL).trim().ifEmpty { REPO_RELEASES_WEB_URL }
                val publishedAt = json.optString("published_at", "")

                var apkUrl: String? = null
                var apkName: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val downloadUrl = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                            // Prioritaskan APK rilis/stabil dibanding debug jika ada lebih dari satu asset APK
                            if (apkUrl == null || (!name.contains("debug", ignoreCase = true) && apkName?.contains("debug", ignoreCase = true) == true)) {
                                apkUrl = downloadUrl
                                apkName = name
                            }
                        }
                    }
                }

                val update = GitHubReleaseUpdate(
                    tagName = tagName,
                    cleanVersion = cleanRemote,
                    title = title,
                    releaseNotes = body,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    apkAssetName = apkName,
                    publishedAt = publishedAt
                )
                _mandatoryUpdate.value = update
                if (notifyIfAvailable) {
                    showUpdateAvailableNotification(update)
                }
                UpdateCheckResult.UpdateRequired(update)
            } finally {
                connection.disconnect()
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Failed(t.localizedMessage ?: "Tidak dapat terhubung ke GitHub.")
        } finally {
            _isChecking.value = false
        }
    }

    fun openDownloadUrl(targetContext: Context, release: GitHubReleaseUpdate) {
        val url = release.apkDownloadUrl ?: release.htmlUrl
        openWebUrl(targetContext, url)
    }

    fun openWebUrl(targetContext: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            targetContext.startActivity(intent)
        }
    }

    private fun showUpdateAvailableNotification(release: GitHubReleaseUpdate) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val downloadTarget = release.apkDownloadUrl ?: release.htmlUrl
        val openDownloadIntent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadTarget)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val downloadPendingIntent = PendingIntent.getActivity(
            context,
            7101,
            openDownloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            7100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, VortexCleanerApp.UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Pembaruan Wajib VortexCleaner ${release.tagName}")
            .setContentText("Versi baru tersedia di GitHub. Ketuk untuk mengunduh pembaruan wajib.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "VortexCleaner ${release.tagName} tersedia di GitHub (versi saat ini: v${BuildConfig.VERSION_NAME}). Anda wajib memperbarui aplikasi agar tetap optimal."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Unduh Update", downloadPendingIntent)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(UPDATE_NOTIFICATION_ID, notification)
    }

    internal fun normalizeVersionString(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        return cleaned.ifEmpty { "0.0.0" }
    }

    internal fun isRemoteVersionNewer(remoteClean: String, localClean: String): Boolean {
        val remoteParts = remoteClean.split('.').map { it.toIntOrNull() ?: 0 }
        val localParts = localClean.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
