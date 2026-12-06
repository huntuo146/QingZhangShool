package com.campusledger.app.ui.bills

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import java.time.LocalDate
import kotlin.math.abs

private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")

/**
 * 个人记账 OCR 预填草稿：由小票 / 外卖截图识别生成，
 * 直接带入 [AddEditBillSheet] 供用户微调后保存为个人支出账单。
 */
data class PersonalOcrBillDraft(
    val id: Long = System.currentTimeMillis(),
    val itemDesc: String = "",
    val amountCents: Int = 0,
    val merchant: String = "",
    val note: String = "",
    val category: String = "",
    val detectedMode: String = "receipt",
    val recognizedItemCount: Int = 0,
    val diffCents: Int? = null
)

/**
 * 通用"记一笔 / 编辑账单"底部弹窗，洞察页与账单页共用。
 *
 * - `existingBill == null`：新增模式，底部按钮为"保存记一笔"
 * - `existingBill != null`：编辑模式，额外出现商户规则复选框、历史回刷与删除按钮
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditBillSheet(
    existingBill: BillOut? = null,
    ocrDraft: PersonalOcrBillDraft? = null,
    defaultExpenseCategory: String = "",
    categories: CategoriesResponse?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreateBill: (BillCreateRequest) -> Unit,
    onPatchBill: ((billId: Int, request: BillPatchRequest) -> Unit)? = null,
    onDeleteBill: ((billId: Int) -> Unit)? = null,
    onCreateCategory: (direction: String, name: String, onCreated: (String) -> Unit) -> Unit,
    onDeleteCategory: (categoryId: Int) -> Unit
) {
    val isEditing = existingBill != null
    val stateKey: Any = existingBill?.id ?: ocrDraft?.id ?: -1

    var direction by remember(stateKey) {
        mutableStateOf(existingBill?.direction?.ifBlank { "expense" } ?: "expense")
    }
    var itemDesc by remember(stateKey) {
        mutableStateOf(existingBill?.itemDesc ?: ocrDraft?.itemDesc.orEmpty())
    }
    var amountText by remember(stateKey) {
        mutableStateOf(
            (existingBill?.amountCents ?: ocrDraft?.amountCents)
                ?.takeIf { it > 0 }
                ?.let { MoneyFormat.formatCents(it, withSymbol = false) }
                .orEmpty()
        )
    }
    var occurredAtText by remember(stateKey) {
        mutableStateOf(
            existingBill?.occurredAt?.take(10)?.takeIf { it.isNotBlank() }
                ?: LocalDate.now().toString()
        )
    }
    var merchant by remember(stateKey) {
        mutableStateOf(existingBill?.merchant ?: ocrDraft?.merchant.orEmpty())
    }
    var note by remember(stateKey) {
        mutableStateOf(existingBill?.note ?: ocrDraft?.note.orEmpty())
    }
    var category by remember(stateKey) {
        mutableStateOf(
            existingBill?.category
                ?: ocrDraft?.category?.ifBlank { defaultExpenseCategory }
                ?: defaultExpenseCategory
        )
    }

    var rememberRule by remember(stateKey) { mutableStateOf(false) }
    var applyToHistory by remember(stateKey) { mutableStateOf(false) }

    var amountError by remember(stateKey) { mutableStateOf<String?>(null) }
    var formError by remember(stateKey) { mutableStateOf<String?>(null) }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingDeleteCategoryId by remember { mutableStateOf<Int?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var categoryDialogError by remember { mutableStateOf<String?>(null) }

    val presets = if (direction == "income") {
        categories?.incomePresets.orEmpty()
    } else {
        categories?.expensePresets.orEmpty()
    }
    val customCategories = categories?.customCategories.orEmpty().filter { it.direction == direction }

    fun submit() {
        val trimmedDesc = itemDesc.trim()
        val trimmedCategory = category.trim()
        val cents = MoneyFormat.parseYuanToCents(amountText)
        val dateText = occurredAtText.trim()

        when {
            trimmedDesc.isEmpty() -> {
                formError = "请填写物品 / 消费名称"
                amountError = null
            }

            cents == null -> {
                formError = null
                amountError = "请输入大于 0 的金额，最多两位小数"
            }

            trimmedCategory.isEmpty() -> {
                formError = "请选择一个分类"
                amountError = null
            }

            dateText.isNotEmpty() && !isValidDate(dateText) -> {
                formError = "日期格式应为 YYYY-MM-DD"
                amountError = null
            }

            else -> {
                formError = null
                amountError = null
                val occurredIso = if (dateText.isEmpty()) null else "${dateText}T12:00:00Z"

                if (isEditing && existingBill != null) {
                    onPatchBill?.invoke(
                        existingBill.id,
                        BillPatchRequest(
                            occurredAt = occurredIso,
                            direction = direction,
                            amountCents = cents,
                            merchant = merchant.trim(),
                            itemDesc = trimmedDesc,
                            category = trimmedCategory,
                            note = note.trim(),
                            rememberRule = rememberRule,
                            applyToHistory = applyToHistory
                        )
                    )
                } else {
                    onCreateBill(
                        BillCreateRequest(
                            occurredAt = occurredIso,
                            direction = direction,
                            amountCents = cents,
                            itemDesc = trimmedDesc,
                            merchant = merchant.trim(),
                            category = trimmedCategory,
                            note = note.trim()
                        )
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = when {
                    isEditing -> "编辑账单"
                    ocrDraft != null -> "OCR 扫图记一笔"
                    else -> "记一笔"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            if (!isEditing && ocrDraft != null) {
                val modeLabel = if (ocrDraft.detectedMode == "takeout") "外卖截图" else "小票识别"
                val diffNote = ocrDraft.diffCents
                    ?.takeIf { abs(it) > 0 }
                    ?.let { "（明细与实付差额 ${MoneyFormat.formatCents(it)}，请核对实付总额）" }
                    .orEmpty()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Text(
                        text = "已通过 $modeLabel 自动填充（共识别 ${ocrDraft.recognizedItemCount} 项），核对金额与分类后保存即可。$diffNote",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            TabRow(
                selectedTabIndex = if (direction == "income") 1 else 0,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(
                    selected = direction != "income",
                    onClick = {
                        direction = "expense"
                        category = ""
                    },
                    text = { Text("支出") }
                )
                Tab(
                    selected = direction == "income",
                    onClick = {
                        direction = "income"
                        category = ""
                    },
                    text = { Text("收入") }
                )
            }

            OutlinedTextField(
                value = itemDesc,
                onValueChange = {
                    itemDesc = it
                    formError = null
                },
                label = { Text("物品 / 消费名称 *") },
                placeholder = { Text("例如：食堂午饭、图书馆打印") },
                singleLine = true,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    amountError = null
                },
                label = { Text("金额（元）*") },
                placeholder = { Text("例如：19.99") },
                singleLine = true,
                enabled = !isSaving,
                isError = amountError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            amountError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            OutlinedTextField(
                value = occurredAtText,
                onValueChange = {
                    occurredAtText = it
                    formError = null
                },
                label = { Text("日期（YYYY-MM-DD，留空为今天）") },
                singleLine = true,
                enabled = !isSaving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("商家（可选）") },
                singleLine = true,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（可选）") },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "分类 *",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = category == preset,
                            onClick = { category = preset },
                            label = { Text(preset) },
                            enabled = !isSaving
                        )
                    }

                    customCategories.forEach { custom ->
                        FilterChip(
                            selected = category == custom.name,
                            onClick = { category = custom.name },
                            label = { Text(custom.name) },
                            enabled = !isSaving,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "删除分类 ${custom.name}",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { pendingDeleteCategoryId = custom.id }
                                )
                            }
                        )
                    }

                    AssistChip(
                        onClick = {
                            newCategoryName = ""
                            categoryDialogError = null
                            showCategoryDialog = true
                        },
                        label = { Text("+ 自定义分类") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        enabled = !isSaving
                    )
                }
            }

            if (isEditing && merchant.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberRule = !rememberRule },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = rememberRule,
                            onCheckedChange = { rememberRule = it },
                            enabled = !isSaving
                        )
                        Text(
                            text = "记住该商户分类规则",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { applyToHistory = !applyToHistory },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = applyToHistory,
                            onCheckedChange = { applyToHistory = it },
                            enabled = !isSaving
                        )
                        Text(
                            text = "同步修正历史同商户账单",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            formError?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Button(
                onClick = { submit() },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = when {
                        isSaving -> "保存中…"
                        isEditing -> "保存修改"
                        else -> "保存记一笔"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isEditing && existingBill != null && onDeleteBill != null) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = "删除此账单")
                }
            }
        }
    }

    // ---------------- 弹窗 ----------------

    if (showCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("新建自定义分类") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "当前方向：${if (direction == "income") "收入" else "支出"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = {
                            newCategoryName = it
                            categoryDialogError = null
                        },
                        label = { Text("分类名称（1–20 字）") },
                        singleLine = true,
                        isError = categoryDialogError != null
                    )
                    categoryDialogError?.let { message ->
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
                    onClick = {
                        val trimmed = newCategoryName.trim()
                        if (trimmed.isEmpty()) {
                            categoryDialogError = "分类名称不能为空"
                        } else if (trimmed.length > 20) {
                            categoryDialogError = "分类名称最多 20 个字"
                        } else {
                            onCreateCategory(direction, trimmed) { createdName ->
                                category = createdName
                                showCategoryDialog = false
                                newCategoryName = ""
                            }
                        }
                    }
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    pendingDeleteCategoryId?.let { categoryId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteCategoryId = null },
            title = { Text("删除自定义分类") },
            text = { Text("删除后已使用该分类的账单会保留原分类名，是否继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCategory(categoryId)
                        pendingDeleteCategoryId = null
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteCategoryId = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showDeleteConfirm && existingBill != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除账单") },
            text = { Text("确定要删除「${existingBill.itemDesc}」这笔账单吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteBill?.invoke(existingBill.id)
                        showDeleteConfirm = false
                    }
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

/** 校验 `YYYY-MM-DD` 且必须是真实存在的日期 */
private fun isValidDate(value: String): Boolean {
    if (!DATE_PATTERN.matches(value)) return false
    return runCatching { LocalDate.parse(value) }.isSuccess
}
