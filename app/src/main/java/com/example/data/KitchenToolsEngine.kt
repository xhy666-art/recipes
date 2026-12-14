package com.example.data

import kotlin.math.abs
import kotlin.math.roundToInt

enum class CookingIngredientDensity(
    val label: String,
    val gramsPerMl: Double
) {
    WATER("水 / 高汤 / 牛奶", 1.0),
    SOY_SAUCE("生抽 / 老抽 / 料酒", 1.15),
    COOKING_OIL("食用油", 0.92),
    SALT("细盐", 1.22),
    SUGAR("白砂糖", 0.85),
    FLOUR("中筋面粉", 0.53),
    HONEY("蜂蜜 / 蚝油", 1.40)
}

enum class KitchenUnit(
    val label: String,
    val shortSymbol: String,
    val isWeight: Boolean,
    val baseFactor: Double // grams if isWeight, ml if volume
) {
    GRAM("克", "g", true, 1.0),
    LIANG("两（中式）", "两", true, 50.0),
    OUNCE("盎司", "oz", true, 28.3495),
    MILLILITER("毫升", "ml", false, 1.0),
    TEASPOON("小勺（茶匙）", "小勺", false, 5.0),
    TABLESPOON("大勺（汤匙）", "大勺", false, 15.0),
    CUP("量杯", "杯", false, 240.0)
}

data class ConvertedUnitValue(
    val unit: KitchenUnit,
    val formattedValue: String
)

data class DetectedDuration(
    val label: String,
    val totalSeconds: Int
)

object KitchenToolsEngine {

    private val INGREDIENT_AMOUNT_REGEX = Regex(
        """(\d+(?:\.\d+)?)\s*(kg|g|ml|l|tbsp|tsp|cup|oz|千克|公斤|克|毫升|升|斤|两|大勺|小勺|汤匙|茶匙|勺|杯|个|颗|根|片|块|把|瓣|朵|段|只|条|张|盒|袋|碗)""",
        RegexOption.IGNORE_CASE
    )

    private val DURATION_HOUR_MIN_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(?:小时|钟头)\s*(?:(\d+)\s*(?:分钟|分))?""")
    private val DURATION_MIN_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(?:分钟|分)(?!钟|秒)""")
    private val DURATION_SEC_REGEX = Regex("""(\d+)\s*秒""")

    fun scaleIngredientLine(line: String, multiplier: Double): String {
        if (abs(multiplier - 1.0) < 0.001 || multiplier <= 0.0) return line
        return INGREDIENT_AMOUNT_REGEX.replace(line) { match ->
            val rawNum = match.groupValues[1].toDoubleOrNull() ?: return@replace match.value
            val unit = match.groupValues[2]
            val scaled = rawNum * multiplier
            "${formatQuantity(scaled)}$unit"
        }
    }

    fun convertUnit(
        amount: Double,
        fromUnit: KitchenUnit,
        density: CookingIngredientDensity
    ): List<ConvertedUnitValue> {
        if (amount <= 0.0) {
            return KitchenUnit.entries.map { ConvertedUnitValue(it, "0") }
        }
        val grams = if (fromUnit.isWeight) {
            amount * fromUnit.baseFactor
        } else {
            val ml = amount * fromUnit.baseFactor
            ml * density.gramsPerMl
        }
        val ml = grams / density.gramsPerMl

        return KitchenUnit.entries.map { target ->
            val value = if (target.isWeight) {
                grams / target.baseFactor
            } else {
                ml / target.baseFactor
            }
            ConvertedUnitValue(
                unit = target,
                formattedValue = formatQuantity(value)
            )
        }
    }

    fun extractStepTimers(stepText: String): List<DetectedDuration> {
        val found = linkedMapOf<Int, DetectedDuration>()

        if (stepText.contains("半小时")) {
            found[1800] = DetectedDuration("30 分钟", 1800)
        }

        DURATION_HOUR_MIN_REGEX.findAll(stepText).forEach { m ->
            val hours = m.groupValues[1].toDoubleOrNull() ?: return@forEach
            val extraMins = m.groupValues[2].toIntOrNull() ?: 0
            val totalSec = ((hours * 3600.0) + (extraMins * 60)).roundToInt().coerceIn(1, 24 * 3600)
            found.putIfAbsent(totalSec, DetectedDuration(formatDurationLabel(totalSec), totalSec))
        }

        DURATION_MIN_REGEX.findAll(stepText).forEach { m ->
            val mins = m.groupValues[1].toDoubleOrNull() ?: return@forEach
            val totalSec = (mins * 60.0).roundToInt().coerceIn(1, 24 * 3600)
            found.putIfAbsent(totalSec, DetectedDuration(formatDurationLabel(totalSec), totalSec))
        }

        DURATION_SEC_REGEX.findAll(stepText).forEach { m ->
            val secs = m.groupValues[1].toIntOrNull() ?: return@forEach
            if (secs in 5..3600) {
                found.putIfAbsent(secs, DetectedDuration("${secs} 秒", secs))
            }
        }

        return found.values.take(3)
    }

    fun formatDurationLabel(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}小时${mins}分"
            hours > 0 -> "${hours}小时"
            mins > 0 && secs > 0 -> "${mins}分${secs}秒"
            mins > 0 -> "${mins}分钟"
            else -> "${secs}秒"
        }
    }

    fun formatCountdownClock(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    fun formatQuantity(value: Double): String {
        if (value <= 0.0) return "0"
        val roundedTwo = (value * 100.0).roundToInt() / 100.0
        val roundedOne = (value * 10.0).roundToInt() / 10.0
        return when {
            abs(roundedOne - roundedOne.roundToInt()) < 0.001 -> roundedOne.roundToInt().toString()
            roundedOne >= 10.0 -> String.format("%.1f", roundedOne)
            abs(roundedTwo - roundedOne) < 0.01 -> String.format("%.1f", roundedOne)
            else -> String.format("%.2f", roundedTwo).trimEnd('0').trimEnd('.')
        }
    }
}
