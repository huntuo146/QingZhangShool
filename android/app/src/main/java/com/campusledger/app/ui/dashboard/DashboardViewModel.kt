package com.campusledger.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.ui.components.clampSelectableMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

/**
 * 洞察页状态。
 *
 * [selectedMonth] 以 [YearMonth] 保存，发给后端时走 `yyyy-MM` 字符串。
 */
data class DashboardUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val analytics: MonthlyAnalyticsOut? = null,
    val categories: CategoriesResponse? = null,
    val isLoadingDemo: Boolean = false,
    val isSavingBill: Boolean = false,
    val isSavingBudget: Boolean = false,
    val hideAmounts: Boolean = false,
    val budgetWarningPercent: Int = 80,
    val defaultExpenseCategory: String = "餐饮",
    val snackbarMessage: String? = null
) {
    /** 例如 `2026年12月` */
    val monthLabel: String
        get() = "${selectedMonth.year}年${selectedMonth.monthValue}月"

    /** 后端月份参数，例如 `2026-12` */
    val monthParam: String
        get() = selectedMonth.toMonthParam()
}

/**
 * 洞察页 ViewModel：月度概览 / 预算 / 预测 / 分类与异常榜单。
 *
 * 监听 [BillRepository.dataVersion]（`drop(1)` 跳过初始值），
 * 账单页任何增删改、导入或预算变更后都会自动刷新本页。
 */
class DashboardViewModel(
    private val billRepository: BillRepository,
    private val authRepository: AuthRepository,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            hideAmounts = prefs.hideAmounts,
            budgetWarningPercent = prefs.budgetWarningPercent,
            defaultExpenseCategory = prefs.defaultExpenseCategory
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                _uiState.update {
                    it.copy(
                        hideAmounts = prefs.hideAmounts,
                        budgetWarningPercent = prefs.budgetWarningPercent,
                        defaultExpenseCategory = prefs.defaultExpenseCategory
                    )
                }
            }
        }
        viewModelScope.launch {
            billRepository.dataVersion.drop(1).collect {
                refreshInternal()
            }
        }
        viewModelScope.launch { refreshInternal() }
    }

    fun toggleHideAmounts() {
        prefs.hideAmounts = !prefs.hideAmounts
    }

    // ---------------- 月份与刷新 ----------------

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

    fun refresh() {
        viewModelScope.launch { refreshInternal() }
    }

    private suspend fun refreshInternal() {
        val month = _uiState.value.monthParam
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        billRepository.getMonthlyAnalytics(month)
            .onSuccess { analytics ->
                _uiState.update {
                    it.copy(isLoading = false, analytics = analytics, errorMessage = null)
                }
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "加载月度洞察失败"
                    )
                }
            }

        billRepository.listCategories()
            .onSuccess { categories ->
                _uiState.update { it.copy(categories = categories) }
            }
    }

    // ---------------- 演示数据 ----------------

    fun loadDemoData() {
        if (_uiState.value.isLoadingDemo) return
        _uiState.update { it.copy(isLoadingDemo = true) }

        viewModelScope.launch {
            authRepository.loadDemoData()
                .onSuccess { result ->
                    // 触发全局数据版本变更，其它页面同步刷新
                    billRepository.notifyDataChanged()
                    _uiState.update {
                        it.copy(
                            isLoadingDemo = false,
                            snackbarMessage = "已载入演示数据：${result.transactionsCreated} 笔账单、" +
                                "${result.budgetsCreated} 条预算、" +
                                "${result.splitGroupsCreated} 个分账组、" +
                                "${result.splitBillsCreated} 笔分账明细"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingDemo = false,
                            snackbarMessage = error.message ?: "载入演示数据失败"
                        )
                    }
                }
        }
    }

    // ---------------- 预算 ----------------

    fun saveBudget(limitCents: Int, warningPercent: Int? = null) {
        if (_uiState.value.isSavingBudget) return
        if (limitCents <= 0) {
            _uiState.update { it.copy(snackbarMessage = "预算金额必须大于 0") }
            return
        }
        if (warningPercent != null) {
            prefs.budgetWarningPercent = warningPercent
        }

        val month = _uiState.value.monthParam
        _uiState.update { it.copy(isSavingBudget = true) }

        viewModelScope.launch {
            billRepository.upsertBudget(month, limitCents)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSavingBudget = false, snackbarMessage = "本月预算已更新")
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBudget = false,
                            snackbarMessage = error.message ?: "保存预算失败"
                        )
                    }
                }
        }
    }

    // ---------------- 记账（FAB 弹窗复用） ----------------

    fun createBill(request: BillCreateRequest, onSuccess: () -> Unit) {
        if (_uiState.value.isSavingBill) return
        _uiState.update { it.copy(isSavingBill = true) }

        viewModelScope.launch {
            billRepository.createBill(request)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSavingBill = false, snackbarMessage = "已记一笔")
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBill = false,
                            snackbarMessage = error.message ?: "记账失败"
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

    // ---------------- 一次性消息 ----------------

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    companion object {
        fun Factory(
            billRepository: BillRepository,
            authRepository: AuthRepository,
            prefs: AppPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
                        return DashboardViewModel(billRepository, authRepository, prefs) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}

/** `YearMonth` -> 后端月份参数 `yyyy-MM` */
private fun YearMonth.toMonthParam(): String =
    "${year}-${monthValue.toString().padStart(2, '0')}"
