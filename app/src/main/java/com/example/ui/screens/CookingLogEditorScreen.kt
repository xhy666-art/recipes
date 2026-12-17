package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CookingLogDraft
import com.example.data.HeatControl
import com.example.data.ImageCodec
import com.example.data.Recipe
import com.example.data.SeasoningBalance
import com.example.ui.components.LocalAsyncPhoto
import kotlinx.coroutines.launch

private val QUICK_TWEAK_PROMPTS = listOf(
    "下次少放半勺盐",
    "小火多焖 5 分钟",
    "最后大火收汁更香",
    "糖量减少三分之一",
    "出锅前加葱花提香"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookingLogEditorScreen(
    recipes: List<Recipe>,
    preselectedRecipeId: String?,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSave: (CookingLogDraft) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedRecipeId by remember(preselectedRecipeId, recipes) {
        mutableStateOf(
            preselectedRecipeId?.takeIf { id -> recipes.any { it.id == id } }
                ?: recipes.firstOrNull()?.id
                ?: ""
        )
    }
    var rating by remember { mutableIntStateOf(4) }
    var heatControl by remember { mutableStateOf(HeatControl.JUST_RIGHT) }
    var seasoningBalance by remember { mutableStateOf(SeasoningBalance.JUST_RIGHT) }
    var whatWorked by remember { mutableStateOf("") }
    var nextAdjustment by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf("") }
    var syncAdjustmentToRecipe by remember { mutableStateOf(true) }

    val selectedRecipe = recipes.firstOrNull { it.id == selectedRecipeId }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = ImageCodec.savePickedImageAsWebp(context, uri)
                if (!savedPath.isNullOrBlank()) {
                    if (photoPath.isNotBlank()) {
                        ImageCodec.deleteManagedImage(context, photoPath)
                    }
                    photoPath = savedPath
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
                        text = stringResource(R.string.review_editor_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (photoPath.isNotBlank()) {
                                ImageCodec.deleteManagedImage(context, photoPath)
                            }
                            onBack()
                        },
                        modifier = Modifier.testTag("review_editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (recipes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "请先创建至少一道私房菜谱，再来记录试做复盘。",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onBack) {
                    Text(stringResource(R.string.action_back))
                }
            }
            return@Scaffold
        }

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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.review_select_recipe),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recipes.forEach { recipe ->
                            FilterChip(
                                selected = selectedRecipeId == recipe.id,
                                onClick = { selectedRecipeId = recipe.id },
                                label = { Text(recipe.title) }
                            )
                        }
                    }
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${stringResource(R.string.review_rating_label)}（$rating / 5）",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (star in 1..5) {
                                IconButton(
                                    onClick = { rating = star },
                                    modifier = Modifier.testTag("rating_star_$star")
                                ) {
                                    Icon(
                                        imageVector = if (star <= rating) {
                                            Icons.Rounded.Star
                                        } else {
                                            Icons.Rounded.StarOutline
                                        },
                                        contentDescription = "评分 $star 星",
                                        tint = if (star <= rating) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.review_heat_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HeatControl.entries.forEach { heat ->
                            FilterChip(
                                selected = heatControl == heat,
                                onClick = { heatControl = heat },
                                label = { Text(heat.label) }
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.review_seasoning_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SeasoningBalance.entries.forEach { balance ->
                            FilterChip(
                                selected = seasoningBalance == balance,
                                onClick = { seasoningBalance = balance },
                                label = { Text(balance.label) }
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (photoPath.isNotBlank()) {
                        LocalAsyncPhoto(
                            imagePath = photoPath,
                            legacyBase64 = null,
                            contentDescription = "本次成品照片预览",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                                .clip(MaterialTheme.shapes.large),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_review_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.review_pick_photo))
                        }
                        if (photoPath.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    ImageCodec.deleteManagedImage(context, photoPath)
                                    photoPath = ""
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除成品照",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = whatWorked,
                    onValueChange = { whatWorked = it.take(400) },
                    label = { Text(stringResource(R.string.review_what_worked_label)) },
                    placeholder = { Text(stringResource(R.string.review_what_worked_hint)) },
                    minLines = 2,
                    maxLines = 4,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("review_what_worked_input")
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nextAdjustment,
                        onValueChange = { nextAdjustment = it.take(400) },
                        label = { Text(stringResource(R.string.review_next_adjustment_label)) },
                        placeholder = { Text(stringResource(R.string.review_next_adjustment_hint)) },
                        minLines = 2,
                        maxLines = 4,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("review_next_adjustment_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        QUICK_TWEAK_PROMPTS.forEach { snippet ->
                            AssistChip(
                                onClick = {
                                    nextAdjustment = if (nextAdjustment.isBlank()) {
                                        snippet
                                    } else {
                                        "$nextAdjustment；$snippet".take(400)
                                    }
                                },
                                label = { Text("+ $snippet") }
                            )
                        }
                    }
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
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
                        Text(
                            text = stringResource(R.string.review_sync_tips_switch),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = syncAdjustmentToRecipe,
                            onCheckedChange = { syncAdjustmentToRecipe = it }
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val recipe = selectedRecipe ?: return@Button
                        onSave(
                            CookingLogDraft(
                                recipe = recipe,
                                rating = rating,
                                heatControl = heatControl,
                                seasoningBalance = seasoningBalance,
                                whatWorked = whatWorked.trim(),
                                nextAdjustment = nextAdjustment.trim(),
                                photoBase64 = null,
                                syncAdjustmentToRecipe = syncAdjustmentToRecipe,
                                photoPath = photoPath
                            )
                        )
                    },
                    enabled = !isBusy && selectedRecipe != null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_review_button")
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
}
