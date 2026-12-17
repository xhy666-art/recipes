package com.example.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import kotlin.math.max

class RecipeRepository(
    private val db: RecipeDatabase,
    appContext: Context? = null
) {

    private val applicationContext: Context? = appContext?.applicationContext
    private val dao: RecipeDao = db.recipeDao()

    fun observeRecipes(): Flow<List<Recipe>> =
        dao.observeRecipes().map { entities -> entities.map { it.toDomain() } }

    fun observeCookingLogs(): Flow<List<CookingLog>> =
        dao.observeCookingLogs().map { entities -> entities.map { it.toDomain() } }

    fun observeShoppingItems(): Flow<List<ShoppingItem>> =
        dao.observeShoppingItems().map { entities -> entities.map { it.toDomain() } }

    suspend fun saveRecipe(draft: RecipeDraft): Result<String> {
        return try {
            val cleanTitle = draft.title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "请输入菜谱名称" }
            val cleanSummary = draft.summary.trim().take(300)
            val cleanTips = draft.keyTips.trim().take(500)
            val cleanIngredients = draft.ingredients
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(50)
            val cleanSteps = draft.steps
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(40)
            val clampedMinutes = draft.cookTimeMinutes.coerceIn(1, 1440).toLong()
            val clampedServings = draft.servings.coerceIn(1, 50).toLong()
            val cleanImagePath = draft.coverImagePath.trim().take(260)
            val cleanImage = if (cleanImagePath.isNotEmpty()) {
                null
            } else {
                draft.coverImageBase64?.takeIf { it.isNotBlank() && it.length <= 90_000 }
            }
            val cleanVideoUrl = RecipeVideoHelper.extractVideoUrl(draft.videoUrl)
            val cleanLocalVideoPath = draft.localVideoPath.trim().take(500)
            val now = System.currentTimeMillis()

            val existingId = draft.id
            var obsoleteVideoPath: String? = null
            var obsoleteImagePath: String? = null
            val savedId = db.withTransaction {
                if (existingId.isNullOrBlank()) {
                    val newId = UUID.randomUUID().toString()
                    dao.upsertRecipe(
                        RecipeEntity(
                            id = newId,
                            title = cleanTitle,
                            category = draft.category.name,
                            difficulty = draft.difficulty.name,
                            cookTimeMinutes = clampedMinutes,
                            servings = clampedServings,
                            summary = cleanSummary,
                            ingredients = cleanIngredients,
                            steps = cleanSteps,
                            keyTips = cleanTips,
                            favorite = draft.favorite,
                            cookCount = 0L,
                            bestRating = 0L,
                            latestRating = 0L,
                            coverPreset = draft.coverPreset.name,
                            coverImageBase64 = cleanImage,
                            coverImagePath = cleanImagePath,
                            videoUrl = cleanVideoUrl,
                            localVideoPath = cleanLocalVideoPath,
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                    )
                    newId
                } else {
                    val existing = dao.getRecipeById(existingId)
                    if (existing != null &&
                        existing.localVideoPath.isNotBlank() &&
                        existing.localVideoPath != cleanLocalVideoPath
                    ) {
                        obsoleteVideoPath = existing.localVideoPath
                    }
                    if (existing != null &&
                        existing.coverImagePath.isNotBlank() &&
                        existing.coverImagePath != cleanImagePath
                    ) {
                        obsoleteImagePath = existing.coverImagePath
                    }
                    dao.upsertRecipe(
                        RecipeEntity(
                            id = existingId,
                            title = cleanTitle,
                            category = draft.category.name,
                            difficulty = draft.difficulty.name,
                            cookTimeMinutes = clampedMinutes,
                            servings = clampedServings,
                            summary = cleanSummary,
                            ingredients = cleanIngredients,
                            steps = cleanSteps,
                            keyTips = cleanTips,
                            favorite = draft.favorite,
                            cookCount = existing?.cookCount ?: 0L,
                            bestRating = existing?.bestRating ?: 0L,
                            latestRating = existing?.latestRating ?: 0L,
                            coverPreset = draft.coverPreset.name,
                            coverImageBase64 = cleanImage,
                            coverImagePath = cleanImagePath,
                            videoUrl = cleanVideoUrl,
                            localVideoPath = cleanLocalVideoPath,
                            createdAtMillis = existing?.createdAtMillis ?: now,
                            updatedAtMillis = now
                        )
                    )
                    if (existing != null && existing.title != cleanTitle) {
                        dao.updateLogRecipeTitle(existingId, cleanTitle, now)
                    }
                    existingId
                }
            }
            if (obsoleteVideoPath != null) {
                RecipeVideoHelper.deleteManagedLocalVideo(obsoleteVideoPath)
            }
            if (obsoleteImagePath != null && applicationContext != null) {
                ImageCodec.deleteManagedImage(applicationContext, obsoleteImagePath)
            }
            Result.success(savedId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateRecipeVideo(
        recipeId: String,
        videoUrl: String? = null,
        localVideoPath: String? = null
    ): Result<Unit> {
        return try {
            require(recipeId.isNotBlank()) { "菜谱编号无效" }
            val existing = dao.getRecipeById(recipeId) ?: error("未找到对应菜谱")
            val nextUrl = if (videoUrl != null) {
                RecipeVideoHelper.extractVideoUrl(videoUrl)
            } else {
                existing.videoUrl
            }
            val nextLocalPath = localVideoPath?.trim()?.take(500) ?: existing.localVideoPath
            dao.updateRecipeVideo(
                id = recipeId,
                videoUrl = nextUrl,
                localVideoPath = nextLocalPath,
                updatedAt = System.currentTimeMillis()
            )
            if (existing.localVideoPath.isNotBlank() && existing.localVideoPath != nextLocalPath) {
                RecipeVideoHelper.deleteManagedLocalVideo(existing.localVideoPath)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateRecipeCoverImage(
        recipeId: String,
        coverImagePath: String
    ): Result<Unit> {
        return try {
            require(recipeId.isNotBlank()) { "菜谱编号无效" }
            val cleanPath = coverImagePath.trim().take(260)
            val existing = dao.getRecipeById(recipeId) ?: error("未找到对应菜谱")
            dao.updateRecipeCoverImage(
                id = recipeId,
                coverImagePath = cleanPath,
                updatedAt = System.currentTimeMillis()
            )
            if (existing.coverImagePath.isNotBlank() &&
                existing.coverImagePath != cleanPath &&
                applicationContext != null
            ) {
                ImageCodec.deleteManagedImage(applicationContext, existing.coverImagePath)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(recipeId: String, favorite: Boolean): Result<Unit> {
        return try {
            require(recipeId.isNotBlank()) { "菜谱编号无效" }
            dao.updateFavorite(recipeId, favorite, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteRecipeAndLogs(recipeId: String): Result<Unit> {
        return try {
            require(recipeId.isNotBlank()) { "菜谱编号无效" }
            val existing = dao.getRecipeById(recipeId)
            val linkedLogs = dao.getCookingLogsByRecipeId(recipeId)
            // ForeignKey.CASCADE removes linked cooking_logs automatically
            dao.deleteRecipeById(recipeId)
            RecipeVideoHelper.deleteManagedLocalVideo(existing?.localVideoPath)
            applicationContext?.let { ctx ->
                ImageCodec.deleteManagedImage(ctx, existing?.coverImagePath)
                linkedLogs.forEach { log ->
                    ImageCodec.deleteManagedImage(ctx, log.photoPath)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addCookingLog(draft: CookingLogDraft): Result<Unit> {
        return try {
            val recipe = draft.recipe
            require(recipe.id.isNotBlank()) { "请先选择一道菜谱" }

            val cleanWhatWorked = draft.whatWorked.trim().take(400)
            val cleanNextAdjustment = draft.nextAdjustment.trim().take(400)
            val clampedRating = draft.rating.coerceIn(1, 5).toLong()
            val nextAttempt = (recipe.cookCount + 1L).coerceIn(1L, 10_000L)
            val newBestRating = max(recipe.bestRating, clampedRating).coerceIn(1L, 5L)
            val shouldPromoteTip = draft.syncAdjustmentToRecipe && cleanNextAdjustment.isNotEmpty()
            val cleanPhotoPath = draft.photoPath.trim().take(260)
            val cleanPhoto = if (cleanPhotoPath.isNotEmpty()) {
                null
            } else {
                draft.photoBase64?.takeIf { it.isNotBlank() && it.length <= 90_000 }
            }
            val updatedTips = if (shouldPromoteTip) {
                mergeGoldenTip(recipe.keyTips, cleanNextAdjustment)
            } else {
                recipe.keyTips
            }
            val now = System.currentTimeMillis()

            db.withTransaction {
                dao.insertCookingLog(
                    CookingLogEntity(
                        id = UUID.randomUUID().toString(),
                        recipeId = recipe.id,
                        recipeTitle = recipe.title.trim().take(80),
                        attemptNumber = nextAttempt,
                        rating = clampedRating,
                        heatControl = draft.heatControl.name,
                        seasoningBalance = draft.seasoningBalance.name,
                        whatWorked = cleanWhatWorked,
                        nextAdjustment = cleanNextAdjustment,
                        photoBase64 = cleanPhoto,
                        photoPath = cleanPhotoPath,
                        appliedToRecipe = shouldPromoteTip,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                dao.updateStatsAndTips(
                    id = recipe.id,
                    cookCount = nextAttempt,
                    bestRating = newBestRating,
                    latestRating = clampedRating,
                    keyTips = updatedTips,
                    updatedAt = now
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun promoteAdjustmentToRecipe(log: CookingLog, recipe: Recipe): Result<Unit> {
        return try {
            val tip = log.nextAdjustment.trim()
            require(tip.isNotEmpty()) { "该复盘没有填写改进建议" }
            val mergedTips = mergeGoldenTip(recipe.keyTips, tip)
            val now = System.currentTimeMillis()

            db.withTransaction {
                dao.updateKeyTips(recipe.id, mergedTips, now)
                dao.markLogApplied(log.id, now)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCookingLog(logId: String): Result<Unit> {
        return try {
            require(logId.isNotBlank()) { "复盘记录编号无效" }
            val existing = dao.getCookingLogById(logId)
            dao.deleteCookingLogById(logId)
            applicationContext?.let { ctx ->
                ImageCodec.deleteManagedImage(ctx, existing?.photoPath)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun migrateLegacyBase64ImagesToFiles(context: Context): Int {
        var migratedCount = 0
        runCatching {
            val recipes = dao.getRecipesWithLegacyBase64()
            recipes.forEach { entity ->
                val targetPath = if (entity.coverImagePath.isNotBlank()) {
                    entity.coverImagePath
                } else {
                    ImageCodec.migrateBase64ToWebpFile(context, entity.coverImageBase64)
                }
                if (!targetPath.isNullOrBlank()) {
                    dao.migrateRecipeImageToFile(entity.id, targetPath)
                    migratedCount++
                }
            }

            val logs = dao.getLogsWithLegacyBase64()
            logs.forEach { entity ->
                val targetPath = if (entity.photoPath.isNotBlank()) {
                    entity.photoPath
                } else {
                    ImageCodec.migrateBase64ToWebpFile(context, entity.photoBase64)
                }
                if (!targetPath.isNullOrBlank()) {
                    dao.migrateLogPhotoToFile(entity.id, targetPath)
                    migratedCount++
                }
            }
        }
        return migratedCount
    }

    suspend fun importStarterTemplates(): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            val braisedId = UUID.randomUUID().toString()
            val tomatoId = UUID.randomUUID().toString()

            db.withTransaction {
                dao.upsertRecipe(
                    RecipeEntity(
                        id = braisedId,
                        title = "秘制焦糖红烧肉",
                        category = RecipeCategory.HOME_COOKING.name,
                        difficulty = RecipeDifficulty.CHEF.name,
                        cookTimeMinutes = 55L,
                        servings = 3L,
                        summary = "慢炖软糯、琥珀挂汁的周末招牌硬菜，配白米饭绝佳。",
                        ingredients = listOf(
                            "带皮五花肉 500g",
                            "老冰糖 25g",
                            "姜片 5片 · 葱结 1把",
                            "八角 2颗 · 桂皮 1小段",
                            "生抽 2勺 · 老抽 0.5勺 · 料酒 2勺"
                        ),
                        steps = listOf(
                            "五花肉切 3cm 见方，冷水下锅加姜片料酒焯水，撇净浮沫后温水洗净控干。",
                            "锅中留底油，中小火将冰糖炒至融化并冒出琥珀色细泡，立刻倒入肉块翻炒上色。",
                            "加入姜片、葱结、八角、桂皮和生抽老抽炒香，倒入没过肉块的热水。",
                            "加盖小火慢炖 45 分钟，挑出香料，最后 10 分钟调味并转大火收汁至浓亮。"
                        ),
                        keyTips = "糖色炒到琥珀起泡就要立刻下肉，切忌发黑；全程加热水肉质更软嫩。",
                        favorite = true,
                        cookCount = 1L,
                        bestRating = 5L,
                        latestRating = 5L,
                        coverPreset = CoverPreset.BRAISED.name,
                        coverImageBase64 = null,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )

                dao.upsertRecipe(
                    RecipeEntity(
                        id = tomatoId,
                        title = "嫩滑浓汁番茄炒蛋",
                        category = RecipeCategory.QUICK_MEAL.name,
                        difficulty = RecipeDifficulty.EASY.name,
                        cookTimeMinutes = 12L,
                        servings = 2L,
                        summary = "10 分钟上桌的国民下饭菜，关键在于番茄出沙与鸡蛋蓬松。",
                        ingredients = listOf(
                            "熟透大番茄 2个（约350g）",
                            "土鸡蛋 3个",
                            "小葱 2根",
                            "盐 1小勺 · 白糖 0.5小勺",
                            "温水或淀粉水 2勺"
                        ),
                        steps = listOf(
                            "番茄顶部划十字沸水烫 20 秒去皮切滚刀块；鸡蛋加少许温水与半撮盐打散。",
                            "热锅宽油，倒入蛋液待边缘鼓泡迅速划散至八成熟立即盛出备用。",
                            "留底油下葱白爆香，倒入番茄块加少许盐按压翻炒至出沙成浓汁。",
                            "倒回滑蛋快速兜匀，加半勺白糖提鲜，撒葱花出锅。"
                        ),
                        keyTips = "蛋液里加一勺温水炒出来更蓬松；番茄一定要先炒出沙再回锅鸡蛋。",
                        favorite = false,
                        cookCount = 0L,
                        bestRating = 0L,
                        latestRating = 0L,
                        coverPreset = CoverPreset.TOMATO.name,
                        coverImageBase64 = null,
                        createdAtMillis = now - 1000L,
                        updatedAtMillis = now - 1000L
                    )
                )

                dao.insertCookingLog(
                    CookingLogEntity(
                        id = UUID.randomUUID().toString(),
                        recipeId = braisedId,
                        recipeTitle = "秘制焦糖红烧肉",
                        attemptNumber = 1L,
                        rating = 5L,
                        heatControl = HeatControl.JUST_RIGHT.name,
                        seasoningBalance = SeasoningBalance.JUST_RIGHT.name,
                        whatWorked = "小火慢炖 45 分钟肥肉入口即化，最后大火收汁非常油亮。",
                        nextAdjustment = "下次可以加几颗去皮溏心蛋同卤，更下饭。",
                        photoBase64 = null,
                        appliedToRecipe = false,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restoreBackup(payload: BackupPayload): Result<BackupRestoreSummary> {
        return try {
            db.withTransaction {
                payload.recipes.forEach { recipe ->
                    dao.upsertRecipe(recipe)
                }
                payload.logs.forEach { log ->
                    dao.insertCookingLog(log)
                }
            }
            Result.success(
                BackupRestoreSummary(
                    recipeCount = payload.recipes.size,
                    logCount = payload.logs.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addShoppingItems(
        items: List<ShoppingItem>,
        replaceExisting: Boolean = false
    ): Result<Int> {
        return try {
            val entities = items.map { item ->
                ShoppingItemEntity(
                    id = item.id,
                    name = item.name.trim().take(60),
                    amountLabel = item.amountLabel.trim().take(60),
                    sourceDishes = item.sourceDishes.trim().take(120),
                    checked = item.checked,
                    createdAtMillis = item.createdAtMillis
                )
            }.filter { it.name.isNotEmpty() }

            db.withTransaction {
                if (replaceExisting) {
                    dao.deleteAllShoppingItems()
                }
                if (entities.isNotEmpty()) {
                    dao.upsertShoppingItems(entities)
                }
            }
            Result.success(entities.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addManualShoppingItem(name: String, amountLabel: String): Result<Unit> {
        return try {
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "请输入要买的食材名称" }
            dao.upsertShoppingItem(
                ShoppingItemEntity(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    amountLabel = amountLabel.trim().take(60),
                    sourceDishes = "手动添加",
                    checked = false,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleShoppingItem(id: String, checked: Boolean): Result<Unit> {
        return try {
            dao.updateShoppingItemChecked(id, checked)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteShoppingItem(id: String): Result<Unit> {
        return try {
            dao.deleteShoppingItemById(id)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearCheckedShoppingItems(): Result<Unit> {
        return try {
            dao.deleteCheckedShoppingItems()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearAllShoppingItems(): Result<Unit> {
        return try {
            dao.deleteAllShoppingItems()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mergeGoldenTip(existing: String, addition: String): String {
        val base = existing.trim()
        val next = addition.trim()
        val combined = when {
            base.isEmpty() -> next
            base.contains(next) -> base
            else -> "$base\n• $next"
        }
        return combined.take(500)
    }
}
