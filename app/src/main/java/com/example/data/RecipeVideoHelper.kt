package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.util.UUID

data class TutorialPlatformLink(
    val id: String,
    val label: String,
    val url: String
)

/**
 * Pure helper + zero-permission local video storage manager for binding short videos and tutorial links to recipes.
 */
object RecipeVideoHelper {

    private const val VIDEO_DIR_NAME = "recipe_videos"
    private const val MAX_LOCAL_VIDEO_BYTES = 180L * 1024L * 1024L // 180 MB guard
    private val URL_REGEX = Regex("https?://[^\\s\\u4e00-\\u9fa5\"'<>`]+", RegexOption.IGNORE_CASE)

    /**
     * Extracts the first valid http/https URL from pasted text — supports full Douyin/Bilibili/Xiaohongshu share copy.
     */
    fun extractVideoUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = URL_REGEX.find(trimmed)?.value ?: return ""
        return match.trimEnd(')', '）', ']', '】', '。', '，', ',', ';', '；', '!', '！')
            .take(500)
    }

    fun detectPlatformLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            "bilibili.com" in lower || "b23.tv" in lower -> "B站教学视频"
            "douyin.com" in lower || "iesdouyin.com" in lower -> "抖音短视频"
            "xiaohongshu.com" in lower || "xhslink.com" in lower -> "小红书教程"
            "youtube.com" in lower || "youtu.be" in lower -> "YouTube 视频"
            "kuaishou.com" in lower -> "快手短视频"
            "xiachufang.com" in lower -> "下厨房菜谱"
            "weixin.qq.com" in lower || "channels.weixin" in lower -> "微信视频链接"
            else -> "外部教学视频"
        }
    }

    fun buildTutorialSearchLinks(dishTitle: String): List<TutorialPlatformLink> {
        val cleanQuery = dishTitle.trim().ifEmpty { "家常菜" }
        val encodedCook = URLEncoder.encode("$cleanQuery 做法 教程", "UTF-8")
        val encodedSimple = URLEncoder.encode("$cleanQuery 做法", "UTF-8")
        return listOf(
            TutorialPlatformLink(
                id = "bilibili",
                label = "搜 B站教程",
                url = "https://search.bilibili.com/all?keyword=$encodedCook"
            ),
            TutorialPlatformLink(
                id = "douyin",
                label = "搜抖音视频",
                url = "https://www.douyin.com/search/$encodedSimple"
            ),
            TutorialPlatformLink(
                id = "xiaohongshu",
                label = "搜小红书",
                url = "https://www.xiaohongshu.com/search_result?keyword=$encodedSimple"
            ),
            TutorialPlatformLink(
                id = "xiachufang",
                label = "搜下厨房",
                url = "https://www.xiachufang.com/search/?keyword=$encodedSimple"
            )
        )
    }

    fun localVideoFileExists(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        return file.exists() && file.isFile && file.length() > 0L
    }

    /**
     * Copies a video selected via zero-permission Android Photo Picker into app-private storage
     * so playback works reliably offline and across device reboots without storage permissions.
     */
    suspend fun copyPickedVideoToInternalStorage(
        context: Context,
        sourceUri: Uri
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(sourceUri)
                ?: error("无法读取所选视频文件")
            stream.use { input ->
                copyStreamToManagedLocalVideo(context, input).getOrThrow()
            }
        }
    }

    suspend fun copyStreamToManagedLocalVideo(
        context: Context,
        input: InputStream
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val videoDir = File(context.filesDir, VIDEO_DIR_NAME).apply { mkdirs() }
            val destFile = File(videoDir, "vid_${UUID.randomUUID()}.mp4")
            var copiedBytes = 0L

            destFile.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    copiedBytes += read
                    if (copiedBytes > MAX_LOCAL_VIDEO_BYTES) {
                        output.flush()
                        destFile.delete()
                        error("视频超过 180MB，建议剪短或直接绑定视频链接")
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
            }

            if (copiedBytes <= 0L) {
                destFile.delete()
                error("所选视频文件为空")
            }
            destFile.absolutePath
        }
    }

    fun deleteManagedLocalVideo(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == VIDEO_DIR_NAME) {
                file.delete()
            }
        }
    }

    suspend fun loadVideoMetadata(path: String): Pair<Bitmap?, String?> = withContext(Dispatchers.IO) {
        if (!localVideoFileExists(path)) return@withContext null to null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            val formattedDuration = durationMs?.let { formatDurationMillis(it) }
            val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            frame to formattedDuration
        } catch (_: Exception) {
            null to null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun formatDurationMillis(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        return "%d:%02d".format(mins, secs)
    }
}
