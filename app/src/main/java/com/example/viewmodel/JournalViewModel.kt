package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CookingLog
import com.example.data.CookingLogDraft
import com.example.data.Recipe
import com.example.data.RecipeCategory
import com.example.data.RecipeDraft
import com.example.data.RecipeRepository
import kotlinx.coroutines.CancellationException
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

enum class RecipeSortMode(val label: String) {
    RECENT("最近更新"),
    TOP_RATED("最高评分"),
    MOST_COOKED("最常下厨")
}

class JournalViewModel(
    private val repository: RecipeRepository
) : ViewModel() {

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

    private companion object {
        const val TAG = "JournalVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
