package com.campusledger.app.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.data.remote.dto.RecurringRuleCreate
import com.campusledger.app.data.remote.dto.RecurringRuleOut
import com.campusledger.app.data.remote.dto.RecurringRulePatch
import com.campusledger.app.data.repository.PlanningRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 周期账单弹层状态 */
data class RecurringBillsUiState(
    val items: List<RecurringRuleOut> = emptyList(),
    val dueCount: Int = 0,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
)

/**
 * 周期账单 / 固定收支模板 ViewModel（Wave 2B 功能 #5）：
 * 列表加载、新建、编辑、启停、删除、一键补记与立即记一笔，全部走 [PlanningRepository]。
 */
class RecurringBillsViewModel(
    private val planningRepository: PlanningRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecurringBillsUiState())
    val uiState: StateFlow<RecurringBillsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { loadInternal() }
    }

    private suspend fun loadInternal() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        planningRepository.listRecurring()
            .onSuccess { response ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        items = sortRules(response.items),
                        dueCount = response.dueCount.coerceAtLeast(0),
                        errorMessage = null
                    )
                }
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_rec_err_load, "加载周期账单失败")
                    )
                }
            }
    }

    // ---------------- 新建 / 编辑 ----------------

    fun createRule(
        direction: String,
        amountCents: Long,
        category: String,
        merchant: String,
        itemDesc: String,
        note: String,
        frequency: String,
        dayOfPeriod: Int,
        nextRunDate: String?,
        onSuccess: () -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val normalizedFrequency = RecurringFormatters.normalizeFrequency(frequency)
        RecurringFormatters.validateRuleInput(
            amountCents = amountCents,
            category = category,
            frequency = normalizedFrequency,
            dayOfPeriod = dayOfPeriod,
            nextRunDate = nextRunDate
        )?.let { message ->
            _uiState.update { it.copy(snackbarMessage = message) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.createRecurring(
                RecurringRuleCreate(
                    direction = RecurringFormatters.normalizeDirection(direction),
                    amountCents = amountCents,
                    category = category.trim(),
                    merchant = merchant.trim().take(64),
                    itemDesc = itemDesc.trim().take(128),
                    note = note.trim().take(256),
                    frequency = normalizedFrequency,
                    dayOfPeriod = RecurringFormatters.clampDayOfPeriod(normalizedFrequency, dayOfPeriod),
                    nextRunDate = nextRunDate?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
                .onSuccess { created ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            items = sortRules(
                                listOf(created) + state.items.filterNot { it.id == created.id }
                            ),
                            snackbarMessage = AppStrings.get(R.string.vm_rec_msg_created, "已新建周期规则")
                        )
                    }
                    onSuccess()
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_create, "新建周期规则失败")
                        )
                    }
                }
        }
    }

    fun updateRule(
        ruleId: Int,
        amountCents: Long,
        category: String,
        merchant: String,
        itemDesc: String,
        note: String,
        frequency: String,
        dayOfPeriod: Int,
        nextRunDate: String?,
        onSuccess: () -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val normalizedFrequency = RecurringFormatters.normalizeFrequency(frequency)
        RecurringFormatters.validateRuleInput(
            amountCents = amountCents,
            category = category,
            frequency = normalizedFrequency,
            dayOfPeriod = dayOfPeriod,
            nextRunDate = nextRunDate
        )?.let { message ->
            _uiState.update { it.copy(snackbarMessage = message) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.patchRecurring(
                ruleId,
                RecurringRulePatch(
                    amountCents = amountCents,
                    category = category.trim(),
                    merchant = merchant.trim().take(64),
                    itemDesc = itemDesc.trim().take(128),
                    note = note.trim().take(256),
                    frequency = normalizedFrequency,
                    dayOfPeriod = RecurringFormatters.clampDayOfPeriod(normalizedFrequency, dayOfPeriod),
                    nextRunDate = nextRunDate?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            items = sortRules(
                                state.items.map { if (it.id == updated.id) updated else it }
                            ),
                            snackbarMessage = AppStrings.get(R.string.vm_rec_msg_updated, "周期规则已更新")
                        )
                    }
                    onSuccess()
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_update, "更新周期规则失败")
                        )
                    }
                }
        }
    }

    // ---------------- 启停 / 删除 / 触发 ----------------

    fun toggleActive(rule: RecurringRuleOut) {
        if (_uiState.value.isSaving) return
        val nextActive = !rule.isActive
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.patchRecurring(rule.id, RecurringRulePatch(isActive = nextActive))
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            items = sortRules(
                                state.items.map { if (it.id == updated.id) updated else it }
                            ),
                            snackbarMessage = if (nextActive) {
                                AppStrings.get(R.string.vm_rec_msg_enabled, "已启用周期规则")
                            } else {
                                AppStrings.get(R.string.vm_rec_msg_paused, "已暂停周期规则")
                            }
                        )
                    }
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_toggle, "切换启用状态失败")
                        )
                    }
                }
        }
    }

    fun deleteRule(ruleId: Int) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.deleteRecurring(ruleId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            items = state.items.filterNot { it.id == ruleId },
                            snackbarMessage = AppStrings.get(R.string.vm_rec_msg_deleted, "周期规则已删除")
                        )
                    }
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_delete, "删除周期规则失败")
                        )
                    }
                }
        }
    }

    fun applyDue() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.applyDueRecurring()
                .onSuccess { response ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            dueCount = 0,
                            snackbarMessage = if (response.createdCount > 0) {
                                AppStrings.get(
                                    R.string.vm_rec_msg_applied_fmt,
                                    "已一键补记 %1\$d 笔到期账单",
                                    response.createdCount
                                )
                            } else {
                                AppStrings.get(R.string.vm_rec_msg_none_due, "暂无到期账单需要补记")
                            }
                        )
                    }
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_apply, "一键补记失败")
                        )
                    }
                }
        }
    }

    fun triggerNow(ruleId: Int) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.triggerRecurring(ruleId)
                .onSuccess { bill ->
                    val title = bill.itemDesc.ifBlank {
                        bill.merchant.ifBlank {
                            if (bill.category.isNotBlank()) {
                                AppStrings.displayCategory(bill.category)
                            } else {
                                AppStrings.get(R.string.vm_rec_default_title, "固定收支")
                            }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_rec_msg_triggered_fmt,
                                "已立即记一笔：%1\$s",
                                title
                            )
                        )
                    }
                    loadInternal()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_rec_err_trigger, "立即记账失败")
                        )
                    }
                }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun sortRules(rules: List<RecurringRuleOut>): List<RecurringRuleOut> =
        rules.sortedWith(
            compareBy<RecurringRuleOut> { !it.isActive }
                .thenBy { it.nextRunDate.ifBlank { "9999-12-31" } }
                .thenBy { it.id }
        )

    companion object {
        fun Factory(planningRepository: PlanningRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(RecurringBillsViewModel::class.java)) {
                        return RecurringBillsViewModel(planningRepository) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
