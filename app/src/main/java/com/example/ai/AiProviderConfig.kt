package com.example.ai

import android.content.Context

enum class AiProviderPreset(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyHint: String,
    val helpHint: String,
    val isFreeRecommended: Boolean = false,
    val consoleUrl: String = "",
    val suggestedModels: List<String> = emptyList(),
    val defaultImageModel: String = "",
    val suggestedImageModels: List<String> = emptyList()
) {
    ZHIPU(
        id = "zhipu",
        displayName = "智谱 GLM（免费推荐·国内直连）",
        shortLabel = "智谱 GLM·免费",
        defaultBaseUrl = "https://open.bigmodel.cn/api/paas/v4",
        defaultModel = "glm-4.7-flash",
        keyHint = "在智谱控制台复制 API Key",
        helpHint = "智谱 Flash 系列（glm-4.7-flash 菜谱生成 + cogview-3-flash 菜品配图）长期免费且共用同一个 API Key！打开官网注册实名后即可免费创建。",
        isFreeRecommended = true,
        consoleUrl = "https://open.bigmodel.cn",
        suggestedModels = listOf("glm-4.7-flash", "glm-4-flash-250414", "glm-4-flash"),
        defaultImageModel = "cogview-3-flash",
        suggestedImageModels = listOf("cogview-3-flash", "cogview-4")
    ),
    MODELSCOPE(
        id = "modelscope",
        displayName = "魔搭社区 ModelScope（每日免费额度）",
        shortLabel = "魔搭·免费",
        defaultBaseUrl = "https://api-inference.modelscope.cn/v1",
        defaultModel = "Qwen/Qwen2.5-72B-Instruct",
        keyHint = "ms-...",
        helpHint = "阿里达摩院开源社区，实名后通常提供每日 2000 次免费调用，国内直连。",
        isFreeRecommended = true,
        consoleUrl = "https://modelscope.cn/my/myaccesstoken",
        suggestedModels = listOf("Qwen/Qwen2.5-72B-Instruct", "Qwen/Qwen2.5-7B-Instruct")
    ),
    SILICONFLOW(
        id = "siliconflow",
        displayName = "硅基流动 (SiliconFlow)",
        shortLabel = "硅基流动·免费",
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "Qwen/Qwen2.5-7B-Instruct",
        keyHint = "sk-...",
        helpHint = "国内直连聚合多款开源模型，文本小模型与 Kwai-Kolors/Kolors 菜品配图均长期免费，注册即送试用额度。",
        isFreeRecommended = true,
        consoleUrl = "https://cloud.siliconflow.cn",
        suggestedModels = listOf("Qwen/Qwen2.5-7B-Instruct", "THUDM/glm-4-9b-chat"),
        defaultImageModel = "Kwai-Kolors/Kolors",
        suggestedImageModels = listOf("Kwai-Kolors/Kolors")
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek（国内直连）",
        shortLabel = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        keyHint = "sk-...",
        helpHint = "前往 platform.deepseek.com 申请 API Key，国内直连稳定且成本极低。",
        isFreeRecommended = false,
        consoleUrl = "https://platform.deepseek.com",
        suggestedModels = listOf("deepseek-chat")
    ),
    QWEN(
        id = "qwen",
        displayName = "通义千问 (DashScope)",
        shortLabel = "通义千问",
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-plus",
        keyHint = "sk-...",
        helpHint = "在阿里云百炼控制台获取兼容模式 API Key。",
        isFreeRecommended = false,
        consoleUrl = "https://bailian.console.aliyun.com",
        suggestedModels = listOf("qwen-plus", "qwen-turbo")
    ),
    DOUBAO(
        id = "doubao",
        displayName = "豆包 (火山方舟)",
        shortLabel = "豆包",
        defaultBaseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        defaultModel = "doubao-1-5-pro-32k-250115",
        keyHint = "...",
        helpHint = "模型名可填写火山方舟推理接入点 ID（ep-...）或官方模型名。",
        isFreeRecommended = false,
        consoleUrl = "https://console.volcengine.com/ark",
        suggestedModels = listOf("doubao-1-5-pro-32k-250115")
    ),
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini (OpenAI 兼容)",
        shortLabel = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIza...",
        helpHint = "在 Google AI Studio 获取 Key（手机端需可访问 Google 网络）。",
        isFreeRecommended = true,
        consoleUrl = "https://aistudio.google.com/apikey",
        suggestedModels = listOf("gemini-2.5-flash")
    ),
    CUSTOM(
        id = "custom",
        displayName = "自定义 OpenAI 兼容接口",
        shortLabel = "自定义",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-...",
        helpHint = "支持任意兼容 /chat/completions 与 /images/generations 的中转或本地部署接口。",
        isFreeRecommended = false,
        consoleUrl = "",
        suggestedModels = emptyList(),
        defaultImageModel = "dall-e-3",
        suggestedImageModels = listOf("dall-e-3", "cogview-3-flash")
    );

    companion object {
        fun fromId(id: String): AiProviderPreset =
            entries.firstOrNull { it.id == id } ?: ZHIPU
    }
}

data class AiProviderConfig(
    val presetId: String = AiProviderPreset.ZHIPU.id,
    val baseUrl: String = AiProviderPreset.ZHIPU.defaultBaseUrl,
    val apiKey: String = "",
    val modelName: String = AiProviderPreset.ZHIPU.defaultModel,
    val imageModelName: String = ""
) {
    val isConfigured: Boolean
        get() = apiKey.trim().isNotEmpty() &&
            baseUrl.trim().isNotEmpty() &&
            modelName.trim().isNotEmpty()

    fun preset(): AiProviderPreset = AiProviderPreset.fromId(presetId)

    fun effectiveImageModel(): String =
        imageModelName.trim().ifEmpty { preset().defaultImageModel }

    val isImageGenerationSupported: Boolean
        get() = effectiveImageModel().isNotEmpty()

    fun normalizedCompletionsUrl(): String {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isEmpty()) return ""
        if (clean.endsWith("/chat/completions", ignoreCase = true)) {
            return clean
        }
        if (VERSIONED_PATH_SUFFIX_REGEX.matches(clean) ||
            clean.endsWith("/openai", ignoreCase = true) ||
            clean.endsWith("/compatible-mode/v1", ignoreCase = true)
        ) {
            return "$clean/chat/completions"
        }
        return "$clean/v1/chat/completions"
    }

    fun normalizedImagesUrl(): String {
        var clean = baseUrl.trim().trimEnd('/')
        if (clean.isEmpty()) return ""
        if (clean.endsWith("/images/generations", ignoreCase = true)) {
            return clean
        }
        if (clean.endsWith("/chat/completions", ignoreCase = true)) {
            clean = clean.dropLast("/chat/completions".length).trimEnd('/')
        }
        if (clean.isEmpty()) return ""
        if (VERSIONED_PATH_SUFFIX_REGEX.matches(clean) ||
            clean.endsWith("/openai", ignoreCase = true) ||
            clean.endsWith("/compatible-mode/v1", ignoreCase = true)
        ) {
            return "$clean/images/generations"
        }
        return "$clean/v1/images/generations"
    }

    fun maskedApiKey(): String {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 8) return "****"
        return "${clean.take(4)}****${clean.takeLast(4)}"
    }

    private companion object {
        val VERSIONED_PATH_SUFFIX_REGEX = Regex(".*/v\\d+$", RegexOption.IGNORE_CASE)
    }
}

object AiProviderPrefs {
    private const val PREF_NAME = "sifang_ai_provider_prefs"
    private const val KEY_PRESET_ID = "preset_id"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_MODEL_NAME = "model_name"
    private const val KEY_IMAGE_MODEL_NAME = "image_model_name"

    fun load(context: Context): AiProviderConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val preset = AiProviderPreset.fromId(
            prefs.getString(KEY_PRESET_ID, AiProviderPreset.ZHIPU.id).orEmpty()
        )
        val baseUrl = prefs.getString(KEY_BASE_URL, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: preset.defaultBaseUrl
        val modelName = prefs.getString(KEY_MODEL_NAME, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: preset.defaultModel
        val imageModelName = prefs.getString(KEY_IMAGE_MODEL_NAME, "").orEmpty().trim()
        val apiKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim()
        return AiProviderConfig(
            presetId = preset.id,
            baseUrl = baseUrl,
            apiKey = apiKey,
            modelName = modelName,
            imageModelName = imageModelName
        )
    }

    fun save(context: Context, config: AiProviderConfig) {
        val preset = config.preset()
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PRESET_ID, preset.id)
            .putString(KEY_BASE_URL, config.baseUrl.trim().ifEmpty { preset.defaultBaseUrl })
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_MODEL_NAME, config.modelName.trim().ifEmpty { preset.defaultModel })
            .putString(KEY_IMAGE_MODEL_NAME, config.imageModelName.trim())
            .apply()
    }
}
