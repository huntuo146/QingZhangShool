package com.campusledger.app.ui.bills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.BudgetOut
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.repository.BillRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val isSaving: Boolean = false,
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
    private val billRepository: BillRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BillsUiState())
    val uiState: StateFlow<BillsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            billRepository.dataVersion.drop(1).collect {
                loadAll()
            }
        }
        viewModelScope.launch { loadAll() }
    }

    // ---------------- 月份与筛选 ----------------

    fun prevMonth() {
        _uiState.update { it.copy(selectedMonth = it.selectedMonth.minusMonths(1)) }
        refresh()
    }

    fun nextMonth() {
        _uiState.update { it.copy(selectedMonth = it.selectedMonth.plusMonths(1)) }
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

    // ---------------- 一次性消息 / 弹窗 ----------------

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun dismissImportResult() {
        _uiState.update { it.copy(lastImportResult = null) }
    }

    companion object {
        private const val PAGE_LIMIT = 200

        fun Factory(billRepository: BillRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(BillsViewModel::class.java)) {
                        return BillsViewModel(billRepository) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}

/** `YearMonth` -> 后端月份参数 `yyyy-MM` */
private fun YearMonth.toMonthParam(): String =
    "${year}-${monthValue.toString().padStart(2, '0')}"
