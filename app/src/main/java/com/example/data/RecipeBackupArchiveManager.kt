package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Handles full ZIP archive backups (recipes + WebP photos + local short videos)
 * and lightweight JSON backups, with automatic format detection during restore.
 */
object RecipeBackupArchiveManager {

    private const val BACKUP_JSON_ENTRY = "backup.json"
    private const val MAX_ARCHIVE_BYTES = 512L * 1024L * 1024L // 512 MB safety cap
    private const val MAX_JSON_BYTES = 24L * 1024L * 1024L // 24 MB safety cap

    suspend fun exportFullZipArchive(
        context: Context,
        destUri: Uri,
        recipes: List<Recipe>,
        logs: List<CookingLog>
    ): Result<BackupExportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val outStream = context.contentResolver.openOutputStream(destUri)
                ?: error("无法写入所选备份文件")

            val writtenEntries = HashSet<String>()
            val pathToZipEntry = HashMap<String, String>()
            val recipeImageEntries = LinkedHashMap<String, String>()
            val logImageEntries = LinkedHashMap<String, String>()
            val recipeVideoEntries = LinkedHashMap<String, String>()
            var uniqueImageCount = 0
            var uniqueVideoCount = 0

            outStream.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    zos.setLevel(1)

                    for (recipe in recipes) {
                        val addedImage = writeImageEntryToZip(
                            context = context,
                            zos = zos,
                            id = recipe.id,
                            imagePath = recipe.coverImagePath,
                            legacyBase64 = recipe.coverImageBase64,
                            legacyPrefix = "recipe",
                            writtenEntries = writtenEntries,
                            pathToZipEntry = pathToZipEntry,
                            targetMap = recipeImageEntries
                        )
                        if (addedImage) uniqueImageCount++

                        if (RecipeVideoHelper.localVideoFileExists(recipe.localVideoPath)) {
                            val vFile = File(recipe.localVideoPath)
                            val existingVEntry = pathToZipEntry[vFile.absolutePath]
                            if (existingVEntry != null) {
                                recipeVideoEntries[recipe.id] = existingVEntry
                            } else {
                                var vEntry = "videos/${vFile.name}"
                                if (!writtenEntries.add(vEntry)) {
                                    vEntry = "videos/${recipe.id}_${vFile.name}"
                                    writtenEntries.add(vEntry)
                                }
                                zos.putNextEntry(ZipEntry(vEntry))
                                vFile.inputStream().use { input ->
                                    input.copyTo(zos, bufferSize = 64 * 1024)
                                }
                                zos.closeEntry()
                                pathToZipEntry[vFile.absolutePath] = vEntry
                                recipeVideoEntries[recipe.id] = vEntry
                                uniqueVideoCount++
                            }
                        }
                    }

                    for (log in logs) {
                        val addedPhoto = writeImageEntryToZip(
                            context = context,
                            zos = zos,
                            id = log.id,
                            imagePath = log.photoPath,
                            legacyBase64 = log.photoBase64,
                            legacyPrefix = "log",
                            writtenEntries = writtenEntries,
                            pathToZipEntry = pathToZipEntry,
                            targetMap = logImageEntries
                        )
                        if (addedPhoto) uniqueImageCount++
                    }

                    val manifestJson = RecipeBackupCodec.exportToJson(
                        recipes = recipes,
                        logs = logs,
                        format = "zip_full",
                        recipeImageEntries = recipeImageEntries,
                        logImageEntries = logImageEntries,
                        recipeVideoEntries = recipeVideoEntries
                    )
                    zos.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
                    zos.write(manifestJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.finish()
                }
            }

            BackupExportSummary(
                recipeCount = recipes.size,
                logCount = logs.size,
                imageCount = uniqueImageCount,
                videoCount = uniqueVideoCount,
                skippedVideoCount = 0,
                isFullArchive = true
            )
        }
    }

    suspend fun exportLiteJsonBackup(
        context: Context,
        destUri: Uri,
        recipes: List<Recipe>,
        logs: List<CookingLog>
    ): Result<BackupExportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val inlineRecipeBase64 = LinkedHashMap<String, String>()
            val inlineLogBase64 = LinkedHashMap<String, String>()
            var imageCount = 0
            var skippedVideos = 0

            for (recipe in recipes) {
                if (RecipeVideoHelper.localVideoFileExists(recipe.localVideoPath)) {
                    skippedVideos++
                }
                val b64 = when {
                    recipe.coverImagePath.isNotBlank() ->
                        ImageCodec.encodeImageFileToCompactBase64(context, recipe.coverImagePath)
                    !recipe.coverImageBase64.isNullOrBlank() ->
                        recipe.coverImageBase64
                    else -> null
                }
                if (!b64.isNullOrBlank()) {
                    inlineRecipeBase64[recipe.id] = b64
                    imageCount++
                }
            }

            for (log in logs) {
                val b64 = when {
                    log.photoPath.isNotBlank() ->
                        ImageCodec.encodeImageFileToCompactBase64(context, log.photoPath)
                    !log.photoBase64.isNullOrBlank() ->
                        log.photoBase64
                    else -> null
                }
                if (!b64.isNullOrBlank()) {
                    inlineLogBase64[log.id] = b64
                    imageCount++
                }
            }

            val json = RecipeBackupCodec.exportToJson(
                recipes = recipes,
                logs = logs,
                format = "json_lite",
                inlineRecipeBase64 = inlineRecipeBase64,
                inlineLogBase64 = inlineLogBase64
            )
            context.contentResolver.openOutputStream(destUri)?.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: error("无法写入所选备份文件")

            BackupExportSummary(
                recipeCount = recipes.size,
                logCount = logs.size,
                imageCount = imageCount,
                videoCount = 0,
                skippedVideoCount = skippedVideos,
                isFullArchive = false
            )
        }
    }

    suspend fun readAndStageRestoreBackup(
        context: Context,
        sourceUri: Uri
    ): Result<Pair<BackupPayload, BackupRestoreSummary>> = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "restore_stage_${UUID.randomUUID()}.tmp")
        val stagedImages = mutableListOf<String>()
        val stagedVideos = mutableListOf<String>()

        try {
            var copiedTotal = 0L
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                tempFile.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        copiedTotal += read
                        if (copiedTotal > MAX_ARCHIVE_BYTES) {
                            error("备份文件超过 512MB 安全上限，无法恢复")
                        }
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            } ?: error("无法读取所选备份文件")

            if (copiedTotal <= 0L) {
                error("备份文件为空")
            }

            val result = if (isZipFile(tempFile)) {
                restoreFromZipFile(context, tempFile, stagedImages, stagedVideos)
            } else {
                if (tempFile.length() > MAX_JSON_BYTES) {
                    error("JSON 备份文件过大，无法解析")
                }
                val rawJson = tempFile.readText(Charsets.UTF_8)
                val parsed = RecipeBackupCodec.parseBackupJson(rawJson).getOrThrow()
                migrateInlineBase64Payload(context, parsed, stagedImages)
            }
            Result.success(result)
        } catch (e: Exception) {
            stagedImages.forEach { ImageCodec.deleteManagedImage(context, it) }
            stagedVideos.forEach { RecipeVideoHelper.deleteManagedLocalVideo(it) }
            Result.failure(e)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun restoreFromZipFile(
        context: Context,
        zipFile: File,
        stagedImages: MutableList<String>,
        stagedVideos: MutableList<String>
    ): Pair<BackupPayload, BackupRestoreSummary> {
        val imageEntryToPath = HashMap<String, String>()
        val videoEntryToPath = HashMap<String, String>()
        var manifestJson: String? = null
        var extractedTotal = 0L

        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name
                require(isSafeZipEntryName(name)) { "备份压缩包包含不安全路径：$name" }

                when {
                    name == BACKUP_JSON_ENTRY -> {
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        require(bytes.size <= MAX_JSON_BYTES) { "备份清单文件过大" }
                        manifestJson = bytes.toString(Charsets.UTF_8)
                    }
                    name.startsWith("images/") -> {
                        val ext = name.substringAfterLast('.', "webp")
                        val savedPath = zip.getInputStream(entry).use { stream ->
                            ImageCodec.copyStreamToManagedImage(context, stream, ext)
                        }
                        if (!savedPath.isNullOrBlank()) {
                            val savedSize = ImageCodec.resolveImageFile(context, savedPath)?.length() ?: 0L
                            extractedTotal += savedSize
                            require(extractedTotal <= MAX_ARCHIVE_BYTES) { "备份解压总大小超过上限" }
                            stagedImages.add(savedPath)
                            imageEntryToPath[name] = savedPath
                        }
                    }
                    name.startsWith("videos/") -> {
                        val savedVideo = zip.getInputStream(entry).use { stream ->
                            RecipeVideoHelper.copyStreamToManagedLocalVideo(context, stream).getOrNull()
                        }
                        if (!savedVideo.isNullOrBlank()) {
                            extractedTotal += File(savedVideo).length()
                            require(extractedTotal <= MAX_ARCHIVE_BYTES) { "备份解压总大小超过上限" }
                            stagedVideos.add(savedVideo)
                            videoEntryToPath[name] = savedVideo
                        }
                    }
                }
            }
        }

        val jsonText = manifestJson ?: error("ZIP 备份包中缺少 backup.json 清单文件")
        val parsed = RecipeBackupCodec.parseBackupJson(
            rawJson = jsonText,
            imageEntryToPath = imageEntryToPath,
            videoEntryToPath = videoEntryToPath
        ).getOrThrow()

        return migrateInlineBase64Payload(
            context = context,
            payload = parsed,
            stagedImages = stagedImages,
            restoredVideoCount = videoEntryToPath.size
        )
    }

    private suspend fun migrateInlineBase64Payload(
        context: Context,
        payload: BackupPayload,
        stagedImages: MutableList<String>,
        restoredVideoCount: Int = 0
    ): Pair<BackupPayload, BackupRestoreSummary> {
        var restoredImageCount = 0

        val updatedRecipes = payload.recipes.map { entity ->
            if (entity.coverImagePath.isNotBlank()) {
                restoredImageCount++
                entity.copy(coverImageBase64 = null)
            } else if (!entity.coverImageBase64.isNullOrBlank()) {
                val path = ImageCodec.migrateBase64ToWebpFile(context, entity.coverImageBase64)
                if (!path.isNullOrBlank()) {
                    stagedImages.add(path)
                    restoredImageCount++
                    entity.copy(coverImagePath = path, coverImageBase64 = null)
                } else {
                    entity
                }
            } else {
                entity
            }
        }

        val updatedLogs = payload.logs.map { entity ->
            if (entity.photoPath.isNotBlank()) {
                restoredImageCount++
                entity.copy(photoBase64 = null)
            } else if (!entity.photoBase64.isNullOrBlank()) {
                val path = ImageCodec.migrateBase64ToWebpFile(context, entity.photoBase64)
                if (!path.isNullOrBlank()) {
                    stagedImages.add(path)
                    restoredImageCount++
                    entity.copy(photoPath = path, photoBase64 = null)
                } else {
                    entity
                }
            } else {
                entity
            }
        }

        val finalPayload = BackupPayload(recipes = updatedRecipes, logs = updatedLogs)
        val summary = BackupRestoreSummary(
            recipeCount = updatedRecipes.size,
            logCount = updatedLogs.size,
            imageCount = restoredImageCount,
            videoCount = restoredVideoCount
        )
        return finalPayload to summary
    }

    private suspend fun writeImageEntryToZip(
        context: Context,
        zos: ZipOutputStream,
        id: String,
        imagePath: String,
        legacyBase64: String?,
        legacyPrefix: String,
        writtenEntries: MutableSet<String>,
        pathToZipEntry: MutableMap<String, String>,
        targetMap: MutableMap<String, String>
    ): Boolean {
        val file = ImageCodec.resolveImageFile(context, imagePath)
        if (file != null && file.exists() && file.isFile) {
            val existingEntry = pathToZipEntry[file.absolutePath]
            if (existingEntry != null) {
                targetMap[id] = existingEntry
                return false
            }
            var entryName = "images/${file.name}"
            if (!writtenEntries.add(entryName)) {
                entryName = "images/${legacyPrefix}_${id}_${file.name}"
                writtenEntries.add(entryName)
            }
            zos.putNextEntry(ZipEntry(entryName))
            file.inputStream().use { input ->
                input.copyTo(zos, bufferSize = 32 * 1024)
            }
            zos.closeEntry()
            pathToZipEntry[file.absolutePath] = entryName
            targetMap[id] = entryName
            return true
        }

        if (!legacyBase64.isNullOrBlank()) {
            val tempPath = ImageCodec.migrateBase64ToWebpFile(context, legacyBase64)
            val migratedFile = ImageCodec.resolveImageFile(context, tempPath)
            if (migratedFile != null && migratedFile.exists()) {
                val entryName = "images/${legacyPrefix}_${id}.webp"
                var wroteNew = false
                if (writtenEntries.add(entryName)) {
                    zos.putNextEntry(ZipEntry(entryName))
                    migratedFile.inputStream().use { input ->
                        input.copyTo(zos, bufferSize = 32 * 1024)
                    }
                    zos.closeEntry()
                    wroteNew = true
                }
                targetMap[id] = entryName
                ImageCodec.deleteManagedImage(context, tempPath)
                return wroteNew
            }
        }
        return false
    }

    private fun isZipFile(file: File): Boolean {
        if (file.length() < 4L) return false
        val header = ByteArray(4)
        file.inputStream().use { input ->
            if (input.read(header) != 4) return false
        }
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            (header[2] == 0x03.toByte() || header[2] == 0x05.toByte()) &&
            (header[3] == 0x04.toByte() || header[3] == 0x06.toByte())
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.startsWith("\\")) return false
        return !name.split('/', '\\').any { it == ".." }
    }
}
