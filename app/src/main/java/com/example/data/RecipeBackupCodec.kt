package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class BackupPayload(
    val recipes: List<RecipeEntity>,
    val logs: List<CookingLogEntity>
)

data class BackupRestoreSummary(
    val recipeCount: Int,
    val logCount: Int,
    val imageCount: Int = 0,
    val videoCount: Int = 0
)

data class BackupExportSummary(
    val recipeCount: Int,
    val logCount: Int,
    val imageCount: Int,
    val videoCount: Int,
    val skippedVideoCount: Int = 0,
    val isFullArchive: Boolean
)

/**
 * Versioned local JSON/ZIP backup & restore codec, plus human/importer-friendly single recipe share text.
 */
object RecipeBackupCodec {

    private const val SCHEMA_VERSION = 2

    fun exportToJson(
        recipes: List<Recipe>,
        logs: List<CookingLog>,
        format: String = "json_lite",
        recipeImageEntries: Map<String, String> = emptyMap(),
        logImageEntries: Map<String, String> = emptyMap(),
        recipeVideoEntries: Map<String, String> = emptyMap(),
        inlineRecipeBase64: Map<String, String> = emptyMap(),
        inlineLogBase64: Map<String, String> = emptyMap()
    ): String {
        val root = JSONObject()
        root.put("app", "私房味记")
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("format", format)
        root.put("exportedAtMillis", System.currentTimeMillis())

        val recipesArray = JSONArray()
        recipes.forEach { recipe ->
            val obj = JSONObject().apply {
                put("id", recipe.id)
                put("title", recipe.title)
                put("category", recipe.category)
                put("difficulty", recipe.difficulty)
                put("cookTimeMinutes", recipe.cookTimeMinutes)
                put("servings", recipe.servings)
                put("summary", recipe.summary)
                put("ingredients", JSONArray(recipe.ingredients))
                put("steps", JSONArray(recipe.steps))
                put("keyTips", recipe.keyTips)
                put("favorite", recipe.favorite)
                put("cookCount", recipe.cookCount)
                put("bestRating", recipe.bestRating)
                put("latestRating", recipe.latestRating)
                put("coverPreset", recipe.coverPreset)

                val zipImg = recipeImageEntries[recipe.id].orEmpty()
                val inlineImg = inlineRecipeBase64[recipe.id] ?: recipe.coverImageBase64
                if (zipImg.isNotBlank()) {
                    put("coverImageZipEntry", zipImg)
                } else if (!inlineImg.isNullOrBlank()) {
                    put("coverImageBase64", inlineImg)
                }

                if (recipe.videoUrl.isNotBlank()) {
                    put("videoUrl", recipe.videoUrl)
                }
                val zipVid = recipeVideoEntries[recipe.id].orEmpty()
                if (zipVid.isNotBlank()) {
                    put("localVideoZipEntry", zipVid)
                }

                put("createdAtMillis", recipe.createdAtMillis)
                put("updatedAtMillis", recipe.updatedAtMillis)
            }
            recipesArray.put(obj)
        }
        root.put("recipes", recipesArray)

        val logsArray = JSONArray()
        logs.forEach { log ->
            val obj = JSONObject().apply {
                put("id", log.id)
                put("recipeId", log.recipeId)
                put("recipeTitle", log.recipeTitle)
                put("attemptNumber", log.attemptNumber)
                put("rating", log.rating)
                put("heatControl", log.heatControl)
                put("seasoningBalance", log.seasoningBalance)
                put("whatWorked", log.whatWorked)
                put("nextAdjustment", log.nextAdjustment)

                val zipPhoto = logImageEntries[log.id].orEmpty()
                val inlinePhoto = inlineLogBase64[log.id] ?: log.photoBase64
                if (zipPhoto.isNotBlank()) {
                    put("photoZipEntry", zipPhoto)
                } else if (!inlinePhoto.isNullOrBlank()) {
                    put("photoBase64", inlinePhoto)
                }

                put("appliedToRecipe", log.appliedToRecipe)
                put("createdAtMillis", log.createdAtMillis)
                put("updatedAtMillis", log.updatedAtMillis)
            }
            logsArray.put(obj)
        }
        root.put("cookingLogs", logsArray)

        return root.toString(2)
    }

    fun parseBackupJson(
        rawJson: String,
        imageEntryToPath: Map<String, String> = emptyMap(),
        videoEntryToPath: Map<String, String> = emptyMap()
    ): Result<BackupPayload> {
        return runCatching {
            val trimmed = rawJson.trim()
            require(trimmed.isNotEmpty()) { "备份文件为空" }
            val root = JSONObject(trimmed)
            val recipesArray = root.optJSONArray("recipes")
                ?: throw IllegalArgumentException("未在备份文件中找到菜谱数据")
            val logsArray = root.optJSONArray("cookingLogs") ?: JSONArray()
            val now = System.currentTimeMillis()

            val recipes = mutableListOf<RecipeEntity>()
            val validRecipeIds = mutableSetOf<String>()
            for (i in 0 until recipesArray.length()) {
                val obj = recipesArray.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim().take(80)
                if (id.isEmpty() || title.isEmpty()) continue
                validRecipeIds.add(id)

                val imageEntry = obj.optString("coverImageZipEntry").trim()
                val mappedImagePath = if (imageEntry.isNotEmpty()) {
                    imageEntryToPath[imageEntry].orEmpty()
                } else {
                    ""
                }
                val videoEntry = obj.optString("localVideoZipEntry").trim()
                val mappedVideoPath = if (videoEntry.isNotEmpty()) {
                    videoEntryToPath[videoEntry].orEmpty()
                } else {
                    ""
                }
                val legacyBase64 = if (mappedImagePath.isNotEmpty()) {
                    null
                } else {
                    obj.optString("coverImageBase64")
                        .takeIf { it.isNotBlank() && it.length <= 90_000 }
                }

                recipes.add(
                    RecipeEntity(
                        id = id,
                        title = title,
                        category = RecipeCategory.fromRaw(obj.optString("category")).name,
                        difficulty = RecipeDifficulty.fromRaw(obj.optString("difficulty")).name,
                        cookTimeMinutes = obj.optLong("cookTimeMinutes", 30L).coerceIn(1L, 1440L),
                        servings = obj.optLong("servings", 2L).coerceIn(1L, 50L),
                        summary = obj.optString("summary").take(300),
                        ingredients = obj.optJSONArray("ingredients").toCleanStringList(50),
                        steps = obj.optJSONArray("steps").toCleanStringList(40),
                        keyTips = obj.optString("keyTips").take(500),
                        favorite = obj.optBoolean("favorite", false),
                        cookCount = obj.optLong("cookCount", 0L).coerceIn(0L, 10_000L),
                        bestRating = obj.optLong("bestRating", 0L).coerceIn(0L, 5L),
                        latestRating = obj.optLong("latestRating", 0L).coerceIn(0L, 5L),
                        coverPreset = CoverPreset.fromRaw(obj.optString("coverPreset")).name,
                        coverImageBase64 = legacyBase64,
                        coverImagePath = mappedImagePath,
                        videoUrl = RecipeVideoHelper.extractVideoUrl(obj.optString("videoUrl")),
                        localVideoPath = mappedVideoPath,
                        createdAtMillis = obj.optLong("createdAtMillis", now),
                        updatedAtMillis = obj.optLong("updatedAtMillis", now)
                    )
                )
            }

            require(recipes.isNotEmpty()) { "备份文件中没有可恢复的有效菜谱" }

            val logs = mutableListOf<CookingLogEntity>()
            for (i in 0 until logsArray.length()) {
                val obj = logsArray.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val recipeId = obj.optString("recipeId").trim()
                if (id.isEmpty() || recipeId !in validRecipeIds) continue

                val photoEntry = obj.optString("photoZipEntry").trim()
                val mappedPhotoPath = if (photoEntry.isNotEmpty()) {
                    imageEntryToPath[photoEntry].orEmpty()
                } else {
                    ""
                }
                val legacyPhotoBase64 = if (mappedPhotoPath.isNotEmpty()) {
                    null
                } else {
                    obj.optString("photoBase64")
                        .takeIf { it.isNotBlank() && it.length <= 90_000 }
                }

                logs.add(
                    CookingLogEntity(
                        id = id,
                        recipeId = recipeId,
                        recipeTitle = obj.optString("recipeTitle").trim().take(80),
                        attemptNumber = obj.optLong("attemptNumber", 1L).coerceIn(1L, 10_000L),
                        rating = obj.optLong("rating", 4L).coerceIn(1L, 5L),
                        heatControl = HeatControl.fromRaw(obj.optString("heatControl")).name,
                        seasoningBalance = SeasoningBalance.fromRaw(obj.optString("seasoningBalance")).name,
                        whatWorked = obj.optString("whatWorked").take(400),
                        nextAdjustment = obj.optString("nextAdjustment").take(400),
                        photoBase64 = legacyPhotoBase64,
                        photoPath = mappedPhotoPath,
                        appliedToRecipe = obj.optBoolean("appliedToRecipe", false),
                        createdAtMillis = obj.optLong("createdAtMillis", now),
                        updatedAtMillis = obj.optLong("updatedAtMillis", now)
                    )
                )
            }

            BackupPayload(recipes = recipes, logs = logs)
        }
    }

    /**
     * Formats a recipe into clean Chinese text that is both pleasant to read in WeChat
     * and 100% compatible with RecipeTextImporter for re-importing.
     */
    fun formatRecipeForShare(
        recipe: Recipe,
        targetServings: Int = recipe.servings.toInt().coerceAtLeast(1)
    ): String {
        val baseServings = recipe.servings.toInt().coerceAtLeast(1)
        val safeTarget = targetServings.coerceIn(1, 50)
        val multiplier = safeTarget.toDouble() / baseServings.toDouble()

        return buildString {
            appendLine("菜名：${recipe.title}")
            if (recipe.summary.isNotBlank()) {
                appendLine("简介：${recipe.summary}")
            }
            appendLine("分类：${recipe.categoryEnum().label}")
            appendLine("难度：${recipe.difficultyEnum().label}")
            appendLine("用时：${recipe.cookTimeMinutes}分钟")
            appendLine("份量：${safeTarget}人份")
            if (recipe.ingredients.isNotEmpty()) {
                appendLine()
                appendLine("食材：")
                recipe.ingredients.forEach { raw ->
                    val scaled = KitchenToolsEngine.scaleIngredientLine(raw, multiplier)
                    appendLine("- $scaled")
                }
            }
            if (recipe.steps.isNotEmpty()) {
                appendLine()
                appendLine("步骤：")
                recipe.steps.forEachIndexed { idx, step ->
                    appendLine("${idx + 1}. $step")
                }
            }
            if (recipe.keyTips.isNotBlank()) {
                appendLine()
                appendLine("私房秘诀：")
                appendLine(recipe.keyTips)
            }
            if (recipe.videoUrl.isNotBlank()) {
                appendLine()
                appendLine("视频链接：${recipe.videoUrl}")
            }
            appendLine()
            append("—— 来自「私房味记」，复制全文可直接一键导入")
        }
    }

    private fun JSONArray?.toCleanStringList(maxCount: Int): List<String> {
        if (this == null) return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until minOf(length(), maxCount)) {
            val s = optString(i).trim()
            if (s.isNotEmpty()) result.add(s)
        }
        return result
    }
}
