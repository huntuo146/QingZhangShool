package com.campusledger.app.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.CategoryBudgetOut
import com.campusledger.app.data.remote.dto.CategoryBudgetProgressOut
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerProgressBar
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.planning.CategoryBudgetLevel
import com.campusledger.app.ui.planning.PlanningFormatters
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 洞察页「分类子预算」卡片（Wave 2A 功能 #6）：
 * - 非空：逐项展示分类名、已用 / 上限金额（隐私模式由 FormattedAmountText 遮挡）、
 *   彩色进度条（normal 主题蓝 / warning 琥珀 / exceeded 警示红）与状态徽章，右上角「管理」
 * - 为空：简洁引导行 + 「设置分类预算」按钮
 */
@Composable
fun CategoryBudgetCard(
    budgets: List<CategoryBudgetProgressOut>,
    onOpenManagement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    LedgerCardContent(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_category_budgets),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenManagement,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_manage),
                        style = LedgerTheme.typography.chip.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.brand
                    )
                }
            }

            if (budgets.isEmpty()) {
                Text(
                    text = stringResource(R.string.dashboard_cat_budget_empty),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                LedgerOutlineButton(
                    text = stringResource(R.string.dashboard_cat_budget_btn),
                    onClick = onOpenManagement,
                    height = 42.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                    budgets.forEachIndexed { index, item ->
                        CategoryBudgetProgressRow(item = item)
                        if (index < budgets.lastIndex) {
                            LedgerHairlineDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryBudgetProgressRow(item: CategoryBudgetProgressOut) {
    val colors = LedgerTheme.colors
    val level = PlanningFormatters.categoryBudgetLevel(item.status)
    val barColor = when (level) {
        CategoryBudgetLevel.EXCEEDED -> colors.danger
        CategoryBudgetLevel.WARNING -> colors.warningFill
        CategoryBudgetLevel.NORMAL -> colors.budgetOk
    }
    val badgeBg = when (level) {
        CategoryBudgetLevel.EXCEEDED -> colors.dangerContainer
        CategoryBudgetLevel.WARNING -> colors.warningContainer
        CategoryBudgetLevel.NORMAL -> colors.fieldFill
    }
    val badgeFg = when (level) {
        CategoryBudgetLevel.EXCEEDED -> colors.onDangerContainer
        CategoryBudgetLevel.WARNING -> colors.onWarningContainer
        CategoryBudgetLevel.NORMAL -> colors.textSecondary
    }
    val ratio = if (item.limitCents > 0L) {
        PlanningFormatters.categoryBudgetRatio(item.spentCents, item.limitCents)
    } else {
        item.usedRatio.toFloat().coerceAtLeast(0f)
    }
    val effectiveRatio = if (item.usedRatio > 0.0) item.usedRatio else ratio.toDouble()
    val statusLabel = PlanningFormatters.categoryBudgetStatusLabel(effectiveRatio, item.status)
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryIcon(category = item.category, size = 32.dp, iconSize = 16.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (item.category.isBlank()) {
                        stringResource(R.string.cat_uncategorized)
                    } else {
                        CategoryLocalization.displayCategory(context, item.category)
                    },
                    style = LedgerTheme.typography.listTitle,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FormattedAmountText(
                        cents = PlanningFormatters.toIntCents(item.spentCents),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary,
                        omitZeroDecimals = true
                    )
                    Text(
                        text = "/",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                    FormattedAmountText(
                        cents = PlanningFormatters.toIntCents(item.limitCents),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary,
                        omitZeroDecimals = true
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            LedgerBadge(
                text = statusLabel,
                containerColor = badgeBg,
                contentColor = badgeFg
            )
        }
        LedgerProgressBar(
            progress = ratio,
            color = barColor,
            height = 8.dp
        )
    }
}

/**
 * 分类子预算管理 BottomSheet（Wave 2A 功能 #6）：
 * - 当前选中月份已有分类子预算列表：点击填充表单编辑上限，点击删除图标删除
 * - 底部「新增 / 更新分类子预算」表单：分类快捷芯片 + 月度上限（正数校验）+ 保存
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoryBudgetSheet(
    monthLabel: String,
    budgets: List<CategoryBudgetOut>,
    expenseCategories: List<String>,
    isLoading: Boolean,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (category: String, limitCents: Long) -> Unit,
    onDelete: (budgetId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val activeCurrency = LedgerTheme.currency
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedCategory by remember { mutableStateOf("") }
    var limitText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val categories = remember(expenseCategories) {
        expenseCategories
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val fallbackCategories = listOf("餐饮", "外卖", "奶茶零食", "交通", "购物", "学习", "娱乐", "日用")
    val chipCategories = categories.ifEmpty { fallbackCategories }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(
                title = stringResource(R.string.cat_budget_sheet_title_fmt, monthLabel),
                onClose = onDismiss
            )

            // 已有分类子预算列表
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                Text(
                    text = stringResource(R.string.cat_budget_existing_header),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                when {
                    budgets.isEmpty() && isLoading -> {
                        Text(
                            text = stringResource(R.string.cat_budget_loading),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    budgets.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.cat_budget_none_yet),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    else -> {
                        LedgerCardList {
                            budgets.forEachIndexed { index, budget ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedCategory = budget.category
                                            limitText = AmountFormatter.formatAbsolute(
                                                PlanningFormatters.toIntCents(budget.limitCents),
                                                withSymbol = false,
                                                omitZeroDecimals = true,
                                                currency = activeCurrency
                                            ).replace(",", "")
                                            errorText = null
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CategoryIcon(
                                        category = budget.category,
                                        size = 32.dp,
                                        iconSize = 16.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = if (budget.category.isBlank()) {
                                                stringResource(R.string.cat_uncategorized)
                                            } else {
                                                CategoryLocalization.displayCategory(context, budget.category)
                                            },
                                            style = LedgerTheme.typography.listTitle,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.cat_budget_monthly_limit_fmt,
                                                AmountFormatter.formatAbsolute(
                                                    PlanningFormatters.toIntCents(budget.limitCents),
                                                    omitZeroDecimals = true,
                                                    currency = activeCurrency
                                                )
                                            ),
                                            style = LedgerTheme.typography.caption,
                                            color = colors.textSecondary
                                        )
                                    }
                                    IconButton(onClick = { onDelete(budget.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.cat_budget_delete_desc),
                                            tint = colors.danger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (index < budgets.lastIndex) {
                                    LedgerHairlineDivider(startIndent = 16.dp)
                                }
                            }
                        }
                    }
                }
            }

            // 新增 / 更新表单
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                Text(
                    text = stringResource(R.string.cat_budget_form_title),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary
                )
                Text(
                    text = stringResource(R.string.cat_budget_pick_category),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    chipCategories.forEach { category ->
                        FilterPill(
                            label = CategoryLocalization.displayCategory(context, category),
                            selected = selectedCategory == category,
                            height = 32.dp,
                            onClick = {
                                selectedCategory = category
                                errorText = null
                            }
                        )
                    }
                }
                LedgerTextField(
                    value = limitText,
                    onValueChange = { raw ->
                        limitText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        errorText = null
                    },
                    label = "${stringResource(R.string.cat_budget_limit_label)} (${activeCurrency.code})",
                    placeholder = stringResource(R.string.cat_budget_limit_hint),
                    errorText = errorText,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (activeCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                    )
                )
                LedgerPrimaryButton(
                    text = stringResource(R.string.cat_budget_save_btn),
                    loading = isSaving,
                    height = 48.dp,
                    onClick = {
                        val category = selectedCategory.trim()
                        val cents = MoneyFormat.parseAmountToIntCents(limitText, activeCurrency)
                        when {
                            category.isEmpty() -> errorText = context.getString(R.string.cat_budget_err_pick)
                            cents == null || cents <= 0 -> errorText = context.getString(R.string.cat_budget_err_limit)
                            else -> {
                                errorText = null
                                onSave(category, cents.toLong())
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
