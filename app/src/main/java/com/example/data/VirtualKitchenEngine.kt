package com.example.data

import android.content.Context
import kotlin.math.max

enum class KitchenAppliance(
    val label: String,
    val shortLabel: String
) {
    ELECTRIC_POT("电煮锅 / 宿舍小电锅", "电煮锅"),
    RICE_COOKER("电饭煲", "电饭煲"),
    INDUCTION("单灶电磁炉", "电磁炉"),
    SKILLET("平底不粘锅", "平底锅"),
    AIR_FRYER("空气炸锅", "空气炸锅"),
    MICROWAVE("微波炉", "微波炉"),
    STEAMER("蒸锅 / 蒸架", "蒸锅"),
    OVEN("家用烤箱", "烤箱"),
    GAS_STOVE("燃气明火灶", "燃气灶");

    companion object {
        val DEFAULT_LIMITED_SET: Set<KitchenAppliance> = setOf(
            ELECTRIC_POT,
            RICE_COOKER,
            SKILLET
        )
    }
}

data class ApplianceSubstitution(
    val requiredDevice: String,
    val substituteTitle: String,
    val guide: String
)

data class EquipmentFitReport(
    val directMatch: Boolean,
    val substitutions: List<ApplianceSubstitution>
)

enum class SimHeatLevel(
    val label: String,
    val targetTempC: Int
) {
    OFF("关火", 26),
    LOW("小火", 98),
    MEDIUM("中火", 155),
    HIGH("大火", 210)
}

enum class SimActionKind(val label: String) {
    PREP("备料 / 腌制"),
    STIR_FRY("翻炒 / 煎炒"),
    SIMMER("焖煮 / 炖煮"),
    STEAM_BAKE("蒸制 / 烤制"),
    REDUCE("收汁 / 出锅")
}

data class VirtualStepSpec(
    val stepIndex: Int,
    val instruction: String,
    val recommendedHeat: SimHeatLevel,
    val actionKind: SimActionKind,
    val suggestedMinutes: Int,
    val stepIngredients: List<String>,
    val equipmentNote: String?
)

object KitchenEquipmentPrefs {
    private const val PREF_NAME = "sifang_kitchen_equipment"
    private const val KEY_OWNED = "owned_appliances"

    fun load(context: Context): Set<KitchenAppliance> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getStringSet(KEY_OWNED, null) ?: return KitchenAppliance.DEFAULT_LIMITED_SET
        val parsed = saved.mapNotNull { raw ->
            KitchenAppliance.entries.firstOrNull { it.name == raw }
        }.toSet()
        return parsed.ifEmpty { KitchenAppliance.DEFAULT_LIMITED_SET }
    }

    fun save(context: Context, owned: Set<KitchenAppliance>) {
        val safe = owned.ifEmpty { setOf(KitchenAppliance.ELECTRIC_POT) }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_OWNED, safe.map { it.name }.toSet())
            .apply()
    }
}

/**
 * Pure Kotlin virtual kitchen engine:
 * 1) Detects appliance gaps for limited kitchens (dorm/rental) and suggests practical substitutions.
 * 2) Converts any recipe into interactive step-by-step virtual stove training stages.
 */
object VirtualKitchenEngine {

    fun analyzeEquipmentFit(
        recipe: Recipe,
        owned: Set<KitchenAppliance>
    ): EquipmentFitReport {
        val fullText = buildString {
            append(recipe.title).append(' ')
            append(recipe.summary).append(' ')
            append(recipe.steps.joinToString(" ")).append(' ')
            append(recipe.keyTips)
        }

        val subs = mutableListOf<ApplianceSubstitution>()

        // 1. Oven need
        if (fullText.containsAny("烤箱", "预热", "烘烤", "烤盘", "上下火") &&
            KitchenAppliance.OVEN !in owned
        ) {
            val (title, guide) = when {
                KitchenAppliance.AIR_FRYER in owned ->
                    "空气炸锅平替烤箱" to "温度比原菜谱降 15~20℃，时间缩短约 25%，中途拉篮翻面一次更均匀。"
                KitchenAppliance.MICROWAVE in owned ->
                    "微波炉平替（适合熟化）" to "使用中高火分次叮 2~3 分钟，覆盖耐热保鲜膜扎孔防干。"
                KitchenAppliance.RICE_COOKER in owned ->
                    "电饭煲平替烘焙/焗烤" to "内胆刷薄油，按「煮饭/蛋糕」键焖熟，跳保温后再焖 10 分钟。"
                else ->
                    "平底锅/小电锅盖盖干烙" to "全程最小火、铺油纸加盖慢烙，注意每隔 2 分钟翻面防焦底。"
            }
            subs.add(ApplianceSubstitution("烤箱", title, guide))
        }

        // 2. Steamer need
        if (fullText.containsAny("上锅蒸", "清蒸", "蒸锅", "蒸制", "隔水蒸", "蒸鱼", "蒸虾", "蒸蛋") &&
            KitchenAppliance.STEAMER !in owned
        ) {
            val (title, guide) = when {
                KitchenAppliance.RICE_COOKER in owned ->
                    "电饭煲隔水蒸" to "锅底加两指深热水，放蒸屉或倒扣小碗架起盘子，按煮饭键计好时间。"
                KitchenAppliance.ELECTRIC_POT in owned || KitchenAppliance.SKILLET in owned ->
                    "平底锅/电煮锅架筷子蒸" to "锅底加水，横放两双耐热木筷架起菜盘，水开后盖锅盖中火蒸熟。"
                KitchenAppliance.MICROWAVE in owned ->
                    "微波炉加盖高火蒸" to "盘底加 1 勺水并盖上微波炉专用盖，高火 3~5 分钟即可熟透。"
                else ->
                    "大锅加碗隔水蒸" to "利用现有锅具加水放耐热垫碗，保持锅内蒸汽循环即可。"
            }
            subs.add(ApplianceSubstitution("蒸锅", title, guide))
        }

        // 3. Long stew / clay pot / gas stove simmering need
        if (fullText.containsAny("砂锅", "慢炖", "煲汤", "炖煮", "小火焖") &&
            KitchenAppliance.GAS_STOVE !in owned
        ) {
            val (title, guide) = when {
                KitchenAppliance.RICE_COOKER in owned ->
                    "电饭煲一键炖煮（超省心）" to "炒香后全部转入电饭煲加足热水，选「煲汤/煮饭」模式，不怕糊底也不用盯火。"
                KitchenAppliance.ELECTRIC_POT in owned ->
                    "电煮锅小火档慢焖" to "水量比明火菜谱多加半碗，拨到低功率/小火档，每隔 10 分钟轻搅锅底。"
                KitchenAppliance.INDUCTION in owned ->
                    "电磁炉 300~500W 恒温炖" to "先 1200W 烧开后立刻降到 300~500W 保持微沸，防止局部糊底。"
                else ->
                    "现有锅具加盖微火焖" to "保持锅内有足够汤汁并勤翻动，避免干烧。"
            }
            subs.add(ApplianceSubstitution("燃气/砂锅慢炖", title, guide))
        }

        // 4. High-heat wok stir-fry or deep-fry need
        if (fullText.containsAny("猛火", "宽油", "油炸", "复炸", "热锅宽油", "爆炒") &&
            KitchenAppliance.GAS_STOVE !in owned
        ) {
            val (title, guide) = when {
                KitchenAppliance.AIR_FRYER in owned && fullText.containsAny("油炸", "复炸", "炸至") ->
                    "空气炸锅少油免炸" to "食材表面喷或刷一层薄油，185℃ 烤 12~15 分钟即可达到酥脆口感。"
                KitchenAppliance.SKILLET in owned || KitchenAppliance.INDUCTION in owned ->
                    "平底锅/电磁炉少油半煎炒" to "分两批下锅防止锅温骤降出水，先充分预热锅体再下食材翻炒。"
                KitchenAppliance.ELECTRIC_POT in owned ->
                    "电煮锅分批少油煎炒" to "小电锅功率有限，蔬菜和肉类分开炒熟再合锅调味，口感更脆嫩不出水。"
                else ->
                    "中火分批快炒" to "减少单次下锅量，保证锅温稳定。"
            }
            subs.add(ApplianceSubstitution("猛火炒锅/油炸", title, guide))
        }

        return EquipmentFitReport(
            directMatch = subs.isEmpty(),
            substitutions = subs
        )
    }

    fun buildSimulationPlan(
        recipe: Recipe,
        owned: Set<KitchenAppliance>
    ): List<VirtualStepSpec> {
        val rawSteps = recipe.steps.ifEmpty {
            listOf(
                "准备好所有食材并清洗切配，调好料汁备用。",
                "热锅下油，依次下入主料与调料翻炒/烹煮至熟透入味。",
                "尝味微调咸淡，收汁装盘出锅。"
            )
        }
        val fitReport = analyzeEquipmentFit(recipe, owned)

        // Distribute ingredients across steps by keyword match, falling back evenly
        val usedIngredientIndices = mutableSetOf<Int>()
        val perStepIngredients = MutableList(rawSteps.size) { mutableListOf<String>() }

        rawSteps.forEachIndexed { stepIdx, stepText ->
            recipe.ingredients.forEachIndexed { ingIdx, ing ->
                if (ingIdx in usedIngredientIndices) return@forEachIndexed
                val coreName = ing.split(" ", "　", "：", ":")
                    .firstOrNull()
                    ?.replace(Regex("（.*?）|\\(.*?\\)"), "")
                    ?.trim()
                    .orEmpty()
                if (coreName.length >= 2 && stepText.contains(coreName)) {
                    perStepIngredients[stepIdx].add(ing)
                    usedIngredientIndices.add(ingIdx)
                }
            }
        }

        // Put remaining unmatched ingredients into early steps so user can still practice adding them
        val remainingIngredients = recipe.ingredients.filterIndexed { idx, _ -> idx !in usedIngredientIndices }
        if (remainingIngredients.isNotEmpty()) {
            val targetStep = if (rawSteps.size > 1) 1 else 0
            perStepIngredients[targetStep].addAll(remainingIngredients.take(4))
        }

        return rawSteps.mapIndexed { index, stepText ->
            val heat = inferHeatLevel(stepText, index, rawSteps.size)
            val action = inferActionKind(stepText, index, rawSteps.size)
            val detectedSec = KitchenToolsEngine.extractStepTimers(stepText).firstOrNull()?.totalSeconds
            val suggestedMins = when {
                detectedSec != null -> max(1, (detectedSec + 30) / 60)
                action == SimActionKind.SIMMER -> 15
                action == SimActionKind.STEAM_BAKE -> 10
                action == SimActionKind.REDUCE -> 3
                action == SimActionKind.PREP -> 2
                else -> 4
            }

            val stepSubNote = fitReport.substitutions.firstOrNull { sub ->
                when (sub.requiredDevice) {
                    "烤箱" -> stepText.containsAny("烤", "预热", "上下火")
                    "蒸锅" -> stepText.containsAny("蒸")
                    "燃气/砂锅慢炖" -> stepText.containsAny("炖", "焖", "煲", "砂锅")
                    else -> stepText.containsAny("炸", "爆炒", "宽油", "猛火")
                }
            }?.let { "${it.substituteTitle}：${it.guide}" }

            VirtualStepSpec(
                stepIndex = index,
                instruction = stepText,
                recommendedHeat = heat,
                actionKind = action,
                suggestedMinutes = suggestedMins,
                stepIngredients = perStepIngredients[index].take(4),
                equipmentNote = stepSubNote
            )
        }
    }

    private fun inferHeatLevel(stepText: String, index: Int, totalSteps: Int): SimHeatLevel {
        return when {
            stepText.containsAny("关火", "熄火", "切", "洗", "浸泡", "腌制", "打散", "调成", "备用") &&
                !stepText.containsAny("下锅", "煎", "炒", "煮", "炖", "蒸", "烤", "炸", "收汁") -> SimHeatLevel.OFF
            stepText.containsAny("小火", "微火", "慢炖", "慢焖", "小火熬", "煲") -> SimHeatLevel.LOW
            stepText.containsAny("大火", "猛火", "沸水", "烧开", "收汁", "爆炒", "高火", "油炸") -> SimHeatLevel.HIGH
            stepText.containsAny("中火", "中小火", "煎", "炒", "蒸", "烤", "煮") -> SimHeatLevel.MEDIUM
            index == 0 -> SimHeatLevel.OFF
            index == totalSteps - 1 -> SimHeatLevel.HIGH
            else -> SimHeatLevel.MEDIUM
        }
    }

    private fun inferActionKind(stepText: String, index: Int, totalSteps: Int): SimActionKind {
        return when {
            stepText.containsAny("收汁", "出锅", "装盘", "撒葱花", "淋热油") -> SimActionKind.REDUCE
            stepText.containsAny("炖", "焖", "煲", "煮沸", "焯水", "煮熟") -> SimActionKind.SIMMER
            stepText.containsAny("蒸", "烤", "空气炸锅", "微波") -> SimActionKind.STEAM_BAKE
            stepText.containsAny("炒", "煎", "爆香", "翻炒", "炸", "滑散") -> SimActionKind.STIR_FRY
            index == 0 && !stepText.containsAny("下锅", "热锅") -> SimActionKind.PREP
            index == totalSteps - 1 -> SimActionKind.REDUCE
            else -> SimActionKind.STIR_FRY
        }
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it, ignoreCase = true) }
}
