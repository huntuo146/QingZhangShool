package com.campusledger.app.ui.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.LedgerNotifier
import com.campusledger.app.core.UrlNormalizer
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.data.remote.dto.AiPeriodAnalyzeRequest
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.CategoryBudgetOut
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.remote.dto.PeriodAnalyticsOut
import com.campusledger.app.data.remote.dto.QuickParseRequest
import com.campusledger.app.data.remote.dto.QuickParseResponse
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.PlanningRepository
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.components.clampSelectableMonth
import com.campusledger.app.ui.components.formatLocalizedYearMonth
import com.campusledger.app.ui.planning.PlanningFormatters
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** 洞察页展示周期：月度（原有全部能力）/ 学期 / 年度（期间总结 + AI 复盘） */
enum class InsightMode(val label: String) {
    MONTHLY("月度"),
    SEMESTER("学期"),
    YEAR("年度")
}

/**
 * 洞察页状态。
 *
 * [selectedMonth] 以 [YearMonth] 保存，发给后端时走 `yyyy-MM` 字符串。
 */
data class DashboardUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val insightMode: InsightMode = InsightMode.MONTHLY,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val analytics: MonthlyAnalyticsOut? = null,
    val categories: CategoriesResponse? = null,
    val categoryBudgetOuts: List<CategoryBudgetOut> = emptyList(),
    val isLoadingCategoryBudgets: Boolean = false,
    val isSavingCategoryBudget: Boolean = false,
    val isLoadingDemo: Boolean = false,
    val isSavingBill: Boolean = false,
    val isSavingBudget: Boolean = false,
    val hideAmounts: Boolean = false,
    val budgetWarningPercent: Int = 80,
    val defaultExpenseCategory: String = "餐饮",
    val snackbarMessage: String? = null,
    // 学期 / 年度期间总结
    val periodYear: Int = YearMonth.now().year,
    val periodSemester: String = PlanningFormatters.defaultSemesterForMonth(LocalDate.now().monthValue),
    val periodAnalytics: PeriodAnalyticsOut? = null,
    val isLoadingPeriod: Boolean = false,
    val periodErrorMessage: String? = null,
    // AI 期间复盘
    val isGeneratingPeriodReport: Boolean = false,
    val periodReport: AIReportOut? = null,
    val periodReportError: String? = null,
    val periodAiHasApiKey: Boolean = false
) {
    /** 本地化月份标题，例如 `2026年12月` / `Dec 2026` */
    val monthLabel: String
        get() = formatLocalizedYearMonth(selectedMonth, AppStrings.currentLanguageTag())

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
    private val prefs: AppPreferences,
    private val appContext: Context? = null,
    private val planningRepository: PlanningRepository? = null,
    private val aiRepository: AiRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            hideAmounts = prefs.hideAmounts,
            budgetWarningPercent = prefs.budgetWarningPercent,
            defaultExpenseCategory = prefs.defaultExpenseCategory,
            periodAiHasApiKey = prefs.aiApiKey.trim().isNotEmpty()
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    /** AI 期间复盘请求令牌：切换周期或重新发起时递增，过期响应直接丢弃 */
    private var periodReportToken: Int = 0

    init {
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                _uiState.update {
                    it.copy(
                        hideAmounts = prefs.hideAmounts,
                        budgetWarningPercent = prefs.budgetWarningPercent,
                        defaultExpenseCategory = prefs.defaultExpenseCategory,
                        periodAiHasApiKey = prefs.aiApiKey.trim().isNotEmpty()
                    )
                }
                _uiState.value.analytics?.let { syncWidgetSnapshot(it) }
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
        appContext?.let { context ->
            runCatching { CampusLedgerWidgetProvider.updateAll(context) }
        }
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
                notifyBudgetAlertIfNeeded(analytics)
                syncWidgetSnapshot(analytics)
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_dash_err_load_monthly, "加载月度洞察失败")
                    )
                }
            }

        billRepository.listCategories()
            .onSuccess { categories ->
                _uiState.update { it.copy(categories = categories) }
            }

        billRepository.listCategoryBudgets(month)
            .onSuccess { budgets ->
                if (_uiState.value.monthParam == month) {
                    _uiState.update { it.copy(categoryBudgetOuts = budgets) }
                }
            }

        if (_uiState.value.insightMode != InsightMode.MONTHLY) {
            loadPeriodInternal(clearReport = false)
        }
    }

    // ---------------- 洞察周期切换（月度 / 学期 / 年度） ----------------

    fun setInsightMode(mode: InsightMode) {
        if (_uiState.value.insightMode == mode) return
        _uiState.update { it.copy(insightMode = mode) }
        if (mode != InsightMode.MONTHLY) {
            viewModelScope.launch { loadPeriodInternal(clearReport = true) }
        }
    }

    fun prevPeriodYear() {
        changePeriodYear(-1)
    }

    fun nextPeriodYear() {
        changePeriodYear(1)
    }

    private fun changePeriodYear(delta: Int) {
        val current = _uiState.value.periodYear
        val next = PlanningFormatters.clampPeriodYear(current + delta)
        if (next == current) return
        _uiState.update { it.copy(periodYear = next) }
        viewModelScope.launch { loadPeriodInternal(clearReport = true) }
    }

    fun selectPeriodSemester(semester: String) {
        val normalized = PlanningFormatters.normalizeSemester(semester)
        if (normalized == _uiState.value.periodSemester) return
        _uiState.update { it.copy(periodSemester = normalized) }
        viewModelScope.launch { loadPeriodInternal(clearReport = true) }
    }

    fun refreshPeriod() {
        viewModelScope.launch { loadPeriodInternal(clearReport = true) }
    }

    private suspend fun loadPeriodInternal(clearReport: Boolean) {
        val repo = planningRepository
        if (repo == null) {
            _uiState.update {
                it.copy(
                    isLoadingPeriod = false,
                    periodErrorMessage = AppStrings.get(
                        R.string.vm_dash_err_period_unavail,
                        "期间洞察服务不可用，请稍后重试"
                    )
                )
            }
            return
        }

        val state = _uiState.value
        val requestMode = state.insightMode
        val requestYear = state.periodYear
        val requestSemester = state.periodSemester
        val periodType = if (state.insightMode == InsightMode.YEAR) "year" else "semester"
        val semester = if (state.insightMode == InsightMode.SEMESTER) state.periodSemester else null
        if (clearReport) {
            periodReportToken += 1
        }
        _uiState.update { current ->
            current.copy(
                isLoadingPeriod = true,
                periodErrorMessage = null,
                periodAnalytics = if (clearReport) null else current.periodAnalytics,
                periodReport = if (clearReport) null else current.periodReport,
                periodReportError = if (clearReport) null else current.periodReportError,
                isGeneratingPeriodReport = if (clearReport) false else current.isGeneratingPeriodReport
            )
        }

        repo.getPeriodAnalytics(periodType, state.periodYear, semester)
            .onSuccess { period ->
                val current = _uiState.value
                if (current.insightMode == requestMode &&
                    current.periodYear == requestYear &&
                    current.periodSemester == requestSemester
                ) {
                    _uiState.update {
                        it.copy(
                            isLoadingPeriod = false,
                            periodAnalytics = period,
                            periodErrorMessage = null
                        )
                    }
                }
            }
            .onFailure { error ->
                val current = _uiState.value
                if (current.insightMode == requestMode &&
                    current.periodYear == requestYear &&
                    current.periodSemester == requestSemester
                ) {
                    _uiState.update {
                        it.copy(
                            isLoadingPeriod = false,
                            periodErrorMessage = error.message
                                ?: AppStrings.get(R.string.vm_dash_err_load_period, "加载期间账单总结失败")
                        )
                    }
                }
            }
    }

    // ---------------- 分类子预算管理 ----------------

    fun saveCategoryBudget(category: String, limitCents: Long, onSuccess: () -> Unit = {}) {
        if (_uiState.value.isSavingCategoryBudget) return
        val trimmed = category.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_dash_val_cat_empty, "请先选择分类"))
            }
            return
        }
        if (limitCents <= 0L) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_dash_val_cat_budget_pos,
                        "分类预算上限必须大于 0"
                    )
                )
            }
            return
        }

        val month = _uiState.value.monthParam
        _uiState.update { it.copy(isSavingCategoryBudget = true) }
        viewModelScope.launch {
            billRepository.upsertCategoryBudget(month, trimmed, limitCents)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSavingCategoryBudget = false,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_dash_msg_cat_budget_saved_fmt,
                                "已保存「%1\$s」分类预算",
                                AppStrings.displayCategory(trimmed)
                            )
                        )
                    }
                    refreshCategoryBudgetsInternal(month)
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingCategoryBudget = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_dash_err_cat_budget_save, "保存分类预算失败")
                        )
                    }
                }
        }
    }

    fun deleteCategoryBudget(budgetId: Int) {
        val month = _uiState.value.monthParam
        viewModelScope.launch {
            billRepository.deleteCategoryBudget(budgetId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            snackbarMessage = AppStrings.get(
                                R.string.vm_dash_msg_cat_budget_deleted,
                                "分类预算已删除"
                            )
                        )
                    }
                    refreshCategoryBudgetsInternal(month)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_dash_err_cat_budget_delete, "删除分类预算失败")
                        )
                    }
                }
        }
    }

    private suspend fun refreshCategoryBudgetsInternal(month: String) {
        _uiState.update { it.copy(isLoadingCategoryBudgets = true) }
        billRepository.listCategoryBudgets(month)
            .onSuccess { budgets ->
                if (_uiState.value.monthParam == month) {
                    _uiState.update {
                        it.copy(
                            isLoadingCategoryBudgets = false,
                            categoryBudgetOuts = budgets
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoadingCategoryBudgets = false) }
                }
            }
            .onFailure {
                _uiState.update { it.copy(isLoadingCategoryBudgets = false) }
            }
    }

    // ---------------- AI 期间复盘 ----------------

    fun generatePeriodReport() {
        val state = _uiState.value
        if (state.isGeneratingPeriodReport) return
        if (state.insightMode == InsightMode.MONTHLY) return

        val repo = aiRepository
        if (repo == null) {
            _uiState.update {
                it.copy(
                    periodReportError = AppStrings.get(
                        R.string.vm_dash_err_ai_unavail,
                        "AI 服务不可用，请稍后重试"
                    )
                )
            }
            return
        }

        val request = buildPeriodAnalyzeRequest(state)
        val token = ++periodReportToken
        _uiState.update { it.copy(isGeneratingPeriodReport = true, periodReportError = null) }
        viewModelScope.launch {
            repo.analyzePeriod(request)
                .onSuccess { report ->
                    if (token != periodReportToken) {
                        return@onSuccess
                    }
                    if (report.reportMarkdown.isBlank()) {
                        _uiState.update {
                            it.copy(
                                isGeneratingPeriodReport = false,
                                periodReportError = AppStrings.get(
                                    R.string.vm_ai_err_empty_body,
                                    "上游模型本次未返回有效正文，请点击重试或切换标准对话模型"
                                )
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isGeneratingPeriodReport = false,
                                periodReport = report,
                                periodReportError = null,
                                snackbarMessage = AppStrings.get(
                                    R.string.vm_dash_msg_period_report_ok,
                                    "AI 期间复盘已生成，已同步保存到 AI 顾问历史报告"
                                )
                            )
                        }
                    }
                }
                .onFailure { error ->
                    if (token == periodReportToken) {
                        _uiState.update {
                            it.copy(
                                isGeneratingPeriodReport = false,
                                periodReportError = error.message
                                    ?: AppStrings.get(R.string.vm_dash_err_period_report, "AI 期间复盘生成失败")
                            )
                        }
                    }
                }
        }
    }

    private fun buildPeriodAnalyzeRequest(state: DashboardUiState): AiPeriodAnalyzeRequest {
        val persona = prefs.aiPersona.trim()
            .takeIf { id -> AiPresets.personas.any { it.id == id } }
            ?: AiPresets.PERSONA_RATIONAL
        val customPrompt = if (persona == AiPresets.PERSONA_CUSTOM) {
            prefs.aiCustomPersonaPrompt.trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val apiKey = prefs.aiApiKey.trim()
        val modelName = prefs.aiModelName.trim()
        val baseUrl = UrlNormalizer.normalizeBaseUrl(prefs.aiBaseUrl)
            .getOrNull()
            ?.trimEnd('/')
        val online = apiKey.isNotEmpty() && modelName.isNotEmpty() && !baseUrl.isNullOrEmpty()
        val periodType = if (state.insightMode == InsightMode.YEAR) "year" else "semester"

        return AiPeriodAnalyzeRequest(
            periodType = periodType,
            year = state.periodYear,
            semester = if (state.insightMode == InsightMode.SEMESTER) state.periodSemester else null,
            persona = persona,
            customPersonaPrompt = customPrompt,
            desensitized = prefs.aiDesensitized,
            useOfflineFallback = !online,
            baseUrl = if (online) baseUrl else null,
            apiKey = if (online) apiKey else null,
            modelName = if (online) modelName else null,
            enableThinking = prefs.aiEnableThinking,
            reasoningEffort = prefs.aiReasoningEffort,
            maxTokens = prefs.aiMaxTokens,
            temperature = prefs.aiTemperature
        )
    }

    // ---------------- 演示数据 ----------------

    /**
     * 刷新月度洞察成功后检查预算占比并按去重键发送本地预算预警通知。
     * 仅在通知真正发出后更新 [AppPreferences.lastBudgetAlertKey]，避免权限未授时误吞提醒。
     */
    private fun notifyBudgetAlertIfNeeded(analytics: MonthlyAnalyticsOut) {
        if (!prefs.budgetNotifyEnabled) return
        val limit = analytics.budgetLimitCents
        if (limit <= 0) return
        val month = analytics.yearMonth.ifBlank { _uiState.value.monthParam }
        val ratio = if (analytics.budgetUsedRatio > 0.0) {
            analytics.budgetUsedRatio
        } else {
            analytics.totalExpenseCents.toDouble() / limit.toDouble()
        }
        val decision = LedgerNotifier.evaluateBudgetAlertKey(
            yearMonth = month,
            usedRatio = ratio,
            warningPercent = prefs.budgetWarningPercent,
            lastAlertKey = prefs.lastBudgetAlertKey
        ) ?: return
        val context = appContext ?: return
        val (alertKey, level) = decision
        val shown = runCatching {
            LedgerNotifier(context).showBudgetAlert(
                level = level,
                yearMonth = month,
                usedRatio = ratio,
                limitCents = limit.toLong(),
                expenseCents = analytics.totalExpenseCents.toLong()
            )
        }.getOrDefault(false)
        if (shown) {
            prefs.lastBudgetAlertKey = alertKey
        }
    }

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
                            snackbarMessage = AppStrings.get(
                                R.string.vm_demo_loaded_fmt,
                                "已载入演示数据：%1\$d 笔账单、%2\$d 条预算、%3\$d 个分账组、%4\$d 笔分账明细",
                                result.transactionsCreated,
                                result.budgetsCreated,
                                result.splitGroupsCreated,
                                result.splitBillsCreated
                            )
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingDemo = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_demo_load_err, "载入演示数据失败")
                        )
                    }
                }
        }
    }

    // ---------------- 预算 ----------------

    fun saveBudget(limitCents: Int, warningPercent: Int? = null) {
        if (_uiState.value.isSavingBudget) return
        if (limitCents <= 0) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_budget_val_pos, "预算金额必须大于 0"))
            }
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
                        it.copy(
                            isSavingBudget = false,
                            snackbarMessage = AppStrings.get(R.string.vm_budget_msg_updated, "本月预算已更新")
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBudget = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_budget_err_save, "保存预算失败")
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
                        it.copy(
                            isSavingBill = false,
                            snackbarMessage = AppStrings.get(R.string.vm_bill_msg_created, "已记一笔")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBill = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_bill_err_create, "记账失败")
                        )
                    }
                }
        }
    }

    // ---------------- 一句话 AI 速记 ----------------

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
        if (_uiState.value.isSavingBill) {
            onDone(
                Result.failure(
                    IllegalStateException(
                        AppStrings.get(R.string.vm_batch_err_saving, "正在保存中，请稍候")
                    )
                )
            )
            return
        }
        _uiState.update { it.copy(isSavingBill = true) }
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
                        isSavingBill = false,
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
                    it.copy(isSavingBill = false, snackbarMessage = message)
                }
                onDone(Result.failure(IllegalStateException(message, failure)))
            }
        }
    }

    /** 把当前月度快照写入本地偏好并刷新桌面小组件 */
    private fun syncWidgetSnapshot(analytics: MonthlyAnalyticsOut) {
        val limitCents = analytics.budgetLimitCents.toLong().coerceAtLeast(0L)
        val expenseCents = analytics.totalExpenseCents.toLong().coerceAtLeast(0L)
        val remainingCents = if (limitCents > 0L) limitCents - expenseCents else 0L
        val today = LocalDate.now()
        val selectedMonth = _uiState.value.selectedMonth
        val isCurrentMonth = selectedMonth == YearMonth.from(today)
        val remainingDays = if (isCurrentMonth) {
            (selectedMonth.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
        } else {
            0
        }
        val dailyAvailableCents = if (limitCents > 0L && remainingCents > 0L && remainingDays > 0) {
            remainingCents / remainingDays
        } else {
            0L
        }
        prefs.widgetMonthLabel = _uiState.value.monthLabel
        prefs.widgetExpenseCents = expenseCents
        prefs.widgetRemainingCents = remainingCents
        prefs.widgetDailyAvailableCents = dailyAvailableCents
        prefs.widgetBudgetLimitCents = limitCents
        appContext?.let { context ->
            runCatching { CampusLedgerWidgetProvider.updateAll(context) }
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

    // ---------------- 一次性消息 ----------------

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    companion object {
        fun Factory(
            billRepository: BillRepository,
            authRepository: AuthRepository,
            prefs: AppPreferences,
            appContext: Context? = null,
            planningRepository: PlanningRepository? = null,
            aiRepository: AiRepository? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
                        return DashboardViewModel(
                            billRepository,
                            authRepository,
                            prefs,
                            appContext,
                            planningRepository,
                            aiRepository
                        ) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}

/** `YearMonth` -> 后端月份参数 `yyyy-MM` */
private fun YearMonth.toMonthParam(): String =
    "${year}-${monthValue.toString().padStart(2, '0')}"
