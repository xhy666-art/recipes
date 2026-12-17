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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiProviderConfig
import com.example.ai.DishImageRequest
import com.example.data.CoverPreset
import com.example.data.ImageCodec
import com.example.data.Recipe
import com.example.data.RecipeCategory
import com.example.data.RecipeDifficulty
import com.example.data.RecipeDraft
import com.example.data.RecipeVideoHelper
import com.example.ui.components.AiProviderSettingsDialog
import com.example.ui.components.DishImageGenerateDialog
import com.example.ui.components.RecipeCoverImage
import com.example.viewmodel.AiImageGenState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorScreen(
    existingRecipe: Recipe?,
    initialDraft: RecipeDraft? = null,
    aiConfig: AiProviderConfig,
    aiImageGenState: AiImageGenState,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSave: (RecipeDraft) -> Unit,
    onGenerateDishCover: (DishImageRequest, (String) -> Unit) -> Unit,
    onCancelDishImageGeneration: () -> Unit,
    onSaveAiConfig: (AiProviderConfig) -> Unit,
    onTestAiConnection: (AiProviderConfig, (Result<String>) -> Unit) -> Unit,
    onOpenImportScreen: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val seedKey = existingRecipe?.id ?: initialDraft?.hashCode()

    var title by remember(seedKey) {
        mutableStateOf(existingRecipe?.title ?: initialDraft?.title ?: "")
    }
    var summary by remember(seedKey) {
        mutableStateOf(existingRecipe?.summary ?: initialDraft?.summary ?: "")
    }
    var category by remember(seedKey) {
        mutableStateOf(
            existingRecipe?.categoryEnum() ?: initialDraft?.category ?: RecipeCategory.HOME_COOKING
        )
    }
    var difficulty by remember(seedKey) {
        mutableStateOf(
            existingRecipe?.difficultyEnum() ?: initialDraft?.difficulty ?: RecipeDifficulty.MEDIUM
        )
    }
    var cookTimeText by remember(seedKey) {
        mutableStateOf(
            (existingRecipe?.cookTimeMinutes?.toInt() ?: initialDraft?.cookTimeMinutes ?: 30).toString()
        )
    }
    var servingsText by remember(seedKey) {
        mutableStateOf(
            (existingRecipe?.servings?.toInt() ?: initialDraft?.servings ?: 2).toString()
        )
    }
    var keyTips by remember(seedKey) {
        mutableStateOf(existingRecipe?.keyTips ?: initialDraft?.keyTips ?: "")
    }
    var favorite by remember(seedKey) {
        mutableStateOf(existingRecipe?.favorite ?: initialDraft?.favorite ?: false)
    }
    var coverPreset by remember(seedKey) {
        mutableStateOf(
            existingRecipe?.coverPresetEnum() ?: initialDraft?.coverPreset ?: CoverPreset.BRAISED
        )
    }
    var coverImageBase64 by remember(seedKey) {
        mutableStateOf(existingRecipe?.coverImageBase64 ?: initialDraft?.coverImageBase64)
    }
    var coverImagePath by remember(seedKey) {
        mutableStateOf(existingRecipe?.coverImagePath ?: initialDraft?.coverImagePath ?: "")
    }
    var videoUrlInput by remember(seedKey) {
        mutableStateOf(existingRecipe?.videoUrl ?: initialDraft?.videoUrl ?: "")
    }
    var localVideoPath by remember(seedKey) {
        mutableStateOf(existingRecipe?.localVideoPath ?: initialDraft?.localVideoPath ?: "")
    }
    var isCopyingVideo by remember { mutableStateOf(false) }
    var videoStatusMessage by remember { mutableStateOf<String?>(null) }
    var titleError by remember { mutableStateOf<String?>(null) }
    var showDishImageDialog by remember { mutableStateOf(false) }
    var showAiSettingsDialog by remember { mutableStateOf(false) }

    val ingredients = remember(seedKey) {
        mutableStateListOf<String>().apply {
            val seed = existingRecipe?.ingredients ?: initialDraft?.ingredients.orEmpty()
            if (seed.isEmpty()) add("") else addAll(seed)
        }
    }
    val steps = remember(seedKey) {
        mutableStateListOf<String>().apply {
            val seed = existingRecipe?.steps ?: initialDraft?.steps.orEmpty()
            if (seed.isEmpty()) add("") else addAll(seed)
        }
    }

    // Zero-permission Android Photo Picker (Google Play compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = ImageCodec.savePickedImageAsWebp(context, uri)
                if (!savedPath.isNullOrBlank()) {
                    if (coverImagePath.isNotBlank() && coverImagePath != existingRecipe?.coverImagePath) {
                        ImageCodec.deleteManagedImage(context, coverImagePath)
                    }
                    coverImagePath = savedPath
                    coverImageBase64 = null
                }
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isCopyingVideo = true
                videoStatusMessage = null
                val result = RecipeVideoHelper.copyPickedVideoToInternalStorage(context, uri)
                isCopyingVideo = false
                result.onSuccess { copiedPath ->
                    if (localVideoPath.isNotBlank() && localVideoPath != existingRecipe?.localVideoPath) {
                        RecipeVideoHelper.deleteManagedLocalVideo(localVideoPath)
                    }
                    localVideoPath = copiedPath
                    videoStatusMessage = "已绑定本机短视频，保存后即可在菜谱页离线播放"
                }.onFailure { err ->
                    videoStatusMessage = err.localizedMessage ?: "导入本地短视频失败"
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
                        text = if (existingRecipe == null) {
                            stringResource(R.string.editor_new_recipe_title)
                        } else {
                            stringResource(R.string.editor_edit_recipe_title)
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onCancelDishImageGeneration()
                            if (coverImagePath.isNotBlank() && coverImagePath != existingRecipe?.coverImagePath) {
                                ImageCodec.deleteManagedImage(context, coverImagePath)
                            }
                            onBack()
                        },
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (existingRecipe == null && onOpenImportScreen != null) {
                        TextButton(
                            onClick = onOpenImportScreen,
                            modifier = Modifier.testTag("editor_open_import_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("粘贴导入")
                        }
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
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(185.dp)
                            .clip(MaterialTheme.shapes.large)
                    ) {
                        RecipeCoverImage(
                            coverImagePath = coverImagePath,
                            coverImageBase64 = coverImageBase64,
                            coverPreset = coverPreset,
                            category = category,
                            contentDescription = "菜谱封面预览",
                            modifier = Modifier.fillMaxSize()
                        )
                        if (coverImagePath.isNotBlank() || !coverImageBase64.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    if (coverImagePath.isNotBlank() && coverImagePath != existingRecipe?.coverImagePath) {
                                        ImageCodec.deleteManagedImage(context, coverImagePath)
                                    }
                                    coverImagePath = ""
                                    coverImageBase64 = null
                                },
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.editor_clear_photo),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (title.isBlank()) {
                                    titleError = "请先填写菜谱名称，再为菜品生成配图"
                                } else {
                                    onCancelDishImageGeneration()
                                    showDishImageDialog = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_generate_cover_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (coverImagePath.isNotBlank() || !coverImageBase64.isNullOrBlank()) {
                                    "AI 重绘配图"
                                } else {
                                    "AI 生成配图"
                                },
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_recipe_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "相册选成品图",
                                maxLines = 1
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CoverPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = coverImagePath.isBlank() && coverImageBase64 == null && coverPreset == preset,
                                onClick = {
                                    if (coverImagePath.isNotBlank() && coverImagePath != existingRecipe?.coverImagePath) {
                                        ImageCodec.deleteManagedImage(context, coverImagePath)
                                    }
                                    coverImagePath = ""
                                    coverImageBase64 = null
                                    coverPreset = preset
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(80)
                        titleError = null
                    },
                    label = { Text(stringResource(R.string.editor_title_label)) },
                    placeholder = { Text(stringResource(R.string.editor_title_hint)) },
                    isError = titleError != null,
                    supportingText = titleError?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recipe_title_input")
                )
            }

            item {
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it.take(300) },
                    label = { Text(stringResource(R.string.editor_summary_label)) },
                    placeholder = { Text(stringResource(R.string.editor_summary_hint)) },
                    minLines = 2,
                    maxLines = 4,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recipe_summary_input")
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.editor_category_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RecipeCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.editor_difficulty_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecipeDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = difficulty == diff,
                                onClick = { difficulty = diff },
                                label = { Text(diff.label) }
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = cookTimeText,
                        onValueChange = { cookTimeText = it.filter(Char::isDigit).take(4) },
                        label = { Text(stringResource(R.string.editor_time_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recipe_time_input")
                    )
                    OutlinedTextField(
                        value = servingsText,
                        onValueChange = { servingsText = it.filter(Char::isDigit).take(2) },
                        label = { Text(stringResource(R.string.editor_servings_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recipe_servings_input")
                    )
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "标记为招牌拿手菜",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "在菜谱首页可一键筛选查看",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = favorite,
                            onCheckedChange = { favorite = it }
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.editor_ingredients_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (ingredients.size < 50) {
                            OutlinedButton(
                                onClick = { ingredients.add("") },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("add_ingredient_row_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.editor_add_ingredient))
                            }
                        }
                    }

                    ingredients.forEachIndexed { idx, value ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { ingredients[idx] = it.take(120) },
                                placeholder = { Text(stringResource(R.string.editor_ingredient_hint)) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.weight(1f)
                            )
                            if (ingredients.size > 1) {
                                IconButton(onClick = { ingredients.removeAt(idx) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "移除食材",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.editor_steps_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (steps.size < 40) {
                            OutlinedButton(
                                onClick = { steps.add("") },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("add_step_row_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.editor_add_step))
                            }
                        }
                    }

                    steps.forEachIndexed { idx, value ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 14.dp, start = 4.dp)
                                )
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { steps[idx] = it.take(300) },
                                    placeholder = { Text(stringResource(R.string.editor_step_hint)) },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.weight(1f)
                                )
                                if (steps.size > 1) {
                                    IconButton(onClick = { steps.removeAt(idx) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "移除步骤",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = keyTips,
                    onValueChange = { keyTips = it.take(500) },
                    label = { Text(stringResource(R.string.editor_tips_label)) },
                    placeholder = { Text(stringResource(R.string.editor_tips_hint)) },
                    minLines = 2,
                    maxLines = 5,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recipe_tips_input")
                )
            }

            // Optional Video Attachment (Local Short Video + Video Link)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OndemandVideo,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "绑定教学短视频 / 视频链接（可选）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    videoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                },
                                enabled = !isCopyingVideo,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_pick_video_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VideoFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    when {
                                        isCopyingVideo -> "导入视频中…"
                                        localVideoPath.isNotBlank() -> "更换本机短视频"
                                        else -> "从相册选短视频"
                                    }
                                )
                            }
                            if (localVideoPath.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        if (localVideoPath != existingRecipe?.localVideoPath) {
                                            RecipeVideoHelper.deleteManagedLocalVideo(localVideoPath)
                                        }
                                        localVideoPath = ""
                                        videoStatusMessage = null
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("移除")
                                }
                            }
                        }

                        if (localVideoPath.isNotBlank()) {
                            Text(
                                text = videoStatusMessage ?: "已绑定 1 段本地短视频（支持离线直接播放）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        } else if (!videoStatusMessage.isNullOrBlank()) {
                            Text(
                                text = videoStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        val extractedUrl = remember(videoUrlInput) {
                            RecipeVideoHelper.extractVideoUrl(videoUrlInput)
                        }
                        OutlinedTextField(
                            value = videoUrlInput,
                            onValueChange = { videoUrlInput = it.take(800) },
                            label = { Text("教学视频链接（支持粘贴整段抖音/B站分享文案）") },
                            placeholder = { Text("例如：https://b23.tv/xxxx") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null
                                )
                            },
                            supportingText = if (extractedUrl.isNotBlank()) {
                                {
                                    Text("已识别：${RecipeVideoHelper.detectPlatformLabel(extractedUrl)}")
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_video_url_input")
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val trimmedTitle = title.trim()
                        if (trimmedTitle.isEmpty()) {
                            titleError = "请先填写菜谱名称"
                            return@Button
                        }
                        val minutes = (cookTimeText.toIntOrNull() ?: 30).coerceIn(1, 1440)
                        val servings = (servingsText.toIntOrNull() ?: 2).coerceIn(1, 50)
                        onSave(
                            RecipeDraft(
                                id = existingRecipe?.id,
                                title = trimmedTitle,
                                category = category,
                                difficulty = difficulty,
                                cookTimeMinutes = minutes,
                                servings = servings,
                                summary = summary.trim(),
                                ingredients = ingredients.map { it.trim() }.filter { it.isNotEmpty() },
                                steps = steps.map { it.trim() }.filter { it.isNotEmpty() },
                                keyTips = keyTips.trim(),
                                favorite = favorite,
                                coverPreset = coverPreset,
                                coverImageBase64 = coverImageBase64,
                                coverImagePath = coverImagePath,
                                videoUrl = RecipeVideoHelper.extractVideoUrl(videoUrlInput),
                                localVideoPath = localVideoPath
                            )
                        )
                    },
                    enabled = !isBusy && !isCopyingVideo,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_recipe_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.action_save),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }

    if (showDishImageDialog) {
        val hasExistingCover = coverImagePath.isNotBlank() || !coverImageBase64.isNullOrBlank()
        DishImageGenerateDialog(
            dishTitle = title,
            aiConfig = aiConfig,
            imageGenState = aiImageGenState,
            hasExistingCover = hasExistingCover,
            onDismiss = {
                onCancelDishImageGeneration()
                showDishImageDialog = false
            },
            onGenerate = { style, customHint ->
                val request = DishImageRequest(
                    title = title.trim(),
                    summary = summary.trim(),
                    category = category,
                    ingredients = ingredients.map { it.trim() }.filter { it.isNotEmpty() },
                    style = style,
                    customHint = customHint
                )
                onGenerateDishCover(request) { savedPath ->
                    if (coverImagePath.isNotBlank() &&
                        coverImagePath != existingRecipe?.coverImagePath &&
                        coverImagePath != savedPath
                    ) {
                        ImageCodec.deleteManagedImage(context, coverImagePath)
                    }
                    coverImagePath = savedPath
                    coverImageBase64 = null
                    showDishImageDialog = false
                }
            },
            onOpenAiSettings = { showAiSettingsDialog = true }
        )
    }

    if (showAiSettingsDialog) {
        AiProviderSettingsDialog(
            initialConfig = aiConfig,
            onDismiss = { showAiSettingsDialog = false },
            onTestConnection = onTestAiConnection,
            onSave = { newConfig ->
                onSaveAiConfig(newConfig)
                showAiSettingsDialog = false
            }
        )
    }
}
