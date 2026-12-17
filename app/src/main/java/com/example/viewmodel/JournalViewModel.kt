package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.AiConfigMissingException
import com.example.ai.AiDishImageGenerator
import com.example.ai.AiImageModelUnsupportedException
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderPrefs
import com.example.ai.AiRecipeGenerator
import com.example.ai.AiRecipeRequest
import com.example.ai.DishImageRequest
import com.example.ai.DishImageStyle
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateState
import com.example.data.CookingLog
import com.example.data.CookingLogDraft
import com.example.data.ImageCodec
import com.example.data.KitchenAppliance
import com.example.data.KitchenEquipmentPrefs
import com.example.data.Recipe
import com.example.data.RecipeBackupArchiveManager
import com.example.data.RecipeCategory
import com.example.data.RecipeDraft
import com.example.data.RecipeMealPlanSelection
import com.example.data.RecipeRepository
import com.example.data.RecipeVideoHelper
import com.example.data.ShoppingItem
import com.example.data.ShoppingListEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiRecipeGenState {
    data object Idle : AiRecipeGenState
    data class Loading(
        val stageText: String = "正在连接 AI 厨师…",
        val receivedChars: Int = 0
    ) : AiRecipeGenState
    data class Success(val draft: RecipeDraft) : AiRecipeGenState
    data class Error(
        val message: String,
        val isConfigMissing: Boolean = false
    ) : AiRecipeGenState
}

sealed interface AiImageGenState {
    data object Idle : AiImageGenState
    data class Generating(val dishTitle: String) : AiImageGenState
    data class Error(
        val message: String,
        val isConfigError: Boolean = false
    ) : AiImageGenState
}

enum class RecipeSortMode(val label: String) {
    RECENT("最近更新"),
    TOP_RATED("最高评分"),
    MOST_COOKED("最常下厨")
}

class JournalViewModel(
    appContext: Context,
    private val repository: RecipeRepository
) : ViewModel() {

    private val applicationContext = appContext.applicationContext

    val recipesState: StateFlow<UiState<List<Recipe>>> = repository.observeRecipes()
        .map<List<Recipe>, UiState<List<Recipe>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local recipes", error)
            emit(UiState.Error(error.localizedMessage ?: "无法读取本地私房菜谱"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val logsState: StateFlow<UiState<List<CookingLog>>> = repository.observeCookingLogs()
        .map<List<CookingLog>, UiState<List<CookingLog>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local cooking logs", error)
            emit(UiState.Error(error.localizedMessage ?: "无法读取本地厨艺复盘记录"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<RecipeCategory?>(null)
    val selectedCategory: StateFlow<RecipeCategory?> = _selectedCategory.asStateFlow()

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

    private val _sortMode = MutableStateFlow(RecipeSortMode.RECENT)
    val sortMode: StateFlow<RecipeSortMode> = _sortMode.asStateFlow()

    private val _pendingTipsOnly = MutableStateFlow(false)
    val pendingTipsOnly: StateFlow<Boolean> = _pendingTipsOnly.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val shoppingItems: StateFlow<List<ShoppingItem>> = repository.observeShoppingItems()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing shopping items", error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val timerController = KitchenTimerController(applicationContext, viewModelScope)
    val kitchenTimers: StateFlow<List<KitchenTimer>> = timerController.timers
    val timerFinishedEvents: SharedFlow<KitchenTimer> = timerController.finishedEvents

    private val _ownedAppliances = MutableStateFlow(KitchenEquipmentPrefs.load(applicationContext))
    val ownedAppliances: StateFlow<Set<KitchenAppliance>> = _ownedAppliances.asStateFlow()

    private val _pendingImportedDraft = MutableStateFlow<RecipeDraft?>(null)
    val pendingImportedDraft: StateFlow<RecipeDraft?> = _pendingImportedDraft.asStateFlow()

    private val aiRecipeGenerator by lazy { AiRecipeGenerator() }
    private val aiDishImageGenerator by lazy { AiDishImageGenerator() }
    private val _aiProviderConfig = MutableStateFlow(AiProviderPrefs.load(applicationContext))
    val aiProviderConfig: StateFlow<AiProviderConfig> = _aiProviderConfig.asStateFlow()

    private val _aiGenState = MutableStateFlow<AiRecipeGenState>(AiRecipeGenState.Idle)
    val aiGenState: StateFlow<AiRecipeGenState> = _aiGenState.asStateFlow()

    private val _aiImageGenState = MutableStateFlow<AiImageGenState>(AiImageGenState.Idle)
    val aiImageGenState: StateFlow<AiImageGenState> = _aiImageGenState.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private var aiGenJob: Job? = null
    private var aiImageGenJob: Job? = null

    init {
        viewModelScope.launch {
            repository.migrateLegacyBase64ImagesToFiles(applicationContext)
        }
    }

    fun updateAiProviderConfig(config: AiProviderConfig) {
        AiProviderPrefs.save(applicationContext, config)
        _aiProviderConfig.value = AiProviderPrefs.load(applicationContext)
        if (_aiImageGenState.value is AiImageGenState.Error) {
            _aiImageGenState.value = AiImageGenState.Idle
        }
        _snackbarMessages.tryEmit("已保存 AI 接口配置（${_aiProviderConfig.value.preset().shortLabel}）")
    }

    fun testAiProviderConnection(config: AiProviderConfig, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = aiRecipeGenerator.testConnection(config)
            onResult(res)
        }
    }

    fun generateRecipeWithAi(request: AiRecipeRequest) {
        aiGenJob?.cancel()
        aiGenJob = viewModelScope.launch {
            val config = _aiProviderConfig.value
            _aiGenState.value = AiRecipeGenState.Loading(
                stageText = if (config.isConfigured) {
                    "正在连接 ${config.preset().shortLabel}（${config.modelName}）…"
                } else {
                    "正在检查 AI 接口配置…"
                },
                receivedChars = 0
            )
            try {
                val draft = aiRecipeGenerator.generateRecipe(
                    request = request,
                    config = config,
                    onProgress = { progress ->
                        _aiGenState.value = AiRecipeGenState.Loading(
                            stageText = progress.stageText,
                            receivedChars = progress.receivedChars
                        )
                    }
                )
                _aiGenState.value = AiRecipeGenState.Success(draft)
            } catch (e: AiConfigMissingException) {
                _aiGenState.value = AiRecipeGenState.Error(
                    message = e.message ?: "尚未配置 AI 接口密钥",
                    isConfigMissing = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI recipe generation failed", e)
                _aiGenState.value = AiRecipeGenState.Error(
                    message = AiRecipeGenerator.mapExceptionToChinese(e),
                    isConfigMissing = false
                )
            }
        }
    }

    fun resetAiGenerator() {
        aiGenJob?.cancel()
        _aiGenState.value = AiRecipeGenState.Idle
        cancelDishImageGeneration()
    }

    fun generateDishCoverForDraft(
        request: DishImageRequest,
        onGenerated: (String) -> Unit
    ) {
        launchDishImageGeneration(request) { path ->
            _aiImageGenState.value = AiImageGenState.Idle
            _snackbarMessages.tryEmit("已生成《${request.title.trim()}》菜品配图")
            onGenerated(path)
        }
    }

    fun generateAndSaveCoverForRecipe(
        recipe: Recipe,
        style: DishImageStyle,
        customHint: String = "",
        onSaved: () -> Unit
    ) {
        val request = DishImageRequest(
            title = recipe.title,
            summary = recipe.summary,
            category = recipe.categoryEnum(),
            ingredients = recipe.ingredients,
            style = style,
            customHint = customHint
        )
        launchDishImageGeneration(request) { path ->
            repository.updateRecipeCoverImage(recipe.id, path)
                .onSuccess {
                    _aiImageGenState.value = AiImageGenState.Idle
                    _snackbarMessages.tryEmit("已为《${recipe.title}》更新菜品配图")
                    onSaved()
                }
                .onFailure { err ->
                    ImageCodec.deleteManagedImage(applicationContext, path)
                    _aiImageGenState.value = AiImageGenState.Error(
                        message = err.localizedMessage ?: "保存菜品配图失败，请重试",
                        isConfigError = false
                    )
                }
        }
    }

    fun updateRecipeCoverFromGallery(recipeId: String, sourceUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val savedPath = ImageCodec.savePickedImageAsWebp(applicationContext, sourceUri)
            val result = if (!savedPath.isNullOrBlank()) {
                repository.updateRecipeCoverImage(recipeId, savedPath)
                    .onFailure { ImageCodec.deleteManagedImage(applicationContext, savedPath) }
            } else {
                Result.failure(IllegalStateException("无法读取或解码所选图片"))
            }
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit("已更新菜品成品封面图")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "更新菜品封面图失败")
            }
        }
    }

    fun cancelDishImageGeneration() {
        aiImageGenJob?.cancel()
        aiImageGenJob = null
        _aiImageGenState.value = AiImageGenState.Idle
    }

    private fun launchDishImageGeneration(
        request: DishImageRequest,
        onImageReady: suspend (String) -> Unit
    ) {
        aiImageGenJob?.cancel()
        val job = viewModelScope.launch {
            _aiImageGenState.value = AiImageGenState.Generating(request.title.trim())
            try {
                val path = aiDishImageGenerator.generateDishImage(
                    context = applicationContext,
                    request = request,
                    config = _aiProviderConfig.value
                )
                onImageReady(path)
            } catch (e: AiConfigMissingException) {
                _aiImageGenState.value = AiImageGenState.Error(
                    message = e.message ?: "尚未配置 AI 接口密钥",
                    isConfigError = true
                )
            } catch (e: AiImageModelUnsupportedException) {
                _aiImageGenState.value = AiImageGenState.Error(
                    message = e.message ?: "当前服务商未配置配图模型",
                    isConfigError = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI dish image generation failed", e)
                _aiImageGenState.value = AiImageGenState.Error(
                    message = AiDishImageGenerator.mapExceptionToChinese(e),
                    isConfigError = false
                )
            }
        }
        aiImageGenJob = job
    }

    fun checkForAppUpdates() {
        if (_appUpdateState.value is AppUpdateState.Checking) return
        viewModelScope.launch {
            _appUpdateState.value = AppUpdateState.Checking
            val result = AppUpdateChecker.checkForUpdates(
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME
            )
            _appUpdateState.value = result
        }
    }

    fun bindLocalVideoToRecipe(recipeId: String, sourceUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val copied = RecipeVideoHelper.copyPickedVideoToInternalStorage(applicationContext, sourceUri)
            val result = copied.fold(
                onSuccess = { path ->
                    repository.updateRecipeVideo(recipeId = recipeId, localVideoPath = path)
                        .onFailure { RecipeVideoHelper.deleteManagedLocalVideo(path) }
                },
                onFailure = { Result.failure(it) }
            )
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit("本地短视频已绑定到菜谱，离线也可随时播放")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "绑定本地短视频失败")
            }
        }
    }

    fun updateRecipeVideoUrl(recipeId: String, rawUrl: String) {
        viewModelScope.launch {
            val extracted = RecipeVideoHelper.extractVideoUrl(rawUrl)
            repository.updateRecipeVideo(recipeId = recipeId, videoUrl = extracted)
                .onSuccess {
                    _snackbarMessages.tryEmit(
                        if (extracted.isBlank()) "已解绑教学视频链接" else "教学视频链接已绑定"
                    )
                }
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "保存视频链接失败")
                }
        }
    }

    fun clearLocalVideoFromRecipe(recipeId: String) {
        viewModelScope.launch {
            repository.updateRecipeVideo(recipeId = recipeId, localVideoPath = "")
                .onSuccess {
                    _snackbarMessages.tryEmit("已移除本地短视频")
                }
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "移除本地视频失败")
                }
        }
    }

    fun updateOwnedAppliances(updated: Set<KitchenAppliance>) {
        val safe = updated.ifEmpty { setOf(KitchenAppliance.ELECTRIC_POT) }
        KitchenEquipmentPrefs.save(applicationContext, safe)
        _ownedAppliances.value = safe
        _snackbarMessages.tryEmit("已保存我的厨具配置（${safe.size} 件），菜谱将自动匹配平替方案")
    }

    fun stageImportedDraft(draft: RecipeDraft) {
        _pendingImportedDraft.value = draft
    }

    fun clearPendingImportedDraft() {
        _pendingImportedDraft.value = null
    }

    fun startQuickTimer(label: String, totalSeconds: Int) {
        timerController.addTimer(label = label, totalSeconds = totalSeconds, autoStart = true)
        _snackbarMessages.tryEmit("已启动计时：$label")
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: RecipeCategory?) {
        _selectedCategory.value = category
    }

    fun toggleFavoritesOnly() {
        _favoritesOnly.value = !_favoritesOnly.value
    }

    fun selectSortMode(mode: RecipeSortMode) {
        _sortMode.value = mode
    }

    fun togglePendingTipsOnly() {
        _pendingTipsOnly.value = !_pendingTipsOnly.value
    }

    fun saveRecipe(draft: RecipeDraft, onSaved: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveRecipe(draft)
            _isBusy.value = false
            result.onSuccess { recipeId ->
                _snackbarMessages.tryEmit(
                    if (draft.id.isNullOrBlank()) "新私房菜谱已保存到本地手账" else "菜谱已更新"
                )
                onSaved(recipeId)
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "保存菜谱失败，请检查输入")
            }
        }
    }

    fun toggleFavorite(recipe: Recipe) {
        viewModelScope.launch {
            val next = !recipe.favorite
            repository.toggleFavorite(recipe.id, next).onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "收藏状态更新失败")
            }
        }
    }

    fun deleteRecipe(recipeId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteRecipeAndLogs(recipeId)
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit("已删除该菜谱及相关复盘记录")
                onDeleted()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "删除失败，请稍后重试")
            }
        }
    }

    fun addCookingLog(draft: CookingLogDraft, onSaved: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addCookingLog(draft)
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit(
                    if (draft.syncAdjustmentToRecipe && draft.nextAdjustment.isNotBlank()) {
                        "复盘已记录，微调建议已同步到菜谱秘诀"
                    } else {
                        "厨艺复盘已记录"
                    }
                )
                onSaved()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "保存复盘失败，请重试")
            }
        }
    }

    fun promoteAdjustmentToRecipe(log: CookingLog, recipe: Recipe) {
        viewModelScope.launch {
            repository.promoteAdjustmentToRecipe(log, recipe)
                .onSuccess {
                    _snackbarMessages.tryEmit("已沉淀至《${recipe.title}》的私房秘诀")
                }
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "同步秘诀失败")
                }
        }
    }

    fun deleteCookingLog(logId: String) {
        viewModelScope.launch {
            repository.deleteCookingLog(logId)
                .onSuccess {
                    _snackbarMessages.tryEmit("已删除该条复盘记录")
                }
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "删除复盘失败")
                }
        }
    }

    fun importStarterTemplates() {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.importStarterTemplates()
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit("已导入 2 道经典私房菜谱模板")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "导入模板失败，请重试")
            }
        }
    }

    fun emitMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    fun generateShoppingList(
        selections: List<RecipeMealPlanSelection>,
        replaceExisting: Boolean
    ) {
        if (selections.isEmpty()) return
        viewModelScope.launch {
            val merged = ShoppingListEngine.buildMergedItems(selections)
            repository.addShoppingItems(merged, replaceExisting = replaceExisting)
                .onSuccess { count ->
                    _snackbarMessages.tryEmit(
                        if (replaceExisting) {
                            "已重新生成买菜清单，共 $count 项食材"
                        } else {
                            "已将 ${selections.size} 道菜的 $count 项食材加入买菜清单"
                        }
                    )
                }
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "生成买菜清单失败")
                }
        }
    }

    fun addSingleRecipeToShoppingList(recipe: Recipe, targetServings: Int) {
        generateShoppingList(
            selections = listOf(RecipeMealPlanSelection(recipe, targetServings)),
            replaceExisting = false
        )
    }

    fun addManualShoppingItem(name: String, amountLabel: String) {
        viewModelScope.launch {
            repository.addManualShoppingItem(name, amountLabel)
                .onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "添加采购项失败")
                }
        }
    }

    fun toggleShoppingItem(item: ShoppingItem) {
        viewModelScope.launch {
            repository.toggleShoppingItem(item.id, !item.checked)
        }
    }

    fun deleteShoppingItem(id: String) {
        viewModelScope.launch {
            repository.deleteShoppingItem(id)
        }
    }

    fun clearCheckedShoppingItems() {
        viewModelScope.launch {
            repository.clearCheckedShoppingItems()
                .onSuccess { _snackbarMessages.tryEmit("已清除已买齐的项目") }
        }
    }

    fun clearAllShoppingItems() {
        viewModelScope.launch {
            repository.clearAllShoppingItems()
                .onSuccess { _snackbarMessages.tryEmit("买菜清单已清空") }
        }
    }

    fun exportFullZipBackupToUri(
        context: Context,
        uri: Uri,
        recipes: List<Recipe>,
        logs: List<CookingLog>
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = RecipeBackupArchiveManager.exportFullZipArchive(context, uri, recipes, logs)
            _isBusy.value = false
            result.onSuccess { summary ->
                _snackbarMessages.tryEmit(
                    "完整备份成功：${summary.recipeCount} 道菜谱、${summary.imageCount} 张图片、${summary.videoCount} 个本地视频"
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "导出完整备份失败，请重试")
            }
        }
    }

    fun exportLiteJsonBackupToUri(
        context: Context,
        uri: Uri,
        recipes: List<Recipe>,
        logs: List<CookingLog>
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = RecipeBackupArchiveManager.exportLiteJsonBackup(context, uri, recipes, logs)
            _isBusy.value = false
            result.onSuccess { summary ->
                val videoHint = if (summary.skippedVideoCount > 0) {
                    "（含 ${summary.skippedVideoCount} 个本地视频未打包，如需完整迁移请使用 ZIP 备份）"
                } else {
                    ""
                }
                _snackbarMessages.tryEmit(
                    "已导出轻量 JSON 备份：${summary.recipeCount} 道菜谱、${summary.logCount} 条复盘$videoHint"
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "导出备份失败，请重试")
            }
        }
    }

    fun restoreBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val staged = RecipeBackupArchiveManager.readAndStageRestoreBackup(context, uri)
            val result = staged.fold(
                onSuccess = { (payload, summary) ->
                    repository.restoreBackup(payload).map { summary }
                },
                onFailure = { Result.failure(it) }
            )
            _isBusy.value = false
            result.onSuccess { summary ->
                val mediaParts = buildList {
                    if (summary.imageCount > 0) add("${summary.imageCount} 张图片")
                    if (summary.videoCount > 0) add("${summary.videoCount} 个短视频")
                }
                val suffix = if (mediaParts.isEmpty()) "" else "、${mediaParts.joinToString("、")}"
                _snackbarMessages.tryEmit(
                    "恢复成功：已同步 ${summary.recipeCount} 道菜谱、${summary.logCount} 条复盘$suffix"
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "恢复失败，请确认是私房味记备份文件")
            }
        }
    }

    private companion object {
        const val TAG = "JournalVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
