package com.example.ai

import android.content.Context

enum class AiProviderPreset(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyHint: String,
    val helpHint: String
) {
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek（推荐·国内直连）",
        shortLabel = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        keyHint = "sk-...",
        helpHint = "前往 platform.deepseek.com 申请 API Key，国内直连稳定且成本低"
    ),
    QWEN(
        id = "qwen",
        displayName = "通义千问 (DashScope)",
        shortLabel = "通义千问",
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-plus",
        keyHint = "sk-...",
        helpHint = "在阿里云百炼控制台获取兼容模式 API Key"
    ),
    DOUBAO(
        id = "doubao",
        displayName = "豆包 (火山方舟)",
        shortLabel = "豆包",
        defaultBaseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        defaultModel = "doubao-1-5-pro-32k-250115",
        keyHint = "...",
        helpHint = "模型名可填写火山方舟推理接入点 ID（ep-...）或官方模型名"
    ),
    ZHIPU(
        id = "zhipu",
        displayName = "智谱 GLM",
        shortLabel = "智谱 GLM",
        defaultBaseUrl = "https://open.bigmodel.cn/api/paas/v4",
        defaultModel = "glm-4-flash",
        keyHint = "...",
        helpHint = "前往 bigmodel.cn 获取 API Key（glm-4-flash 通常提供免费额度）"
    ),
    SILICONFLOW(
        id = "siliconflow",
        displayName = "硅基流动 (SiliconFlow)",
        shortLabel = "硅基流动",
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "Qwen/Qwen2.5-7B-Instruct",
        keyHint = "sk-...",
        helpHint = "国内直连聚合多款开源模型，注册即可获取试用额度"
    ),
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini (OpenAI 兼容)",
        shortLabel = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIza...",
        helpHint = "在 Google AI Studio 获取 Key（手机端需可访问 Google 网络）"
    ),
    CUSTOM(
        id = "custom",
        displayName = "自定义 OpenAI 兼容接口",
        shortLabel = "自定义",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-...",
        helpHint = "支持任意兼容 /chat/completions 的中转或本地部署接口"
    );

    companion object {
        fun fromId(id: String): AiProviderPreset =
            entries.firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

data class AiProviderConfig(
    val presetId: String = AiProviderPreset.DEEPSEEK.id,
    val baseUrl: String = AiProviderPreset.DEEPSEEK.defaultBaseUrl,
    val apiKey: String = "",
    val modelName: String = AiProviderPreset.DEEPSEEK.defaultModel
) {
    val isConfigured: Boolean
        get() = apiKey.trim().isNotEmpty() &&
            baseUrl.trim().isNotEmpty() &&
            modelName.trim().isNotEmpty()

    fun preset(): AiProviderPreset = AiProviderPreset.fromId(presetId)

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

    fun load(context: Context): AiProviderConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val preset = AiProviderPreset.fromId(
            prefs.getString(KEY_PRESET_ID, AiProviderPreset.DEEPSEEK.id).orEmpty()
        )
        val baseUrl = prefs.getString(KEY_BASE_URL, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: preset.defaultBaseUrl
        val modelName = prefs.getString(KEY_MODEL_NAME, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: preset.defaultModel
        val apiKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim()
        return AiProviderConfig(
            presetId = preset.id,
            baseUrl = baseUrl,
            apiKey = apiKey,
            modelName = modelName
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
            .apply()
    }
}
