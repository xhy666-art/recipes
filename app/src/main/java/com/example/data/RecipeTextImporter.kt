package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline smart parser for importing recipes copied from AI assistants
 * (after extracting from cooking videos) or recipe notes (Xiaohongshu, Xiachufang, WeChat, etc.).
 */
object RecipeTextImporter {

    val AI_VIDEO_EXTRACTION_PROMPT: String = """
请仔细观看这段做菜视频（含画面文字与旁白），帮我整理成可直接导入「私房味记」App 的标准菜谱。请严格按以下格式输出，不要省略食材用量和每一步的火候与准确时间：

菜名：
简介：（一句话概括这道菜的风味特点）
分类：（仅选其一：家常小炒 / 烘焙面点 / 暖胃汤羹 / 快手简餐 / 秘制酱料 / 甜品饮品 / 其他私房）
难度：（仅选其一：新手友好 / 进阶火候 / 拿手大菜）
用时：（纯数字分钟，例如 35）
份量：（纯数字人份，例如 2）

食材：
- 食材名 用量与单位（例如：五花肉 500g）
- 调料名 用量与单位（例如：生抽 2勺）

步骤：
1. 尽量写清火候和准确时间（如“中小火炖煮 30 分钟”），方便下厨时自动识别倒计时
2. ...

私房秘诀：
（总结视频里最关键的避坑点、火候或调味技巧）
    """.trimIndent()

    fun parse(rawText: String): RecipeDraft? {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return null

        parseJsonBlock(normalized)?.let { return it }
        return parseStructuredText(normalized)
    }

    private fun parseJsonBlock(text: String): RecipeDraft? {
        val fencedMatch = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```", RegexOption.IGNORE_CASE)
            .find(text)
        val candidate = fencedMatch?.groupValues?.get(1)
            ?: extractOuterJsonObject(text)
            ?: return null

        return runCatching {
            val obj = JSONObject(candidate)
            val title = obj.firstNonBlankString("title", "name", "菜名", "标题", "名称")
                .take(40)
            if (title.isBlank()) return@runCatching null

            val summary = obj.firstNonBlankString("summary", "description", "简介", "描述", "风味简介")
            val categoryRaw = obj.firstNonBlankString("category", "分类", "菜系")
            val difficultyRaw = obj.firstNonBlankString("difficulty", "难度")
            val cookTimeRaw = obj.firstNonBlankString("cookTimeMinutes", "cookTime", "time", "用时", "耗时")
            val servingsRaw = obj.firstNonBlankString("servings", "portions", "份量", "人数")
            val tips = obj.firstNonBlankString("keyTips", "tips", "秘诀", "私房秘诀", "大厨秘诀", "小贴士")
            val videoUrl = RecipeVideoHelper.extractVideoUrl(
                obj.firstNonBlankString("videoUrl", "video", "link", "视频链接", "教程链接", "参考视频")
            )

            val ingredients = obj.extractStringList("ingredients", "食材", "用料", "配料")
            val steps = obj.extractStringList("steps", "instructions", "method", "步骤", "做法", "烹饪步骤")

            if (ingredients.isEmpty() && steps.isEmpty() && summary.isBlank()) {
                return@runCatching null
            }

            val category = parseCategory(categoryRaw, title, ingredients)
            RecipeDraft(
                id = null,
                title = title,
                category = category,
                difficulty = parseDifficulty(difficultyRaw, steps.size),
                cookTimeMinutes = parseTimeMinutes(cookTimeRaw) ?: estimateCookTime(steps),
                servings = parseServings(servingsRaw) ?: 2,
                summary = summary,
                ingredients = ingredients,
                steps = steps,
                keyTips = tips,
                favorite = false,
                coverPreset = suggestCoverPreset(category, title),
                coverImageBase64 = null,
                videoUrl = videoUrl
            )
        }.getOrNull()
    }

    private fun extractOuterJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val slice = text.substring(start, end + 1)
        return if (slice.contains(':')) slice else null
    }

    private enum class Section {
        NONE,
        INGREDIENTS,
        STEPS,
        TIPS
    }

    private fun parseStructuredText(text: String): RecipeDraft? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        var title = ""
        var summary = ""
        var categoryRaw = ""
        var difficultyRaw = ""
        var cookTimeMinutes: Int? = null
        var servings: Int? = null
        var videoUrl = ""
        val ingredients = mutableListOf<String>()
        val steps = mutableListOf<String>()
        val tipsLines = mutableListOf<String>()
        val uncategorizedLines = mutableListOf<String>()

        var currentSection = Section.NONE

        for (rawLine in lines) {
            if (isSeparatorLine(rawLine)) continue
            val cleanLine = stripMarkdownDecorators(rawLine)
            if (cleanLine.isEmpty()) continue

            // Check explicit section header (with optional inline payload, e.g., "私房秘诀：火候要小")
            val headerResult = matchSectionHeader(cleanLine)
            if (headerResult != null) {
                currentSection = headerResult.first
                val remainder = headerResult.second
                if (remainder.isNotBlank()) {
                    when (currentSection) {
                        Section.INGREDIENTS -> splitInlineIngredients(remainder).forEach { ingredients.add(it) }
                        Section.STEPS -> cleanListItem(remainder).takeIf { it.isNotBlank() }?.let { steps.add(it) }
                        Section.TIPS -> tipsLines.add(cleanListItem(remainder))
                        Section.NONE -> Unit
                    }
                }
                continue
            }

            // Check key-value metadata lines when not inside steps/ingredients or when clearly prefixed
            val metaMatch = matchMetadataLine(cleanLine)
            if (metaMatch != null) {
                val (key, value) = metaMatch
                when (key) {
                    "title" -> if (title.isBlank()) title = value.take(40)
                    "summary" -> if (summary.isBlank()) summary = value
                    "category" -> categoryRaw = value
                    "difficulty" -> difficultyRaw = value
                    "time" -> cookTimeMinutes = parseTimeMinutes(value) ?: cookTimeMinutes
                    "servings" -> servings = parseServings(value) ?: servings
                    "video" -> if (videoUrl.isBlank()) {
                        videoUrl = RecipeVideoHelper.extractVideoUrl(value)
                    }
                    "tips" -> {
                        currentSection = Section.TIPS
                        if (value.isNotBlank()) tipsLines.add(value)
                    }
                }
                continue
            }

            // Check if a markdown H1/H2 heading before any section is the recipe title
            if (title.isBlank() && rawLine.startsWith("#") && currentSection == Section.NONE) {
                title = cleanLine.take(40)
                continue
            }

            when (currentSection) {
                Section.INGREDIENTS -> {
                    val item = cleanListItem(cleanLine)
                    if (item.isNotBlank() && !isSubIngredientLabel(item)) {
                        ingredients.add(item)
                    }
                }
                Section.STEPS -> {
                    val item = cleanStepItem(cleanLine)
                    if (item.isNotBlank()) {
                        steps.add(item)
                    }
                }
                Section.TIPS -> {
                    val item = cleanListItem(cleanLine)
                    if (item.isNotBlank()) {
                        tipsLines.add(item)
                    }
                }
                Section.NONE -> {
                    uncategorizedLines.add(cleanLine)
                }
            }
        }

        // Heuristic fallback for unlabelled copy-pasted notes (e.g. Xiaohongshu / WeChat)
        if (uncategorizedLines.isNotEmpty()) {
            var startIdx = 0
            if (title.isBlank()) {
                title = cleanListItem(uncategorizedLines.first()).take(40)
                startIdx = 1
            }

            val remaining = uncategorizedLines.drop(startIdx)
            if (ingredients.isEmpty() && steps.isEmpty()) {
                for (line in remaining) {
                    val looksLikeStep = STEP_PREFIX_REGEX.containsMatchIn(line) || line.length >= 24
                    val looksLikeIngredient = !looksLikeStep && INGREDIENT_HINT_REGEX.containsMatchIn(line)
                    when {
                        looksLikeStep -> steps.add(cleanStepItem(line))
                        looksLikeIngredient -> ingredients.add(cleanListItem(line))
                        summary.isBlank() && line.length in 6..60 -> summary = line
                        else -> steps.add(cleanStepItem(line))
                    }
                }
            } else if (summary.isBlank()) {
                val candidateSummary = remaining.firstOrNull {
                    it.length in 4..80 && !STEP_PREFIX_REGEX.containsMatchIn(it)
                }
                if (candidateSummary != null) {
                    summary = candidateSummary
                }
            }
        }

        if (title.isBlank()) {
            title = ingredients.firstOrNull()?.take(16)?.let { "${it}私房菜" }
                ?: steps.firstOrNull()?.take(16)
                ?: return null
        }

        val finalIngredients = ingredients.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val finalSteps = steps.map { it.trim() }.filter { it.isNotEmpty() }
        val finalTips = tipsLines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

        if (finalIngredients.isEmpty() && finalSteps.isEmpty() && summary.isBlank() && finalTips.isBlank()) {
            return null
        }

        val category = parseCategory(categoryRaw, title, finalIngredients)
        return RecipeDraft(
            id = null,
            title = title.trim().take(40),
            category = category,
            difficulty = parseDifficulty(difficultyRaw, finalSteps.size),
            cookTimeMinutes = cookTimeMinutes ?: estimateCookTime(finalSteps),
            servings = servings ?: 2,
            summary = summary.trim(),
            ingredients = finalIngredients,
            steps = finalSteps,
            keyTips = finalTips,
            favorite = false,
            coverPreset = suggestCoverPreset(category, title),
            coverImageBase64 = null,
            videoUrl = videoUrl
        )
    }

    private fun matchSectionHeader(line: String): Pair<Section, String>? {
        val bracketMatch = Regex("^[【\\[]([^】\\]]{1,14})[】\\]]\\s*[:：]?\\s*(.*)$").find(line)
        val head: String
        val tail: String
        if (bracketMatch != null) {
            head = bracketMatch.groupValues[1].trim().lowercase()
            tail = bracketMatch.groupValues[2].trim()
        } else {
            val parts = line.split(Regex("[:：]"), limit = 2)
            head = parts[0].trim().lowercase()
            tail = parts.getOrNull(1)?.trim().orEmpty()
        }

        // Avoid treating a long sentence containing a colon as a section header
        if (head.length > 14) return null

        val section = when {
            INGREDIENT_HEADERS.any { head == it || head.endsWith(it) } -> Section.INGREDIENTS
            STEP_HEADERS.any { head == it || head.endsWith(it) } -> Section.STEPS
            TIP_HEADERS.any { head == it || head.endsWith(it) } -> Section.TIPS
            else -> null
        } ?: return null

        return section to tail
    }

    private fun matchMetadataLine(line: String): Pair<String, String>? {
        val bracketMatch = Regex("^[【\\[]([^】\\]]{1,12})[】\\]]\\s*[:：]?\\s*(.+)$").find(line)
        val rawKey: String
        val value: String
        if (bracketMatch != null) {
            rawKey = bracketMatch.groupValues[1].trim().lowercase()
            value = bracketMatch.groupValues[2].trim()
        } else {
            val parts = line.split(Regex("[:：]"), limit = 2)
            if (parts.size < 2) return null
            rawKey = parts[0].trim()
                .removePrefix("【").removeSuffix("】")
                .removePrefix("-").removePrefix("•")
                .trim()
                .lowercase()
            value = parts[1].trim()
        }
        if (rawKey.length > 12) return null

        val mappedKey = when (rawKey) {
            "菜名", "菜谱名", "菜谱名称", "标题", "名称", "料理名", "title", "name", "recipe" -> "title"
            "简介", "风味简介", "描述", "一句话介绍", "灵感来源", "风味", "summary", "description" -> "summary"
            "分类", "菜系", "菜品分类", "类别", "category" -> "category"
            "难度", "制作难度", "难易度", "difficulty" -> "difficulty"
            "用时", "耗时", "时间", "烹饪时间", "制作时间", "预计用时", "time", "cook time" -> "time"
            "份量", "分量", "人数", "就餐人数", "适用人数", "servings", "yield" -> "servings"
            "视频链接", "教程链接", "教学视频", "参考视频", "视频", "原视频", "video", "videourl", "url" -> "video"
            "私房秘诀", "大厨秘诀", "烹饪秘诀", "秘诀", "小贴士", "贴士", "关键技巧", "注意事项", "避坑", "tips" -> "tips"
            else -> null
        } ?: return null

        if (value.isEmpty() && mappedKey != "tips") return null
        return mappedKey to value
    }

    private fun isSeparatorLine(line: String): Boolean {
        return line.all { it == '-' || it == '=' || it == '_' || it == '*' || it == '—' || it == ' ' }
    }

    private fun isSubIngredientLabel(line: String): Boolean {
        val cleaned = line.trimEnd(':', '：').trim()
        return cleaned in setOf("主料", "辅料", "调料", "配料", "腌料", "蘸料", "料汁", "酱汁")
    }

    private fun stripMarkdownDecorators(line: String): String {
        return line
            .replace(Regex("^#{1,6}\\s*"), "")
            .replace(Regex("^>\\s*"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()
    }

    private fun cleanListItem(line: String): String {
        return line
            .replace(Regex("^[-*•·▪▫✅☐☑]+\\s*"), "")
            .replace(Regex("^\\d{1,2}[.、)）]\\s*"), "")
            .trim()
    }

    private fun cleanStepItem(line: String): String {
        return line
            .replace(STEP_PREFIX_REGEX, "")
            .replace(Regex("^[-*•·]+\\s*"), "")
            .trim()
    }

    private fun splitInlineIngredients(text: String): List<String> {
        return text.split(Regex("[、，,;；]"))
            .map { cleanListItem(it) }
            .filter { it.isNotBlank() }
    }

    fun parseTimeMinutes(raw: String): Int? {
        if (raw.isBlank()) return null
        val lower = raw.lowercase()
        var total = 0
        var matched = false

        if (lower.contains("半小时") || lower.contains("半个小时")) {
            total += 30
            matched = true
        }
        Regex("(\\d+(?:\\.\\d+)?)\\s*(?:个小时|小时|时|hours?|hrs?|h\\b)")
            .findAll(lower)
            .forEach { m ->
                val hours = m.groupValues[1].toDoubleOrNull() ?: return@forEach
                total += (hours * 60.0).toInt()
                matched = true
            }
        Regex("(\\d+)\\s*(?:分钟|分|mins?|minutes?|m\\b)")
            .findAll(lower)
            .forEach { m ->
                val mins = m.groupValues[1].toIntOrNull() ?: return@forEach
                total += mins
                matched = true
            }

        if (!matched) {
            val bare = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            if (bare != null) {
                total = bare
                matched = true
            }
        }
        return if (matched && total > 0) total.coerceIn(1, 600) else null
    }

    fun parseServings(raw: String): Int? {
        if (raw.isBlank()) return null
        // For ranges like "2-3人份", pick the upper bound (or single number)
        val rangeMatch = Regex("(\\d+)\\s*[-~～到至]\\s*(\\d+)").find(raw)
        if (rangeMatch != null) {
            return rangeMatch.groupValues[2].toIntOrNull()?.coerceIn(1, 50)
        }
        return Regex("(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 50)
    }

    private fun estimateCookTime(steps: List<String>): Int {
        val detectedSeconds = steps.flatMap { KitchenToolsEngine.extractStepTimers(it) }
            .sumOf { it.totalSeconds }
        if (detectedSeconds >= 60) {
            return ((detectedSeconds / 60) + 10).coerceIn(5, 240)
        }
        return 25
    }

    private fun parseCategory(
        raw: String,
        title: String,
        ingredients: List<String>
    ): RecipeCategory {
        val direct = RecipeCategory.entries.firstOrNull {
            it.name.equals(raw.trim(), ignoreCase = true) || it.label == raw.trim()
        }
        if (direct != null) return direct

        val combined = "$raw $title ${ingredients.joinToString(" ")}".lowercase()
        return when {
            combined.containsAny("汤", "煲", "粥", "羹", "炖汤", "鸡汤", "排骨汤") -> RecipeCategory.SOUP
            combined.containsAny("蛋糕", "面包", "饼干", "吐司", "馒头", "包子", "饺子", "发面", "烘焙", "烤箱", "派", "挞") -> RecipeCategory.BAKING
            combined.containsAny("甜品", "布丁", "奶茶", "饮品", "糖水", "慕斯", "冰淇淋", "拿铁", "果茶", "双皮奶") -> RecipeCategory.DESSERT
            combined.containsAny("酱", "蘸料", "辣椒油", "油泼辣子", "卤水", "料汁", "万能汁") -> RecipeCategory.SAUCE
            combined.containsAny("盖饭", "炒饭", "拌面", "面条", "意面", "三明治", "沙拉", "快手", "简餐", "焖饭") -> RecipeCategory.QUICK_MEAL
            combined.containsAny("炒", "烧", "炖", "蒸", "焖", "煎", "炸", "肉", "鱼", "鸡", "虾", "排骨", "豆腐") -> RecipeCategory.HOME_COOKING
            else -> RecipeCategory.OTHER
        }
    }

    private fun parseDifficulty(raw: String, stepCount: Int): RecipeDifficulty {
        val cleaned = raw.trim()
        RecipeDifficulty.entries.firstOrNull {
            it.name.equals(cleaned, ignoreCase = true) || it.label == cleaned
        }?.let { return it }

        val lower = cleaned.lowercase()
        return when {
            lower.containsAny("简单", "容易", "新手", "零失败", "快手", "easy", "beginner") -> RecipeDifficulty.EASY
            lower.containsAny("困难", "挑战", "复杂", "大菜", "硬菜", "专业", "hard", "chef") -> RecipeDifficulty.CHEF
            lower.containsAny("中等", "适中", "进阶", "medium", "normal") -> RecipeDifficulty.MEDIUM
            stepCount in 1..4 -> RecipeDifficulty.EASY
            stepCount >= 8 -> RecipeDifficulty.CHEF
            else -> RecipeDifficulty.MEDIUM
        }
    }

    private fun suggestCoverPreset(category: RecipeCategory, title: String): CoverPreset {
        return when {
            title.containsAny("红烧", "炖", "卤", "焖", "排骨", "牛腩", "五花肉") -> CoverPreset.BRAISED
            category == RecipeCategory.HOME_COOKING || category == RecipeCategory.QUICK_MEAL -> CoverPreset.TOMATO
            category == RecipeCategory.SOUP -> CoverPreset.BRAISED
            else -> CoverPreset.KITCHEN
        }
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it, ignoreCase = true) }

    private fun JSONObject.firstNonBlankString(vararg keys: String): String {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = opt(key)
            val str = when (value) {
                is String -> value.trim()
                is Number -> value.toString()
                is JSONArray -> (0 until value.length())
                    .mapNotNull { value.optString(it).trim().takeIf(String::isNotEmpty) }
                    .joinToString("\n")
                else -> ""
            }
            if (str.isNotBlank()) return str
        }
        return ""
    }

    private fun JSONObject.extractStringList(vararg keys: String): List<String> {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = opt(key)
            val list = when (value) {
                is JSONArray -> (0 until value.length()).mapNotNull { idx ->
                    val elem = value.opt(idx)
                    when (elem) {
                        is String -> cleanStepItem(elem)
                        is JSONObject -> {
                            val name = elem.firstNonBlankString("name", "item", "食材", "名称")
                            val amount = elem.firstNonBlankString("amount", "quantity", "用量", "数量")
                            listOf(name, amount).filter { it.isNotBlank() }.joinToString(" ")
                        }
                        else -> null
                    }?.takeIf { it.isNotBlank() }
                }
                is String -> value.lines()
                    .map { cleanStepItem(it) }
                    .filter { it.isNotBlank() }
                else -> emptyList()
            }
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    private val INGREDIENT_HEADERS = setOf(
        "食材", "食材清单", "所需食材", "准备食材", "用料", "原料", "配料", "配料表",
        "主料", "辅料", "调料", "食材与用量", "ingredients"
    )

    private val STEP_HEADERS = setOf(
        "步骤", "做法", "制作步骤", "烹饪步骤", "操作步骤", "详细步骤", "做法步骤", "流程",
        "制作方法", "steps", "instructions", "method", "directions"
    )

    private val TIP_HEADERS = setOf(
        "私房秘诀", "大厨秘诀", "烹饪秘诀", "秘诀", "小贴士", "贴士", "烹饪技巧", "关键技巧",
        "注意事项", "避坑指南", "心得", "tips", "notes"
    )

    private val STEP_PREFIX_REGEX = Regex(
        "^(?:第[一二三四五六七八九十\\d]+步|step\\s*\\d+|[(（]?\\d{1,2}[)）.、:]|[①②③④⑤⑥⑦⑧⑨⑩])\\s*[:：.\\-]?\\s*",
        RegexOption.IGNORE_CASE
    )

    private val INGREDIENT_HINT_REGEX = Regex(
        "\\d+\\s*(?:克|g|kg|千克|斤|两|毫升|ml|升|l|勺|汤匙|茶匙|匙|杯|碗|个|只|根|瓣|片|块|把|撮|条|颗|段|滴|适量|少许)|适量|少许",
        RegexOption.IGNORE_CASE
    )
}
