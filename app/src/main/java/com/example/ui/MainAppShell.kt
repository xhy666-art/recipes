package com.example.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.RecipeDatabase
import com.example.data.RecipeRepository
import com.example.ui.screens.AiRecipeGeneratorScreen
import com.example.ui.screens.CookingFocusScreen
import com.example.ui.screens.CookingLogEditorScreen
import com.example.ui.screens.KitchenStatsScreen
import com.example.ui.screens.KitchenToolkitScreen
import com.example.ui.screens.RecipeBookScreen
import com.example.ui.screens.RecipeDetailScreen
import com.example.ui.screens.RecipeEditorScreen
import com.example.ui.screens.RecipeImportScreen
import com.example.ui.screens.ReviewTimelineScreen
import com.example.ui.screens.VirtualKitchenScreen
import com.example.viewmodel.JournalViewModel
import com.example.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val ROUTE_HOME = "home"
const val ROUTE_RECIPE_DETAIL = "recipe_detail/{recipeId}"
const val ROUTE_COOKING_FOCUS = "cooking_focus/{recipeId}"
const val ROUTE_VIRTUAL_KITCHEN = "virtual_kitchen/{recipeId}"
const val ROUTE_AI_GENERATOR = "ai_generator"
const val ROUTE_RECIPE_IMPORT = "recipe_import"
const val ROUTE_RECIPE_EDITOR = "recipe_editor?recipeId={recipeId}"
const val ROUTE_REVIEW_EDITOR = "review_editor?recipeId={recipeId}"

private data class MainTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val MAIN_TABS = listOf(
    MainTab(R.string.nav_recipes, Icons.Rounded.AutoStories, Icons.Outlined.AutoStories, "tab_recipes"),
    MainTab(R.string.nav_kitchen, Icons.Rounded.Timer, Icons.Outlined.Timer, "tab_kitchen"),
    MainTab(R.string.nav_reviews, Icons.Rounded.EditNote, Icons.Outlined.EditNote, "tab_reviews"),
    MainTab(R.string.nav_profile, Icons.Rounded.Person, Icons.Outlined.PersonOutline, "tab_profile")
)

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val viewModel: JournalViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = RecipeDatabase.getInstance(app)
                JournalViewModel(
                    app.applicationContext,
                    RecipeRepository(database, app.applicationContext)
                )
            }
        }
    )

    val recipesState by viewModel.recipesState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val pendingTipsOnly by viewModel.pendingTipsOnly.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val kitchenTimers by viewModel.kitchenTimers.collectAsStateWithLifecycle()
    val shoppingItems by viewModel.shoppingItems.collectAsStateWithLifecycle()
    val ownedAppliances by viewModel.ownedAppliances.collectAsStateWithLifecycle()
    val pendingImportedDraft by viewModel.pendingImportedDraft.collectAsStateWithLifecycle()
    val aiGenState by viewModel.aiGenState.collectAsStateWithLifecycle()
    val aiImageGenState by viewModel.aiImageGenState.collectAsStateWithLifecycle()
    val aiProviderConfig by viewModel.aiProviderConfig.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()

    val activeTimerCount = remember(kitchenTimers) {
        kitchenTimers.count { it.running || it.finished }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.timerFinishedEvents.collect { finishedTimer ->
            launch {
                triggerKitchenTimerAlert(context)
            }
            launch {
                snackbarHostState.showSnackbar("⏰ 计时结束：${finishedTimer.label}")
            }
        }
    }

    val navController = rememberNavController()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    val allRecipes = (recipesState as? UiState.Success)?.data.orEmpty()
    val allLogs = (logsState as? UiState.Success)?.data.orEmpty()

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.height(16.dp))
                            MAIN_TABS.forEachIndexed { index, tab ->
                                val selected = selectedTabIndex == index
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTabIndex = index },
                                    icon = {
                                        TabIconWithOptionalBadge(
                                            icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                            badgeCount = if (index == 1) activeTimerCount else 0
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        bottomBar = {
                            if (!useNavRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 2.dp
                                ) {
                                    MAIN_TABS.forEachIndexed { index, tab ->
                                        val selected = selectedTabIndex == index
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { selectedTabIndex = index },
                                            icon = {
                                                TabIconWithOptionalBadge(
                                                    icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes),
                                                    badgeCount = if (index == 1) activeTimerCount else 0
                                                )
                                            },
                                            label = { Text(stringResource(tab.labelRes)) },
                                            modifier = Modifier.testTag(tab.tag)
                                        )
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            when (selectedTabIndex) {
                                0 -> {
                                    ExtendedFloatingActionButton(
                                        onClick = {
                                            viewModel.clearPendingImportedDraft()
                                            navController.navigate("recipe_editor")
                                        },
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.testTag("fab_add_recipe")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_add_recipe))
                                    }
                                }
                                2 -> {
                                    if (allRecipes.isNotEmpty()) {
                                        ExtendedFloatingActionButton(
                                            onClick = { navController.navigate("review_editor") },
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.testTag("fab_add_review")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.EditNote,
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.action_add_review))
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (selectedTabIndex) {
                                0 -> RecipeBookScreen(
                                    recipesState = recipesState,
                                    searchQuery = searchQuery,
                                    selectedCategory = selectedCategory,
                                    favoritesOnly = favoritesOnly,
                                    sortMode = sortMode,
                                    isBusy = isBusy,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onSelectCategory = viewModel::selectCategory,
                                    onToggleFavoritesOnly = viewModel::toggleFavoritesOnly,
                                    onSelectSortMode = viewModel::selectSortMode,
                                    onRecipeClick = { recipe ->
                                        navController.navigate("recipe_detail/${recipe.id}")
                                    },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onCreateRecipe = {
                                        viewModel.clearPendingImportedDraft()
                                        navController.navigate("recipe_editor")
                                    },
                                    onOpenAiGenerator = {
                                        viewModel.resetAiGenerator()
                                        navController.navigate(ROUTE_AI_GENERATOR)
                                    },
                                    onImportFromText = { navController.navigate(ROUTE_RECIPE_IMPORT) },
                                    onImportTemplates = viewModel::importStarterTemplates,
                                    contentPadding = innerPadding
                                )

                                1 -> KitchenToolkitScreen(
                                    recipes = allRecipes,
                                    timers = kitchenTimers,
                                    shoppingItems = shoppingItems,
                                    ownedAppliances = ownedAppliances,
                                    onStartFocusMode = { recipeId ->
                                        navController.navigate("cooking_focus/$recipeId")
                                    },
                                    onStartVirtualKitchen = { recipeId ->
                                        navController.navigate("virtual_kitchen/$recipeId")
                                    },
                                    onUpdateAppliances = viewModel::updateOwnedAppliances,
                                    onAddTimer = viewModel::startQuickTimer,
                                    onToggleTimer = viewModel.timerController::toggleTimer,
                                    onAddOneMinute = viewModel.timerController::addOneMinute,
                                    onResetTimer = viewModel.timerController::resetTimer,
                                    onDismissFinished = viewModel.timerController::dismissFinished,
                                    onRemoveTimer = viewModel.timerController::removeTimer,
                                    onGenerateShoppingList = viewModel::generateShoppingList,
                                    onAddManualShoppingItem = viewModel::addManualShoppingItem,
                                    onToggleShoppingItem = viewModel::toggleShoppingItem,
                                    onDeleteShoppingItem = viewModel::deleteShoppingItem,
                                    onClearCheckedShopping = viewModel::clearCheckedShoppingItems,
                                    onClearAllShopping = viewModel::clearAllShoppingItems,
                                    onNotify = viewModel::emitMessage,
                                    contentPadding = innerPadding
                                )

                                2 -> ReviewTimelineScreen(
                                    logsState = logsState,
                                    recipes = allRecipes,
                                    pendingTipsOnly = pendingTipsOnly,
                                    onTogglePendingTipsOnly = viewModel::togglePendingTipsOnly,
                                    onOpenRecipe = { recipeId ->
                                        navController.navigate("recipe_detail/$recipeId")
                                    },
                                    onPromoteTip = viewModel::promoteAdjustmentToRecipe,
                                    onDeleteLog = { log -> viewModel.deleteCookingLog(log.id) },
                                    onCreateReview = { navController.navigate("review_editor") },
                                    contentPadding = innerPadding
                                )

                                else -> KitchenStatsScreen(
                                    recipes = allRecipes,
                                    logs = allLogs,
                                    aiConfig = aiProviderConfig,
                                    appUpdateState = appUpdateState,
                                    isBusy = isBusy,
                                    onOpenRecipe = { recipeId ->
                                        navController.navigate("recipe_detail/$recipeId")
                                    },
                                    onImportTemplates = viewModel::importStarterTemplates,
                                    onSaveAiConfig = viewModel::updateAiProviderConfig,
                                    onTestAiConnection = viewModel::testAiProviderConnection,
                                    onExportFullZipBackup = { uri ->
                                        viewModel.exportFullZipBackupToUri(context, uri, allRecipes, allLogs)
                                    },
                                    onExportLiteJsonBackup = { uri ->
                                        viewModel.exportLiteJsonBackupToUri(context, uri, allRecipes, allLogs)
                                    },
                                    onRestoreBackup = { uri ->
                                        viewModel.restoreBackupFromUri(context, uri)
                                    },
                                    onCheckForUpdates = viewModel::checkForAppUpdates,
                                    onNotify = viewModel::emitMessage,
                                    contentPadding = innerPadding
                                )
                            }
                        }
                    }
                }
            }
        }

        composable(
            route = ROUTE_RECIPE_DETAIL,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType })
        ) { backStackEntry ->
            val recipeId = backStackEntry.arguments?.getString("recipeId").orEmpty()
            val recipe = allRecipes.firstOrNull { it.id == recipeId }
            val recipeLogs = remember(allLogs, recipeId) {
                allLogs.filter { it.recipeId == recipeId }
            }
            RecipeDetailScreen(
                recipe = recipe,
                recipeLogs = recipeLogs,
                ownedAppliances = ownedAppliances,
                aiConfig = aiProviderConfig,
                aiImageGenState = aiImageGenState,
                isBusy = isBusy,
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate("recipe_editor?recipeId=$recipeId") },
                onToggleFavorite = { recipe?.let(viewModel::toggleFavorite) },
                onDelete = {
                    viewModel.deleteRecipe(recipeId) {
                        navController.popBackStack()
                    }
                },
                onStartFocusMode = { navController.navigate("cooking_focus/$recipeId") },
                onStartVirtualKitchen = { navController.navigate("virtual_kitchen/$recipeId") },
                onBindLocalVideo = { uri -> viewModel.bindLocalVideoToRecipe(recipeId, uri) },
                onUpdateVideoUrl = { url -> viewModel.updateRecipeVideoUrl(recipeId, url) },
                onClearLocalVideo = { viewModel.clearLocalVideoFromRecipe(recipeId) },
                onGenerateAndSaveCover = { style, customHint, onSaved ->
                    if (recipe != null) {
                        viewModel.generateAndSaveCoverForRecipe(recipe, style, customHint, onSaved)
                    }
                },
                onPickCoverFromGallery = { uri ->
                    viewModel.updateRecipeCoverFromGallery(recipeId, uri)
                },
                onCancelDishImageGeneration = viewModel::cancelDishImageGeneration,
                onSaveAiConfig = viewModel::updateAiProviderConfig,
                onTestAiConnection = viewModel::testAiProviderConnection,
                onAddToShoppingList = { servings ->
                    if (recipe != null) {
                        viewModel.addSingleRecipeToShoppingList(recipe, servings)
                    }
                },
                onAddReview = { navController.navigate("review_editor?recipeId=$recipeId") },
                onPromoteTip = { log ->
                    if (recipe != null) {
                        viewModel.promoteAdjustmentToRecipe(log, recipe)
                    }
                },
                onDeleteLog = { log -> viewModel.deleteCookingLog(log.id) }
            )
        }

        composable(
            route = ROUTE_COOKING_FOCUS,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType })
        ) { backStackEntry ->
            val recipeId = backStackEntry.arguments?.getString("recipeId").orEmpty()
            val recipe = allRecipes.firstOrNull { it.id == recipeId }
            CookingFocusScreen(
                recipe = recipe,
                timers = kitchenTimers,
                onBack = { navController.popBackStack() },
                onFinishAndReview = {
                    navController.popBackStack()
                    navController.navigate("review_editor?recipeId=$recipeId")
                },
                onStartTimer = viewModel::startQuickTimer,
                onToggleTimer = viewModel.timerController::toggleTimer,
                onAddOneMinute = viewModel.timerController::addOneMinute,
                onResetTimer = viewModel.timerController::resetTimer,
                onDismissFinished = viewModel.timerController::dismissFinished,
                onRemoveTimer = viewModel.timerController::removeTimer
            )
        }

        composable(
            route = ROUTE_VIRTUAL_KITCHEN,
            arguments = listOf(navArgument("recipeId") { type = NavType.StringType })
        ) { backStackEntry ->
            val recipeId = backStackEntry.arguments?.getString("recipeId").orEmpty()
            val recipe = allRecipes.firstOrNull { it.id == recipeId }
            VirtualKitchenScreen(
                recipe = recipe,
                ownedAppliances = ownedAppliances,
                onUpdateAppliances = viewModel::updateOwnedAppliances,
                onBack = { navController.popBackStack() },
                onStartRealFocusMode = {
                    navController.popBackStack()
                    navController.navigate("cooking_focus/$recipeId")
                }
            )
        }

        composable(ROUTE_AI_GENERATOR) {
            AiRecipeGeneratorScreen(
                genState = aiGenState,
                aiImageGenState = aiImageGenState,
                aiConfig = aiProviderConfig,
                ownedAppliances = ownedAppliances,
                isBusy = isBusy,
                onBack = { navController.popBackStack() },
                onGenerate = viewModel::generateRecipeWithAi,
                onGenerateDishCover = viewModel::generateDishCoverForDraft,
                onCancelDishImageGeneration = viewModel::cancelDishImageGeneration,
                onReset = viewModel::resetAiGenerator,
                onSaveAiConfig = viewModel::updateAiProviderConfig,
                onTestAiConnection = viewModel::testAiProviderConnection,
                onSaveDraft = { draft ->
                    viewModel.saveRecipe(draft) { savedId ->
                        viewModel.resetAiGenerator()
                        navController.popBackStack()
                        navController.navigate("recipe_detail/$savedId")
                    }
                },
                onOpenInEditor = { draft ->
                    viewModel.stageImportedDraft(draft)
                    viewModel.resetAiGenerator()
                    navController.popBackStack()
                    navController.navigate("recipe_editor") {
                        launchSingleTop = true
                    }
                },
                onOpenImportFallback = {
                    viewModel.resetAiGenerator()
                    navController.popBackStack()
                    navController.navigate(ROUTE_RECIPE_IMPORT) {
                        launchSingleTop = true
                    }
                },
                onNotify = viewModel::emitMessage
            )
        }

        composable(ROUTE_RECIPE_IMPORT) {
            RecipeImportScreen(
                isBusy = isBusy,
                onBack = { navController.popBackStack() },
                onDirectSave = { draft ->
                    viewModel.saveRecipe(draft) { savedId ->
                        navController.popBackStack()
                        navController.navigate("recipe_detail/$savedId")
                    }
                },
                onOpenInEditor = { draft ->
                    viewModel.stageImportedDraft(draft)
                    navController.popBackStack()
                    navController.navigate("recipe_editor") {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = ROUTE_RECIPE_EDITOR,
            arguments = listOf(
                navArgument("recipeId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val recipeId = backStackEntry.arguments?.getString("recipeId")
            val existingRecipe = recipeId?.let { id -> allRecipes.firstOrNull { it.id == id } }
            RecipeEditorScreen(
                existingRecipe = existingRecipe,
                initialDraft = if (existingRecipe == null) pendingImportedDraft else null,
                aiConfig = aiProviderConfig,
                aiImageGenState = aiImageGenState,
                isBusy = isBusy,
                onBack = {
                    viewModel.clearPendingImportedDraft()
                    navController.popBackStack()
                },
                onSave = { draft ->
                    viewModel.saveRecipe(draft) {
                        viewModel.clearPendingImportedDraft()
                        navController.popBackStack()
                    }
                },
                onGenerateDishCover = viewModel::generateDishCoverForDraft,
                onCancelDishImageGeneration = viewModel::cancelDishImageGeneration,
                onSaveAiConfig = viewModel::updateAiProviderConfig,
                onTestAiConnection = viewModel::testAiProviderConnection,
                onOpenImportScreen = if (existingRecipe == null) {
                    { navController.navigate(ROUTE_RECIPE_IMPORT) }
                } else {
                    null
                }
            )
        }

        composable(
            route = ROUTE_REVIEW_EDITOR,
            arguments = listOf(
                navArgument("recipeId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val preselectedId = backStackEntry.arguments?.getString("recipeId")
            CookingLogEditorScreen(
                recipes = allRecipes,
                preselectedRecipeId = preselectedId,
                isBusy = isBusy,
                onBack = { navController.popBackStack() },
                onSave = { draft ->
                    viewModel.addCookingLog(draft) {
                        navController.popBackStack()
                    }
                }
            )
        }
    }
}

@Composable
private fun TabIconWithOptionalBadge(
    icon: ImageVector,
    contentDescription: String,
    badgeCount: Int
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(text = if (badgeCount > 9) "9+" else "$badgeCount")
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
    } else {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

private suspend fun triggerKitchenTimerAlert(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 260, 140, 260, 140, 360), -1)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 260, 140, 260, 140, 360), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(600L)
            }
        }
    }

    val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_ALARM, 90)
    }.getOrNull() ?: return

    try {
        toneGenerator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
        delay(1000L)
    } finally {
        runCatching { toneGenerator.release() }
    }
}
