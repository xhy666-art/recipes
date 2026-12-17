package com.example.ai

import com.example.data.CoverPreset
import com.example.data.KitchenAppliance
import com.example.data.RecipeCategory
import com.example.data.RecipeDifficulty
import com.example.data.RecipeDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class AiRecipeRequest(
    val dishOrIngredients: String,
    val servings: Int = 2,
    val tastePreference: String = "家常下饭",
    val adaptToOwnedAppliances: Boolean = true,
    val ownedAppliances: Set<KitchenAppliance> = emptySet()
)

data class AiStreamProgress(
    val stageText: String,
    val receivedChars: Int = 0
)

class AiConfigMissingException(message: String) : IllegalStateException(message)

class AiFriendlyException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Direct OpenAI-compatible HTTP / SSE recipe generator supporting user-provided API keys (BYOK)
 * for DeepSeek, Qwen, Doubao, Zhipu GLM, SiliconFlow, Gemini OpenAI endpoint, or custom proxies.
 */
class AiRecipeGenerator(
    private val httpClient: OkHttpClient = DEFAULT_HTTP_CLIENT
) {

    suspend fun generateRecipe(
        request: AiRecipeRequest,
        config: AiProviderConfig,
        onProgress: (AiStreamProgress) -> Unit = {}
    ): RecipeDraft = withContext(Dispatchers.IO) {
        val cleanInput = request.dishOrIngredients.trim()
        if (cleanInput.isEmpty()) {
            throw AiFriendlyException("请先输入想做的菜名或手头食材。")
        }
        if (!config.isConfigured) {
            throw AiConfigMissingException(
                "尚未配置 AI 接口密钥，推荐免费使用智谱 GLM（glm-4.7-flash），点击下方即可前往官网领 Key；也可使用免配置「去外部 AI 生成并导入」。"
            )
        }

        val endpointUrl = config.normalizedCompletionsUrl()
        if (!endpointUrl.startsWith("http://", ignoreCase = true) &&
            !endpointUrl.startsWith("https://", ignoreCase = true)
        ) {
            throw AiFriendlyException("接口地址格式不正确，请以 https:// 或 http:// 开头。")
        }

        val equipmentContext = if (request.adaptToOwnedAppliances && request.ownedAppliances.isNotEmpty()) {
            val gearText = request.ownedAppliances.joinToString("、") { it.label }
            "我手头实际拥有的厨具为：$gearText。请优先适配这些厨具设计步骤，并在秘诀中说明实用操作技巧。"
        } else {
            "默认普通家庭厨房灶具条件。"
        }

        val userPrompt = """
            请为我生成一道私房菜谱，并严格只返回纯 JSON 对象：
            - 想做的菜品或现有食材：$cleanInput
            - 目标份量：${request.servings.coerceIn(1, 12)} 人份
            - 口味/风格偏好：${request.tastePreference}
            - 厨具条件：$equipmentContext
        """.trimIndent()

        val trimmedModel = config.modelName.trim()
        val payload = JSONObject().apply {
            put("model", trimmedModel)
            put("stream", true)
            put("temperature", 0.7)
            put("max_tokens", 4096)
            if (shouldDisableZhipuThinking(endpointUrl, trimmedModel)) {
                put("thinking", JSONObject().apply { put("type", "disabled") })
            }
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", SYSTEM_PROMPT)
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", userPrompt)
                        }
                    )
                }
            )
        }

        onProgress(AiStreamProgress("正在连接 ${config.preset().shortLabel}（${config.modelName.trim()}）…", 0))

        val httpRequest = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .addHeader("Accept", "text/event-stream, application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpRequest)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }

        try {
            val rawModelOutput = call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string().orEmpty().take(1200)
                    throw AiFriendlyException(mapHttpErrorToChinese(response.code, errorBody))
                }

                val body = response.body ?: throw AiFriendlyException("服务端返回内容为空，请稍后重试。")
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val reader = body.charStream().buffered()

                if ("text/event-stream" in contentType) {
                    consumeSseStream(reader, onProgress)
                } else {
                    consumeFlexibleResponse(reader, onProgress)
                }
            }

            if (rawModelOutput.isBlank()) {
                throw AiFriendlyException("AI 未返回有效菜谱内容，请检查模型名是否正确后重试。")
            }

            onProgress(AiStreamProgress("正在整理食材清单与烹饪步骤…", rawModelOutput.length))
            val jsonObjectText = extractJsonObject(rawModelOutput)
            parseStructuredRecipeJson(jsonObjectText, fallbackServings = request.servings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiConfigMissingException) {
            throw e
        } catch (e: AiFriendlyException) {
            throw e
        } catch (e: Exception) {
            throw AiFriendlyException(mapExceptionToChinese(e), e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    suspend fun testConnection(config: AiProviderConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(
                AiConfigMissingException("请先填写完整的接口地址、模型名称与 API Key。")
            )
        }
        val endpointUrl = config.normalizedCompletionsUrl()
        if (!endpointUrl.startsWith("http://", ignoreCase = true) &&
            !endpointUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext Result.failure(
                AiFriendlyException("接口地址格式不正确，请以 https:// 或 http:// 开头。")
            )
        }

        val trimmedModel = config.modelName.trim()
        val payload = JSONObject().apply {
            put("model", trimmedModel)
            put("stream", false)
            put("max_tokens", 64)
            if (shouldDisableZhipuThinking(endpointUrl, trimmedModel)) {
                put("thinking", JSONObject().apply { put("type", "disabled") })
            }
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", "请仅回复 OK")
                        }
                    )
                }
            )
        }

        val request = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(request)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        val startNanos = System.nanoTime()
        try {
            call.execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        AiFriendlyException(mapHttpErrorToChinese(response.code, rawBody.take(1200)))
                    )
                }
                val json = JSONObject(rawBody)
                val reply = extractAssistantMessageFromJson(json)
                if (reply.isBlank() && json.optJSONArray("choices") == null) {
                    return@withContext Result.failure(
                        AiFriendlyException("接口返回格式不符合 OpenAI 标准，请检查接口地址与模型名。")
                    )
                }
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                Result.success("连接成功（${elapsedMs}ms · ${config.modelName.trim()}）")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(AiFriendlyException(mapExceptionToChinese(e), e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private suspend fun consumeSseStream(
        reader: java.io.BufferedReader,
        onProgress: (AiStreamProgress) -> Unit,
        initialLine: String? = null
    ): String {
        val contentBuilder = StringBuilder()
        var reasoningChars = 0
        var lastReportedChars = 0
        var lastStage = ""
        var pendingLine: String? = initialLine

        while (true) {
            currentCoroutineContext().ensureActive()
            val line = if (pendingLine != null) {
                val first = pendingLine
                pendingLine = null
                first
            } else {
                reader.readLine()
            } ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
            if (!trimmed.startsWith("data:")) continue

            val data = trimmed.removePrefix("data:").trim()
            if (data == "[DONE]") break

            val chunkJson = runCatching { JSONObject(data) }.getOrNull() ?: continue
            val errorObj = chunkJson.optJSONObject("error")
            if (errorObj != null) {
                val msg = errorObj.optNonNullString("message")
                throw AiFriendlyException(
                    if (msg.isNotBlank()) "模型服务返回错误：$msg" else "模型服务返回异常，请稍后重试。"
                )
            }

            val choice = chunkJson.optJSONArray("choices")?.optJSONObject(0) ?: continue
            val delta = choice.optJSONObject("delta")
            if (delta != null) {
                val reasoning = delta.optNonNullString("reasoning_content")
                if (reasoning.isNotEmpty()) {
                    reasoningChars += reasoning.length
                }
                val token = delta.optNonNullString("content")
                if (token.isNotEmpty()) {
                    contentBuilder.append(token)
                }
            } else {
                val msg = choice.optJSONObject("message")?.optNonNullString("content").orEmpty()
                if (msg.isNotEmpty()) {
                    contentBuilder.append(msg)
                }
            }

            val stage = buildStageText(contentBuilder, reasoningChars)
            val totalChars = contentBuilder.length + reasoningChars
            if (stage != lastStage || totalChars - lastReportedChars >= 24) {
                lastStage = stage
                lastReportedChars = totalChars
                onProgress(AiStreamProgress(stage, contentBuilder.length))
            }
        }
        return contentBuilder.toString()
    }

    private suspend fun consumeFlexibleResponse(
        reader: java.io.BufferedReader,
        onProgress: (AiStreamProgress) -> Unit
    ): String {
        val rawBuffer = StringBuilder()
        var firstNonBlankLine: String? = null

        while (true) {
            currentCoroutineContext().ensureActive()
            val line = reader.readLine() ?: break
            if (firstNonBlankLine == null && line.isNotBlank()) {
                val firstTrimmed = line.trim()
                firstNonBlankLine = firstTrimmed
                if (firstTrimmed.startsWith("data:") || firstTrimmed.startsWith("event:")) {
                    return consumeSseStream(reader, onProgress, initialLine = firstTrimmed)
                }
            }
            rawBuffer.append(line).append('\n')
        }

        val fullBody = rawBuffer.toString().trim()
        if (fullBody.isEmpty()) return ""
        onProgress(AiStreamProgress("已接收完整响应，正在解析菜谱…", fullBody.length))
        val root = runCatching { JSONObject(fullBody) }.getOrNull() ?: return fullBody
        val errorObj = root.optJSONObject("error")
        if (errorObj != null) {
            val msg = errorObj.optNonNullString("message")
            throw AiFriendlyException(
                if (msg.isNotBlank()) "模型服务返回错误：$msg" else "模型服务返回异常，请稍后重试。"
            )
        }
        return extractAssistantMessageFromJson(root).ifBlank { fullBody }
    }

    private fun extractAssistantMessageFromJson(json: JSONObject): String {
        val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        val message = choice.optJSONObject("message")
        val messageContent = message?.optNonNullString("content").orEmpty()
        if (messageContent.isNotBlank()) return messageContent
        val reasoningContent = message?.optNonNullString("reasoning_content").orEmpty()
        if (reasoningContent.isNotBlank()) return reasoningContent
        return choice.optNonNullString("text")
    }

    private fun buildStageText(contentBuilder: StringBuilder, reasoningChars: Int): String {
        val text = contentBuilder.toString()
        return when {
            text.contains("\"keyTips\"") -> "正在补充避坑技巧与大厨秘诀…"
            text.contains("\"steps\"") -> "正在编写详细火候与烹饪步骤…"
            text.contains("\"ingredients\"") -> "正在精确量化食材与调料用量…"
            text.contains("\"title\"") -> "已构思好菜品方案，正在生成配方…"
            text.isNotEmpty() -> "AI 正在实时生成菜谱内容…"
            reasoningChars > 0 -> "AI 正在思考风味搭配与火候（已思考 $reasoningChars 字）…"
            else -> "AI 厨师正在酝酿配方…"
        }
    }

    internal companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val DEFAULT_HTTP_CLIENT: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(90, TimeUnit.SECONDS)
                .build()
        }

        private val SYSTEM_PROMPT = """
            你是一位经验丰富的中餐私房主厨兼家庭厨房教练，擅长写出新手零失败、精准量化、步骤清晰的中文家庭菜谱。
            请严格只输出一个合法的 JSON 对象，不要附加 Markdown 代码块（不要写 ```json），也不要输出任何额外解释文字。
            JSON 字段与要求如下：
            {
              "title": "地道简洁的中文菜名（不超过20字）",
              "summary": "一句话风味简介，突出香气与口感",
              "category": "必须是以下枚举之一：HOME_COOKING, BAKING, SOUP, QUICK_MEAL, SAUCE, DESSERT, OTHER",
              "difficulty": "必须是以下枚举之一：EASY, MEDIUM, CHEF",
              "cookTimeMinutes": 整数，预计总用时（分钟，3~480）,
              "servings": 整数，人份数（1~12）,
              "ingredients": ["食材与具体用量，如：五花肉 500g", "生抽 2勺"],
              "steps": ["清晰分步做法，不带数字序号，写明火候（小火/中火/大火）与具体分钟数（如小火焖炖 15 分钟）"],
              "keyTips": "2~3条最关键的避坑技巧或大厨秘诀"
            }
            注意事项：
            1. 全部使用简体中文，食材写清具体用量（克、勺、个、ml 等），方便份量换算和买菜清单合并。
            2. 如果用户指定了有限厨具（如只有电煮锅、电饭煲、空气炸锅等），步骤和秘诀必须直接适配这些厨具，避免要求使用用户没有的设备。
        """.trimIndent()

        fun extractJsonObject(raw: String): String {
            var cleaned = raw.trim()
            if (cleaned.startsWith("```")) {
                cleaned = cleaned
                    .replaceFirst(Regex("^```(?:json|JSON)?\\s*"), "")
                    .replaceFirst(Regex("\\s*```$"), "")
                    .trim()
            }

            val startIdx = cleaned.indexOf('{')
            if (startIdx < 0) return cleaned

            var depth = 0
            var inString = false
            var escaped = false
            for (i in startIdx until cleaned.length) {
                val ch = cleaned[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\' && inString) {
                    escaped = true
                    continue
                }
                if (ch == '"') {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (ch == '{') depth++
                    else if (ch == '}') {
                        depth--
                        if (depth == 0) {
                            return cleaned.substring(startIdx, i + 1)
                        }
                    }
                }
            }
            return cleaned.substring(startIdx)
        }

        fun parseStructuredRecipeJson(rawJson: String, fallbackServings: Int): RecipeDraft {
            val json = try {
                JSONObject(rawJson)
            } catch (e: Exception) {
                throw AiFriendlyException("AI 返回的数据格式不够规范，请点击重试或换个模型。", e)
            }

            val title = json.optNonNullString("title").trim().take(40)
            if (title.isEmpty()) {
                throw AiFriendlyException("生成的菜谱缺少菜名，请点击重新生成。")
            }

            val category = RecipeCategory.fromRaw(json.optNonNullString("category").trim())
            val difficulty = RecipeDifficulty.fromRaw(json.optNonNullString("difficulty").trim())
            val cookTime = json.optInt("cookTimeMinutes", 25).coerceIn(3, 480)
            val servings = json.optInt("servings", fallbackServings).coerceIn(1, 20)
            val summary = json.optNonNullString("summary").trim().take(300)
            val keyTips = json.optNonNullString("keyTips").trim().take(500)

            val ingredientsArray = json.optJSONArray("ingredients")
            val ingredients = buildList {
                if (ingredientsArray != null) {
                    for (i in 0 until minOf(ingredientsArray.length(), 40)) {
                        val item = ingredientsArray.optString(i, "").trim()
                        if (item.isNotEmpty() && item != "null") add(item)
                    }
                }
            }

            val stepsArray = json.optJSONArray("steps")
            val steps = buildList {
                if (stepsArray != null) {
                    for (i in 0 until minOf(stepsArray.length(), 30)) {
                        val step = stepsArray.optString(i, "")
                            .trim()
                            .replace(Regex("^\\d{1,2}[.、)）]\\s*"), "")
                        if (step.isNotEmpty() && step != "null") add(step)
                    }
                }
            }

            if (ingredients.isEmpty() || steps.isEmpty()) {
                throw AiFriendlyException("生成的菜谱缺少食材或步骤，请点击重新生成。")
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

        fun shouldDisableZhipuThinking(endpointUrl: String, modelName: String): Boolean {
            val lowerUrl = endpointUrl.lowercase()
            if ("bigmodel.cn" !in lowerUrl) return false
            val lowerModel = modelName.trim().lowercase()
            return lowerModel.startsWith("glm-4.5") ||
                lowerModel.startsWith("glm-4.6") ||
                lowerModel.startsWith("glm-4.7") ||
                lowerModel.startsWith("glm-5")
        }

        fun mapHttpErrorToChinese(statusCode: Int, errorBody: String): String {
            val errorObj = runCatching {
                JSONObject(errorBody).optJSONObject("error")
            }.getOrNull()
            val errorCode = errorObj?.optNonNullString("code").orEmpty()
            val detail = errorObj?.optNonNullString("message").orEmpty()
            val lower = (detail + " " + errorBody).lowercase()

            when (errorCode) {
                "1302", "1303" ->
                    return "智谱免费模型当前触发并发限制（1 并发），请等待 2~3 秒后重试。"
                "1113" ->
                    return "智谱账户余额不足或当前所选模型非免费档，请切换为免费模型 glm-4.7-flash 或 glm-4-flash-250414。"
            }

            return when (statusCode) {
                400 -> when {
                    "model" in lower -> "模型名称不被接口支持，请在配置中检查或切换模型名称。"
                    else -> "请求参数有误（400），请检查接口地址或模型名是否正确。"
                }
                401 -> "API Key 无效或已过期（401），请检查是否复制完整或存在多余空格。"
                402 -> "API 账户余额不足（402），请充值后再试或切换其他服务商。"
                403 -> "当前 API Key 无权限访问该模型或接口（403）。"
                404 -> "接口路径或模型不存在（404），请检查 Base URL（通常以 /v1 结尾）和模型名。"
                429 -> "请求过于频繁或额度已用尽（429），请稍后再试或切换模型。"
                in 500..599 -> "AI 服务商当前繁忙或维护中（$statusCode），请稍后重试。"
                else -> "请求失败（HTTP $statusCode），请检查接口配置后重试。"
            }
        }

        fun mapExceptionToChinese(error: Throwable): String {
            if (error is AiFriendlyException || error is AiConfigMissingException) {
                return error.message ?: "AI 生成失败，请重试。"
            }
            return when (error) {
                is SocketTimeoutException -> "请求超时，AI 响应较慢或网络不稳定，请稍后重试。"
                is UnknownHostException -> "无法解析接口域名，请检查手机网络或确认接口地址拼写正确。"
                is ConnectException -> "无法连接到 AI 服务器，请检查网络或代理设置。"
                is SSLException -> "HTTPS 安全连接建立失败，请检查接口地址或当前网络环境。"
                is IOException -> "网络传输中断，请检查网络连接后重试。"
                else -> "AI 菜谱生成失败，请检查网络和接口配置后重试，或使用外部 AI 导入。"
            }
        }

        private fun JSONObject.optNonNullString(key: String): String =
            if (isNull(key)) "" else optString(key, "")
    }
}
