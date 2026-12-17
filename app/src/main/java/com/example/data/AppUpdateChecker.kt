package com.example.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String,
    val apkSizeBytes: Long,
    val changelog: String,
    val updatedAt: String
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val releasePageUrl: String
    ) : AppUpdateState
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateState
    data class Error(
        val message: String,
        val releasePageUrl: String
    ) : AppUpdateState
}

internal data class VersionMeta(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String = "",
    val releasePageUrl: String = "",
    val changelog: String = ""
)

object AppUpdateChecker {

    const val RELEASE_PAGE_URL = "https://github.com/xhy666-art/recipes/releases/tag/latest"
    private const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/xhy666-art/recipes/releases/tags/latest"
    private const val REPO_VERSION_JSON_API_URL =
        "https://api.github.com/repos/xhy666-art/recipes/contents/version.json"
    private const val RAW_VERSION_JSON_URL =
        "https://raw.githubusercontent.com/xhy666-art/recipes/main/version.json"
    private const val DEFAULT_APK_URL =
        "https://github.com/xhy666-art/recipes/releases/download/latest/sifang-weiji.apk"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkForUpdates(
        currentVersionCode: Int,
        currentVersionName: String
    ): AppUpdateState = withContext(Dispatchers.IO) {
        try {
            val userAgent = "SifangWeiji/$currentVersionName"
            val releaseJson = fetchJsonObject(
                url = LATEST_RELEASE_API_URL,
                userAgent = userAgent,
                accept = "application/vnd.github+json"
            )

            if (releaseJson == null) {
                // Fallback to raw version.json if GitHub API is rate-limited
                val rawMeta = fetchPlainText(RAW_VERSION_JSON_URL, userAgent)
                    ?.let { parseVersionMetaJson(it) }
                    ?: return@withContext AppUpdateState.Error(
                        message = "暂时无法连接更新服务器（GitHub 访问受限或繁忙），可点击下方按钮在浏览器查看最新版本。",
                        releasePageUrl = RELEASE_PAGE_URL
                    )
                return@withContext evaluateVersionMeta(
                    meta = rawMeta,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    apkDownloadUrl = rawMeta.apkUrl.ifBlank { DEFAULT_APK_URL },
                    releasePageUrl = rawMeta.releasePageUrl.ifBlank { RELEASE_PAGE_URL },
                    apkSizeBytes = 0L,
                    releaseBody = rawMeta.changelog,
                    updatedAt = ""
                )
            }

            val releasePageUrl = releaseJson.optString("html_url").trim()
                .ifEmpty { RELEASE_PAGE_URL }
            val releaseBody = releaseJson.optString("body").trim()
            val assets = releaseJson.optJSONArray("assets")

            var apkDownloadUrl = DEFAULT_APK_URL
            var apkSizeBytes = 0L
            var apkUpdatedAt = ""
            var versionAssetUrl = ""

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    when (name) {
                        "sifang-weiji.apk" -> {
                            apkDownloadUrl = asset.optString("browser_download_url").trim()
                                .ifEmpty { DEFAULT_APK_URL }
                            apkSizeBytes = asset.optLong("size", 0L)
                            apkUpdatedAt = asset.optString("updated_at").trim()
                        }
                        "version.json" -> {
                            versionAssetUrl = asset.optString("browser_download_url").trim()
                        }
                    }
                }
            }

            val versionMeta = resolveVersionMeta(
                versionAssetUrl = versionAssetUrl,
                releaseBody = releaseBody,
                userAgent = userAgent
            ) ?: return@withContext AppUpdateState.Error(
                message = "暂未获取到远端版本号信息，可前往发布页直接核对版本。",
                releasePageUrl = releasePageUrl
            )

            evaluateVersionMeta(
                meta = versionMeta,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                apkDownloadUrl = apkDownloadUrl,
                releasePageUrl = releasePageUrl,
                apkSizeBytes = apkSizeBytes,
                releaseBody = releaseBody,
                updatedAt = apkUpdatedAt
            )
        } catch (e: SocketTimeoutException) {
            AppUpdateState.Error("检查更新超时，请检查网络连接后重试。", RELEASE_PAGE_URL)
        } catch (e: UnknownHostException) {
            AppUpdateState.Error("无法访问 GitHub 更新服务器，请检查网络或代理设置。", RELEASE_PAGE_URL)
        } catch (e: IOException) {
            AppUpdateState.Error("检查更新时网络中断，请稍后重试。", RELEASE_PAGE_URL)
        } catch (_: Exception) {
            AppUpdateState.Error("检查更新失败，可点击下方前往发布页手动查看。", RELEASE_PAGE_URL)
        }
    }

    private fun evaluateVersionMeta(
        meta: VersionMeta,
        currentVersionCode: Int,
        currentVersionName: String,
        apkDownloadUrl: String,
        releasePageUrl: String,
        apkSizeBytes: Long,
        releaseBody: String,
        updatedAt: String
    ): AppUpdateState {
        return if (isUpdateAvailable(currentVersionCode, meta.versionCode)) {
            val cleanChangelog = meta.changelog.trim().ifEmpty {
                stripVersionMetaComment(releaseBody)
            }
            AppUpdateState.UpdateAvailable(
                AppUpdateInfo(
                    versionCode = meta.versionCode,
                    versionName = meta.versionName.ifBlank { "${meta.versionCode}" },
                    apkDownloadUrl = meta.apkUrl.ifBlank { apkDownloadUrl },
                    releasePageUrl = meta.releasePageUrl.ifBlank { releasePageUrl },
                    apkSizeBytes = apkSizeBytes,
                    changelog = cleanChangelog,
                    updatedAt = updatedAt
                )
            )
        } else {
            AppUpdateState.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                releasePageUrl = releasePageUrl
            )
        }
    }

    private fun resolveVersionMeta(
        versionAssetUrl: String,
        releaseBody: String,
        userAgent: String
    ): VersionMeta? {
        if (versionAssetUrl.isNotBlank()) {
            val assetText = fetchPlainText(versionAssetUrl, userAgent)
            val parsed = assetText?.let { parseVersionMetaJson(it) }
            if (parsed != null) return parsed
        }

        val embeddedRaw = extractVersionMetaRaw(releaseBody)
        if (!embeddedRaw.isNullOrBlank()) {
            val parsed = parseVersionMetaJson(embeddedRaw)
            if (parsed != null) return parsed
        }

        val contentsJson = fetchJsonObject(
            url = REPO_VERSION_JSON_API_URL,
            userAgent = userAgent,
            accept = "application/vnd.github+json"
        )
        if (contentsJson != null) {
            val encoded = contentsJson.optString("content")
            if (encoded.isNotBlank()) {
                val decoded = runCatching {
                    String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                }.getOrNull()
                val parsed = decoded?.let { parseVersionMetaJson(it) }
                if (parsed != null) return parsed
            }
        }

        val rawText = fetchPlainText(RAW_VERSION_JSON_URL, userAgent)
        return rawText?.let { parseVersionMetaJson(it) }
    }

    private fun fetchJsonObject(url: String, userAgent: String, accept: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .addHeader("Accept", accept)
            .addHeader("User-Agent", userAgent)
            .get()
            .build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val text = response.body?.string().orEmpty()
            runCatching { JSONObject(text) }.getOrNull()
        }
    }

    private fun fetchPlainText(url: String, userAgent: String): String? {
        val request = Request.Builder()
            .url(url)
            .addHeader("User-Agent", userAgent)
            .get()
            .build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }

    internal fun isUpdateAvailable(currentVersionCode: Int, remoteVersionCode: Int): Boolean =
        remoteVersionCode > currentVersionCode

    internal fun extractVersionMetaRaw(releaseBody: String): String? {
        val match = VERSION_META_COMMENT_REGEX.find(releaseBody) ?: return null
        return match.groupValues.getOrNull(1)?.trim()
    }

    internal fun parseVersionMetaJson(rawJson: String): VersionMeta? {
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val code = obj.optInt("versionCode", 0)
            val name = obj.optString("versionName").trim()
            if (code <= 0) return null
            VersionMeta(
                versionCode = code,
                versionName = name,
                apkUrl = obj.optString("apkUrl").trim(),
                releasePageUrl = obj.optString("releasePageUrl").trim(),
                changelog = obj.optString("changelog").trim()
            )
        }.getOrNull()
    }

    internal fun formatApkSize(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return ""
        val mb = sizeBytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun stripVersionMetaComment(body: String): String =
        body.replace(VERSION_META_COMMENT_REGEX, "").trim()

    private val VERSION_META_COMMENT_REGEX =
        Regex("<!--\\s*VERSION_META:(\\{.*?\\})\\s*-->", setOf(RegexOption.DOT_MATCHES_ALL))
}
