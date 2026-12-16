package com.example.ai

import android.util.Log
import com.example.data.CoverPreset
import com.example.data.KitchenAppliance
import com.example.data.RecipeCategory
import com.example.data.RecipeDifficulty
import com.example.data.RecipeDraft
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class AiRecipeRequest(
    val dishOrIngredients: String,
    val servings: Int = 2,
    val tastePreference: String = "家常下饭",
    val adaptToOwnedAppliances: Boolean = true,
    val ownedAppliances: Set<KitchenAppliance> = emptySet()
)

/**
 * Gemini-backed structured Chinese recipe generator using Firebase AI Logic.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic transient failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class AiRecipeGenerator {

    private val recipeSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string(description = "地道简洁的中文菜名（不超过20字）"),
                "summary" to Schema.string(description = "一句话风味简介，突出香气与口感"),
                "category" to Schema.enumeration(
                    values = RecipeCategory.entries.map { it.name },
                    description = "菜品分类枚举值"
                ),
                "difficulty" to Schema.enumeration(
                    values = RecipeDifficulty.entries.map { it.name },
                    description = "制作难度枚举值"
                ),
                "cookTimeMinutes" to Schema.integer(description = "预计总用时（分钟）"),
                "servings" to Schema.integer(description = "人份数"),
                "ingredients" to Schema.array(
                    items = Schema.string(),
                    description = "食材与具体用量列表，每项如“五花肉 500g”或“生抽 2勺”"
                ),
                "steps" to Schema.array(
                    items = Schema.string(),
                    description = "清晰的分步做法，尽量写清火候（小火/中火/大火）与具体分钟数，方便自动识别计时"
                ),
                "keyTips" to Schema.string(description = "2~3条最关键的避坑技巧或大厨秘诀")
            )
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = recipeSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemPrompt = content {
        text(
            """
            你是一位经验丰富的中餐私房主厨兼家庭厨房教练，擅长写出新手零失败、精准量化、步骤清晰的中文家庭菜谱。
            要求：
            1. 全部使用简体中文输出，严格遵循 JSON 结构。
            2. 食材清单必须写清具体用量（克、勺、个、ml 等），便于份量换算和买菜清单合并。
            3. 烹饪步骤按顺序编号逻辑清晰（步骤文本本身不要带多余序号），关键环节写明火候（如小火/中小火/大火）和准确时间（如“焯水 3 分钟”、“小火焖炖 20 分钟”）。
            4. 如果用户指定了有限厨具（如只有电煮锅、电饭煲、空气炸锅等），步骤和秘诀必须直接适配这些厨具，避免要求使用用户没有的设备。
            """.trimIndent()
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun generateRecipe(request: AiRecipeRequest): RecipeDraft {
        val cleanInput = request.dishOrIngredients.trim()
        require(cleanInput.isNotEmpty()) { "请先输入想做的菜名或手头食材" }

        val equipmentContext = if (request.adaptToOwnedAppliances && request.ownedAppliances.isNotEmpty()) {
            val gearText = request.ownedAppliances.joinToString("、") { it.label }
            "我手头实际拥有的厨具为：$gearText。请优先适配这些厨具设计步骤，并在秘诀中说明实用操作技巧。"
        } else {
            "默认普通家庭厨房灶具条件。"
        }

        val userPrompt = """
            请为我生成一道私房菜谱：
            - 想做的菜品或现有食材：$cleanInput
            - 目标份量：${request.servings.coerceIn(1, 12)} 人份
            - 口味/风格偏好：${request.tastePreference}
            - 厨具条件：$equipmentContext
        """.trimIndent()

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            error("AI 未返回有效菜谱内容，请重试。")
        }

        return parseStructuredRecipeJson(rawJson, fallbackServings = request.servings)
    }

    private fun parseStructuredRecipeJson(rawJson: String, fallbackServings: Int): RecipeDraft {
        val json = JSONObject(rawJson)
        val title = json.optString("title").trim().take(40)
        require(title.isNotEmpty()) { "生成的菜谱缺少菜名，请重试。" }

        val category = RecipeCategory.fromRaw(json.optString("category"))
        val difficulty = RecipeDifficulty.fromRaw(json.optString("difficulty"))
        val cookTime = json.optInt("cookTimeMinutes", 25).coerceIn(3, 480)
        val servings = json.optInt("servings", fallbackServings).coerceIn(1, 20)
        val summary = json.optString("summary").trim().take(300)
        val keyTips = json.optString("keyTips").trim().take(500)

        val ingredientsArray = json.optJSONArray("ingredients")
        val ingredients = buildList {
            if (ingredientsArray != null) {
                for (i in 0 until minOf(ingredientsArray.length(), 40)) {
                    val item = ingredientsArray.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }

        val stepsArray = json.optJSONArray("steps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until minOf(stepsArray.length(), 30)) {
                    val step = stepsArray.optString(i)
                        .trim()
                        .replace(Regex("^\\d{1,2}[.、)）]\\s*"), "")
                    if (step.isNotEmpty()) add(step)
                }
            }
        }

        val preset = when {
            title.contains("红烧") || title.contains("炖") || title.contains("焖") || category == RecipeCategory.SOUP ->
                CoverPreset.BRAISED
            category == RecipeCategory.HOME_COOKING || category == RecipeCategory.QUICK_MEAL ->
                CoverPreset.TOMATO
            else -> CoverPreset.KITCHEN
        }

        return RecipeDraft(
            id = null,
            title = title,
            category = category,
            difficulty = difficulty,
            cookTimeMinutes = cookTime,
            servings = servings,
            summary = summary,
            ingredients = ingredients,
            steps = steps,
            keyTips = keyTips,
            favorite = false,
            coverPreset = preset,
            coverImageBase64 = null
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private companion object {
        const val TAG = "AiRecipeGenerator"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
