package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material.icons.rounded.Timer
import androidx.core.content.ContextCompat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CookingIngredientDensity
import com.example.data.KitchenAppliance
import com.example.data.KitchenToolsEngine
import com.example.data.KitchenUnit
import com.example.data.Recipe
import com.example.data.RecipeMealPlanSelection
import com.example.data.ShoppingItem
import com.example.data.VirtualKitchenEngine
import com.example.viewmodel.KitchenTimer

private data class TimerPreset(val label: String, val seconds: Int)

private val QUICK_TIMER_PRESETS = listOf(
    TimerPreset("焯水 3分", 3 * 60),
    TimerPreset("大火收汁 5分", 5 * 60),
    TimerPreset("溏心蛋 6分", 6 * 60),
    TimerPreset("清蒸鱼 10分", 10 * 60),
    TimerPreset("煲汤慢炖 30分", 30 * 60),
    TimerPreset("红烧炖肉 45分", 45 * 60)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KitchenToolkitScreen(
    recipes: List<Recipe>,
    timers: List<KitchenTimer>,
    shoppingItems: List<ShoppingItem>,
    ownedAppliances: Set<KitchenAppliance>,
    onStartFocusMode: (String) -> Unit,
    onStartVirtualKitchen: (String) -> Unit,
    onUpdateAppliances: (Set<KitchenAppliance>) -> Unit,
    onAddTimer: (String, Int) -> Unit,
    onToggleTimer: (String) -> Unit,
    onAddOneMinute: (String) -> Unit,
    onResetTimer: (String) -> Unit,
    onDismissFinished: (String) -> Unit,
    onRemoveTimer: (String) -> Unit,
    onGenerateShoppingList: (List<RecipeMealPlanSelection>, Boolean) -> Unit,
    onAddManualShoppingItem: (String, String) -> Unit,
    onToggleShoppingItem: (ShoppingItem) -> Unit,
    onDeleteShoppingItem: (String) -> Unit,
    onClearCheckedShopping: () -> Unit,
    onClearAllShopping: () -> Unit,
    onNotify: (String) -> Unit,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    var selectedMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Timers, 1 = Shopping, 2 = Converter
    var showAddTimerDialog by remember { mutableStateOf(false) }
    var showMealPlannerDialog by remember { mutableStateOf(false) }
    var showEquipmentDialog by remember { mutableStateOf(false) }

    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            onNotify("已开启锁屏与后台计时提醒")
        }
    }

    val startTimerWithNotificationCheck: (String, Int) -> Unit = { label, seconds ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        onAddTimer(label, seconds)
    }

    // Recipe scaler state
    var selectedRecipeId by remember(recipes) {
        mutableStateOf(recipes.firstOrNull()?.id.orEmpty())
    }
    val selectedRecipe = recipes.firstOrNull { it.id == selectedRecipeId } ?: recipes.firstOrNull()
    var targetServings by remember(selectedRecipe?.id) {
        mutableIntStateOf((selectedRecipe?.servings ?: 2L).toInt().coerceIn(1, 50))
    }

    // Unit converter state
    var amountText by rememberSaveable { mutableStateOf("1") }
    var selectedUnit by remember { mutableStateOf(KitchenUnit.TABLESPOON) }
    var selectedDensity by remember { mutableStateOf(CookingIngredientDensity.WATER) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 92.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.kitchen_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.kitchen_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Focus Cooking Mode Quick Launch Card
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "烹饪专注模式 · 大字防熄屏",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "选一道私房菜开火，自动防熄屏、步步大字引导并智能识别步骤计时",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }

                    if (recipes.isEmpty()) {
                        Text(
                            text = "先在「私房菜谱」中添加或导入菜谱，即可一键开启专注模式。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recipes.take(8), key = { it.id }) { recipe ->
                                Button(
                                    onClick = { onStartFocusMode(recipe.id) },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("launch_focus_${recipe.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(recipe.title)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Virtual Kitchen Simulator & Limited-Equipment Substitution Card
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SoupKitchen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.virtual_kitchen_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.virtual_kitchen_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        FilledTonalButton(
                            onClick = { showEquipmentDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("open_equipment_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Kitchen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "厨具(${ownedAppliances.size})",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Text(
                        text = "当前设备：${ownedAppliances.joinToString(" · ") { it.shortLabel }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )

                    if (recipes.isEmpty()) {
                        Text(
                            text = "添加或导入任意菜谱后，即可在虚拟灶台上无损耗模拟控火、投料与翻炒，并自动匹配厨具平替。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recipes.take(8), key = { "vk_${it.id}" }) { recipe ->
                                val hasSubs = remember(recipe, ownedAppliances) {
                                    VirtualKitchenEngine.analyzeEquipmentFit(recipe, ownedAppliances)
                                        .substitutions.isNotEmpty()
                                }
                                FilledTonalButton(
                                    onClick = { onStartVirtualKitchen(recipe.id) },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("launch_virtual_${recipe.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SoupKitchen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (hasSubs) "${recipe.title} · 含平替" else recipe.title
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Mode switcher (Timers / Shopping List / Unit Converter)
        item {
            val runningCount = timers.count { it.running || it.finished }
            val pendingShoppingCount = shoppingItems.count { !it.checked }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedMode == 0,
                    onClick = { selectedMode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("kitchen_mode_timers")
                ) {
                    Text(
                        text = if (runningCount > 0) "计时($runningCount)" else stringResource(R.string.kitchen_tab_timers),
                        maxLines = 1
                    )
                }
                SegmentedButton(
                    selected = selectedMode == 1,
                    onClick = { selectedMode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.ShoppingCart,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("kitchen_mode_shopping")
                ) {
                    Text(
                        text = if (pendingShoppingCount > 0) "买菜($pendingShoppingCount)" else stringResource(R.string.kitchen_tab_shopping),
                        maxLines = 1
                    )
                }
                SegmentedButton(
                    selected = selectedMode == 2,
                    onClick = { selectedMode = 2 },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Scale,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("kitchen_mode_converter")
                ) {
                    Text(
                        text = stringResource(R.string.kitchen_tab_converter),
                        maxLines = 1
                    )
                }
            }
        }

        if (selectedMode == 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "开启锁屏与后台计时提醒",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "允许通知后，切去刷微信或锁屏也能在通知栏看倒计时并准时响铃",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("grant_timer_notification_button")
                            ) {
                                Text("开启")
                            }
                        }
                    }
                }
            }

            // Quick presets & custom timer button
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "快捷灶台定时",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FilledTonalButton(
                                onClick = { showAddTimerDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("open_custom_timer_dialog")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("自定义")
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QUICK_TIMER_PRESETS.forEach { preset ->
                                AssistChip(
                                    onClick = { startTimerWithNotificationCheck(preset.label, preset.seconds) },
                                    label = { Text(preset.label) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Alarm,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (timers.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = "支持多道菜同时倒计时",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "点击上方快捷定时或「自定义」，可以同时给炖肉、蒸鱼、煮蛋分别计时，切换页面也不会中断。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(timers, key = { it.id }) { timer ->
                    KitchenTimerCard(
                        timer = timer,
                        onToggle = { onToggleTimer(timer.id) },
                        onAddOneMinute = { onAddOneMinute(timer.id) },
                        onReset = { onResetTimer(timer.id) },
                        onDismissFinished = { onDismissFinished(timer.id) },
                        onRemove = { onRemoveTimer(timer.id) }
                    )
                }
            }
        } else if (selectedMode == 1) {
            shoppingListSection(
                recipes = recipes,
                shoppingItems = shoppingItems,
                onOpenMealPlanner = { showMealPlannerDialog = true },
                onAddManualItem = onAddManualShoppingItem,
                onToggleItem = onToggleShoppingItem,
                onDeleteItem = onDeleteShoppingItem,
                onClearChecked = onClearCheckedShopping,
                onClearAll = onClearAllShopping,
                onNotify = onNotify
            )
        } else {
            // Section A: Recipe Servings Scaler
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "按就餐人数换算菜谱食材",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (selectedRecipe == null) {
                            Text(
                                text = "还没有私房菜谱，去「私房菜谱」创建后即可自动换算每份食材用量。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(recipes, key = { it.id }) { recipe ->
                                    FilterChip(
                                        selected = selectedRecipe.id == recipe.id,
                                        onClick = {
                                            selectedRecipeId = recipe.id
                                            targetServings = recipe.servings.toInt().coerceIn(1, 50)
                                        },
                                        label = { Text(recipe.title) }
                                    )
                                }
                            }

                            val baseServings = selectedRecipe.servings.toInt().coerceAtLeast(1)
                            val multiplier = targetServings.toDouble() / baseServings.toDouble()

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "目标份量：$targetServings 人份",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "原配方 $baseServings 人份 · 当前 ${KitchenToolsEngine.formatQuantity(multiplier)} 倍",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = { if (targetServings > 1) targetServings-- },
                                            modifier = Modifier.testTag("scaler_minus_button")
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "减少人数")
                                        }
                                        IconButton(
                                            onClick = { if (targetServings < 50) targetServings++ },
                                            modifier = Modifier.testTag("scaler_plus_button")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "增加人数")
                                        }
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { factor ->
                                    val computed = (baseServings * factor).toInt().coerceIn(1, 50)
                                    AssistChip(
                                        onClick = { targetServings = computed },
                                        label = { Text("${KitchenToolsEngine.formatQuantity(factor)}x") }
                                    )
                                }
                            }

                            if (selectedRecipe.ingredients.isEmpty()) {
                                Text(
                                    text = "这道菜谱暂未填写食材列表。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    selectedRecipe.ingredients.forEach { line ->
                                        val scaledLine = KitchenToolsEngine.scaleIngredientLine(line, multiplier)
                                        Surface(
                                            color = if (scaledLine != line) {
                                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            },
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = scaledLine,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section B: Kitchen Unit Converter (克 / 勺 / 杯 / 毫升 / 两 / 盎司)
            item {
                val parsedAmount = amountText.toDoubleOrNull() ?: 0.0
                val conversions = remember(parsedAmount, selectedUnit, selectedDensity) {
                    KitchenToolsEngine.convertUnit(parsedAmount, selectedUnit, selectedDensity)
                }

                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "克 / 勺 / 杯 万能换算",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "按食材实际密度换算（如 1 大勺面粉 ≈ 8g，1 大勺细盐 ≈ 18g）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(CookingIngredientDensity.entries) { density ->
                                FilterChip(
                                    selected = selectedDensity == density,
                                    onClick = { selectedDensity = density },
                                    label = { Text(density.label) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() || it == '.' }.take(8)
                                if (filtered.count { it == '.' } <= 1) {
                                    amountText = filtered
                                }
                            },
                            label = { Text("输入数量（${selectedUnit.label}）") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unit_converter_amount_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            KitchenUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = selectedUnit == unit,
                                    onClick = { selectedUnit = unit },
                                    label = { Text("${unit.label} (${unit.shortSymbol})") }
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            conversions.chunked(2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { result ->
                                        val isSource = result.unit == selectedUnit
                                        Surface(
                                            color = if (isSource) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            },
                                            shape = MaterialTheme.shapes.medium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = result.unit.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "${result.formattedValue} ${result.unit.shortSymbol}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTimerDialog) {
        AddCustomTimerDialog(
            onDismiss = { showAddTimerDialog = false },
            onConfirm = { label, totalSeconds ->
                showAddTimerDialog = false
                startTimerWithNotificationCheck(label, totalSeconds)
            }
        )
    }

    if (showMealPlannerDialog) {
        MealPlannerDialog(
            recipes = recipes,
            hasExistingItems = shoppingItems.isNotEmpty(),
            onDismiss = { showMealPlannerDialog = false },
            onConfirm = { selections, replaceExisting ->
                showMealPlannerDialog = false
                onGenerateShoppingList(selections, replaceExisting)
            }
        )
    }

    if (showEquipmentDialog) {
        EquipmentConfigDialog(
            ownedAppliances = ownedAppliances,
            onDismiss = { showEquipmentDialog = false },
            onSave = { updated ->
                showEquipmentDialog = false
                onUpdateAppliances(updated)
            }
        )
    }
}

@Composable
fun KitchenTimerCard(
    timer: KitchenTimer,
    onToggle: () -> Unit,
    onAddOneMinute: () -> Unit,
    onReset: () -> Unit,
    onDismissFinished: () -> Unit,
    onRemove: () -> Unit
) {
    val containerColor = when {
        timer.finished -> MaterialTheme.colorScheme.errorContainer
        timer.running -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            width = if (timer.finished) 2.dp else 1.dp,
            color = if (timer.finished) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timer_card_${timer.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (timer.finished) Icons.Rounded.AlarmOn else Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = if (timer.finished) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    Text(
                        text = if (timer.finished) "${timer.label} · 时间到了！" else timer.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (timer.finished) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "删除计时器",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = KitchenToolsEngine.formatCountdownClock(timer.remainingSeconds),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (timer.finished) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )

            LinearProgressIndicator(
                progress = { timer.progress },
                color = if (timer.finished) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (timer.finished) {
                    Button(
                        onClick = onDismissFinished,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("知道了")
                    }
                } else {
                    Button(
                        onClick = onToggle,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (timer.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (timer.running) "暂停" else "继续")
                    }
                }

                FilledTonalButton(
                    onClick = onAddOneMinute,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(48.dp)
                ) {
                    Text("+1分")
                }

                OutlinedButton(
                    onClick = onReset,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "重置计时",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AddCustomTimerDialog(
    defaultLabel: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String, Int) -> Unit
) {
    var label by remember { mutableStateOf(defaultLabel) }
    var minutesText by remember { mutableStateOf("5") }
    var secondsText by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.kitchen_add_timer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(24) },
                    label = { Text("灶台 / 菜品名称") },
                    placeholder = { Text("例如：左灶红烧肉、右灶蒸蛋") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_timer_label_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = minutesText,
                        onValueChange = { minutesText = it.filter(Char::isDigit).take(3) },
                        label = { Text("分钟") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_timer_minutes_input")
                    )
                    OutlinedTextField(
                        value = secondsText,
                        onValueChange = { secondsText = it.filter(Char::isDigit).take(2) },
                        label = { Text("秒") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_timer_seconds_input")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mins = minutesText.toIntOrNull() ?: 0
                    val secs = secondsText.toIntOrNull() ?: 0
                    val total = (mins * 60 + secs).coerceAtLeast(5)
                    onConfirm(label.ifBlank { "灶台定时 ${KitchenToolsEngine.formatDurationLabel(total)}" }, total)
                },
                modifier = Modifier.testTag("confirm_custom_timer_button")
            ) {
                Text("开始计时")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
