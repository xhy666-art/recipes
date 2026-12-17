package com.example.ai

import android.content.Context
import android.util.Base64
import com.example.data.ImageCodec
import com.example.data.RecipeCategory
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
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

enum class DishImageStyle(
    val label: String,
    val subtitle: String,
    val promptHint: String
) {
    HOME_REALISTIC(
        label = "暖光家常",
        subtitle = "自然餐桌实拍，热气腾腾",
        promptHint = "45度俯拍自然暖光家庭餐桌实拍美食摄影，刚出锅热气腾腾，温润陶瓷盘盛装，色泽诱人油亮，浅景深，细节真实有食欲，画面干净无任何文字和水印"
    ),
    EDITORIAL(
        label = "美食大片",
        subtitle = "杂志级商业摆盘质感",
        promptHint = "高端美食杂志商业静物摄影，柔和侧逆光，精致中式摆盘，原木或深色石材餐桌背景，层次丰富光影细腻，高清微距质感，画面无任何文字和水印"
    ),
    ILLUSTRATION(
        label = "手账水彩",
        subtitle = "温暖手绘食谱插画风",
        promptHint = "温暖治愈系美食手账水彩手绘插画，细腻水彩笔触与柔和暖色调，完整呈现成品菜肴与点缀配菜，留白清新构图居中，画面无任何文字和水印"
    )
}

data class DishImageRequest(
    val title: String,
    val summary: String = "",
    val category: RecipeCategory = RecipeCategory.HOME_COOKING,
    val ingredients: List<String> = emptyList(),
    val style: DishImageStyle = DishImageStyle.HOME_REALISTIC,
    val customHint: String = ""
)

class AiImageModelUnsupportedException(message: String) : IllegalStateException(message)

internal sealed interface ParsedImagePayload {
    data class RemoteUrl(val url: String) : ParsedImagePayload
    data class Base64Data(val base64: String) : ParsedImagePayload
}

/**
 * Generates dish cover artwork via OpenAI-compatible /images/generations endpoints
 * (defaulting to Zhipu BigModel free cogview-3-flash, plus SiliconFlow Kolors & custom proxies),
 * then downloads and converts it locally into compact offline WebP storage.
 */
class AiDishImageGenerator(
    private val httpClient: OkHttpClient = DEFAULT_IMAGE_HTTP_CLIENT
) {

    suspend fun generateDishImage(
        context: Context,
        request: DishImageRequest,
        config: AiProviderConfig
    ): String = withContext(Dispatchers.IO) {
        val cleanTitle = request.title.trim()
        if (cleanTitle.isEmpty()) {
            throw AiFriendlyException("请先填写菜谱名称，再为菜品生成配图。")
        }
        if (!config.isConfigured) {
            throw AiConfigMissingException(
                "尚未配置 AI 接口密钥，推荐免费使用智谱 GLM（与生成菜谱共用同一个 API Key，配图模型 cogview-3-flash 免费可用）。"
            )
        }
        val imageModel = config.effectiveImageModel()
        if (imageModel.isEmpty()) {
            throw AiImageModelUnsupportedException(
                "当前服务商（${config.preset().shortLabel}）未配置默认生图模型。推荐在设置中切换为「智谱 GLM」（免费 cogview-3-flash）或「硅基流动」（免费 Kolors），也可手动填写兼容的配图模型。"
            )
        }
        val endpointUrl = config.normalizedImagesUrl()
        if (!endpointUrl.startsWith("http://", ignoreCase = true) &&
            !endpointUrl.startsWith("https://", ignoreCase = true)
        ) {
            throw AiFriendlyException("配图接口地址格式不正确，请检查 Base URL 设置。")
        }

        val prompt = buildDishImagePrompt(request)
        val payload = buildRequestJson(
            endpointUrl = endpointUrl,
            imageModel = imageModel,
            prompt = prompt
        )

        val apiHttpRequest = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val apiCall = httpClient.newCall(apiHttpRequest)
        val apiCancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) apiCall.cancel()
        }

        try {
            val rawBody = apiCall.execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AiFriendlyException(mapHttpErrorToChinese(response.code, bodyText.take(1200)))
                }
                if (bodyText.isBlank()) {
                    throw AiFriendlyException("配图服务返回内容为空，请稍后重试。")
                }
                bodyText
            }

            val parsedPayload = extractImagePayload(rawBody)
            val imageBytes = when (parsedPayload) {
                is ParsedImagePayload.Base64Data -> {
                    val pureBase64 = parsedPayload.base64
                        .substringAfter("base64,", missingDelimiterValue = parsedPayload.base64)
                        .trim()
                    runCatching { Base64.decode(pureBase64, Base64.DEFAULT) }
                        .getOrElse { throw AiFriendlyException("AI 返回的图片数据格式异常，请重试。", it) }
                }
                is ParsedImagePayload.RemoteUrl -> {
                    downloadImageBytes(parsedPayload.url)
                }
            }

            ImageCodec.saveImageBytesAsWebp(context, imageBytes)
                ?: throw AiFriendlyException("生成的菜品配图解码或保存失败，请重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiConfigMissingException) {
            throw e
        } catch (e: AiImageModelUnsupportedException) {
            throw e
        } catch (e: AiFriendlyException) {
            throw e
        } catch (e: Exception) {
            throw AiFriendlyException(mapExceptionToChinese(e), e)
        } finally {
            apiCancelHandle?.dispose()
        }
    }

    private suspend fun downloadImageBytes(imageUrl: String): ByteArray {
        if (!imageUrl.startsWith("http://", ignoreCase = true) &&
            !imageUrl.startsWith("https://", ignoreCase = true)
        ) {
            throw AiFriendlyException("生成的图片下载链接无效，请重试。")
        }

        // Do NOT attach Authorization Bearer header for presigned CDN/OSS image URLs.
        val downloadRequest = Request.Builder()
            .url(imageUrl)
            .get()
            .build()

        val downloadCall = httpClient.newCall(downloadRequest)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) downloadCall.cancel()
        }

        try {
            return downloadCall.execute().use { response ->
                if (!response.isSuccessful) {
                    throw AiFriendlyException("下载生成的配图失败（HTTP ${response.code}），请重试。")
                }
                val body = response.body
                    ?: throw AiFriendlyException("下载生成的配图失败：响应内容为空。")
                if (body.contentLength() > MAX_IMAGE_DOWNLOAD_BYTES) {
                    throw AiFriendlyException("生成的配图文件过大，无法保存到本地。")
                }
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var totalBytes = 0L
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_IMAGE_DOWNLOAD_BYTES) {
                            throw AiFriendlyException("生成的配图文件过大，无法保存到本地。")
                        }
                        out.write(buffer, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty()) {
                    throw AiFriendlyException("下载到的配图内容为空，请重试。")
                }
                bytes
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    internal companion object {
        private const val MAX_IMAGE_DOWNLOAD_BYTES = 20L * 1024L * 1024L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val DEFAULT_IMAGE_HTTP_CLIENT: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .callTimeout(120, TimeUnit.SECONDS)
                .build()
        }

        fun buildDishImagePrompt(request: DishImageRequest): String {
            val cleanTitle = request.title.trim().take(40)
            val cleanIngredients = request.ingredients
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(6)
            val cleanSummary = request.summary.trim().take(60)
            val cleanCustomHint = request.customHint.trim().take(80)

            return buildString {
                append("美食成品图：")
                append(cleanTitle)
                append("（")
                append(request.category.label)
                append("）。")
                if (cleanIngredients.isNotEmpty()) {
                    append("画面可见主要食材与配料：")
                    append(cleanIngredients.joinToString("、"))
                    append("。")
                }
                if (cleanSummary.isNotEmpty()) {
                    append("菜品特点：")
                    append(cleanSummary)
                    append("。")
                }
                if (cleanCustomHint.isNotEmpty()) {
                    append("画面细节要求：")
                    append(cleanCustomHint)
                    append("。")
                }
                append("风格与构图：")
                append(request.style.promptHint)
                append("。")
            }
        }

        internal fun buildRequestJson(
            endpointUrl: String,
            imageModel: String,
            prompt: String
        ): JSONObject {
            val lowerUrl = endpointUrl.lowercase()
            return JSONObject().apply {
                put("model", imageModel)
                put("prompt", prompt)
                when {
                    "bigmodel.cn" in lowerUrl -> {
                        put("size", "1152x864")
                    }
                    "siliconflow.cn" in lowerUrl -> {
                        put("image_size", "1024x1024")
                        put("batch_size", 1)
                    }
                    else -> {
                        put("size", "1024x1024")
                        put("n", 1)
                    }
                }
            }
        }

        internal fun extractImagePayload(rawBody: String): ParsedImagePayload {
            val root = try {
                JSONObject(rawBody)
            } catch (e: Exception) {
                throw AiFriendlyException("配图服务返回格式无法识别，请稍后重试。", e)
            }

            val errorObj = root.optJSONObject("error")
            if (errorObj != null) {
                val msg = errorObj.optNonNullString("message")
                val code = errorObj.optNonNullString("code")
                throw AiFriendlyException(
                    when (code) {
                        "1302", "1303" -> "智谱免费模型当前触发并发限制，请等待 2~3 秒后重试。"
                        "1113" -> "智谱账户余额不足或当前模型非免费档，请在设置中确认配图模型为免费的 cogview-3-flash。"
                        "1301" -> "提示词触发了平台内容安全审核，请调整菜名或画面补充描述后重试。"
                        else -> if (msg.isNotBlank()) "配图服务返回错误：$msg" else "配图服务返回异常，请稍后重试。"
                    }
                )
            }

            val firstItem = root.optJSONArray("data")?.optJSONObject(0)
                ?: throw AiFriendlyException("配图接口未返回有效图片结果，请检查配图模型名或接口地址。")

            val b64 = firstItem.optNonNullString("b64_json").trim()
            if (b64.isNotEmpty()) {
                return ParsedImagePayload.Base64Data(b64)
            }

            val url = firstItem.optNonNullString("url").trim()
            if (url.isNotEmpty()) {
                return ParsedImagePayload.RemoteUrl(url)
            }

            throw AiFriendlyException("配图接口返回中缺少图片地址，请检查配图模型配置后重试。")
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
                    return "智谱免费模型当前触发并发限制，请等待 2~3 秒后重试。"
                "1113" ->
                    return "智谱账户余额不足或所选配图模型非免费档，请在设置中确认配图模型为免费的 cogview-3-flash。"
                "1301" ->
                    return "提示词触发了平台内容安全审核，请调整菜名或画面补充描述后重试。"
            }

            if ("sensitive" in lower || "safety" in lower || "content_policy" in lower) {
                return "提示词触发了平台内容安全审核，请修改菜名或补充描述后重试。"
            }

            return when (statusCode) {
                400 -> when {
                    "model" in lower -> "配图模型名称不被当前接口支持，请在配置中核对配图模型（智谱推荐 cogview-3-flash）。"
                    else -> "配图请求参数有误（400），请检查配图模型与接口配置。"
                }
                401 -> "API Key 无效或已过期（401），请检查是否复制完整或存在多余空格。"
                402 -> "API 账户余额不足（402），智谱请使用免费配图模型 cogview-3-flash，或检查账户额度。"
                403 -> "当前 API Key 无权限访问该配图模型或接口（403）。"
                404 -> "当前接口未开通 /images/generations 或配图模型不存在（404），请检查服务商设置。"
                429 -> "配图请求过于频繁或额度已用尽（429），请稍等几秒后再试。"
                in 500..599 -> "配图服务当前繁忙或维护中（$statusCode），请稍后重试。"
                else -> "配图请求失败（HTTP $statusCode），请检查接口配置后重试。"
            }
        }

        fun mapExceptionToChinese(error: Throwable): String {
            if (error is AiFriendlyException ||
                error is AiConfigMissingException ||
                error is AiImageModelUnsupportedException
            ) {
                return error.message ?: "AI 生成配图失败，请重试。"
            }
            return when (error) {
                is SocketTimeoutException -> "配图生成超时，AI 画图耗时较长或网络不稳定，请稍后重试。"
                is UnknownHostException -> "无法解析配图接口域名，请检查手机网络或确认接口地址拼写正确。"
                is ConnectException -> "无法连接到配图服务器，请检查网络或代理设置。"
                is SSLException -> "HTTPS 安全连接建立失败，请检查接口地址或当前网络环境。"
                is IOException -> "图片下载或传输中断，请检查网络连接后重试。"
                else -> "AI 生成菜品配图失败，请检查网络和配图模型配置后重试。"
            }
        }

        private fun JSONObject.optNonNullString(key: String): String =
            if (isNull(key)) "" else optString(key, "")
    }
}
