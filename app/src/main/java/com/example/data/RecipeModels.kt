package com.example.data

import androidx.annotation.DrawableRes
import com.example.R

enum class RecipeCategory(val label: String) {
    HOME_COOKING("家常小炒"),
    BAKING("烘焙面点"),
    SOUP("暖胃汤羹"),
    QUICK_MEAL("快手简餐"),
    SAUCE("秘制酱料"),
    DESSERT("甜品饮品"),
    OTHER("其他私房");

    companion object {
        fun fromRaw(raw: String): RecipeCategory =
            entries.firstOrNull { it.name == raw } ?: HOME_COOKING
    }
}

enum class RecipeDifficulty(val label: String) {
    EASY("新手友好"),
    MEDIUM("进阶火候"),
    CHEF("拿手大菜");

    companion object {
        fun fromRaw(raw: String): RecipeDifficulty =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class CoverPreset(val label: String, @DrawableRes val drawableRes: Int?) {
    NONE("纯色手账风", null),
    BRAISED("红烧炖肉", R.drawable.img_dish_braised_1797247506478),
    TOMATO("家常小炒", R.drawable.img_dish_tomato_1797247510367),
    KITCHEN("暖光餐桌", R.drawable.img_hero_kitchen_1797247504939);

    companion object {
        fun fromRaw(raw: String): CoverPreset =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class HeatControl(val label: String) {
    UNDERCOOKED("偏生 / 欠火"),
    JUST_RIGHT("火候刚好"),
    OVERCOOKED("略老 / 过火");

    companion object {
        fun fromRaw(raw: String): HeatControl =
            entries.firstOrNull { it.name == raw } ?: JUST_RIGHT
    }
}

enum class SeasoningBalance(val label: String) {
    TOO_BLAND("偏淡"),
    JUST_RIGHT("咸淡适中"),
    TOO_SALTY("偏咸"),
    TOO_SWEET("偏甜"),
    TOO_SPICY("偏辣");

    companion object {
        fun fromRaw(raw: String): SeasoningBalance =
            entries.firstOrNull { it.name == raw } ?: JUST_RIGHT
    }
}

data class Recipe(
    val id: String = "",
    val title: String = "",
    val category: String = RecipeCategory.HOME_COOKING.name,
    val difficulty: String = RecipeDifficulty.MEDIUM.name,
    val cookTimeMinutes: Long = 30L,
    val servings: Long = 2L,
    val summary: String = "",
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val keyTips: String = "",
    val favorite: Boolean = false,
    val cookCount: Long = 0L,
    val bestRating: Long = 0L,
    val latestRating: Long = 0L,
    val coverPreset: String = CoverPreset.NONE.name,
    val coverImageBase64: String? = null,
    val coverImagePath: String = "",
    val videoUrl: String = "",
    val localVideoPath: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    fun categoryEnum(): RecipeCategory = RecipeCategory.fromRaw(category)
    fun difficultyEnum(): RecipeDifficulty = RecipeDifficulty.fromRaw(difficulty)
    fun coverPresetEnum(): CoverPreset = CoverPreset.fromRaw(coverPreset)
    fun hasBoundVideo(): Boolean = videoUrl.isNotBlank() || localVideoPath.isNotBlank()
}

data class CookingLog(
    val id: String = "",
    val recipeId: String = "",
    val recipeTitle: String = "",
    val attemptNumber: Long = 1L,
    val rating: Long = 4L,
    val heatControl: String = HeatControl.JUST_RIGHT.name,
    val seasoningBalance: String = SeasoningBalance.JUST_RIGHT.name,
    val whatWorked: String = "",
    val nextAdjustment: String = "",
    val photoBase64: String? = null,
    val photoPath: String = "",
    val appliedToRecipe: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    fun heatControlEnum(): HeatControl = HeatControl.fromRaw(heatControl)
    fun seasoningBalanceEnum(): SeasoningBalance = SeasoningBalance.fromRaw(seasoningBalance)
}

data class RecipeDraft(
    val id: String? = null,
    val title: String,
    val category: RecipeCategory,
    val difficulty: RecipeDifficulty,
    val cookTimeMinutes: Int,
    val servings: Int,
    val summary: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val keyTips: String,
    val favorite: Boolean,
    val coverPreset: CoverPreset,
    val coverImageBase64: String?,
    val coverImagePath: String = "",
    val videoUrl: String = "",
    val localVideoPath: String = ""
)

data class CookingLogDraft(
    val recipe: Recipe,
    val rating: Int,
    val heatControl: HeatControl,
    val seasoningBalance: SeasoningBalance,
    val whatWorked: String,
    val nextAdjustment: String,
    val photoBase64: String?,
    val syncAdjustmentToRecipe: Boolean,
    val photoPath: String = ""
)
