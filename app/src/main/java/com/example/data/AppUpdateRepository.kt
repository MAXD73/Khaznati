package com.example.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import com.example.R
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @Json(name = "browser_download_url") val browserDownloadUrl: String = "",
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    val draft: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

data class AppUpdateInfo(
    val latestVersionName: String,
    val title: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val publishedAt: String,
)

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateCheckResult
    data class UpToDate(val currentVersion: String, val noReleasesPublishedYet: Boolean = false) : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

sealed interface UpdateDownloadOutcome {
    data class StartedInDownloadManager(val downloadId: Long, val fileName: String) : UpdateDownloadOutcome
    data object OpenedInBrowser : UpdateDownloadOutcome
    data class Failed(val message: String) : UpdateDownloadOutcome
}

class AppUpdateRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun checkForUpdate(currentVersionName: String): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Khaznaty-Android/$currentVersionName")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext AppUpdateCheckResult.UpToDate(
                        currentVersion = currentVersionName,
                        noReleasesPublishedYet = true,
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext AppUpdateCheckResult.Error("تعذر فحص التحديثات (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext AppUpdateCheckResult.Error("استجابة غير مكتملة من GitHub")
                }
                val parsed = parseGitHubReleaseJson(body)
                    ?: return@withContext AppUpdateCheckResult.Error("تعذر قراءة بيانات الإصدار")

                if (compareVersionStrings(parsed.latestVersionName, currentVersionName) > 0) {
                    AppUpdateCheckResult.UpdateAvailable(parsed)
                } else {
                    AppUpdateCheckResult.UpToDate(currentVersion = currentVersionName)
                }
            }
        }.getOrElse { err ->
            AppUpdateCheckResult.Error(err.message ?: "تعذر الاتصال بخادم التحديثات")
        }
    }

    fun startUpdateDownload(context: Context, info: AppUpdateInfo): UpdateDownloadOutcome {
        val downloadUrl = info.apkDownloadUrl
        if (downloadUrl.isNullOrBlank()) {
            return if (openInBrowser(context, info.releasePageUrl)) {
                UpdateDownloadOutcome.OpenedInBrowser
            } else {
                UpdateDownloadOutcome.Failed("لا يوجد متصفح متاح لفتح صفحة الإصدار")
            }
        }

        // Android 10+ (API 29+) allows saving directly to public Downloads via DownloadManager with zero storage permissions.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            if (dm != null) {
                val safeName = info.apkFileName
                    .replace(Regex("[^a-zA-Z0-9._-]"), "-")
                    .ifBlank { "khaznaty-${info.latestVersionName}.apk" }
                val dmResult = runCatching {
                    val req = DownloadManager.Request(Uri.parse(downloadUrl))
                        .setTitle("تحديث خزنتي ${info.latestVersionName}")
                        .setDescription("اضغط لفتح التحديث بعد اكتمال التنزيل")
                        .setMimeType("application/vnd.android.package-archive")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setAllowedOverMetered(true)
                        .setAllowedOverRoaming(true)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
                    val id = dm.enqueue(req)
                    UpdateDownloadOutcome.StartedInDownloadManager(downloadId = id, fileName = safeName)
                }
                if (dmResult.isSuccess) {
                    return dmResult.getOrThrow()
                }
            }
        }

        // Fallback for Android 7-9 or restricted devices: open direct APK URL in browser (zero permissions).
        return if (openInBrowser(context, downloadUrl)) {
            UpdateDownloadOutcome.OpenedInBrowser
        } else {
            UpdateDownloadOutcome.Failed("تعذر بدء التنزيل أو فتح المتصفح")
        }
    }

    fun openDownloadsFolder(context: Context): Boolean {
        val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(downloadsIntent) }.isSuccess) {
            return true
        }
        val docsIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"), "vnd.android.document/directory")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(docsIntent) }.isSuccess) {
            return true
        }
        Toast.makeText(
            context,
            context.getString(R.string.update_open_downloads_fallback),
            Toast.LENGTH_LONG,
        ).show()
        return false
    }

    fun openInBrowser(context: Context, url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            Toast.makeText(
                context,
                context.getString(R.string.developer_open_link_error),
                Toast.LENGTH_SHORT,
            ).show()
            false
        }
    }

    companion object {
        const val GITHUB_REPO = "MAXD73/Khaznaty"
        const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        const val GITHUB_RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases"

        private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        private val releaseAdapter = moshi.adapter(GitHubReleaseDto::class.java)

        fun normalizeVersion(raw: String): String {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore("-")
                .substringBefore("+")
                .trim()
        }

        fun compareVersionStrings(candidate: String, current: String): Int {
            val aParts = normalizeVersion(candidate).split(".").map { it.toIntOrNull() ?: 0 }
            val bParts = normalizeVersion(current).split(".").map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(aParts.size, bParts.size)
            for (i in 0 until maxLen) {
                val a = aParts.getOrElse(i) { 0 }
                val b = bParts.getOrElse(i) { 0 }
                if (a != b) return a.compareTo(b)
            }
            return 0
        }

        fun parseGitHubReleaseJson(rawJson: String): AppUpdateInfo? {
            return runCatching {
                val dto = releaseAdapter.fromJson(rawJson) ?: return@runCatching null
                if (dto.draft) return@runCatching null
                val version = normalizeVersion(dto.tagName).ifBlank { return@runCatching null }
                val title = dto.name?.trim()?.ifBlank { null } ?: "الإصدار $version"
                val body = dto.body?.trim().orEmpty()
                val htmlUrl = dto.htmlUrl?.ifBlank { null } ?: GITHUB_RELEASES_PAGE
                val publishedAt = dto.publishedAt.orEmpty()

                val apkAsset = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }

                AppUpdateInfo(
                    latestVersionName = version,
                    title = title,
                    releaseNotes = body,
                    releasePageUrl = htmlUrl,
                    apkDownloadUrl = apkAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                    apkFileName = apkAsset?.name?.takeIf { it.isNotBlank() } ?: "khaznaty-$version.apk",
                    apkSizeBytes = apkAsset?.size ?: 0L,
                    publishedAt = publishedAt,
                )
            }.getOrNull()
        }
    }
}
