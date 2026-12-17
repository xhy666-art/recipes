package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiProviderConfig
import com.example.ai.AiRecipeRequest
import com.example.ai.DishImageRequest
import com.example.data.ImageCodec
import com.example.data.KitchenAppliance
import com.example.data.RecipeDraft
import com.example.data.RecipeVideoHelper
import com.example.ui.components.AiProviderSettingsDialog
import com.example.ui.components.BindVideoLinkDialog
import com.example.ui.components.CategoryPill
import com.example.ui.components.DishImageGenerateDialog
import com.example.ui.components.RecipeCoverImage
import com.example.ui.components.TutorialSearchLinksRow
import com.example.viewmodel.AiImageGenState
import com.example.viewmodel.AiRecipeGenState
import kotlinx.coroutines.launch

private val QUICK_DISH_SUGGESTIONS = listOf(
    "宫保鸡丁",
    "可乐鸡翅",
    "番茄肥牛锅",
    "宿舍电煮锅腊肠焖饭",
    "蒜蓉粉丝蒸虾",
    "冰箱里有鸡蛋、番茄、豆腐"
)

private val TASTE_STYLES = listOf(
    "家常下饭",
    "新手零失败",
    "少油减脂",
    "川湘香辣",
    "清淡暖胃"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiRecipeGeneratorScreen(
    genState: AiRecipeGenState,
    aiImageGenState: AiImageGenState,
    aiConfig: AiProviderConfig,
    ownedAppliances: Set<KitchenAppliance>,
    isBusy: Boolean,
    onBack: () -> Unit,
    onGenerate: (AiRecipeRequest) -> Unit,
    onGenerateDishCover: (DishImageRequest, (String) -> Unit) -> Unit,
    onCancelDishImageGeneration: () -> Unit,
    onReset: () -> Unit,
    onSaveAiConfig: (AiProviderConfig) -> Unit,
    onTestAiConnection: (AiProviderConfig, (Result<String>) -> Unit) -> Unit,
    onSaveDraft: (RecipeDraft) -> Unit,
    onOpenInEditor: (RecipeDraft) -> Unit,
    onOpenImportFallback: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var dishPrompt by rememberSaveable { mutableStateOf("") }
    var servings by rememberSaveable { mutableIntStateOf(2) }
    var selectedStyle by rememberSaveable { mutableStateOf(TASTE_STYLES.first()) }
    var adaptToGear by rememberSaveable { mutableStateOf(true) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Optional video & AI dish cover image attachment before saving generated recipe
    var attachedVideoUrl by remember(genState) { mutableStateOf("") }
    var attachedLocalVideoPath by remember(genState) { mutableStateOf("") }
    var attachedCoverImagePath by remember(genState) { mutableStateOf("") }
    var isCopyingVideo by remember { mutableStateOf(false) }
    var showBindLinkDialog by remember { mutableStateOf(false) }
    var showDishImageDialog by remember { mutableStateOf(false) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isCopyingVideo = true
                val result = RecipeVideoHelper.copyPickedVideoToInternalStorage(context, uri)
                isCopyingVideo = false
                result.onSuccess { savedPath ->
                    if (attachedLocalVideoPath.isNotBlank()) {
                        RecipeVideoHelper.deleteManagedLocalVideo(attachedLocalVideoPath)
                    }
                    attachedLocalVideoPath = savedPath
                    onNotify("已挂载本地教学短视频")
                }.onFailure { err ->
                    onNotify(err.localizedMessage ?: "导入本地视频失败")
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.ai_gen_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (attachedLocalVideoPath.isNotBlank()) {
                                RecipeVideoHelper.deleteManagedLocalVideo(attachedLocalVideoPath)
                            }
                            if (attachedCoverImagePath.isNotBlank()) {
                                ImageCodec.deleteManagedImage(context, attachedCoverImagePath)
                            }
                            onReset()
                            onBack()
                        },
                        modifier = Modifier.testTag("ai_gen_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier.testTag("ai_gen_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "配置 AI 接口"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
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
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "想做什么菜？或者冰箱里剩了什么？",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.ai_gen_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = dishPrompt,
                            onValueChange = { dishPrompt = it.take(120) },
                            label = { Text("菜名或现有食材") },
                            placeholder = { Text("例如：鱼香肉丝 / 只有鸡胸肉和西兰花") },
                            minLines = 2,
                            maxLines = 3,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_gen_dish_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QUICK_DISH_SUGGESTIONS.forEach { sample ->
                                AssistChip(
                                    onClick = { dishPrompt = sample },
                                    label = { Text(sample, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "口味与风格",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TASTE_STYLES.forEach { style ->
                                    FilterChip(
                                        selected = selectedStyle == style,
                                        onClick = { selectedStyle = style },
                                        label = { Text(style) }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "份量：$servings 人份",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { if (servings > 1) servings-- },
                                    enabled = servings > 1
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "减少份量")
                                }
                                Text(
                                    text = "$servings",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = { if (servings < 12) servings++ },
                                    enabled = servings < 12
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "增加份量")
                                }
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "适配我的现有厨具",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = ownedAppliances.joinToString(" · ") { it.shortLabel },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                                Switch(
                                    checked = adaptToGear,
                                    onCheckedChange = { adaptToGear = it }
                                )
                            }
                        }

                        Surface(
                            onClick = { showSettingsDialog = true },
                            color = if (aiConfig.isConfigured) {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                            },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_gen_provider_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = if (aiConfig.isConfigured) {
                                                "当前引擎：${aiConfig.preset().shortLabel} · ${aiConfig.modelName}"
                                            } else {
                                                "尚未配置 AI 接口密钥"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (aiConfig.isConfigured) {
                                                val imgPart = aiConfig.effectiveImageModel()
                                                    .takeIf { it.isNotEmpty() }
                                                    ?.let { " · 配图 $it" }
                                                    ?: "（仅保存在本机）"
                                                "密钥 ${aiConfig.maskedApiKey()}$imgPart"
                                            } else {
                                                "推荐智谱 GLM（Flash 免费·支持菜谱与配图），点击一键领 Key"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = if (aiConfig.isConfigured) "切换" else "去配置",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (attachedCoverImagePath.isNotBlank()) {
                                    ImageCodec.deleteManagedImage(context, attachedCoverImagePath)
                                    attachedCoverImagePath = ""
                                }
                                onGenerate(
                                    AiRecipeRequest(
                                        dishOrIngredients = dishPrompt,
                                        servings = servings,
                                        tastePreference = selectedStyle,
                                        adaptToOwnedAppliances = adaptToGear,
                                        ownedAppliances = ownedAppliances
                                    )
                                )
                            },
                            enabled = dishPrompt.isNotBlank() && genState !is AiRecipeGenState.Loading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("ai_gen_submit_button")
                        ) {
                            if (genState is AiRecipeGenState.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("AI 正在生成菜谱…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("一键生成私房菜谱")
                            }
                        }
                    }
                }
            }

            // Streaming Progress State
            if (genState is AiRecipeGenState.Loading) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = genState.stageText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (genState.receivedChars > 0) {
                                    Text(
                                        text = "${genState.receivedChars} 字",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
                    }
                }
            }

            // Error State with Actionable Recovery & External AI Import Fallback
            if (genState is AiRecipeGenState.Error) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = if (genState.isConfigMissing) "尚未配置 AI 接口" else "生成未能完成",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = genState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (genState.isConfigMissing) {
                                    Button(
                                        onClick = { showSettingsDialog = true },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("配置 AI 接口")
                                    }
                                    FilledTonalButton(
                                        onClick = onOpenImportFallback,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("免配置 · 去外部 AI 导入")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            onGenerate(
                                                AiRecipeRequest(
                                                    dishOrIngredients = dishPrompt,
                                                    servings = servings,
                                                    tastePreference = selectedStyle,
                                                    adaptToOwnedAppliances = adaptToGear,
                                                    ownedAppliances = ownedAppliances
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("重新生成")
                                    }
                                    OutlinedButton(
                                        onClick = { showSettingsDialog = true },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("检查接口配置")
                                    }
                                    TextButton(onClick = onOpenImportFallback) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("改用外部 AI 导入")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Generated Recipe Preview + Dish Illustration + Tutorial Video Linkage
            if (genState is AiRecipeGenState.Success) {
                val baseDraft = genState.draft
                val finalDraft = baseDraft.copy(
                    coverImagePath = attachedCoverImagePath,
                    videoUrl = attachedVideoUrl,
                    localVideoPath = attachedLocalVideoPath
                )

                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_gen_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "AI 菜谱已生成",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            ) {
                                RecipeCoverImage(
                                    coverImagePath = finalDraft.coverImagePath,
                                    coverImageBase64 = finalDraft.coverImageBase64,
                                    coverPreset = finalDraft.coverPreset,
                                    category = finalDraft.category,
                                    contentDescription = finalDraft.title,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (attachedCoverImagePath.isNotBlank()) {
                                    Surface(
                                        onClick = {
                                            ImageCodec.deleteManagedImage(context, attachedCoverImagePath)
                                            attachedCoverImagePath = ""
                                        },
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "移除配图",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    onCancelDishImageGeneration()
                                    showDishImageDialog = true
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_gen_dish_image_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (attachedCoverImagePath.isNotBlank()) {
                                        "换一张 AI 菜品配图"
                                    } else {
                                        "为这道菜生成 AI 成品配图"
                                    }
                                )
                            }

                            Text(
                                text = finalDraft.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CategoryPill(text = finalDraft.category.label)
                                CategoryPill(text = finalDraft.difficulty.label)
                                CategoryPill(text = "${finalDraft.cookTimeMinutes}分钟 · ${finalDraft.servings}人份")
                            }

                            if (finalDraft.summary.isNotBlank()) {
                                Text(
                                    text = finalDraft.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Ingredients Preview
                            if (finalDraft.ingredients.isNotEmpty()) {
                                Text(
                                    text = "食材清单（${finalDraft.ingredients.size} 项）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        finalDraft.ingredients.forEach { item ->
                                            Text(
                                                text = "• $item",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            // Steps Preview
                            if (finalDraft.steps.isNotEmpty()) {
                                Text(
                                    text = "烹饪步骤（${finalDraft.steps.size} 步）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    finalDraft.steps.forEachIndexed { idx, step ->
                                        Text(
                                            text = "${idx + 1}. $step",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (finalDraft.keyTips.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "私房秘诀：${finalDraft.keyTips}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            // Real Tutorial Video Linkage & Optional Binding
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OndemandVideo,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "配套真人教学视频 · 顺手绑定",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    TutorialSearchLinksRow(dishTitle = finalDraft.title)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                videoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                )
                                            },
                                            enabled = !isCopyingVideo,
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.VideoFile,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = when {
                                                    isCopyingVideo -> "导入中…"
                                                    attachedLocalVideoPath.isNotBlank() -> "已绑本地视频"
                                                    else -> "挂本地短视频"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { showBindLinkDialog = true },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Link,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (attachedVideoUrl.isNotBlank()) "已绑视频链接" else "贴视频链接",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            // Save / Edit actions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onSaveDraft(finalDraft) },
                                    enabled = !isBusy && !isCopyingVideo,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(50.dp)
                                        .testTag("ai_gen_direct_save_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("直接存入菜谱")
                                }
                                FilledTonalButton(
                                    onClick = { onOpenInEditor(finalDraft) },
                                    enabled = !isBusy && !isCopyingVideo,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("ai_gen_edit_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("进编辑器微调")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBindLinkDialog) {
        BindVideoLinkDialog(
            initialUrl = attachedVideoUrl,
            onDismiss = { showBindLinkDialog = false },
            onSave = { url ->
                showBindLinkDialog = false
                attachedVideoUrl = url
            }
        )
    }

    if (showDishImageDialog && genState is AiRecipeGenState.Success) {
        val previewDraft = genState.draft
        DishImageGenerateDialog(
            dishTitle = previewDraft.title,
            aiConfig = aiConfig,
            imageGenState = aiImageGenState,
            hasExistingCover = attachedCoverImagePath.isNotBlank(),
            onDismiss = {
                onCancelDishImageGeneration()
                showDishImageDialog = false
            },
            onGenerate = { style, customHint ->
                val request = DishImageRequest(
                    title = previewDraft.title,
                    summary = previewDraft.summary,
                    category = previewDraft.category,
                    ingredients = previewDraft.ingredients,
                    style = style,
                    customHint = customHint
                )
                onGenerateDishCover(request) { savedPath ->
                    if (attachedCoverImagePath.isNotBlank() && attachedCoverImagePath != savedPath) {
                        ImageCodec.deleteManagedImage(context, attachedCoverImagePath)
                    }
                    attachedCoverImagePath = savedPath
                    showDishImageDialog = false
                }
            },
            onOpenAiSettings = { showSettingsDialog = true }
        )
    }

    if (showSettingsDialog) {
        AiProviderSettingsDialog(
            initialConfig = aiConfig,
            onDismiss = { showSettingsDialog = false },
            onTestConnection = onTestAiConnection,
            onSave = { newConfig ->
                onSaveAiConfig(newConfig)
                showSettingsDialog = false
            }
        )
    }
}
