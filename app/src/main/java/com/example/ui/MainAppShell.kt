package com.example.ui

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Person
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
import com.example.ui.screens.CookingLogEditorScreen
import com.example.ui.screens.KitchenStatsScreen
import com.example.ui.screens.RecipeBookScreen
import com.example.ui.screens.RecipeDetailScreen
import com.example.ui.screens.RecipeEditorScreen
import com.example.ui.screens.ReviewTimelineScreen
import com.example.viewmodel.JournalViewModel
import com.example.viewmodel.UiState

const val ROUTE_HOME = "home"
const val ROUTE_RECIPE_DETAIL = "recipe_detail/{recipeId}"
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
    MainTab(R.string.nav_reviews, Icons.Rounded.EditNote, Icons.Outlined.EditNote, "tab_reviews"),
    MainTab(R.string.nav_profile, Icons.Rounded.Person, Icons.Outlined.PersonOutline, "tab_profile")
)

@Composable
fun AppRoot() {
    val viewModel: JournalViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = RecipeDatabase.getInstance(app)
                JournalViewModel(RecipeRepository(database))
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

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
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
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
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
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes)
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
                                        onClick = { navController.navigate("recipe_editor") },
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
                                1 -> {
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
                                    onCreateRecipe = { navController.navigate("recipe_editor") },
                                    onImportTemplates = viewModel::importStarterTemplates,
                                    contentPadding = innerPadding
                                )

                                1 -> ReviewTimelineScreen(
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
                                    isBusy = isBusy,
                                    onOpenRecipe = { recipeId ->
                                        navController.navigate("recipe_detail/$recipeId")
                                    },
                                    onImportTemplates = viewModel::importStarterTemplates,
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
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate("recipe_editor?recipeId=$recipeId") },
                onToggleFavorite = { recipe?.let(viewModel::toggleFavorite) },
                onDelete = {
                    viewModel.deleteRecipe(recipeId) {
                        navController.popBackStack()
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
                isBusy = isBusy,
                onBack = { navController.popBackStack() },
                onSave = { draft ->
                    viewModel.saveRecipe(draft) {
                        navController.popBackStack()
                    }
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
