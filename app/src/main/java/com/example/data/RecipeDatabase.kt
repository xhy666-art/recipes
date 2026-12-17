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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    val coverImagePath: String = "",
    val videoUrl: String = "",
    val localVideoPath: String = "",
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
        coverImagePath = coverImagePath,
        videoUrl = videoUrl,
        localVideoPath = localVideoPath,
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
    val photoPath: String = "",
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
        photoPath = photoPath,
        appliedToRecipe = appliedToRecipe,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "shopping_items")
data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val amountLabel: String,
    val sourceDishes: String,
    val checked: Boolean,
    val createdAtMillis: Long
) {
    fun toDomain(): ShoppingItem = ShoppingItem(
        id = id,
        name = name,
        amountLabel = amountLabel,
        sourceDishes = sourceDishes,
        checked = checked,
        createdAtMillis = createdAtMillis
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

    @Query(
        "UPDATE recipes SET videoUrl = :videoUrl, localVideoPath = :localVideoPath, " +
            "updatedAtMillis = :updatedAt WHERE id = :id"
    )
    suspend fun updateRecipeVideo(
        id: String,
        videoUrl: String,
        localVideoPath: String,
        updatedAt: Long
    )

    @Query(
        "UPDATE recipes SET coverImagePath = :coverImagePath, coverImageBase64 = NULL, " +
            "updatedAtMillis = :updatedAt WHERE id = :id"
    )
    suspend fun updateRecipeCoverImage(
        id: String,
        coverImagePath: String,
        updatedAt: Long
    )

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

    @Query("SELECT * FROM cooking_logs WHERE id = :logId LIMIT 1")
    suspend fun getCookingLogById(logId: String): CookingLogEntity?

    @Query("SELECT * FROM cooking_logs WHERE recipeId = :recipeId")
    suspend fun getCookingLogsByRecipeId(recipeId: String): List<CookingLogEntity>

    @Query("SELECT * FROM recipes WHERE coverImageBase64 IS NOT NULL AND coverImageBase64 != ''")
    suspend fun getRecipesWithLegacyBase64(): List<RecipeEntity>

    @Query("UPDATE recipes SET coverImagePath = :path, coverImageBase64 = NULL WHERE id = :id")
    suspend fun migrateRecipeImageToFile(id: String, path: String)

    @Query("SELECT * FROM cooking_logs WHERE photoBase64 IS NOT NULL AND photoBase64 != ''")
    suspend fun getLogsWithLegacyBase64(): List<CookingLogEntity>

    @Query("UPDATE cooking_logs SET photoPath = :path, photoBase64 = NULL WHERE id = :id")
    suspend fun migrateLogPhotoToFile(id: String, path: String)

    @Query("SELECT * FROM shopping_items ORDER BY checked ASC, createdAtMillis ASC")
    fun observeShoppingItems(): Flow<List<ShoppingItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItem(item: ShoppingItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItems(items: List<ShoppingItemEntity>)

    @Query("UPDATE shopping_items SET checked = :checked WHERE id = :id")
    suspend fun updateShoppingItemChecked(id: String, checked: Boolean)

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteShoppingItemById(id: String)

    @Query("DELETE FROM shopping_items WHERE checked = 1")
    suspend fun deleteCheckedShoppingItems()

    @Query("DELETE FROM shopping_items")
    suspend fun deleteAllShoppingItems()
}

@Database(
    entities = [RecipeEntity::class, CookingLogEntity::class, ShoppingItemEntity::class],
    version = 4,
    exportSchema = false
)
@TypeConverters(StringListConverters::class)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shopping_items` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `amountLabel` TEXT NOT NULL,
                        `sourceDishes` TEXT NOT NULL,
                        `checked` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `videoUrl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `localVideoPath` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `coverImagePath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cooking_logs` ADD COLUMN `photoPath` TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: RecipeDatabase? = null

        fun getInstance(context: Context): RecipeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RecipeDatabase::class.java,
                    "sifang_weiji_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
