package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

object ImageCodec {
    const val IMAGE_DIR_NAME = "images"
    private const val MAX_DIMENSION = 960
    private const val COMPACT_DIMENSION = 480
    private const val WEBP_QUALITY = 82
    private const val MAX_BASE64_CHARS = 78_000

    private val decodeCache = object : LruCache<String, ImageBitmap>(24) {}

    fun imageDir(context: Context): File =
        File(context.filesDir, IMAGE_DIR_NAME).apply { mkdirs() }

    fun resolveImageFile(context: Context, relativePath: String?): File? {
        val clean = relativePath?.trim().orEmpty()
        if (clean.isEmpty() || clean.contains("..") || clean.startsWith("/") || clean.startsWith("\\")) {
            return null
        }
        return runCatching {
            val baseDir = File(context.filesDir, IMAGE_DIR_NAME).canonicalFile
            val target = if (clean.startsWith("$IMAGE_DIR_NAME/")) {
                File(context.filesDir, clean)
            } else {
                File(baseDir, clean)
            }.canonicalFile
            if (target.path.startsWith(baseDir.path + File.separator)) target else null
        }.getOrNull()
    }

    suspend fun savePickedImageAsWebp(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            var bitmap: Bitmap? = null
            try {
                bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val w = info.size.width
                        val h = info.size.height
                        val longest = max(w, h)
                        if (longest > MAX_DIMENSION && longest > 0) {
                            val scale = MAX_DIMENSION.toFloat() / longest.toFloat()
                            decoder.setTargetSize(
                                max(1, (w * scale).roundToInt()),
                                max(1, (h * scale).roundToInt())
                            )
                        }
                    }
                } else {
                    decodeScaledFromUriLegacy(context, uri, MAX_DIMENSION)
                }

                val targetBitmap = bitmap ?: return@withContext null
                saveBitmapAsWebp(context, targetBitmap)
            } catch (_: Exception) {
                null
            } finally {
                bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
        }

    suspend fun migrateBase64ToWebpFile(context: Context, base64: String?): String? =
        withContext(Dispatchers.IO) {
            if (base64.isNullOrBlank()) return@withContext null
            var bitmap: Bitmap? = null
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                saveBitmapAsWebp(context, bitmap)
            } catch (_: Exception) {
                null
            } finally {
                bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
        }

    suspend fun saveImageBytesAsWebp(context: Context, imageBytes: ByteArray): String? =
        withContext(Dispatchers.IO) {
            if (imageBytes.isEmpty()) return@withContext null
            var decoded: Bitmap? = null
            var scaled: Bitmap? = null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
                val rawWidth = bounds.outWidth
                val rawHeight = bounds.outHeight
                if (rawWidth <= 0 || rawHeight <= 0) return@withContext null

                var sampleSize = 1
                while (max(rawWidth / sampleSize, rawHeight / sampleSize) > MAX_DIMENSION * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                decoded = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, decodeOpts)
                    ?: return@withContext null

                val longest = max(decoded.width, decoded.height).coerceAtLeast(1)
                val scale = MAX_DIMENSION.toFloat() / longest.toFloat()
                scaled = if (scale < 1f) {
                    val targetW = max(1, (decoded.width * scale).roundToInt())
                    val targetH = max(1, (decoded.height * scale).roundToInt())
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }
                saveBitmapAsWebp(context, scaled)
            } catch (_: Exception) {
                null
            } finally {
                if (scaled != null && scaled !== decoded && !scaled.isRecycled) scaled.recycle()
                if (decoded != null && !decoded.isRecycled) decoded.recycle()
            }
        }

    suspend fun copyStreamToManagedImage(
        context: Context,
        input: InputStream,
        extension: String = "webp"
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val safeExt = extension.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
                .ifEmpty { "webp" }
            val dir = imageDir(context)
            val fileName = "img_${UUID.randomUUID()}.$safeExt"
            val destFile = File(dir, fileName)
            var copied = 0L
            destFile.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    copied += read
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
            if (copied <= 0L) {
                destFile.delete()
                null
            } else {
                "$IMAGE_DIR_NAME/$fileName"
            }
        }.getOrNull()
    }

    fun deleteManagedImage(context: Context, relativePath: String?) {
        val file = resolveImageFile(context, relativePath) ?: return
        runCatching {
            if (file.exists() && file.isFile) {
                file.delete()
            }
        }
    }

    fun getCachedImageBitmap(imagePath: String?, legacyBase64: String?): ImageBitmap? {
        val cleanPath = imagePath?.trim().orEmpty()
        if (cleanPath.isNotEmpty()) {
            decodeCache.get("path:$cleanPath")?.let { return it }
        }
        if (!legacyBase64.isNullOrBlank()) {
            decodeCache.get(base64CacheKey(legacyBase64))?.let { return it }
        }
        return null
    }

    suspend fun loadImageBitmapAsync(
        context: Context,
        imagePath: String?,
        legacyBase64: String?
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        getCachedImageBitmap(imagePath, legacyBase64)?.let { return@withContext it }

        val cleanPath = imagePath?.trim().orEmpty()
        if (cleanPath.isNotEmpty()) {
            val file = resolveImageFile(context, cleanPath)
            if (file != null && file.exists() && file.isFile) {
                val decoded = runCatching {
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                }.getOrNull()
                if (decoded != null) {
                    decodeCache.put("path:$cleanPath", decoded)
                    return@withContext decoded
                }
            }
        }

        decodeBase64ToImageBitmap(legacyBase64)
    }

    suspend fun encodeImageFileToCompactBase64(context: Context, relativePath: String?): String? =
        withContext(Dispatchers.IO) {
            val file = resolveImageFile(context, relativePath) ?: return@withContext null
            if (!file.exists() || !file.isFile) return@withContext null
            var decoded: Bitmap? = null
            var scaled: Bitmap? = null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

                var sampleSize = 1
                while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > COMPACT_DIMENSION * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return@withContext null

                val scale = COMPACT_DIMENSION.toFloat() / max(decoded.width, decoded.height).toFloat()
                scaled = if (scale < 1f) {
                    val targetW = max(1, (decoded.width * scale).roundToInt())
                    val targetH = max(1, (decoded.height * scale).roundToInt())
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }

                var quality = 74
                var encoded: String? = null
                while (quality >= 30) {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val candidate = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    if (candidate.length <= MAX_BASE64_CHARS) {
                        encoded = candidate
                        break
                    }
                    quality -= 12
                }
                encoded
            } catch (_: Exception) {
                null
            } finally {
                if (scaled != null && scaled !== decoded && !scaled.isRecycled) scaled.recycle()
                if (decoded != null && !decoded.isRecycled) decoded.recycle()
            }
        }

    fun decodeBase64ToImageBitmap(base64: String?): ImageBitmap? {
        if (base64.isNullOrBlank()) return null
        val key = base64CacheKey(base64)
        decodeCache.get(key)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val imageBitmap = bitmap.asImageBitmap()
            decodeCache.put(key, imageBitmap)
            imageBitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun saveBitmapAsWebp(context: Context, bitmap: Bitmap): String? {
        val dir = imageDir(context)
        val fileName = "img_${UUID.randomUUID()}.webp"
        val destFile = File(dir, fileName)
        return try {
            destFile.outputStream().use { out ->
                val ok = bitmap.compress(webpCompressFormat(), WEBP_QUALITY, out)
                out.flush()
                if (!ok) {
                    destFile.delete()
                    return null
                }
            }
            "$IMAGE_DIR_NAME/$fileName"
        } catch (_: Exception) {
            destFile.delete()
            null
        }
    }

    private fun decodeScaledFromUriLegacy(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        var sampleSize = 1
        while (max(rawWidth / sampleSize, rawHeight / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val scale = maxDim.toFloat() / max(decoded.width, decoded.height).toFloat()
        return if (scale < 1f) {
            val targetW = max(1, (decoded.width * scale).roundToInt())
            val targetH = max(1, (decoded.height * scale).roundToInt())
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }
    }

    private fun webpCompressFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

    private fun base64CacheKey(base64: String): String =
        "b64:${base64.hashCode()}:${base64.length}"
}
