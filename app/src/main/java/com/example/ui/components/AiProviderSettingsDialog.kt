package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderPreset

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiProviderSettingsDialog(
    initialConfig: AiProviderConfig,
    onDismiss: () -> Unit,
    onTestConnection: (AiProviderConfig, (Result<String>) -> Unit) -> Unit,
    onSave: (AiProviderConfig) -> Unit
) {
    val context = LocalContext.current
    var selectedPreset by remember(initialConfig) {
        mutableStateOf(initialConfig.preset())
    }
    var baseUrl by remember(initialConfig) {
        mutableStateOf(initialConfig.baseUrl)
    }
    var modelName by remember(initialConfig) {
        mutableStateOf(initialConfig.modelName)
    }
    var imageModelName by remember(initialConfig) {
        mutableStateOf(initialConfig.effectiveImageModel())
    }
    var apiKey by remember(initialConfig) {
        mutableStateOf(initialConfig.apiKey)
    }
    var showApiKey by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Result<String>?>(null) }

    val draftConfig = AiProviderConfig(
        presetId = selectedPreset.id,
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        modelName = modelName.trim(),
        imageModelName = imageModelName.trim()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "配置 AI 接口（BYOK）",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "选择服务商预设，或填写任意兼容 OpenAI 接口的服务（同一密钥可同时生成菜谱与配图）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProviderPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = {
                                selectedPreset = preset
                                baseUrl = preset.defaultBaseUrl
                                modelName = preset.defaultModel
                                imageModelName = preset.defaultImageModel
                                testResult = null
                            },
                            label = {
                                Text(
                                    text = preset.shortLabel,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${selectedPreset.displayName}\n${selectedPreset.helpHint}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (selectedPreset.consoleUrl.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(selectedPreset.consoleUrl)
                                        ).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (selectedPreset.isFreeRecommended) {
                                        "前往官网免费领取 API Key"
                                    } else {
                                        "前往官网控制台获取 API Key"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        testResult = null
                    },
                    label = { Text("API Key") },
                    placeholder = { Text(selectedPreset.keyHint) },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showApiKey) "隐藏密钥" else "显示密钥"
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_api_key_input")
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        testResult = null
                    },
                    label = { Text("接口地址 (Base URL)") },
                    placeholder = { Text(selectedPreset.defaultBaseUrl) },
                    supportingText = {
                        val resolved = draftConfig.normalizedCompletionsUrl()
                        if (resolved.isNotBlank()) {
                            Text("请求端点：$resolved", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_base_url_input")
                )

                OutlinedTextField(
                    value = modelName,
                    onValueChange = {
                        modelName = it
                        testResult = null
                    },
                    label = { Text("模型名称 (Model)") },
                    placeholder = { Text(selectedPreset.defaultModel) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_model_input")
                )

                if (selectedPreset.suggestedModels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        selectedPreset.suggestedModels.forEach { suggested ->
                            AssistChip(
                                onClick = {
                                    modelName = suggested
                                    testResult = null
                                },
                                label = {
                                    Text(
                                        text = if (modelName.trim() == suggested) "✓ $suggested" else suggested,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = imageModelName,
                    onValueChange = { imageModelName = it },
                    label = { Text("菜品配图模型 (Image Model，可选)") },
                    placeholder = {
                        Text(selectedPreset.defaultImageModel.ifEmpty { "暂未内置，推荐智谱 cogview-3-flash" })
                    },
                    supportingText = {
                        val activeImgModel = draftConfig.effectiveImageModel()
                        val imagesEndpoint = draftConfig.normalizedImagesUrl()
                        Text(
                            text = if (activeImgModel.isNotEmpty() && imagesEndpoint.isNotEmpty()) {
                                "配图接口：$imagesEndpoint（模型：$activeImgModel）"
                            } else {
                                "该服务商暂未配置生图模型；切换「智谱 GLM」可免费使用 cogview-3-flash 配图"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_image_model_input")
                )

                if (selectedPreset.suggestedImageModels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        selectedPreset.suggestedImageModels.forEach { suggestedImg ->
                            AssistChip(
                                onClick = { imageModelName = suggestedImg },
                                label = {
                                    val labelText = if (suggestedImg == "cogview-3-flash" || suggestedImg == "Kwai-Kolors/Kolors") {
                                        "$suggestedImg（免费）"
                                    } else {
                                        suggestedImg
                                    }
                                    Text(
                                        text = if (draftConfig.effectiveImageModel() == suggestedImg) {
                                            "✓ $labelText"
                                        } else {
                                            labelText
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        isTesting = true
                        testResult = null
                        onTestConnection(draftConfig) { result ->
                            isTesting = false
                            testResult = result
                        }
                    },
                    enabled = !isTesting && draftConfig.isConfigured,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_settings_test_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("正在测试接口连接…")
                    } else {
                        Text("测试连接")
                    }
                }

                testResult?.let { result ->
                    val ok = result.isSuccess
                    val message = result.getOrElse { it.localizedMessage ?: "连接失败" }
                    Surface(
                        color = if (ok) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = if (ok) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Text(
                    text = "隐私说明：API Key 仅加密保存在本机应用私有存储中，不会上传到任何第三方服务器，也不会写入导出备份文件。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draftConfig) },
                enabled = baseUrl.isNotBlank() && modelName.isNotBlank(),
                modifier = Modifier.testTag("ai_settings_save_button")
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
