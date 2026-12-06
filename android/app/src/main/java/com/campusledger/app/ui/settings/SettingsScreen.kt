package com.campusledger.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.BuildConfig
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.ui.ai.AiPresets

/**
 * 设置页（底部导航第四 Tab）：
 * 1. AI 消费顾问入口 + 自定义模型配置（支持一键自动拉取模型 ID 列表）
 * 2. 预算与记账偏好（本月总预算、预警阈值、OCR 默认模式、默认支出分类）
 * 3. 外观与隐私（浅色/深色/跟随系统主题、金额隐私遮挡、OCR 临时缓存清理）
 * 4. 演示数据与账号管理（已按上线运营要求隐去后端服务器地址设置）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAiAdvisor: () -> Unit,
    onLoggedOut: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showClearDemoConfirm by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var budgetInput by remember { mutableStateOf("") }
    var budgetError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize(context.cacheDir)
    }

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
        AiAdvisorEntryCard(
            uiState = uiState,
            onOpenAiAdvisor = onOpenAiAdvisor
        )

        AiConfigCard(uiState = uiState, viewModel = viewModel)

        BudgetAndBookkeepingCard(
            uiState = uiState,
            viewModel = viewModel,
            onEditBudget = {
                budgetInput = uiState.currentMonthBudgetCents
                    ?.takeIf { it > 0 }
                    ?.let { MoneyFormat.formatCents(it, withSymbol = false) }
                    .orEmpty()
                budgetError = null
                showBudgetDialog = true
            }
        )

        AppearanceAndPrivacyCard(
            uiState = uiState,
            viewModel = viewModel,
            onClearCache = { viewModel.clearImageCache(context.cacheDir) }
        )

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

    if (uiState.showModelPicker) {
        ModelPickerDialog(
            models = uiState.availableModels,
            currentModel = uiState.aiModelName,
            onSelect = viewModel::selectFetchedModel,
            onDismiss = viewModel::dismissModelPicker
        )
    }

    if (showBudgetDialog) {
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text("设置本月消费总预算") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "设置后将在洞察页实时展示预算进度，超出预算时立即提醒你注意消费。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1000", "1500", "2000", "2500", "3000").forEach { preset ->
                            AssistChip(
                                onClick = {
                                    budgetInput = preset
                                    budgetError = null
                                },
                                label = { Text("¥$preset") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = budgetInput,
                        onValueChange = {
                            budgetInput = it
                            budgetError = null
                        },
                        label = { Text("总预算金额（元）") },
                        placeholder = { Text("例如：1500") },
                        singleLine = true,
                        isError = budgetError != null
                    )
                    budgetError?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isSavingBudget,
                    onClick = {
                        val cents = MoneyFormat.parseYuanToCents(budgetInput)
                        if (cents == null) {
                            budgetError = "请输入大于 0 的金额，最多两位小数"
                        } else {
                            viewModel.saveCurrentMonthBudget(cents) { showBudgetDialog = false }
                        }
                    }
                ) {
                    Text(if (uiState.isSavingBudget) "保存中…" else "保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBudgetDialog = false }) {
                    Text("取消")
                }
            }
        )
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

// ---------------- 1. AI 消费顾问主入口 ----------------

@Composable
private fun AiAdvisorEntryCard(
    uiState: SettingsUiState,
    onOpenAiAdvisor: () -> Unit
) {
    val preset = AiPresets.findById(uiState.presetId)
    val statusText = if (uiState.isOnlineAiConfigured) {
        "已就绪：${preset.displayName} · ${uiState.aiModelName}"
    } else {
        "未配置 API Key（支持免费离线规则简报，配好 Key 可解锁大模型深度洞察）"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "AI 消费顾问",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(
                text = "支持按月智能复盘消费结构、微信/支付宝导出账单强脱敏分析与三种人设建议。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
            Button(
                onClick = onOpenAiAdvisor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("进入 AI 消费顾问")
            }
        }
    }
}

// ---------------- 2. AI 模型配置（含自动拉取模型） ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiConfigCard(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val currentPreset = AiPresets.findById(uiState.presetId)
    var expanded by remember { mutableStateOf(!uiState.isOnlineAiConfigured) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 模型与接口配置",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (expanded) {
                            "填写 Base URL 与 Key 后可一键自动拉取可用模型 ID"
                        } else {
                            "${currentPreset.displayName} · ${uiState.aiModelName.ifBlank { "未选模型" }}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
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
                    enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = uiState.aiApiKey,
                    onValueChange = viewModel::updateAiApiKey,
                    label = { Text("API Key") },
                    singleLine = true,
                    enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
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

                OutlinedTextField(
                    value = uiState.aiModelName,
                    onValueChange = viewModel::updateAiModelName,
                    label = { Text("Model Name（模型 ID）") },
                    placeholder = { Text("deepseek-chat") },
                    singleLine = true,
                    enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = viewModel::fetchAvailableModels,
                    enabled = !uiState.isFetchingModels && !uiState.isTestingAi,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.isFetchingModels) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("正在拉取可用模型…")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("自动拉取模型列表（免查文档）")
                    }
                }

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
                        enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存配置")
                    }
                    OutlinedButton(
                        onClick = viewModel::testAiConnection,
                        enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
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
}

@Composable
private fun ModelPickerDialog(
    models: List<String>,
    currentModel: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val keyword = query.trim().lowercase()
        if (keyword.isEmpty()) models else models.filter { it.lowercase().contains(keyword) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择模型（共 ${models.size} 个）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索模型 ID") },
                    placeholder = { Text("例如：deepseek / qwen / glm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = "没有匹配的模型，试试换个关键词。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        items(filtered, key = { it }) { modelId ->
                            val isSelected = modelId == currentModel
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(modelId) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (isSelected) "✓ $modelId" else modelId,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

// ---------------- 3. 预算与记账实用偏好 ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetAndBookkeepingCard(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onEditBudget: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "预算与记账偏好",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "本月消费总预算", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = uiState.currentMonthBudgetCents?.let {
                            if (uiState.hideAmounts) "当前已设：¥****" else "当前已设：${MoneyFormat.formatCents(it)}"
                        } ?: "尚未设置（建议设定以开启超支提醒）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onEditBudget) {
                    Text(if (uiState.currentMonthBudgetCents != null) "修改" else "去设置")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "预算提前预警阈值",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "本月消费达到该比例时，洞察页将提前给出黄色预警提示。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(70, 80, 90).forEach { percent ->
                        FilterChip(
                            selected = uiState.budgetWarningPercent == percent,
                            onClick = { viewModel.selectBudgetWarningPercent(percent) },
                            label = { Text("$percent%") }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "OCR 默认识别模式", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "auto" to "智能自动",
                        "receipt" to "纸质小票",
                        "takeout" to "外卖截图"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = uiState.defaultOcrMode == value,
                            onClick = { viewModel.selectDefaultOcrMode(value) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "记一笔默认支出分类", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "餐饮" to "餐饮",
                        "饮品零食" to "饮品零食",
                        "日用" to "日用",
                        "交通" to "交通",
                        "" to "每次手选"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = uiState.defaultExpenseCategory == value,
                            onClick = { viewModel.selectDefaultExpenseCategory(value) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}

// ---------------- 4. 外观与隐私设置 ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceAndPrivacyCard(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onClearCache: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "外观与隐私",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "主题模式", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "system" to "跟随系统",
                        "light" to "浅色模式",
                        "dark" to "深色模式"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = uiState.themeMode == mode,
                            onClick = { viewModel.selectThemeMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "金额隐私遮挡", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "开启后洞察页与账单金额显示为 ¥****，在教室/宿舍更安心",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = uiState.hideAmounts,
                    onCheckedChange = { viewModel.toggleHideAmounts() }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "清理本地 OCR 图片缓存", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "当前占用：${uiState.cacheSizeText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onClearCache,
                    enabled = !uiState.isClearingCache
                ) {
                    Text(if (uiState.isClearingCache) "清理中…" else "一键清理")
                }
            }
        }
    }
}

// ---------------- 5. 演示数据 ----------------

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

// ---------------- 6. 账号与关于 ----------------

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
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
                }
                Text(
                    text = "轻账校园 v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onLogout,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(text = "退出登录", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
