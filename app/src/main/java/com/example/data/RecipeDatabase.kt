package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val difficulty: String,
    val cookTimeMinutes: Long,
    val servings: Long,
    val summary: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val keyTips: String,
    val favorite: Boolean,
    val cookCount: Long,
    val bestRating: Long,
    val latestRating: Long,
    val coverPreset: String,
    val coverImageBase64: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): Recipe = Recipe(
        id = id,
        title = title,
        category = category,
        difficulty = difficulty,
        cookTimeMinutes = cookTimeMinutes,
        servings = servings,
        summary = summary,
        ingredients = ingredients,
        steps = steps,
        keyTips = keyTips,
        favorite = favorite,
        cookCount = cookCount,
        bestRating = bestRating,
        latestRating = latestRating,
        coverPreset = coverPreset,
        coverImageBase64 = coverImageBase64,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(
    tableName = "cooking_logs",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("recipeId")]
)
data class CookingLogEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val recipeTitle: String,
    val attemptNumber: Long,
    val rating: Long,
    val heatControl: String,
    val seasoningBalance: String,
    val whatWorked: String,
    val nextAdjustment: String,
    val photoBase64: String?,
    val appliedToRecipe: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): CookingLog = CookingLog(
        id = id,
        recipeId = recipeId,
        recipeTitle = recipeTitle,
        attemptNumber = attemptNumber,
        rating = rating,
        heatControl = heatControl,
        seasoningBalance = seasoningBalance,
        whatWorked = whatWorked,
        nextAdjustment = nextAdjustment,
        photoBase64 = photoBase64,
        appliedToRecipe = appliedToRecipe,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

class StringListConverters {
    @TypeConverter
    fun fromList(list: List<String>): String {
        val json = JSONArray()
        list.forEach { json.put(it) }
        return json.toString()
    }

    @TypeConverter
    fun toList(serialized: String): List<String> {
        if (serialized.isBlank()) return emptyList()
        return try {
            val json = JSONArray(serialized)
            List(json.length()) { index -> json.optString(index, "") }
                .filter { it.isNotEmpty() }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY updatedAtMillis DESC")
    fun observeRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM cooking_logs ORDER BY createdAtMillis DESC")
    fun observeCookingLogs(): Flow<List<CookingLogEntity>>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    suspend fun getRecipeById(id: String): RecipeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(recipe: RecipeEntity)

    @Query("UPDATE recipes SET favorite = :favorite, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateFavorite(id: String, favorite: Boolean, updatedAt: Long)

    @Query(
        "UPDATE recipes SET cookCount = :cookCount, bestRating = :bestRating, " +
            "latestRating = :latestRating, keyTips = :keyTips, updatedAtMillis = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun updateStatsAndTips(
        id: String,
        cookCount: Long,
        bestRating: Long,
        latestRating: Long,
        keyTips: String,
        updatedAt: Long
    )

    @Query("UPDATE recipes SET keyTips = :keyTips, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateKeyTips(id: String, keyTips: String, updatedAt: Long)

    @Query("UPDATE cooking_logs SET recipeTitle = :recipeTitle, updatedAtMillis = :updatedAt WHERE recipeId = :recipeId")
    suspend fun updateLogRecipeTitle(recipeId: String, recipeTitle: String, updatedAt: Long)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteRecipeById(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCookingLog(log: CookingLogEntity)

    @Query("UPDATE cooking_logs SET appliedToRecipe = 1, updatedAtMillis = :updatedAt WHERE id = :logId")
    suspend fun markLogApplied(logId: String, updatedAt: Long)

    @Query("DELETE FROM cooking_logs WHERE id = :logId")
    suspend fun deleteCookingLogById(logId: String)
}

@Database(
    entities = [RecipeEntity::class, CookingLogEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(StringListConverters::class)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        @Volatile
        private var INSTANCE: RecipeDatabase? = null

        fun getInstance(context: Context): RecipeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RecipeDatabase::class.java,
                    "sifang_weiji_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
