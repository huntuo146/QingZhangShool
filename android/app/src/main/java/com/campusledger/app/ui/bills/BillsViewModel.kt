package com.campusledger.app.ui.bills

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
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
import com.campusledger.app.data.remote.dto.QuickParseRequest
import com.campusledger.app.data.remote.dto.QuickParseResponse
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.SplitRepository
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.components.clampSelectableMonth
import com.campusledger.app.ui.components.formatLocalizedYearMonth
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
import java.time.LocalDate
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
    // 搜索 / 标签 / 金额筛选
    val searchKeyword: String = "",
    val selectedTag: String? = null,
    val minAmountCents: Long? = null,
    val maxAmountCents: Long? = null,
    val minAmountInput: String = "",
    val maxAmountInput: String = "",
    val availableTags: List<String> = emptyList(),
    val filterExpanded: Boolean = false,
    // 批量管理
    val isBatchMode: Boolean = false,
    val selectedBillIds: Set<Int> = emptySet(),
    val isBatchWorking: Boolean = false,
    val snackbarMessage: String? = null
) {
    /** 本地化月份标题 */
    val monthLabel: String
        get() = formatLocalizedYearMonth(selectedMonth, AppStrings.currentLanguageTag())

    /** 后端月份参数，例如 `2026-12` */
    val monthParam: String
        get() = selectedMonth.toMonthParam()

    /** 是否处于筛选状态 */
    val isFiltered: Boolean
        get() = selectedDirection != null ||
            selectedCategory != null ||
            selectedTag != null ||
            searchKeyword.isNotBlank() ||
            minAmountCents != null ||
            maxAmountCents != null
}

/**
 * 账单页 ViewModel：列表筛选、CSV/XLSX 导入、手写收支、分类 CRUD 与预算。
 *
 * 监听 [BillRepository.dataVersion]，洞察页载入演示数据或其它页面改动后自动重拉。
 */
class BillsViewModel(
    private val billRepository: BillRepository,
    private val splitRepository: SplitRepository,
    private val prefs: AppPreferences,
    private val aiRepository: AiRepository? = null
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

    /** 搜索框关键词（商户 / 备注 / 品名模糊搜索），每次输入立即刷新 */
    fun updateSearchKeyword(value: String) {
        _uiState.update { it.copy(searchKeyword = value) }
        refresh()
    }

    fun clearSearchKeyword() {
        if (_uiState.value.searchKeyword.isEmpty()) return
        _uiState.update { it.copy(searchKeyword = "") }
        refresh()
    }

    fun toggleFilterExpanded() {
        _uiState.update { it.copy(filterExpanded = !it.filterExpanded) }
    }

    fun selectTag(tag: String?) {
        _uiState.update { it.copy(selectedTag = tag) }
        refresh()
    }

    /** 快捷金额下限档位（≥¥20 / ≥¥50 / ≥¥100），传 null 表示不限金额 */
    fun selectMinAmountPreset(minCents: Long?) {
        val currency = AppStrings.currentCurrency()
        _uiState.update {
            it.copy(
                minAmountCents = minCents,
                maxAmountCents = null,
                minAmountInput = minCents?.let { cents ->
                    MoneyFormat.formatCents(cents, currency = currency, withSymbol = false)
                }.orEmpty(),
                maxAmountInput = ""
            )
        }
        refresh()
    }

    fun updateMinAmountInput(raw: String) {
        val cleaned = sanitizeAmountInput(raw)
        val cents = MoneyFormat.parseAmountToCents(cleaned, AppStrings.currentCurrency())
        _uiState.update { it.copy(minAmountInput = cleaned, minAmountCents = cents) }
        refresh()
    }

    fun updateMaxAmountInput(raw: String) {
        val cleaned = sanitizeAmountInput(raw)
        val cents = MoneyFormat.parseAmountToCents(cleaned, AppStrings.currentCurrency())
        _uiState.update { it.copy(maxAmountInput = cleaned, maxAmountCents = cents) }
        refresh()
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(
                selectedDirection = null,
                selectedCategory = null,
                selectedTag = null,
                searchKeyword = "",
                minAmountCents = null,
                maxAmountCents = null,
                minAmountInput = "",
                maxAmountInput = ""
            )
        }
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
            offset = 0,
            tag = state.selectedTag,
            keyword = state.searchKeyword.trim().takeIf { it.isNotEmpty() },
            minAmountCents = state.minAmountCents,
            maxAmountCents = state.maxAmountCents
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
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_bills_err_load, "加载账单失败")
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

        billRepository.listTags()
            .onSuccess { tags ->
                _uiState.update { it.copy(availableTags = tags) }
            }
    }

    // ---------------- 一句话 AI 速记 ----------------

    /**
     * 自然语言一句话解析账单草稿。未配置 Key 时由后端自动回退本地中文规则解析，
     * 这里只负责透传当前 AI 凭据与参考日期。
     */
    fun quickParse(text: String, onResult: (Result<QuickParseResponse>) -> Unit) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            onResult(
                Result.failure(
                    IllegalArgumentException(
                        AppStrings.get(R.string.vm_quick_val_empty, "请先输入一句话消费描述")
                    )
                )
            )
            return
        }
        val repo = aiRepository
        if (repo == null) {
            onResult(
                Result.failure(
                    IllegalStateException(
                        AppStrings.get(R.string.vm_quick_err_unavail, "一句话速记服务暂不可用")
                    )
                )
            )
            return
        }
        val request = QuickParseRequest(
            text = trimmed,
            referenceDate = LocalDate.now().toString(),
            baseUrl = prefs.aiBaseUrl.trim().takeIf { it.isNotEmpty() },
            apiKey = prefs.aiApiKey.trim().takeIf { it.isNotEmpty() },
            modelName = prefs.aiModelName.trim().takeIf { it.isNotEmpty() }
        )
        viewModelScope.launch {
            onResult(repo.quickParse(request))
        }
    }

    /** 一句话速记多笔草稿批量入账，返回成功入账笔数；失败时中止并回传已入账数量。 */
    fun createBillsBatch(
        requests: List<BillCreateRequest>,
        onDone: (Result<Int>) -> Unit
    ) {
        if (requests.isEmpty()) {
            onDone(
                Result.failure(
                    IllegalArgumentException(
                        AppStrings.get(R.string.vm_batch_val_empty, "没有可入账的账单")
                    )
                )
            )
            return
        }
        if (_uiState.value.isSaving) {
            onDone(
                Result.failure(
                    IllegalStateException(
                        AppStrings.get(R.string.vm_batch_err_saving, "正在保存中，请稍候")
                    )
                )
            )
            return
        }
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            var created = 0
            var failure: Throwable? = null
            for (request in requests) {
                val result = billRepository.createBill(request)
                if (result.isSuccess) {
                    created += 1
                } else {
                    failure = result.exceptionOrNull()
                    break
                }
            }
            if (failure == null) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        snackbarMessage = AppStrings.get(
                            R.string.vm_batch_msg_created_fmt,
                            "已成功入账 %1\$d 笔账单",
                            created
                        )
                    )
                }
                onDone(Result.success(created))
            } else {
                val reason = failure.message
                    ?: AppStrings.get(R.string.vm_common_retry_later, "请稍后重试")
                val message = if (created > 0) {
                    AppStrings.get(
                        R.string.vm_batch_err_partial_fmt,
                        "已入账 %1\$d 笔，其余失败：%2\$s",
                        created,
                        reason
                    )
                } else {
                    AppStrings.get(
                        R.string.vm_batch_err_all_fmt,
                        "批量入账失败：%1\$s",
                        reason
                    )
                }
                _uiState.update {
                    it.copy(isSaving = false, snackbarMessage = message)
                }
                onDone(Result.failure(IllegalStateException(message, failure)))
            }
        }
    }

    // ---------------- 批量管理 ----------------

    fun toggleBatchMode() {
        _uiState.update { state ->
            if (state.isBatchMode) {
                state.copy(isBatchMode = false, selectedBillIds = emptySet())
            } else {
                state.copy(isBatchMode = true, selectedBillIds = emptySet())
            }
        }
    }

    fun exitBatchMode() {
        _uiState.update { it.copy(isBatchMode = false, selectedBillIds = emptySet()) }
    }

    fun toggleBillSelection(billId: Int) {
        _uiState.update { state ->
            val next = if (billId in state.selectedBillIds) {
                state.selectedBillIds - billId
            } else {
                state.selectedBillIds + billId
            }
            state.copy(selectedBillIds = next)
        }
    }

    fun selectAllVisibleBills() {
        _uiState.update { state ->
            state.copy(selectedBillIds = state.bills.map { it.id }.toSet())
        }
    }

    fun clearBillSelection() {
        _uiState.update { it.copy(selectedBillIds = emptySet()) }
    }

    /** 批量改分类 */
    fun batchUpdateCategory(category: String) {
        val trimmed = category.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_bills_val_batch_cat, "请选择要修改的分类"))
            }
            return
        }
        runBatchUpdate(category = trimmed)
    }

    /** 批量加标签：支持逗号 / 顿号 / 空格分隔多个标签 */
    fun batchAddTags(rawTags: String) {
        val tags = rawTags
            .split(',', '，', '、', ';', '；', ' ', '\n')
            .map { it.trim().trimStart('#').trim().take(24) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (tags.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_bills_val_batch_tag, "请输入至少一个标签"))
            }
            return
        }
        runBatchUpdate(addTags = tags)
    }

    fun batchDeleteSelected() {
        val state = _uiState.value
        val ids = state.selectedBillIds.toList()
        if (ids.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_bills_val_batch_del, "请先选择要删除的账单"))
            }
            return
        }
        if (state.isBatchWorking || state.isSaving) return

        _uiState.update { it.copy(isBatchWorking = true, isSaving = true) }
        viewModelScope.launch {
            billRepository.batchDelete(ids)
                .onSuccess { response ->
                    _uiState.update {
                        it.copy(
                            isBatchWorking = false,
                            isSaving = false,
                            isBatchMode = false,
                            selectedBillIds = emptySet(),
                            snackbarMessage = AppStrings.get(
                                R.string.vm_bills_msg_batch_del_fmt,
                                "已删除 %1\$d 笔账单",
                                response.deletedCount
                            )
                        )
                    }
                    loadAll()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isBatchWorking = false,
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bills_err_batch_del, "批量删除失败")
                        )
                    }
                }
        }
    }

    private fun runBatchUpdate(category: String? = null, addTags: List<String>? = null) {
        val state = _uiState.value
        val ids = state.selectedBillIds.toList()
        if (ids.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_bills_val_batch_select, "请先选择账单"))
            }
            return
        }
        if (state.isBatchWorking || state.isSaving) return

        _uiState.update { it.copy(isBatchWorking = true, isSaving = true) }
        viewModelScope.launch {
            billRepository.batchUpdate(
                billIds = ids,
                category = category,
                addTags = addTags
            )
                .onSuccess { response ->
                    val message = when {
                        category != null -> AppStrings.get(
                            R.string.vm_bills_msg_batch_cat_fmt,
                            "已修改 %1\$d 笔账单分类",
                            response.updatedCount
                        )
                        addTags != null -> AppStrings.get(
                            R.string.vm_bills_msg_batch_tag_fmt,
                            "已为 %1\$d 笔账单添加标签",
                            response.updatedCount
                        )
                        else -> AppStrings.get(
                            R.string.vm_bills_msg_batch_upd_fmt,
                            "已更新 %1\$d 笔账单",
                            response.updatedCount
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isBatchWorking = false,
                            isSaving = false,
                            isBatchMode = false,
                            selectedBillIds = emptySet(),
                            snackbarMessage = message
                        )
                    }
                    loadAll()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isBatchWorking = false,
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bills_err_batch_upd, "批量更新失败")
                        )
                    }
                }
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
                            snackbarMessage = AppStrings.get(
                                R.string.vm_bills_msg_import_ok_fmt,
                                "导入完成：新增 %1\$d 笔，重复 %2\$d 笔，跳过 %3\$d 笔",
                                result.importedCount,
                                result.duplicateCount,
                                result.skippedCount
                            )
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bills_err_import, "账单导入失败")
                        )
                    }
                }
        }
    }

    /** 流式上传本地暂存账单文件（支持最大 50MB），上传完成后自动清理本机临时文件。 */
    fun importBillTempFile(fileName: String?, tempFile: File) {
        if (_uiState.value.isImporting) {
            runCatching { tempFile.delete() }
            return
        }
        _uiState.update { it.copy(isImporting = true) }

        viewModelScope.launch {
            try {
                billRepository.importBillFile(fileName.orEmpty(), tempFile)
                    .onSuccess { result ->
                        _uiState.update {
                            it.copy(
                                isImporting = false,
                                lastImportResult = result,
                                snackbarMessage = AppStrings.get(
                                    R.string.vm_bills_msg_import_ok_fmt,
                                    "导入完成：新增 %1\$d 笔，重复 %2\$d 笔，跳过 %3\$d 笔",
                                    result.importedCount,
                                    result.duplicateCount,
                                    result.skippedCount
                                )
                            )
                        }
                    }
                    .onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isImporting = false,
                                snackbarMessage = error.message
                                    ?: AppStrings.get(R.string.vm_bills_err_import, "账单导入失败")
                            )
                        }
                    }
            } finally {
                runCatching { tempFile.delete() }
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
                        it.copy(
                            isSaving = false,
                            snackbarMessage = AppStrings.get(R.string.vm_bill_msg_created, "已记一笔")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bill_err_create, "记账失败")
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
                                AppStrings.get(
                                    R.string.vm_bills_msg_patched_retro_fmt,
                                    "已更新账单，并同步修正 %1\$d 笔历史同商户账单！",
                                    retroactivelyUpdated
                                )
                            } else {
                                AppStrings.get(R.string.vm_bills_msg_patched, "账单已更新")
                            }
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bills_err_patch, "更新账单失败")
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
                        it.copy(
                            isSaving = false,
                            snackbarMessage = AppStrings.get(R.string.vm_bills_msg_deleted, "账单已删除")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bills_err_delete, "删除账单失败")
                        )
                    }
                }
        }
    }

    // ---------------- 自定义分类 ----------------

    fun createCustomCategory(direction: String, name: String, onCreated: (String) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_cat_val_empty, "分类名称不能为空"))
            }
            return
        }

        viewModelScope.launch {
            billRepository.createCategory(direction, trimmed)
                .onSuccess { created ->
                    billRepository.listCategories().onSuccess { categories ->
                        _uiState.update { it.copy(categories = categories) }
                    }
                    _uiState.update {
                        it.copy(
                            snackbarMessage = AppStrings.get(
                                R.string.vm_cat_msg_created_fmt,
                                "已创建分类「%1\$s」",
                                created.name
                            )
                        )
                    }
                    onCreated(created.name)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_cat_err_create, "创建分类失败")
                        )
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
                    _uiState.update {
                        it.copy(snackbarMessage = AppStrings.get(R.string.vm_cat_msg_deleted, "分类已删除"))
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_cat_err_delete, "删除分类失败")
                        )
                    }
                }
        }
    }

    // ---------------- 预算 ----------------

    fun saveBudget(limitCents: Int, onSuccess: () -> Unit) {
        if (limitCents <= 0) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_budget_val_pos, "预算金额必须大于 0"))
            }
            return
        }

        val month = _uiState.value.monthParam
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            billRepository.upsertBudget(month, limitCents)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = AppStrings.get(R.string.vm_bills_msg_budget_saved, "本月预算已保存")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_budget_err_save, "保存预算失败")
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
                    val reason = compressedResult.exceptionOrNull()?.message
                        ?: AppStrings.get(R.string.vm_ocr_err_compress, "图片压缩失败")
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
                                        AppStrings.get(
                                            R.string.vm_ocr_msg_fallback_bill_fmt,
                                            "%1\$s，请核对金额后保存",
                                            ocr.fallbackReason
                                        )
                                    ocr.engineUsed == "ai_vision" ->
                                        AppStrings.get(
                                            R.string.vm_ocr_msg_ai_ok,
                                            "已通过 AI 视觉识别完成，请核对后保存"
                                        )
                                    else ->
                                        AppStrings.get(
                                            R.string.vm_ocr_msg_local_ok,
                                            "已通过本地 OCR 识别完成，请核对后保存"
                                        )
                                }
                            )
                        }
                    }
                    .onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isRunningOcr = false,
                                snackbarMessage = error.message
                                    ?: AppStrings.get(R.string.vm_ocr_err_personal, "OCR 识别失败，请重试")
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
                    AppStrings.get(R.string.vm_ocr_msg_engine_ai, "已切换为 AI 视觉识图")
                } else {
                    AppStrings.get(R.string.vm_ocr_msg_engine_local, "已切换为仅本地 OCR")
                }
            )
        }
    }

    private fun buildPersonalOcrDraft(
        ocr: OcrResponse,
        defaultCategory: String
    ): PersonalOcrBillDraft {
        val currency = AppStrings.currentCurrency()
        val itemsSum = ocr.items.sumOf { it.priceCents }
        val totalCents = ocr.detectedTotalCents
            ?.takeIf { it > 0 }
            ?: (itemsSum + ocr.detectedExtraFeeCents).coerceAtLeast(0)

        val itemDesc = when {
            ocr.items.size == 1 -> ocr.items[0].name.trim().ifBlank {
                AppStrings.get(R.string.vm_ocr_draft_scan_spend, "扫码消费")
            }
            ocr.items.size > 1 -> {
                val first = ocr.items[0].name.trim().ifBlank {
                    AppStrings.get(R.string.vm_ocr_draft_item_default, "商品")
                }
                AppStrings.get(
                    R.string.vm_ocr_draft_multi_items_fmt,
                    "%1\$s 等%2\$d项",
                    first,
                    ocr.items.size
                )
            }
            ocr.detectedMode == "takeout" ->
                AppStrings.get(R.string.vm_ocr_draft_takeout, "外卖订单")
            else ->
                AppStrings.get(R.string.vm_ocr_draft_receipt, "小票消费")
        }

        val noteParts = mutableListOf<String>()
        if (ocr.items.isNotEmpty()) {
            val previewItems = ocr.items.take(4).joinToString(", ") { item ->
                "${item.name.trim()} ${MoneyFormat.formatCents(item.priceCents, currency)}"
            }
            val suffix = if (ocr.items.size > 4) {
                AppStrings.get(R.string.vm_ocr_draft_more_items_fmt, " 等%1\$d项", ocr.items.size)
            } else {
                ""
            }
            noteParts += AppStrings.get(
                R.string.vm_ocr_draft_note_items_fmt,
                "OCR明细：%1\$s%2\$s",
                previewItems,
                suffix
            )
        }
        if (ocr.detectedExtraFeeCents != 0) {
            val sign = if (ocr.detectedExtraFeeCents > 0) "+" else ""
            noteParts += AppStrings.get(
                R.string.vm_ocr_draft_note_extra_fmt,
                "配送/优惠：%1\$s%2\$s",
                sign,
                MoneyFormat.formatCents(ocr.detectedExtraFeeCents, currency)
            )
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
        private const val MAX_AMOUNT_INPUT_LENGTH = 9

        private fun sanitizeAmountInput(raw: String): String =
            raw.filter { it.isDigit() || it == '.' }.take(MAX_AMOUNT_INPUT_LENGTH)

        fun Factory(
            billRepository: BillRepository,
            splitRepository: SplitRepository,
            prefs: AppPreferences,
            aiRepository: AiRepository? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(BillsViewModel::class.java)) {
                        return BillsViewModel(billRepository, splitRepository, prefs, aiRepository) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}

/** `YearMonth` -> 后端月份参数 `yyyy-MM` */
private fun YearMonth.toMonthParam(): String =
    "${year}-${monthValue.toString().padStart(2, '0')}"
