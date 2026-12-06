package com.campusledger.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.BuildConfig
import com.campusledger.app.ui.ai.AiPresets

/**
 * 设置页：AI 多厂商配置、后端服务器地址、演示数据管理、账号与退出登录。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onLoggedOut: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDemoConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AiConfigCard(uiState = uiState, viewModel = viewModel)

        ServerCard(uiState = uiState, viewModel = viewModel)

        DemoDataCard(
            uiState = uiState,
            onLoadDemo = viewModel::loadDemoData,
            onRequestClear = { showClearDemoConfirm = true }
        )

        AccountCard(
            username = uiState.username,
            onLogout = {
                viewModel.logout()
                onLoggedOut()
            }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showClearDemoConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDemoConfirm = false },
            title = { Text("清空演示数据") },
            text = { Text("仅清除模拟数据，保留你自己的真实账单与预算。确定继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDemoConfirm = false
                        viewModel.clearDemoData()
                    }
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDemoConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

// ---------------- 1. AI 配置 ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiConfigCard(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val currentPreset = AiPresets.findById(uiState.presetId)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "自定义 AI 模型配置",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiPresets.all.forEach { preset ->
                    FilterChip(
                        selected = uiState.presetId == preset.id,
                        onClick = { viewModel.selectPreset(preset.id) },
                        label = { Text(preset.displayName) }
                    )
                }
            }

            if (currentPreset.hint.isNotBlank()) {
                Text(
                    text = currentPreset.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = uiState.aiBaseUrl,
                onValueChange = viewModel::updateAiBaseUrl,
                label = { Text("Base URL") },
                placeholder = { Text("https://api.deepseek.com/v1") },
                singleLine = true,
                enabled = !uiState.isTestingAi,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = uiState.aiModelName,
                onValueChange = viewModel::updateAiModelName,
                label = { Text("Model Name") },
                placeholder = { Text("deepseek-chat") },
                singleLine = true,
                enabled = !uiState.isTestingAi,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = uiState.aiApiKey,
                onValueChange = viewModel::updateAiApiKey,
                label = { Text("API Key") },
                singleLine = true,
                enabled = !uiState.isTestingAi,
                visualTransformation = if (uiState.apiKeyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = viewModel::toggleApiKeyVisible) {
                        Icon(
                            imageVector = if (uiState.apiKeyVisible) {
                                Icons.Filled.VisibilityOff
                            } else {
                                Icons.Filled.Visibility
                            },
                            contentDescription = if (uiState.apiKeyVisible) "隐藏密钥" else "显示密钥"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "密钥仅使用 Android EncryptedSharedPreferences 加密存于本机，后端绝不落盘。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "默认开启隐私脱敏",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = uiState.aiDesensitized,
                    onCheckedChange = { viewModel.toggleDesensitized() }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = viewModel::saveAiConfig,
                    enabled = !uiState.isTestingAi,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存配置")
                }
                OutlinedButton(
                    onClick = viewModel::testAiConnection,
                    enabled = !uiState.isTestingAi,
                    modifier = Modifier.weight(1f)
                ) {
                    if (uiState.isTestingAi) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (uiState.isTestingAi) "测试中…" else "测试连接")
                }
            }

            uiState.aiTestMessage?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = if (uiState.aiTestIsError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (uiState.aiTestIsError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

// ---------------- 2. 后端服务器 ----------------

@Composable
private fun ServerCard(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "后端服务器地址",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = uiState.serverUrlInput,
                onValueChange = viewModel::updateServerUrlInput,
                label = { Text("后端地址（以 / 结尾）") },
                placeholder = { Text(BuildConfig.DEFAULT_API_BASE_URL) },
                singleLine = true,
                enabled = !uiState.isTestingServer,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "安装包内置默认：${BuildConfig.DEFAULT_API_BASE_URL}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = viewModel::saveAndTestServer,
                enabled = !uiState.isTestingServer,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isTestingServer) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    if (uiState.isTestingServer) "测试中…" else "保存并测试连接（/health）"
                )
            }

            if (uiState.serverUrlInput.trim() != BuildConfig.DEFAULT_API_BASE_URL) {
                OutlinedButton(
                    onClick = viewModel::resetServerToDefault,
                    enabled = !uiState.isTestingServer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("恢复内置默认地址")
                }
            }

            uiState.serverMessage?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = if (uiState.serverIsError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (uiState.serverIsError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

// ---------------- 3. 演示数据 ----------------

@Composable
private fun DemoDataCard(
    uiState: SettingsUiState,
    onLoadDemo: () -> Unit,
    onRequestClear: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "演示数据管理",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "载入一套模拟大学生账单、预算与分账数据，快速体验洞察与分账功能。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onLoadDemo,
                    enabled = !uiState.isWorkingDemo,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("一键载入模拟数据")
                }
                OutlinedButton(
                    onClick = onRequestClear,
                    enabled = !uiState.isWorkingDemo,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("清空演示数据")
                }
            }

            if (uiState.isWorkingDemo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "正在处理演示数据…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------- 4. 账号 ----------------

@Composable
private fun AccountCard(username: String, onLogout: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "当前账号",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = username.ifBlank { "未登录" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Button(
                onClick = onLogout,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(text = "退出登录", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
