package com.example.data

import java.util.LinkedHashMap
import java.util.UUID

data class ShoppingItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val amountLabel: String,
    val sourceDishes: String,
    val checked: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val displayText: String
        get() = if (amountLabel.isBlank()) name else "$name $amountLabel"
}

data class RecipeMealPlanSelection(
    val recipe: Recipe,
    val targetServings: Int
)

/**
 * Pure Kotlin engine that splits compound ingredient lines, scales by servings,
 * and smartly merges duplicate ingredients across multiple dishes into one shopping list.
 */
object ShoppingListEngine {

    private data class ParsedIngredient(
        val name: String,
        val quantity: Double?,
        val unit: String,
        val rawAmount: String
    )

    private val NAME_AND_AMOUNT_REGEX = Regex(
        "^(.+?)\\s+(\\d+(?:\\.\\d+)?)\\s*(克|g|kg|千克|斤|两|毫升|ml|升|l|大勺|小勺|汤匙|茶匙|勺|匙|杯|碗|个|只|根|瓣|片|块|把|撮|条|颗|段|滴|头|袋|盒|瓶|罐|张)(.*)$",
        RegexOption.IGNORE_CASE
    )

    private val QUALITATIVE_REGEX = Regex("^(.+?)\\s+(适量|少许|若干|几片|几根|少许即可)$")

    fun buildMergedItems(
        selections: List<RecipeMealPlanSelection>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ShoppingItem> {
        // Key by normalized ingredient name so identical ingredients merge cleanly
        class Accumulator(
            val displayName: String,
            val unitTotals: LinkedHashMap<String, Double> = LinkedHashMap(),
            val extraAmounts: LinkedHashSet<String> = LinkedHashSet(),
            val dishes: LinkedHashSet<String> = LinkedHashSet()
        )

        val merged = LinkedHashMap<String, Accumulator>()

        selections.forEach { selection ->
            val baseServings = selection.recipe.servings.toInt().coerceAtLeast(1)
            val multiplier = selection.targetServings.coerceIn(1, 50).toDouble() / baseServings.toDouble()

            selection.recipe.ingredients.forEach { rawLine ->
                val scaledLine = KitchenToolsEngine.scaleIngredientLine(rawLine, multiplier)
                splitCompoundLine(scaledLine).forEach { part ->
                    val parsed = parseSingleIngredient(part)
                    if (parsed.name.isBlank()) return@forEach
                    val normKey = normalizeIngredientKey(parsed.name)
                    val acc = merged.getOrPut(normKey) { Accumulator(displayName = parsed.name) }
                    acc.dishes.add(selection.recipe.title)

                    if (parsed.quantity != null && parsed.unit.isNotBlank()) {
                        val canonicalUnit = canonicalizeUnit(parsed.unit)
                        acc.unitTotals[canonicalUnit] =
                            (acc.unitTotals[canonicalUnit] ?: 0.0) + parsed.quantity
                    } else if (parsed.rawAmount.isNotBlank()) {
                        acc.extraAmounts.add(parsed.rawAmount)
                    }
                }
            }
        }

        return merged.values.mapIndexed { index, acc ->
            val amountParts = mutableListOf<String>()
            acc.unitTotals.forEach { (unit, total) ->
                amountParts.add("${KitchenToolsEngine.formatQuantity(total)}$unit")
            }
            acc.extraAmounts.forEach { extra ->
                if (extra != "适量" || amountParts.isEmpty()) {
                    amountParts.add(extra)
                }
            }
            ShoppingItem(
                id = UUID.randomUUID().toString(),
                name = acc.displayName,
                amountLabel = amountParts.joinToString(" + "),
                sourceDishes = acc.dishes.joinToString("、"),
                checked = false,
                createdAtMillis = nowMillis + index
            )
        }
    }

    fun formatForShare(items: List<ShoppingItem>): String {
        if (items.isEmpty()) return ""
        val pending = items.filterNot { it.checked }
        val done = items.filter { it.checked }
        return buildString {
            appendLine("🛒 私房味记 · 买菜采购清单")
            if (pending.isNotEmpty()) {
                appendLine()
                appendLine("待购买（${pending.size} 项）：")
                pending.forEach { item ->
                    val source = if (item.sourceDishes.isNotBlank()) "（${item.sourceDishes}）" else ""
                    appendLine("☐ ${item.displayText}$source")
                }
            }
            if (done.isNotEmpty()) {
                appendLine()
                appendLine("已买齐（${done.size} 项）：")
                done.forEach { item ->
                    appendLine("☑ ${item.displayText}")
                }
            }
        }.trim()
    }

    private fun splitCompoundLine(line: String): List<String> {
        return line
            .split(Regex("\\s*[·•;；]\\s*"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun parseSingleIngredient(raw: String): ParsedIngredient {
        val cleaned = raw.trim()
        val numMatch = NAME_AND_AMOUNT_REGEX.find(cleaned)
        if (numMatch != null) {
            val name = numMatch.groupValues[1].trim()
            val qty = numMatch.groupValues[2].toDoubleOrNull()
            val unit = numMatch.groupValues[3].trim()
            val tail = numMatch.groupValues[4].trim()
            val extraTail = if (tail.isNotBlank() && !tail.startsWith("（") && !tail.startsWith("(")) {
                " $tail"
            } else {
                ""
            }
            return ParsedIngredient(
                name = name,
                quantity = qty,
                unit = unit,
                rawAmount = "${numMatch.groupValues[2]}$unit$extraTail"
            )
        }

        val qualMatch = QUALITATIVE_REGEX.find(cleaned)
        if (qualMatch != null) {
            return ParsedIngredient(
                name = qualMatch.groupValues[1].trim(),
                quantity = null,
                unit = "",
                rawAmount = qualMatch.groupValues[2].trim()
            )
        }

        return ParsedIngredient(
            name = cleaned,
            quantity = null,
            unit = "",
            rawAmount = ""
        )
    }

    private fun normalizeIngredientKey(name: String): String {
        return name
            .replace(Regex("（.*?）|\\(.*?\\)"), "")
            .replace(" ", "")
            .lowercase()
    }

    private fun canonicalizeUnit(unit: String): String {
        return when (unit.lowercase()) {
            "克" -> "g"
            "毫升" -> "ml"
            "千克" -> "kg"
            else -> unit
        }
    }
}
