package com.campusledger.app.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppStrings
import com.campusledger.app.data.remote.dto.SavingsGoalCreate
import com.campusledger.app.data.remote.dto.SavingsGoalOut
import com.campusledger.app.data.remote.dto.SavingsGoalPatch
import com.campusledger.app.data.repository.PlanningRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

/** 攒钱心愿单弹层状态 */
data class SavingsGoalsUiState(
    val goals: List<SavingsGoalOut> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val activeGoals: List<SavingsGoalOut>
        get() = goals.filter { !it.isCompleted }

    val activeCount: Int
        get() = goals.count { !it.isCompleted }

    /** 最近更新的一条进行中心愿；没有进行中心愿时回退到列表第一条 */
    val latestActiveGoal: SavingsGoalOut?
        get() = activeGoals.maxByOrNull { it.updatedAt.ifBlank { it.createdAt } } ?: goals.firstOrNull()
}

/**
 * 攒钱心愿单 ViewModel（Wave 2A 功能 #8）：
 * 列表加载、新建、编辑、存入 / 取出与删除，全部走 [PlanningRepository]。
 */
class SavingsGoalsViewModel(
    private val planningRepository: PlanningRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SavingsGoalsUiState())
    val uiState: StateFlow<SavingsGoalsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { loadGoalsInternal() }
    }

    private suspend fun loadGoalsInternal() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        planningRepository.listGoals()
            .onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        goals = sortGoals(list),
                        errorMessage = null
                    )
                }
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_goal_err_load, "加载攒钱心愿失败")
                    )
                }
            }
    }

    // ---------------- 新建 / 编辑 ----------------

    fun createGoal(
        name: String,
        targetCents: Long,
        savedCents: Long,
        deadlineDate: String?,
        note: String,
        onSuccess: () -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val trimmedName = name.trim()
        validateGoalFields(trimmedName, targetCents, deadlineDate)?.let { message ->
            _uiState.update { it.copy(snackbarMessage = message) }
            return
        }
        if (savedCents < 0L) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_goal_val_saved_neg,
                        "初始已存金额不能小于 0"
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.createGoal(
                SavingsGoalCreate(
                    name = trimmedName,
                    targetCents = targetCents,
                    savedCents = savedCents,
                    deadlineDate = deadlineDate?.trim()?.takeIf { it.isNotEmpty() },
                    note = note.trim().take(256)
                )
            )
                .onSuccess { created ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            goals = sortGoals(
                                listOf(created) + state.goals.filterNot { it.id == created.id }
                            ),
                            snackbarMessage = AppStrings.get(
                                R.string.vm_goal_msg_created_fmt,
                                "已新建心愿「%1\$s」",
                                created.name
                            )
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_goal_err_create, "新建心愿失败")
                        )
                    }
                }
        }
    }

    fun updateGoal(
        goalId: Int,
        name: String,
        targetCents: Long,
        deadlineDate: String?,
        note: String,
        onSuccess: () -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val trimmedName = name.trim()
        validateGoalFields(trimmedName, targetCents, deadlineDate)?.let { message ->
            _uiState.update { it.copy(snackbarMessage = message) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.patchGoal(
                goalId,
                SavingsGoalPatch(
                    name = trimmedName,
                    targetCents = targetCents,
                    deadlineDate = deadlineDate?.trim()?.takeIf { it.isNotEmpty() },
                    note = note.trim().take(256)
                )
            )
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            goals = sortGoals(
                                state.goals.map { if (it.id == updated.id) updated else it }
                            ),
                            snackbarMessage = AppStrings.get(R.string.vm_goal_msg_updated, "心愿已更新")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_goal_err_update, "更新心愿失败")
                        )
                    }
                }
        }
    }

    // ---------------- 存入 / 取出 / 删除 ----------------

    fun contribute(goalId: Int, deltaCents: Long, onSuccess: () -> Unit = {}) {
        if (_uiState.value.isSaving) return
        if (deltaCents == 0L) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_goal_val_zero, "金额不能为 0"))
            }
            return
        }
        val current = _uiState.value.goals.firstOrNull { it.id == goalId }
        if (current != null && deltaCents < 0L && abs(deltaCents) > current.savedCents) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_goal_val_withdraw_exceed,
                        "取出金额不能超过当前已存金额"
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.contributeGoal(goalId, deltaCents)
                .onSuccess { updated ->
                    val absText = AmountFormatter.formatAbsolute(
                        abs(deltaCents),
                        omitZeroDecimals = true,
                        currency = AppStrings.currentCurrency()
                    )
                    val message = if (deltaCents > 0L) {
                        AppStrings.get(R.string.vm_goal_msg_deposited_fmt, "已存入 %1\$s", absText)
                    } else {
                        AppStrings.get(R.string.vm_goal_msg_withdrawn_fmt, "已取出 %1\$s", absText)
                    }
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            goals = sortGoals(
                                state.goals.map { if (it.id == updated.id) updated else it }
                            ),
                            snackbarMessage = message
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_goal_err_contribute, "更新心愿金额失败")
                        )
                    }
                }
        }
    }

    fun deleteGoal(goalId: Int, onSuccess: () -> Unit = {}) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            planningRepository.deleteGoal(goalId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            goals = state.goals.filterNot { it.id == goalId },
                            snackbarMessage = AppStrings.get(R.string.vm_goal_msg_deleted, "心愿已删除")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_goal_err_delete, "删除心愿失败")
                        )
                    }
                }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---------------- 内部 ----------------

    private fun validateGoalFields(
        name: String,
        targetCents: Long,
        deadlineDate: String?
    ): String? {
        if (name.isEmpty()) return AppStrings.get(R.string.vm_goal_val_name_empty, "心愿名称不能为空")
        if (name.length > 64) return AppStrings.get(R.string.vm_goal_val_name_long, "心愿名称不能超过 64 个字符")
        if (targetCents <= 0L) return AppStrings.get(R.string.vm_goal_val_target_pos, "目标金额必须大于 0")
        val deadline = deadlineDate?.trim().orEmpty()
        if (deadline.isNotEmpty()) {
            val parsed = runCatching { LocalDate.parse(deadline) }.getOrNull()
            if (parsed == null) return AppStrings.get(R.string.vm_goal_val_deadline_fmt, "截止日期格式应为 YYYY-MM-DD")
        }
        return null
    }

    private fun sortGoals(goals: List<SavingsGoalOut>): List<SavingsGoalOut> =
        goals.sortedWith(
            compareBy<SavingsGoalOut> { it.isCompleted }
                .thenByDescending { it.updatedAt.ifBlank { it.createdAt } }
                .thenByDescending { it.id }
        )

    companion object {
        fun Factory(planningRepository: PlanningRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SavingsGoalsViewModel::class.java)) {
                        return SavingsGoalsViewModel(planningRepository) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
