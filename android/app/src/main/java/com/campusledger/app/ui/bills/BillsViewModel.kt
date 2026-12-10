package com.campusledger.app.ui.bills

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.ImageCompressor
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.core.SecurePrefs
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.BudgetOut
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.remote.dto.OcrResponse
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.SplitRepository
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.components.clampSelectableMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth

/**
 * 账单页状态。
 */
data class BillsUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val selectedDirection: String? = null,
    val selectedCategory: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val bills: List<BillOut> = emptyList(),
    val totalCount: Int = 0,
    val categories: CategoriesResponse? = null,
    val budget: BudgetOut? = null,
    val isImporting: Boolean = false,
    val lastImportResult: ImportResult? = null,
    val isRunningOcr: Boolean = false,
    val ocrDraft: PersonalOcrBillDraft? = null,
    val isSaving: Boolean = false,
    val hideAmounts: Boolean = false,
    val defaultOcrMode: String = "auto",
    val ocrEngine: String = SecurePrefs.DEFAULT_OCR_ENGINE,
    val defaultExpenseCategory: String = "餐饮",
    val snackbarMessage: String? = null
) {
    /** 例如 `2026年12月` */
    val monthLabel: String
        get() = "${selectedMonth.year}年${selectedMonth.monthValue}月"

    /** 后端月份参数，例如 `2026-12` */
    val monthParam: String
        get() = selectedMonth.toMonthParam()

    /** 是否处于筛选状态 */
    val isFiltered: Boolean
        get() = selectedDirection != null || selectedCategory != null
}

/**
 * 账单页 ViewModel：列表筛选、CSV/XLSX 导入、手写收支、分类 CRUD 与预算。
 *
 * 监听 [BillRepository.dataVersion]，洞察页载入演示数据或其它页面改动后自动重拉。
 */
class BillsViewModel(
    private val billRepository: BillRepository,
    private val splitRepository: SplitRepository,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BillsUiState(
            hideAmounts = prefs.hideAmounts,
            defaultOcrMode = prefs.defaultOcrMode,
            ocrEngine = prefs.ocrEngine,
            defaultExpenseCategory = prefs.defaultExpenseCategory
        )
    )
    val uiState: StateFlow<BillsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                _uiState.update {
                    it.copy(
                        hideAmounts = prefs.hideAmounts,
                        defaultOcrMode = prefs.defaultOcrMode,
                        ocrEngine = prefs.ocrEngine,
                        defaultExpenseCategory = prefs.defaultExpenseCategory
                    )
                }
            }
        }
        viewModelScope.launch {
            billRepository.dataVersion.drop(1).collect {
                loadAll()
            }
        }
        viewModelScope.launch { loadAll() }
    }

    // ---------------- 月份与筛选 ----------------

    fun prevMonth() {
        val target = clampSelectableMonth(_uiState.value.selectedMonth.minusMonths(1))
        if (target == _uiState.value.selectedMonth) return
        _uiState.update { it.copy(selectedMonth = target) }
        refresh()
    }

    fun nextMonth() {
        val target = clampSelectableMonth(_uiState.value.selectedMonth.plusMonths(1))
        if (target == _uiState.value.selectedMonth) return
        _uiState.update { it.copy(selectedMonth = target) }
        refresh()
    }

    fun selectMonth(month: YearMonth) {
        val target = clampSelectableMonth(month)
        if (_uiState.value.selectedMonth == target) return
        _uiState.update { it.copy(selectedMonth = target) }
        refresh()
    }

    /** 切换收支方向时清空分类筛选 */
    fun selectDirection(direction: String?) {
        _uiState.update {
            it.copy(
                selectedDirection = direction,
                selectedCategory = null
            )
        }
        refresh()
    }

    fun selectCategory(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { loadAll() }
    }

    private suspend fun loadAll() {
        val state = _uiState.value
        val month = state.monthParam

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        billRepository.listBills(
            month = month,
            category = state.selectedCategory,
            direction = state.selectedDirection,
            limit = PAGE_LIMIT,
            offset = 0
        )
            .onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        bills = list.items,
                        totalCount = list.total,
                        errorMessage = null
                    )
                }
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "加载账单失败"
                    )
                }
            }

        billRepository.listCategories()
            .onSuccess { categories ->
                _uiState.update { it.copy(categories = categories) }
            }

        billRepository.getBudget(month)
            .onSuccess { budget ->
                _uiState.update { it.copy(budget = budget) }
            }
    }

    // ---------------- 导入 ----------------

    fun importBillFile(fileName: String?, bytes: ByteArray) {
        if (_uiState.value.isImporting) return
        _uiState.update { it.copy(isImporting = true) }

        viewModelScope.launch {
            billRepository.importBillBytes(fileName.orEmpty(), bytes)
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            lastImportResult = result,
                            snackbarMessage = "导入完成：新增 ${result.importedCount} 笔，" +
                                "重复 ${result.duplicateCount} 笔，跳过 ${result.skippedCount} 笔"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            snackbarMessage = error.message ?: "账单导入失败"
                        )
                    }
                }
        }
    }

    // ---------------- 手写收支 ----------------

    fun createBill(request: BillCreateRequest, onSuccess: () -> Unit) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            billRepository.createBill(request)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSaving = false, snackbarMessage = "已记一笔")
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message ?: "记账失败"
                        )
                    }
                }
        }
    }

    fun patchBill(billId: Int, request: BillPatchRequest, onSuccess: () -> Unit) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            billRepository.patchBill(billId, request)
                .onSuccess { response ->
                    val retroactivelyUpdated = response.retroactivelyUpdatedCount
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = if (retroactivelyUpdated > 0) {
                                "已更新账单，并同步修正 $retroactivelyUpdated 笔历史同商户账单！"
                            } else {
                                "账单已更新"
                            }
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message ?: "更新账单失败"
                        )
                    }
                }
        }
    }

    fun deleteBill(billId: Int, onSuccess: () -> Unit) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            billRepository.deleteBill(billId)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSaving = false, snackbarMessage = "账单已删除")
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message ?: "删除账单失败"
                        )
                    }
                }
        }
    }

    // ---------------- 自定义分类 ----------------

    fun createCustomCategory(direction: String, name: String, onCreated: (String) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "分类名称不能为空") }
            return
        }

        viewModelScope.launch {
            billRepository.createCategory(direction, trimmed)
                .onSuccess { created ->
                    billRepository.listCategories().onSuccess { categories ->
                        _uiState.update { it.copy(categories = categories) }
                    }
                    _uiState.update {
                        it.copy(snackbarMessage = "已创建分类「${created.name}」")
                    }
                    onCreated(created.name)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(snackbarMessage = error.message ?: "创建分类失败")
                    }
                }
        }
    }

    fun deleteCustomCategory(categoryId: Int) {
        viewModelScope.launch {
            billRepository.deleteCategory(categoryId)
                .onSuccess {
                    billRepository.listCategories().onSuccess { categories ->
                        _uiState.update { it.copy(categories = categories) }
                    }
                    _uiState.update { it.copy(snackbarMessage = "分类已删除") }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(snackbarMessage = error.message ?: "删除分类失败")
                    }
                }
        }
    }

    // ---------------- 预算 ----------------

    fun saveBudget(limitCents: Int, onSuccess: () -> Unit) {
        if (limitCents <= 0) {
            _uiState.update { it.copy(snackbarMessage = "预算金额必须大于 0") }
            return
        }

        val month = _uiState.value.monthParam
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            billRepository.upsertBudget(month, limitCents)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSaving = false, snackbarMessage = "本月预算已保存")
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message ?: "保存预算失败"
                        )
                    }
                }
        }
    }

    // ---------------- 个人 OCR 扫图记账 ----------------

    /** 压缩小票 / 外卖截图并调用 OCR，直接生成个人记账草稿打开填单弹窗 */
    fun runPersonalOcrFromUri(
        context: Context,
        uri: Uri,
        explicitMode: String? = null,
        cleanupOriginalFile: File? = null
    ) {
        if (_uiState.value.isRunningOcr) {
            deleteQuietly(cleanupOriginalFile)
            return
        }

        val effectiveMode = when {
            !explicitMode.isNullOrBlank() && explicitMode != "auto" -> explicitMode
            prefs.defaultOcrMode != "auto" -> prefs.defaultOcrMode
            else -> explicitMode ?: "auto"
        }

        _uiState.update { it.copy(isRunningOcr = true) }
        val appContext = context.applicationContext ?: context

        viewModelScope.launch {
            try {
                val compressedResult = withContext(Dispatchers.IO) {
                    runCatching { ImageCompressor.compressForOcr(appContext, uri) }
                }
                val compressedFile = compressedResult.getOrNull()
                if (compressedFile == null) {
                    val reason = compressedResult.exceptionOrNull()?.message ?: "图片压缩失败"
                    _uiState.update {
                        it.copy(isRunningOcr = false, snackbarMessage = reason)
                    }
                    return@launch
                }

                val ocrConfig = AiPresets.resolveVisionOcrConfig(prefs)
                splitRepository.ocrImageFile(
                    file = compressedFile,
                    mode = effectiveMode,
                    engine = ocrConfig.engine,
                    fallbackToLocal = ocrConfig.fallbackToLocal,
                    aiBaseUrl = ocrConfig.baseUrl,
                    aiApiKey = ocrConfig.apiKey,
                    aiModelName = ocrConfig.modelName
                )
                    .onSuccess { ocr ->
                        val draft = buildPersonalOcrDraft(ocr, prefs.defaultExpenseCategory)
                        _uiState.update {
                            it.copy(
                                isRunningOcr = false,
                                ocrDraft = draft,
                                snackbarMessage = when {
                                    !ocr.fallbackReason.isNullOrBlank() ->
                                        "${ocr.fallbackReason}，请核对金额后保存"
                                    ocr.engineUsed == "ai_vision" ->
                                        "已通过 AI 视觉识别完成，请核对后保存"
                                    else -> "已通过本地 OCR 识别完成，请核对后保存"
                                }
                            )
                        }
                    }
                    .onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isRunningOcr = false,
                                snackbarMessage = error.message ?: "OCR 识别失败，请重试"
                            )
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } finally {
                deleteQuietly(cleanupOriginalFile)
            }
        }
    }

    fun dismissOcrDraft() {
        _uiState.update { it.copy(ocrDraft = null) }
    }

    /** 切换 OCR 引擎（ai / local），即时落盘 */
    fun selectOcrEngine(engine: String) {
        val normalized = engine.trim().lowercase()
        if (normalized != AiPresets.OCR_ENGINE_AI && normalized != AiPresets.OCR_ENGINE_LOCAL) {
            return
        }
        prefs.ocrEngine = normalized
        _uiState.update {
            it.copy(
                ocrEngine = prefs.ocrEngine,
                snackbarMessage = if (normalized == AiPresets.OCR_ENGINE_AI) {
                    "已切换为 AI 视觉识图"
                } else {
                    "已切换为仅本地 OCR"
                }
            )
        }
    }

    private fun buildPersonalOcrDraft(
        ocr: OcrResponse,
        defaultCategory: String
    ): PersonalOcrBillDraft {
        val itemsSum = ocr.items.sumOf { it.priceCents }
        val totalCents = ocr.detectedTotalCents
            ?.takeIf { it > 0 }
            ?: (itemsSum + ocr.detectedExtraFeeCents).coerceAtLeast(0)

        val itemDesc = when {
            ocr.items.size == 1 -> ocr.items[0].name.trim().ifBlank { "扫码消费" }
            ocr.items.size > 1 -> {
                val first = ocr.items[0].name.trim().ifBlank { "商品" }
                "$first 等${ocr.items.size}项"
            }
            ocr.detectedMode == "takeout" -> "外卖订单"
            else -> "小票消费"
        }

        val noteParts = mutableListOf<String>()
        if (ocr.items.isNotEmpty()) {
            val previewItems = ocr.items.take(4).joinToString("、") { item ->
                "${item.name.trim()}${MoneyFormat.formatCents(item.priceCents)}"
            }
            val suffix = if (ocr.items.size > 4) " 等${ocr.items.size}项" else ""
            noteParts += "OCR明细：$previewItems$suffix"
        }
        if (ocr.detectedExtraFeeCents != 0) {
            val sign = if (ocr.detectedExtraFeeCents > 0) "+" else ""
            noteParts += "配送/优惠：$sign${MoneyFormat.formatCents(ocr.detectedExtraFeeCents)}"
        }

        val suggestedCategory = when {
            ocr.detectedMode == "takeout" -> "餐饮"
            defaultCategory.isNotBlank() -> defaultCategory
            else -> "餐饮"
        }

        return PersonalOcrBillDraft(
            id = System.currentTimeMillis(),
            itemDesc = itemDesc.take(64),
            amountCents = totalCents,
            merchant = ocr.merchant?.trim()?.takeIf { it.isNotBlank() }.orEmpty(),
            note = noteParts.joinToString("；").take(120),
            category = suggestedCategory,
            detectedMode = ocr.detectedMode,
            recognizedItemCount = ocr.items.size,
            diffCents = ocr.diffCents
        )
    }

    private fun deleteQuietly(file: File?) {
        if (file != null) {
            runCatching { if (file.exists()) file.delete() }
        }
    }

    // ---------------- 一次性消息 / 弹窗 ----------------

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun dismissImportResult() {
        _uiState.update { it.copy(lastImportResult = null) }
    }

    companion object {
        private const val PAGE_LIMIT = 200

        fun Factory(
            billRepository: BillRepository,
            splitRepository: SplitRepository,
            prefs: AppPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(BillsViewModel::class.java)) {
                        return BillsViewModel(billRepository, splitRepository, prefs) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}

/** `YearMonth` -> 后端月份参数 `yyyy-MM` */
private fun YearMonth.toMonthParam(): String =
    "${year}-${monthValue.toString().padStart(2, '0')}"
