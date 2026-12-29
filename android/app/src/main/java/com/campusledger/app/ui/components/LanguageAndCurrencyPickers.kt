package com.campusledger.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.R
import com.campusledger.app.core.AppLanguageOption
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.core.LocaleContextHelper
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 首次启动语言与地区选择弹窗（沿用 2.0 Dialog 视觉规范，平板居中限宽 480dp）。
 * - 默认高亮最匹配设备系统的语言项
 * - 点选任意语言时弹窗标题、副标与按钮实时切换预览
 * - 确认后返回选中的 [AppLanguageOption]，自动绑定当地默认货币
 */
@Composable
fun LanguageOnboardingDialog(
    initialTag: String = LocaleCatalog.resolveBestMatch().tag,
    onConfirm: (AppLanguageOption) -> Unit
) {
    val colors = LedgerTheme.colors
    val baseContext = LocalContext.current
    var selectedTag by remember(initialTag) { mutableStateOf(LocaleCatalog.normalizeTag(initialTag)) }
    val selectedOption = remember(selectedTag) { LocaleCatalog.findByTag(selectedTag) }
    val previewContext = remember(baseContext, selectedTag) {
        LocaleContextHelper.wrapPreservingBase(baseContext, selectedTag)
    }

    CompositionLocalProvider(LocalContext provides previewContext) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LedgerSpacing.s20),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp),
                    shape = LedgerShapes.dialog,
                    color = colors.sheet,
                    border = BorderStroke(0.5.dp, colors.hairline),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(LedgerSpacing.s24)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_brand_logo),
                                contentDescription = stringResource(R.string.app_name),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(0.5.dp, colors.hairline, RoundedCornerShape(12.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_lang_title),
                                    style = LedgerTheme.typography.barTitle,
                                    color = colors.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.onboarding_lang_subtitle),
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(LedgerSpacing.s16))

                        LedgerCardList(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                items(LocaleCatalog.options, key = { it.tag }) { option ->
                                    val isSelected = option.tag == selectedTag
                                    val currency = CurrencyCatalog.resolve(option.defaultCurrencyCode)
                                    LanguageOptionRow(
                                        option = option,
                                        currency = currency,
                                        selected = isSelected,
                                        onClick = { selectedTag = option.tag }
                                    )
                                    if (option.tag != LocaleCatalog.options.last().tag) {
                                        LedgerHairlineDivider(startIndent = 16.dp)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(LedgerSpacing.s20))

                        LedgerPrimaryButton(
                            text = stringResource(R.string.onboarding_lang_continue),
                            onClick = { onConfirm(selectedOption) },
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

/** 设置页与协议页复用的语言切换 Sheet */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePickerSheet(
    selectedTag: String,
    onSelect: (AppLanguageOption) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val normalizedSelected = LocaleCatalog.normalizeTag(selectedTag)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(
                title = stringResource(R.string.picker_lang_title),
                onClose = onDismiss
            )

            LedgerCardList(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(LocaleCatalog.options, key = { it.tag }) { option ->
                        val currency = CurrencyCatalog.resolve(option.defaultCurrencyCode)
                        LanguageOptionRow(
                            option = option,
                            currency = currency,
                            selected = option.tag == normalizedSelected,
                            onClick = { onSelect(option) }
                        )
                        if (option.tag != LocaleCatalog.options.last().tag) {
                            LedgerHairlineDivider(startIndent = 16.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    option: AppLanguageOption,
    currency: CurrencySpec,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LedgerTheme.colors
    val bg = if (selected) colors.brandContainer.copy(alpha = 0.45f) else colors.card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = option.nativeName,
                style = LedgerTheme.typography.body.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) colors.brand else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = option.regionSubtitle,
                style = LedgerTheme.typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selected) colors.brandContainer else colors.fieldFill,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Text(
                text = "${currency.code} ${currency.symbol.trim()}",
                style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                color = if (selected) colors.onBrandContainer else colors.textSecondary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.brand),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onBrand,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * 24 国/地区货币搜索选择 Sheet：
 * - 设置页使用：`showFollowDefaultOption = false`
 * - 手动记账/编辑页使用：`showFollowDefaultOption = true`（传回 `null` 表示跟随默认货币）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyPickerSheet(
    selectedCurrencyCode: String?,
    defaultCurrency: CurrencySpec,
    showFollowDefaultOption: Boolean = false,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val filtered = remember(query, context.resources.configuration) {
        CurrencyCatalog.filter(query) { spec ->
            CategoryLocalization.displayCurrencyName(context, spec)
        }
    }
    val commonList = remember(filtered) { filtered.filter { it.isCommon } }
    val moreList = remember(filtered) { filtered.filterNot { it.isCommon } }
    val followSelected = showFollowDefaultOption && selectedCurrencyCode.isNullOrBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
        ) {
            LedgerSheetPickerHeader(
                title = stringResource(R.string.picker_currency_title),
                onClose = onDismiss
            )

            LedgerTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.picker_currency_search_hint),
                leadingIcon = Icons.Rounded.Search,
                singleLine = true
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
            ) {
                if (showFollowDefaultOption && query.isBlank()) {
                    item(key = "follow_default") {
                        LedgerCardList {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (followSelected) colors.brandContainer.copy(alpha = 0.45f)
                                        else colors.card
                                    )
                                    .clickable { onSelect(null) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.currency_follow_default_title),
                                        style = LedgerTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                                        color = if (followSelected) colors.brand else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.currency_follow_default_subtitle,
                                            defaultCurrency.code,
                                            defaultCurrency.symbol.trim()
                                        ),
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textSecondary
                                    )
                                }
                                if (followSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(colors.brand),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = colors.onBrand,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.picker_currency_empty),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textTertiary,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                } else {
                    if (commonList.isNotEmpty()) {
                        item(key = "hdr_common") {
                            GroupSectionHeader(text = stringResource(R.string.picker_currency_group_common))
                        }
                        item(key = "card_common") {
                            LedgerCardList {
                                commonList.forEachIndexed { idx, spec ->
                                    val isSelected = !followSelected &&
                                        selectedCurrencyCode?.equals(spec.code, ignoreCase = true) == true
                                    CurrencyOptionRow(
                                        spec = spec,
                                        localizedName = CategoryLocalization.displayCurrencyName(context, spec),
                                        selected = isSelected,
                                        onClick = { onSelect(spec.code) }
                                    )
                                    if (idx < commonList.lastIndex) {
                                        LedgerHairlineDivider(startIndent = 16.dp)
                                    }
                                }
                            }
                        }
                    }
                    if (moreList.isNotEmpty()) {
                        item(key = "hdr_more") {
                            GroupSectionHeader(text = stringResource(R.string.picker_currency_group_more))
                        }
                        item(key = "card_more") {
                            LedgerCardList {
                                moreList.forEachIndexed { idx, spec ->
                                    val isSelected = !followSelected &&
                                        selectedCurrencyCode?.equals(spec.code, ignoreCase = true) == true
                                    CurrencyOptionRow(
                                        spec = spec,
                                        localizedName = CategoryLocalization.displayCurrencyName(context, spec),
                                        selected = isSelected,
                                        onClick = { onSelect(spec.code) }
                                    )
                                    if (idx < moreList.lastIndex) {
                                        LedgerHairlineDivider(startIndent = 16.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyOptionRow(
    spec: CurrencySpec,
    localizedName: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LedgerTheme.colors
    val bg = if (selected) colors.brandContainer.copy(alpha = 0.45f) else colors.card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (selected) colors.brandContainer else colors.fieldFill,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier = Modifier.widthIn(min = 52.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = spec.symbol.trim(),
                    style = LedgerTheme.typography.label.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selected) colors.onBrandContainer else colors.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = spec.code,
                    style = LedgerTheme.typography.body.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) colors.brand else colors.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                if (spec.isZeroDecimal) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colors.fieldFill,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Text(
                            text = stringResource(R.string.currency_decimals_zero),
                            style = LedgerTheme.typography.badge,
                            color = colors.textTertiary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = localizedName,
                style = LedgerTheme.typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.brand),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.onBrand,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/** 轻量右上角语言切换胶囊（用于协议弹窗与登录页快速切语） */
@Composable
fun LanguageQuickPill(
    languageTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val option = remember(languageTag) { LocaleCatalog.findByTag(languageTag) }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = colors.fieldFill,
        border = BorderStroke(0.5.dp, colors.hairline),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = colors.brand,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = option.shortBadge,
                style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
