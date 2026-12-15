package com.campusledger.app.data.repository

import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.PeriodAnalyticsOut
import com.campusledger.app.data.remote.dto.RecurringApplyDueResponse
import com.campusledger.app.data.remote.dto.RecurringRuleCreate
import com.campusledger.app.data.remote.dto.RecurringRuleListResponse
import com.campusledger.app.data.remote.dto.RecurringRuleOut
import com.campusledger.app.data.remote.dto.RecurringRulePatch
import com.campusledger.app.data.remote.dto.SavingsGoalContributeRequest
import com.campusledger.app.data.remote.dto.SavingsGoalCreate
import com.campusledger.app.data.remote.dto.SavingsGoalOut
import com.campusledger.app.data.remote.dto.SavingsGoalPatch
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

/**
 * 计划类仓库：周期账单 / 攒钱心愿单 / 年度与学期期间洞察。
 *
 * 周期规则产生真实账单（apply-due 或手动 trigger）时统一调用
 * [BillRepository.notifyDataChanged]，账单页与洞察页会自动刷新。
 *
 * 统一约定：[CancellationException] 原样重抛，其他异常转成
 * `Result.failure(IllegalStateException(用户可读文案, 原异常))`。
 */
class PlanningRepository(
    private val api: ApiService,
    private val billRepository: BillRepository
) {

    // ---------------- 周期账单 ----------------

    suspend fun listRecurring(): Result<RecurringRuleListResponse> =
        readCall { api.listRecurringRules() }

    suspend fun createRecurring(body: RecurringRuleCreate): Result<RecurringRuleOut> =
        writeCall { api.createRecurringRule(body) }

    suspend fun patchRecurring(ruleId: Int, body: RecurringRulePatch): Result<RecurringRuleOut> =
        writeCall { api.patchRecurringRule(ruleId, body) }

    suspend fun deleteRecurring(ruleId: Int): Result<Unit> = writeCall {
        val response = api.deleteRecurringRule(ruleId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    /** 把全部到期规则幂等写入账单；真实产生账单时刷新全局数据版本 */
    suspend fun applyDueRecurring(): Result<RecurringApplyDueResponse> {
        val result = safeCall { api.applyDueRecurringRules() }
        result.onSuccess { response ->
            if (response.createdCount > 0) {
                billRepository.notifyDataChanged()
            }
        }
        return result
    }

    /** 手动立即触发一条周期规则生成账单 */
    suspend fun triggerRecurring(ruleId: Int): Result<BillOut> {
        val result = safeCall { api.triggerRecurringRule(ruleId) }
        result.onSuccess {
            billRepository.notifyDataChanged()
        }
        return result
    }

    // ---------------- 攒钱心愿单 ----------------

    suspend fun listGoals(): Result<List<SavingsGoalOut>> = readCall { api.listGoals() }

    suspend fun createGoal(body: SavingsGoalCreate): Result<SavingsGoalOut> =
        writeCall { api.createGoal(body) }

    suspend fun patchGoal(goalId: Int, body: SavingsGoalPatch): Result<SavingsGoalOut> =
        writeCall { api.patchGoal(goalId, body) }

    suspend fun deleteGoal(goalId: Int): Result<Unit> = writeCall {
        val response = api.deleteGoal(goalId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    suspend fun contributeGoal(goalId: Int, deltaCents: Long): Result<SavingsGoalOut> =
        writeCall {
            api.contributeGoal(
                goalId,
                SavingsGoalContributeRequest(deltaCents = deltaCents)
            )
        }

    // ---------------- 期间洞察 ----------------

    suspend fun getPeriodAnalytics(
        periodType: String,
        year: Int,
        semester: String? = null
    ): Result<PeriodAnalyticsOut> = readCall {
        api.getPeriodAnalytics(
            periodType = periodType,
            year = year,
            semester = semester?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    // ---------------- 内部实现 ----------------

    private suspend fun <T> readCall(block: suspend () -> T): Result<T> = safeCall(block)

    private suspend fun <T> writeCall(block: suspend () -> T): Result<T> = safeCall(block)

    private suspend fun <T> safeCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        }
}
