package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.KitchenAppliance
import com.example.data.Recipe
import com.example.data.SimHeatLevel
import com.example.data.VirtualKitchenEngine
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VirtualKitchenScreen(
    recipe: Recipe?,
    ownedAppliances: Set<KitchenAppliance>,
    onUpdateAppliances: (Set<KitchenAppliance>) -> Unit,
    onBack: () -> Unit,
    onStartRealFocusMode: () -> Unit
) {
    if (recipe == null) {
        Scaffold { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("未找到要演练的菜谱", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onBack) {
                        Text(stringResource(R.string.action_back))
                    }
                }
            }
        }
        return
    }

    val fitReport = remember(recipe, ownedAppliances) {
        VirtualKitchenEngine.analyzeEquipmentFit(recipe, ownedAppliances)
    }
    val plan = remember(recipe, ownedAppliances) {
        VirtualKitchenEngine.buildSimulationPlan(recipe, ownedAppliances)
    }

    var currentStepIndex by remember(recipe.id) { mutableIntStateOf(0) }
    var heatLevel by remember(recipe.id) { mutableStateOf(SimHeatLevel.OFF) }
    var lidCovered by remember(recipe.id) { mutableStateOf(false) }
    var potTempC by remember(recipe.id) { mutableFloatStateOf(26f) }
    var stepProgress by remember(recipe.id) { mutableFloatStateOf(0f) }
    var scorchRisk by remember(recipe.id) { mutableFloatStateOf(0f) }
    var virtualMinutes by remember(recipe.id) { mutableIntStateOf(0) }
    var addedIngredients by remember(recipe.id) { mutableStateOf(setOf<String>()) }
    var stirPulseCounter by remember(recipe.id) { mutableIntStateOf(0) }
    var scorchWarningsCount by remember(recipe.id) { mutableIntStateOf(0) }
    var heatMistakesCount by remember(recipe.id) { mutableIntStateOf(0) }
    var finishedSession by remember(recipe.id) { mutableStateOf(false) }
    var showEquipmentDialog by remember { mutableStateOf(false) }
    var coachHint by remember(recipe.id) {
        mutableStateOf("虚拟灶台已就绪！按步骤点击投料、调火候或翻炒体验全流程。")
    }

    val safeStepIdx = currentStepIndex.coerceIn(0, (plan.size - 1).coerceAtLeast(0))
    val currentSpec = plan[safeStepIdx]
    val missingStepIngredients = currentSpec.stepIngredients.filterNot { it in addedIngredients }

    fun resetSimulation() {
        currentStepIndex = 0
        heatLevel = SimHeatLevel.OFF
        lidCovered = false
        potTempC = 26f
        stepProgress = 0f
        scorchRisk = 0f
        virtualMinutes = 0
        addedIngredients = emptySet()
        scorchWarningsCount = 0
        heatMistakesCount = 0
        finishedSession = false
        coachHint = "已重置虚拟灶台，从第 1 步重新演练吧！"
    }

    // Real-time virtual stove physics loop
    LaunchedEffect(recipe.id, safeStepIdx, finishedSession) {
        while (!finishedSession) {
            delay(350L)
            val targetTemp = heatLevel.targetTempC.toFloat() + if (lidCovered && heatLevel != SimHeatLevel.OFF) 12f else 0f
            potTempC += (targetTemp - potTempC) * 0.14f

            val recommended = currentSpec.recommendedHeat
            val heatMatches = heatLevel == recommended ||
                (recommended == SimHeatLevel.MEDIUM && (heatLevel == SimHeatLevel.LOW || heatLevel == SimHeatLevel.HIGH))

            // Advance step progress naturally when heat & ingredients are on track
            val baseRate = when {
                missingStepIngredients.isNotEmpty() -> 0.01f
                recommended == SimHeatLevel.OFF && heatLevel == SimHeatLevel.OFF -> 0.08f
                heatLevel == recommended -> 0.075f
                heatMatches -> 0.045f
                heatLevel != SimHeatLevel.OFF -> 0.02f
                else -> 0f
            }
            if (baseRate > 0f && stepProgress < 1f) {
                stepProgress = (stepProgress + baseRate).coerceAtMost(1f)
            }

            // Scorch risk rises when heat is much hotter than recommended without stirring
            val tooHot = (heatLevel == SimHeatLevel.HIGH && recommended != SimHeatLevel.HIGH) ||
                (heatLevel == SimHeatLevel.HIGH && !lidCovered && stepProgress > 0.72f)
            if (tooHot && potTempC > 165f) {
                val prev = scorchRisk
                scorchRisk = (scorchRisk + 0.055f).coerceAtMost(1f)
                if (prev < 0.65f && scorchRisk >= 0.65f) {
                    scorchWarningsCount += 1
                    coachHint = "⚠️ 锅底温度偏高，快点「翻炒」或调小火力防糊锅！"
                }
            } else {
                scorchRisk = (scorchRisk - 0.04f).coerceAtLeast(0f)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "虚拟厨房 · ${recipe.title}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "无灶具也能练火候与顺序 · 虚拟耗时 ${virtualMinutes} 分钟",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("virtual_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showEquipmentDialog = true },
                        modifier = Modifier.testTag("virtual_gear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Kitchen,
                            contentDescription = stringResource(R.string.virtual_kitchen_my_gear)
                        )
                    }
                    IconButton(
                        onClick = { resetSimulation() },
                        modifier = Modifier.testTag("virtual_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "重新演练"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (!finishedSession) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (safeStepIdx > 0) {
                                    currentStepIndex -= 1
                                    stepProgress = 0.5f
                                    scorchRisk = 0f
                                }
                            },
                            enabled = safeStepIdx > 0,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("virtual_prev_step")
                        ) {
                            Text("上一步")
                        }
                        Button(
                            onClick = {
                                if (heatLevel != currentSpec.recommendedHeat &&
                                    currentSpec.recommendedHeat != SimHeatLevel.OFF
                                ) {
                                    heatMistakesCount += 1
                                }
                                virtualMinutes += currentSpec.suggestedMinutes
                                if (safeStepIdx == plan.lastIndex) {
                                    heatLevel = SimHeatLevel.OFF
                                    finishedSession = true
                                } else {
                                    currentStepIndex += 1
                                    stepProgress = 0f
                                    scorchRisk = 0f
                                    val nextRec = plan[currentStepIndex].recommendedHeat
                                    coachHint = "进入第 ${currentStepIndex + 1} 步，建议切换至「${nextRec.label}」。"
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("virtual_next_step")
                        ) {
                            Text(
                                text = if (safeStepIdx == plan.lastIndex) {
                                    "模拟出锅 · 查看评估"
                                } else {
                                    "完成本步 → 第 ${safeStepIdx + 2} 步"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = if (safeStepIdx == plan.lastIndex) {
                                    Icons.Rounded.EmojiEvents
                                } else {
                                    Icons.AutoMirrored.Rounded.ArrowForward
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (finishedSession) {
                val score = (100 - scorchWarningsCount * 12 - heatMistakesCount * 8)
                    .coerceIn(60, 100)
                VirtualFinishReportCard(
                    recipe = recipe,
                    score = score,
                    virtualMinutes = virtualMinutes,
                    scorchWarnings = scorchWarningsCount,
                    substitutionsCount = fitReport.substitutions.size,
                    onReplay = { resetSimulation() },
                    onStartRealCooking = onStartRealFocusMode
                )
            } else {
                // Step progress header
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "演练步骤 ${safeStepIdx + 1} / ${plan.size} · ${currentSpec.actionKind.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "建议火候：${currentSpec.recommendedHeat.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (heatLevel == currentSpec.recommendedHeat) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (safeStepIdx + stepProgress) / plan.size.toFloat() },
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                }

                // Interactive Animated Stove Canvas Card
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (scorchRisk >= 0.65f) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "锅温 ${potTempC.roundToInt()}℃ · ${heatLevel.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                color = if (scorchRisk >= 0.65f) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (scorchRisk >= 0.65f) {
                                            Icons.Rounded.Warning
                                        } else {
                                            Icons.Rounded.CheckCircle
                                        },
                                        contentDescription = null,
                                        tint = if (scorchRisk >= 0.65f) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.secondary
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (scorchRisk >= 0.65f) {
                                            "快糊锅了！"
                                        } else {
                                            "本步完成 ${(stepProgress * 100).roundToInt()}%"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (scorchRisk >= 0.65f) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                }
                            }
                        }

                        VirtualStoveCanvas(
                            heatLevel = heatLevel,
                            lidCovered = lidCovered,
                            stepProgress = stepProgress,
                            scorchRisk = scorchRisk,
                            stirPulse = stirPulseCounter,
                            ingredientCount = addedIngredients.size,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                        )

                        // Live chef coach feedback bar
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = coachHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Current Step Instruction & Equipment Substitution Note
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = currentSpec.instruction,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )

                        val subNote = currentSpec.equipmentNote
                            ?: fitReport.substitutions.firstOrNull()?.let { "${it.substituteTitle}：${it.guide}" }
                        if (!subNote.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.TipsAndUpdates,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "极简厨具平替 · $subNote",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        if (currentSpec.stepIngredients.isNotEmpty()) {
                            Text(
                                text = "点击投料下锅（${currentSpec.stepIngredients.count { it in addedIngredients }}/${currentSpec.stepIngredients.size}）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                currentSpec.stepIngredients.forEach { ing ->
                                    val inPot = ing in addedIngredients
                                    FilterChip(
                                        selected = inPot,
                                        onClick = {
                                            if (!inPot) {
                                                addedIngredients = addedIngredients + ing
                                                stepProgress = (stepProgress + 0.16f).coerceAtMost(1f)
                                                coachHint = "已将「$ing」投入锅中！"
                                            }
                                        },
                                        label = { Text(ing) },
                                        leadingIcon = if (inPot) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Stove Heat Control Deck
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "灶台火力与实操动作",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SimHeatLevel.entries.forEach { level ->
                                val selected = heatLevel == level
                                val isRecommended = level == currentSpec.recommendedHeat
                                FilledTonalButton(
                                    onClick = {
                                        heatLevel = level
                                        coachHint = when {
                                            level == currentSpec.recommendedHeat ->
                                                "火候刚好！保持「${level.label}」推进这一步。"
                                            level == SimHeatLevel.HIGH && currentSpec.recommendedHeat == SimHeatLevel.LOW ->
                                                "提示：本步建议「小火」，大火容易焦底哦。"
                                            else -> "已切换到「${level.label}」。"
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("virtual_heat_${level.name.lowercase()}")
                                ) {
                                    Text(
                                        text = if (selected) "● ${level.label}" else if (isRecommended) "${level.label}★" else level.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected || isRecommended) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    stirPulseCounter += 1
                                    scorchRisk = (scorchRisk - 0.45f).coerceAtLeast(0f)
                                    stepProgress = (stepProgress + 0.25f).coerceAtMost(1f)
                                    coachHint = "翻炒均匀！锅底散热良好，香气出来了。"
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("virtual_stir_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SoupKitchen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("翻炒", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    lidCovered = !lidCovered
                                    coachHint = if (lidCovered) {
                                        "已盖上锅盖，锅内蒸汽循环焖煮加速。"
                                    } else {
                                        "已揭开锅盖，方便观察汤汁与收汁。"
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("virtual_lid_button")
                            ) {
                                Text(if (lidCovered) "揭锅盖" else "盖锅焖", maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    stepProgress = (stepProgress + 0.42f).coerceAtMost(1f)
                                    virtualMinutes += 3
                                    coachHint = "时间快进 +3 分钟，观察锅内熟度变化！"
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("virtual_fast_forward_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FastForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("快进", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEquipmentDialog) {
        EquipmentConfigDialog(
            ownedAppliances = ownedAppliances,
            onDismiss = { showEquipmentDialog = false },
            onSave = { updated ->
                onUpdateAppliances(updated)
                showEquipmentDialog = false
            }
        )
    }
}

@Composable
private fun VirtualStoveCanvas(
    heatLevel: SimHeatLevel,
    lidCovered: Boolean,
    stepProgress: Float,
    scorchRisk: Float,
    stirPulse: Int,
    ingredientCount: Int,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "stove_anim")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val shakeOffset by animateFloatAsState(
        targetValue = if (stirPulse % 2 == 0) 0f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "stir_shake"
    )

    val burnerGlowColor = when (heatLevel) {
        SimHeatLevel.OFF -> Color(0xFF8C7B70)
        SimHeatLevel.LOW -> Color(0xFFE08E36)
        SimHeatLevel.MEDIUM -> Color(0xFFDD5B2B)
        SimHeatLevel.HIGH -> Color(0xFFD93025)
    }
    val brothColor = when {
        scorchRisk >= 0.65f -> Color(0xFF4A2511)
        stepProgress >= 0.7f -> Color(0xFFC45B28)
        stepProgress >= 0.35f -> Color(0xFFD8893B)
        else -> Color(0xFFE6C28B)
    }
    val surfaceDeckColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val potBodyColor = Color(0xFF3E3530)
    val potRimColor = Color(0xFF5A4E47)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f + sin(shakeOffset * PI.toFloat() * 2f) * 8f

        // Countertop / induction base
        drawRoundRect(
            color = surfaceDeckColor,
            topLeft = Offset(w * 0.08f, h * 0.76f),
            size = Size(w * 0.84f, h * 0.18f),
            cornerRadius = CornerRadius(24f, 24f)
        )

        // Burner flame / glowing induction ring
        if (heatLevel != SimHeatLevel.OFF) {
            val flameHeight = when (heatLevel) {
                SimHeatLevel.LOW -> h * 0.08f
                SimHeatLevel.MEDIUM -> h * 0.12f
                SimHeatLevel.HIGH -> h * 0.16f
                SimHeatLevel.OFF -> 0f
            }
            val flameCount = when (heatLevel) {
                SimHeatLevel.LOW -> 5
                SimHeatLevel.MEDIUM -> 7
                SimHeatLevel.HIGH -> 9
                SimHeatLevel.OFF -> 0
            }
            val span = w * 0.42f
            for (i in 0 until flameCount) {
                val frac = if (flameCount <= 1) 0.5f else i.toFloat() / (flameCount - 1)
                val fx = cx - span / 2f + span * frac
                val wobble = sin((phase * 2 * PI + i * 0.9).toDouble()).toFloat() * 5f
                val path = Path().apply {
                    moveTo(fx - 10f, h * 0.78f)
                    quadraticTo(fx + wobble, h * 0.78f - flameHeight, fx + 10f, h * 0.78f)
                    close()
                }
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFFFD54F), burnerGlowColor),
                        startY = h * 0.78f - flameHeight,
                        endY = h * 0.78f
                    )
                )
            }
        }

        // Pot body
        val potWidth = w * 0.54f
        val potHeight = h * 0.34f
        val potLeft = cx - potWidth / 2f
        val potTop = h * 0.36f

        // Handles
        drawRoundRect(
            color = potRimColor,
            topLeft = Offset(potLeft - 24f, potTop + 14f),
            size = Size(28f, 14f),
            cornerRadius = CornerRadius(8f, 8f)
        )
        drawRoundRect(
            color = potRimColor,
            topLeft = Offset(potLeft + potWidth - 4f, potTop + 14f),
            size = Size(28f, 14f),
            cornerRadius = CornerRadius(8f, 8f)
        )

        drawRoundRect(
            color = potBodyColor,
            topLeft = Offset(potLeft, potTop),
            size = Size(potWidth, potHeight),
            cornerRadius = CornerRadius(32f, 32f)
        )

        // Food / sauce surface inside rim
        drawOval(
            color = brothColor,
            topLeft = Offset(potLeft + 10f, potTop - 10f),
            size = Size(potWidth - 20f, 30f)
        )
        drawOval(
            color = potRimColor,
            topLeft = Offset(potLeft + 4f, potTop - 13f),
            size = Size(potWidth - 8f, 36f),
            style = Stroke(width = 6f)
        )

        // Ingredient chunks floating inside pot
        val dots = (ingredientCount.coerceIn(1, 6))
        for (i in 0 until dots) {
            val dx = potLeft + potWidth * (0.22f + (i * 0.11f))
            val dy = potTop + 3f + sin((phase * 2 * PI + i).toDouble()).toFloat() * 2.5f
            drawCircle(
                color = if (i % 2 == 0) Color(0xFF4CAF50) else Color(0xFFFFB74D),
                radius = 7f,
                center = Offset(dx, dy)
            )
        }

        // Optional semi-transparent glass lid
        if (lidCovered) {
            drawArc(
                color = Color(0xAAFFF8F0),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(potLeft + 8f, potTop - 42f),
                size = Size(potWidth - 16f, 68f)
            )
            drawCircle(
                color = potBodyColor,
                radius = 9f,
                center = Offset(cx, potTop - 44f)
            )
        }

        // Animated rising steam wisps (or dark scorch smoke)
        if (heatLevel != SimHeatLevel.OFF) {
            val steamColor = if (scorchRisk >= 0.65f) {
                Color(0xAA4E342E)
            } else {
                Color(0x99FFFFFF)
            }
            for (i in 0..2) {
                val progressOffset = (phase + i * 0.33f) % 1f
                val sx = cx + (i - 1) * (potWidth * 0.22f) +
                    sin((progressOffset * 2 * PI).toDouble()).toFloat() * 10f
                val sy = potTop - 22f - progressOffset * (h * 0.28f)
                val alpha = (1f - abs(progressOffset - 0.5f) * 2f).coerceIn(0f, 1f)
                drawCircle(
                    color = steamColor.copy(alpha = alpha * 0.65f),
                    radius = 10f + progressOffset * 10f,
                    center = Offset(sx, sy)
                )
            }
        }
    }
}

@Composable
private fun VirtualFinishReportCard(
    recipe: Recipe,
    score: Int,
    virtualMinutes: Int,
    scorchWarnings: Int,
    substitutionsCount: Int,
    onReplay: () -> Unit,
    onStartRealCooking: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("virtual_finish_report")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.EmojiEvents,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "《${recipe.title}》虚拟演练出锅！",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "火候与顺序演练评分：$score 分",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = buildString {
                    append("本次模拟耗时约 $virtualMinutes 分钟")
                    if (scorchWarnings == 0) {
                        append("，全程火候稳健未糊锅")
                    } else {
                        append("，触发了 $scorchWarnings 次偏焦提醒，实战时记得中小火勤翻炒")
                    }
                    if (substitutionsCount > 0) {
                        append("；并为你匹配了 $substitutionsCount 条极简厨具平替方案。")
                    } else {
                        append("。")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onReplay,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("再练一遍")
                }
                Button(
                    onClick = onStartRealCooking,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("转为专注真下厨")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EquipmentConfigDialog(
    ownedAppliances: Set<KitchenAppliance>,
    onDismiss: () -> Unit,
    onSave: (Set<KitchenAppliance>) -> Unit
) {
    var draft by remember(ownedAppliances) { mutableStateOf(ownedAppliances) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("配置我现有的厨具") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "勾选你手头实际拥有的厨具，虚拟厨房和菜谱会自动针对缺失的设备（如烤箱/燃气灶/蒸锅）给出极简平替方案。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KitchenAppliance.entries.forEach { appliance ->
                        val selected = appliance in draft
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draft = if (selected && draft.size > 1) {
                                    draft - appliance
                                } else {
                                    draft + appliance
                                }
                            },
                            label = { Text(appliance.label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                modifier = Modifier.testTag("save_equipment_config_button")
            ) {
                Text("保存配置")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
