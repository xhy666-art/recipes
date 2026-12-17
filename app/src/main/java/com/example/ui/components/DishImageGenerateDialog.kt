package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiProviderConfig
import com.example.ai.DishImageStyle
import com.example.viewmodel.AiImageGenState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DishImageGenerateDialog(
    dishTitle: String,
    aiConfig: AiProviderConfig,
    imageGenState: AiImageGenState,
    hasExistingCover: Boolean,
    onDismiss: () -> Unit,
    onGenerate: (DishImageStyle, String) -> Unit,
    onOpenAiSettings: () -> Unit,
    onPickFromGallery: (() -> Unit)? = null
) {
    var selectedStyle by remember { mutableStateOf(DishImageStyle.HOME_REALISTIC) }
    var customHint by remember { mutableStateOf("") }

    val isGenerating = imageGenState is AiImageGenState.Generating
    val needsConfig = !aiConfig.isConfigured || !aiConfig.isImageGenerationSupported

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "AI 为菜品配图",
                    style = MaterialTheme.typography.titleLarge
                )
                if (dishTitle.isNotBlank()) {
                    Text(
                        text = "《${dishTitle.trim()}》",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Provider / image model status banner
                Surface(
                    color = if (needsConfig) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = when {
                                        !aiConfig.isConfigured -> "尚未配置 AI 接口密钥"
                                        !aiConfig.isImageGenerationSupported ->
                                            "${aiConfig.preset().shortLabel} 暂未设置配图模型"
                                        else ->
                                            "配图引擎：${aiConfig.preset().shortLabel} · ${aiConfig.effectiveImageModel()}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        !aiConfig.isConfigured ->
                                            "智谱 GLM 同一个 API Key 可免费生成菜谱和 cogview-3-flash 菜品配图"
                                        !aiConfig.isImageGenerationSupported ->
                                            "推荐切换为「智谱 GLM」（免费 cogview-3-flash）或「硅基流动」（免费 Kolors）"
                                        else ->
                                            "自动下载并转为本地 WebP 保存，离线浏览与完整备份均保留"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = onOpenAiSettings,
                            enabled = !isGenerating,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(if (needsConfig) "去配置" else "切换")
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "选择配图风格",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DishImageStyle.entries.forEach { style ->
                            FilterChip(
                                selected = selectedStyle == style,
                                onClick = { if (!isGenerating) selectedStyle = style },
                                enabled = !isGenerating,
                                label = { Text(style.label) }
                            )
                        }
                    }
                    Text(
                        text = selectedStyle.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = customHint,
                    onValueChange = { customHint = it.take(80) },
                    enabled = !isGenerating,
                    label = { Text("画面细节补充（可选）") },
                    placeholder = { Text("例如：白瓷深盘、撒葱花芝麻、热气腾腾") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dish_image_hint_input")
                )

                if (isGenerating) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "正在绘制《${imageGenState.dishTitle}》配图并保存到本地（约 5~15 秒）…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
                    }
                }

                if (imageGenState is AiImageGenState.Error) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = imageGenState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            if (imageGenState.isConfigError) {
                                TextButton(
                                    onClick = onOpenAiSettings,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("立即去配置 / 切换接口")
                                }
                            }
                        }
                    }
                }

                if (onPickFromGallery != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onPickFromGallery()
                        },
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("改从相册选成品图")
                    }
                }
            }
        },
        confirmButton = {
            if (needsConfig) {
                Button(
                    onClick = onOpenAiSettings,
                    modifier = Modifier.testTag("dish_image_go_settings_button")
                ) {
                    Text("去配置接口")
                }
            } else {
                Button(
                    onClick = { onGenerate(selectedStyle, customHint.trim()) },
                    enabled = !isGenerating && dishTitle.isNotBlank(),
                    modifier = Modifier.testTag("dish_image_confirm_button")
                ) {
                    Text(if (hasExistingCover) "重新生成配图" else "开始生成配图")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isGenerating) "取消生成" else "关闭")
            }
        }
    )
}
