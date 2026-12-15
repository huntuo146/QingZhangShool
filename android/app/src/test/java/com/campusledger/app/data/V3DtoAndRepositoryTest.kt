package com.campusledger.app.data

import com.campusledger.app.core.AppPreferences
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.AiPeriodAnalyzeRequest
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.remote.dto.QuickParseRequest
import com.campusledger.app.data.remote.dto.RecurringRuleCreate
import com.campusledger.app.data.remote.dto.RecurringRulePatch
import com.campusledger.app.data.remote.dto.SavingsGoalCreate
import com.campusledger.app.data.remote.dto.SavingsGoalPatch
import com.campusledger.app.data.remote.dto.SplitBillCreate
import com.campusledger.app.data.remote.dto.SplitItemInput
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.PlanningRepository
import com.campusledger.app.data.repository.SplitRepository
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * v3 数据层纯 JVM 单测：使用 MockWebServer 验证 [ApiService] 请求序列化与响应反序列化，
 * 覆盖账单标签 / 搜索筛选 / 批量操作 / CSV 导出 / 分类预算 / 周期账单 / 攒钱心愿单 /
 * 期间洞察 / 账号安全 / 分账同步入账本 / AI 周期复盘与一句话速记。
 */
class V3DtoAndRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var prefs: InMemoryAppPreferences
    private lateinit var billRepository: BillRepository
    private lateinit var planningRepository: PlanningRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var splitRepository: SplitRepository
    private lateinit var aiRepository: AiRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
        prefs = InMemoryAppPreferences()
        billRepository = BillRepository(api)
        planningRepository = PlanningRepository(api, billRepository)
        authRepository = AuthRepository(api, prefs)
        splitRepository = SplitRepository(api)
        aiRepository = AiRepository(api)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ---------------- 账单：筛选 / 标签 / 批量 / 导出 ----------------

    @Test
    fun listBillsSendsV3FiltersAndParsesTags() = runBlocking {
        enqueueJson(
            """
            {
              "total": 1,
              "items": [
                {
                  "id": 7,
                  "occurred_at": "2026-12-01T08:00:00Z",
                  "direction": "expense",
                  "amount_cents": 3500,
                  "merchant": "瑞幸",
                  "item_desc": "拿铁",
                  "category": "奶茶零食",
                  "note": "复习提神",
                  "source": "manual",
                  "tags": ["咖啡", "提神"],
                  "is_demo": false,
                  "created_at": "2026-12-01T08:00:00Z"
                }
              ]
            }
            """.trimIndent()
        )

        val result = billRepository.listBills(
            month = "2026-12",
            category = null,
            direction = "expense",
            tag = "咖啡",
            keyword = "瑞幸",
            minAmountCents = 2000L,
            maxAmountCents = 5000L
        )

        assertTrue("listBills 应成功: ${result.exceptionOrNull()}", result.isSuccess)
        val page = result.getOrThrow()
        assertEquals(1, page.total)
        assertEquals(listOf("咖啡", "提神"), page.items[0].tags)
        assertEquals("瑞幸", page.items[0].merchant)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        val url = requireNotNull(recorded.requestUrl)
        assertEquals("/api/v1/bills", url.encodedPath)
        assertEquals("2026-12", url.queryParameter("month"))
        assertEquals("expense", url.queryParameter("direction"))
        assertEquals("咖啡", url.queryParameter("tag"))
        assertEquals("瑞幸", url.queryParameter("keyword"))
        assertEquals("2000", url.queryParameter("min_amount_cents"))
        assertEquals("5000", url.queryParameter("max_amount_cents"))
        assertEquals("100", url.queryParameter("limit"))
        assertEquals("0", url.queryParameter("offset"))
    }

    @Test
    fun listTagsParsesArrayAndCreateBillSerializesTags() = runBlocking {
        enqueueJson("""["聚餐","奶茶","复习"]""")
        val tagsResult = billRepository.listTags()
        assertTrue(tagsResult.isSuccess)
        assertEquals(listOf("聚餐", "奶茶", "复习"), tagsResult.getOrThrow())
        val tagsRequest = server.takeRequest()
        assertEquals("GET", tagsRequest.method)
        assertEquals("/api/v1/bills/tags", tagsRequest.requestUrl?.encodedPath)

        enqueueJson(
            """
            {
              "id": 21,
              "occurred_at": "2026-12-02T12:00:00Z",
              "direction": "expense",
              "amount_cents": 1800,
              "merchant": "二食堂",
              "item_desc": "午饭",
              "category": "食堂正餐",
              "note": "",
              "source": "manual",
              "tags": ["夜宵", "AA"],
              "is_demo": false,
              "created_at": "2026-12-02T12:00:00Z"
            }
            """.trimIndent()
        )
        val versionBefore = billRepository.dataVersion.value
        val createResult = billRepository.createBill(
            BillCreateRequest(
                direction = "expense",
                amountCents = 1800,
                itemDesc = "午饭",
                merchant = "二食堂",
                category = "食堂正餐",
                note = "",
                tags = listOf("夜宵", "AA")
            )
        )
        assertTrue(createResult.isSuccess)
        assertEquals(listOf("夜宵", "AA"), createResult.getOrThrow().tags)
        assertEquals(versionBefore + 1, billRepository.dataVersion.value)

        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/api/v1/bills", createRequest.requestUrl?.encodedPath)
        val body = requestJson(createRequest)
        assertEquals(
            listOf("夜宵", "AA"),
            body.getAsJsonArray("tags").map { it.asString }
        )
    }

    @Test
    fun patchBillSerializesTagsList() = runBlocking {
        enqueueJson(
            """
            {
              "bill": {
                "id": 21,
                "occurred_at": "2026-12-02T12:00:00Z",
                "direction": "expense",
                "amount_cents": 1800,
                "merchant": "二食堂",
                "item_desc": "午饭",
                "category": "食堂正餐",
                "note": "改备注",
                "source": "manual",
                "tags": ["学习"],
                "is_demo": false,
                "created_at": "2026-12-02T12:00:00Z"
              },
              "retroactively_updated_count": 2
            }
            """.trimIndent()
        )

        val result = billRepository.patchBill(
            21,
            BillPatchRequest(note = "改备注", tags = listOf("学习"))
        )
        assertTrue(result.isSuccess)
        val response = result.getOrThrow()
        assertEquals(2, response.retroactivelyUpdatedCount)
        assertEquals(listOf("学习"), response.bill.tags)

        val recorded = server.takeRequest()
        assertEquals("PATCH", recorded.method)
        assertEquals("/api/v1/bills/21", recorded.requestUrl?.encodedPath)
        val body = requestJson(recorded)
        assertEquals("改备注", body.get("note").asString)
        assertEquals(listOf("学习"), body.getAsJsonArray("tags").map { it.asString })
    }

    @Test
    fun batchUpdateAndBatchDeleteSerializeAndBumpDataVersion() = runBlocking {
        enqueueJson("""{"updated_count":2}""")
        val versionBeforeUpdate = billRepository.dataVersion.value
        val updateResult = billRepository.batchUpdate(
            billIds = listOf(1, 2),
            category = "奶茶零食",
            addTags = listOf("社团")
        )
        assertTrue(updateResult.isSuccess)
        assertEquals(2, updateResult.getOrThrow().updatedCount)
        assertEquals(versionBeforeUpdate + 1, billRepository.dataVersion.value)

        val updateRequest = server.takeRequest()
        assertEquals("POST", updateRequest.method)
        assertEquals("/api/v1/bills/batch-update", updateRequest.requestUrl?.encodedPath)
        val updateBody = requestJson(updateRequest)
        assertEquals(listOf(1, 2), updateBody.getAsJsonArray("bill_ids").map { it.asInt })
        assertEquals("奶茶零食", updateBody.get("category").asString)
        assertEquals(listOf("社团"), updateBody.getAsJsonArray("add_tags").map { it.asString })
        assertFalse("未提供的 replace_tags 不应被序列化", updateBody.has("replace_tags"))

        enqueueJson("""{"deleted_count":2}""")
        val versionBeforeDelete = billRepository.dataVersion.value
        val deleteResult = billRepository.batchDelete(listOf(1, 2))
        assertTrue(deleteResult.isSuccess)
        assertEquals(2, deleteResult.getOrThrow().deletedCount)
        assertEquals(versionBeforeDelete + 1, billRepository.dataVersion.value)

        val deleteRequest = server.takeRequest()
        assertEquals("POST", deleteRequest.method)
        assertEquals("/api/v1/bills/batch-delete", deleteRequest.requestUrl?.encodedPath)
        val deleteBody = requestJson(deleteRequest)
        assertEquals(listOf(1, 2), deleteBody.getAsJsonArray("bill_ids").map { it.asInt })
    }

    @Test
    fun exportBillsCsvReturnsBytesAndPropagatesFailure() = runBlocking {
        val csv = "\uFEFF日期,收支方向,金额(元)\n2026-12-01 12:00:00,支出,18.00\n"
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/csv; charset=utf-8")
                .setBody(csv)
        )

        val result = billRepository.exportBillsCsv(month = "2026-12", includeDemo = false)
        assertTrue("exportBillsCsv 应成功: ${result.exceptionOrNull()}", result.isSuccess)
        assertArrayEquals(csv.toByteArray(Charsets.UTF_8), result.getOrThrow())

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        val url = requireNotNull(recorded.requestUrl)
        assertEquals("/api/v1/bills/export", url.encodedPath)
        assertEquals("2026-12", url.queryParameter("month"))
        assertEquals("false", url.queryParameter("include_demo"))

        enqueueJson("""{"detail":"导出失败"}""", code = 500)
        val failure = billRepository.exportBillsCsv(month = null, includeDemo = true)
        assertTrue(failure.isFailure)
    }

    @Test
    fun categoryBudgetsListUpsertDeleteRoundTrip() = runBlocking {
        enqueueJson(
            """[{"id":3,"year_month":"2026-12","category":"奶茶零食","limit_cents":15000}]"""
        )
        val listResult = billRepository.listCategoryBudgets("2026-12")
        assertTrue(listResult.isSuccess)
        val budgets = listResult.getOrThrow()
        assertEquals(1, budgets.size)
        assertEquals(3, budgets[0].id)
        assertEquals("2026-12", budgets[0].yearMonth)
        assertEquals("奶茶零食", budgets[0].category)
        assertEquals(15000L, budgets[0].limitCents)
        val listRequest = server.takeRequest()
        assertEquals("GET", listRequest.method)
        assertEquals("/api/v1/budgets/categories", listRequest.requestUrl?.encodedPath)
        assertEquals("2026-12", listRequest.requestUrl?.queryParameter("month"))

        enqueueJson("""{"id":3,"year_month":"2026-12","category":"奶茶零食","limit_cents":20000}""")
        val versionBefore = billRepository.dataVersion.value
        val upsertResult = billRepository.upsertCategoryBudget("2026-12", "奶茶零食", 20000L)
        assertTrue(upsertResult.isSuccess)
        assertEquals(20000L, upsertResult.getOrThrow().limitCents)
        assertEquals(versionBefore + 1, billRepository.dataVersion.value)
        val upsertRequest = server.takeRequest()
        assertEquals("PUT", upsertRequest.method)
        assertEquals("/api/v1/budgets/categories", upsertRequest.requestUrl?.encodedPath)
        val upsertBody = requestJson(upsertRequest)
        assertEquals("2026-12", upsertBody.get("year_month").asString)
        assertEquals("奶茶零食", upsertBody.get("category").asString)
        assertEquals(20000L, upsertBody.get("limit_cents").asLong)

        server.enqueue(MockResponse().setResponseCode(204))
        val versionBeforeDelete = billRepository.dataVersion.value
        val deleteResult = billRepository.deleteCategoryBudget(3)
        assertTrue(deleteResult.isSuccess)
        assertEquals(versionBeforeDelete + 1, billRepository.dataVersion.value)
        val deleteRequest = server.takeRequest()
        assertEquals("DELETE", deleteRequest.method)
        assertEquals("/api/v1/budgets/categories/3", deleteRequest.requestUrl?.encodedPath)
    }

    // ---------------- 计划：周期账单 / 攒钱心愿单 / 期间洞察 ----------------

    @Test
    fun recurringRulesCrudApplyDueAndTrigger() = runBlocking {
        enqueueJson(
            """
            {
              "items": [
                {
                  "id": 9,
                  "direction": "expense",
                  "amount_cents": 1500,
                  "category": "食堂正餐",
                  "merchant": "一食堂",
                  "item_desc": "午饭",
                  "note": "固定支出",
                  "frequency": "monthly",
                  "day_of_period": 5,
                  "next_run_date": "2026-12-05",
                  "is_active": true,
                  "last_generated_date": null,
                  "created_at": "2026-11-01T00:00:00Z"
                }
              ],
              "due_count": 1
            }
            """.trimIndent()
        )
        val listResult = planningRepository.listRecurring()
        assertTrue(listResult.isSuccess)
        val list = listResult.getOrThrow()
        assertEquals(1, list.dueCount)
        assertEquals(1, list.items.size)
        assertEquals(1500L, list.items[0].amountCents)
        assertEquals(5, list.items[0].dayOfPeriod)
        assertEquals("2026-12-05", list.items[0].nextRunDate)
        assertTrue(list.items[0].isActive)
        assertEquals("GET", server.takeRequest().method)

        enqueueJson(
            """
            {
              "id": 9,
              "direction": "expense",
              "amount_cents": 1600,
              "category": "食堂正餐",
              "merchant": "一食堂",
              "item_desc": "午饭",
              "note": "",
              "frequency": "weekly",
              "day_of_period": 3,
              "next_run_date": "2026-12-03",
              "is_active": true,
              "last_generated_date": null,
              "created_at": "2026-11-01T00:00:00Z"
            }
            """.trimIndent()
        )
        val createResult = planningRepository.createRecurring(
            RecurringRuleCreate(
                direction = "expense",
                amountCents = 1600L,
                category = "食堂正餐",
                merchant = "一食堂",
                itemDesc = "午饭",
                frequency = "weekly",
                dayOfPeriod = 3
            )
        )
        assertTrue(createResult.isSuccess)
        assertEquals(1600L, createResult.getOrThrow().amountCents)
        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/api/v1/recurring", createRequest.requestUrl?.encodedPath)
        val createBody = requestJson(createRequest)
        assertEquals("expense", createBody.get("direction").asString)
        assertEquals(1600L, createBody.get("amount_cents").asLong)
        assertEquals("weekly", createBody.get("frequency").asString)
        assertEquals(3, createBody.get("day_of_period").asInt)

        enqueueJson(
            """
            {
              "id": 9,
              "direction": "expense",
              "amount_cents": 1800,
              "category": "食堂正餐",
              "merchant": "一食堂",
              "item_desc": "午饭",
              "note": "",
              "frequency": "monthly",
              "day_of_period": 5,
              "next_run_date": "2026-12-05",
              "is_active": false,
              "last_generated_date": "2026-12-05",
              "created_at": "2026-11-01T00:00:00Z"
            }
            """.trimIndent()
        )
        val patchResult = planningRepository.patchRecurring(
            9,
            RecurringRulePatch(amountCents = 1800L, isActive = false)
        )
        assertTrue(patchResult.isSuccess)
        assertFalse(patchResult.getOrThrow().isActive)
        val patchRequest = server.takeRequest()
        assertEquals("PATCH", patchRequest.method)
        assertEquals("/api/v1/recurring/9", patchRequest.requestUrl?.encodedPath)
        val patchBody = requestJson(patchRequest)
        assertEquals(1800L, patchBody.get("amount_cents").asLong)
        assertFalse(patchBody.get("is_active").asBoolean)
        assertFalse("未修改字段不应序列化", patchBody.has("category"))

        enqueueJson("""{"created_count":1,"created_bill_ids":[101]}""")
        val versionBeforeApply = billRepository.dataVersion.value
        val applyResult = planningRepository.applyDueRecurring()
        assertTrue(applyResult.isSuccess)
        assertEquals(1, applyResult.getOrThrow().createdCount)
        assertEquals(listOf(101), applyResult.getOrThrow().createdBillIds)
        assertEquals("到期规则生成账单后应通知全局刷新", versionBeforeApply + 1, billRepository.dataVersion.value)
        val applyRequest = server.takeRequest()
        assertEquals("POST", applyRequest.method)
        assertEquals("/api/v1/recurring/apply-due", applyRequest.requestUrl?.encodedPath)

        enqueueJson(
            """
            {
              "id": 102,
              "occurred_at": "2026-12-05T12:00:00Z",
              "direction": "expense",
              "amount_cents": 1800,
              "merchant": "一食堂",
              "item_desc": "午饭",
              "category": "食堂正餐",
              "note": "",
              "source": "recurring",
              "tags": [],
              "is_demo": false,
              "created_at": "2026-12-05T12:00:00Z"
            }
            """.trimIndent()
        )
        val versionBeforeTrigger = billRepository.dataVersion.value
        val triggerResult = planningRepository.triggerRecurring(9)
        assertTrue(triggerResult.isSuccess)
        assertEquals(102, triggerResult.getOrThrow().id)
        assertEquals(versionBeforeTrigger + 1, billRepository.dataVersion.value)
        val triggerRequest = server.takeRequest()
        assertEquals("POST", triggerRequest.method)
        assertEquals("/api/v1/recurring/9/trigger", triggerRequest.requestUrl?.encodedPath)

        server.enqueue(MockResponse().setResponseCode(204))
        val deleteResult = planningRepository.deleteRecurring(9)
        assertTrue(deleteResult.isSuccess)
        val deleteRequest = server.takeRequest()
        assertEquals("DELETE", deleteRequest.method)
        assertEquals("/api/v1/recurring/9", deleteRequest.requestUrl?.encodedPath)
    }

    @Test
    fun savingsGoalsCrudAndContribute() = runBlocking {
        enqueueJson(
            """
            [
              {
                "id": 4,
                "name": "买相机",
                "target_cents": 300000,
                "saved_cents": 50000,
                "progress_ratio": 0.1667,
                "deadline_date": "2027-06-01",
                "note": "半年攒够",
                "is_completed": false,
                "estimated_days_to_reach": 120,
                "created_at": "2026-12-01T00:00:00Z",
                "updated_at": "2026-12-01T00:00:00Z"
              }
            ]
            """.trimIndent()
        )
        val listResult = planningRepository.listGoals()
        assertTrue(listResult.isSuccess)
        val goal = listResult.getOrThrow()[0]
        assertEquals("买相机", goal.name)
        assertEquals(300000L, goal.targetCents)
        assertEquals(50000L, goal.savedCents)
        assertEquals(0.1667, goal.progressRatio, 0.0001)
        assertEquals(120, goal.estimatedDaysToReach)
        assertEquals("GET", server.takeRequest().method)

        enqueueJson(
            """
            {
              "id": 4,
              "name": "买相机",
              "target_cents": 300000,
              "saved_cents": 50000,
              "progress_ratio": 0.1667,
              "deadline_date": "2027-06-01",
              "note": "",
              "is_completed": false,
              "estimated_days_to_reach": 120,
              "created_at": "2026-12-01T00:00:00Z",
              "updated_at": "2026-12-01T00:00:00Z"
            }
            """.trimIndent()
        )
        val createResult = planningRepository.createGoal(
            SavingsGoalCreate(
                name = "买相机",
                targetCents = 300000L,
                savedCents = 50000L,
                deadlineDate = "2027-06-01",
                note = ""
            )
        )
        assertTrue(createResult.isSuccess)
        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/api/v1/goals", createRequest.requestUrl?.encodedPath)
        val createBody = requestJson(createRequest)
        assertEquals("买相机", createBody.get("name").asString)
        assertEquals(300000L, createBody.get("target_cents").asLong)
        assertEquals(50000L, createBody.get("saved_cents").asLong)
        assertEquals("2027-06-01", createBody.get("deadline_date").asString)

        enqueueJson(
            """
            {
              "id": 4,
              "name": "买镜头",
              "target_cents": 200000,
              "saved_cents": 50000,
              "progress_ratio": 0.25,
              "deadline_date": null,
              "note": "",
              "is_completed": false,
              "estimated_days_to_reach": 90,
              "created_at": "2026-12-01T00:00:00Z",
              "updated_at": "2026-12-02T00:00:00Z"
            }
            """.trimIndent()
        )
        val patchResult = planningRepository.patchGoal(
            4,
            SavingsGoalPatch(name = "买镜头", targetCents = 200000L)
        )
        assertTrue(patchResult.isSuccess)
        assertEquals("买镜头", patchResult.getOrThrow().name)
        val patchRequest = server.takeRequest()
        assertEquals("PATCH", patchRequest.method)
        assertEquals("/api/v1/goals/4", patchRequest.requestUrl?.encodedPath)
        val patchBody = requestJson(patchRequest)
        assertEquals("买镜头", patchBody.get("name").asString)
        assertEquals(200000L, patchBody.get("target_cents").asLong)
        assertFalse("未修改字段不应序列化", patchBody.has("saved_cents"))

        enqueueJson(
            """
            {
              "id": 4,
              "name": "买镜头",
              "target_cents": 200000,
              "saved_cents": 60000,
              "progress_ratio": 0.3,
              "deadline_date": null,
              "note": "",
              "is_completed": false,
              "estimated_days_to_reach": 80,
              "created_at": "2026-12-01T00:00:00Z",
              "updated_at": "2026-12-03T00:00:00Z"
            }
            """.trimIndent()
        )
        val contributeResult = planningRepository.contributeGoal(4, 10000L)
        assertTrue(contributeResult.isSuccess)
        assertEquals(60000L, contributeResult.getOrThrow().savedCents)
        val contributeRequest = server.takeRequest()
        assertEquals("POST", contributeRequest.method)
        assertEquals("/api/v1/goals/4/contribute", contributeRequest.requestUrl?.encodedPath)
        assertEquals(10000L, requestJson(contributeRequest).get("delta_cents").asLong)

        server.enqueue(MockResponse().setResponseCode(204))
        val deleteResult = planningRepository.deleteGoal(4)
        assertTrue(deleteResult.isSuccess)
        val deleteRequest = server.takeRequest()
        assertEquals("DELETE", deleteRequest.method)
        assertEquals("/api/v1/goals/4", deleteRequest.requestUrl?.encodedPath)
    }

    @Test
    fun periodAnalyticsParsesFullPayloadAndLegacyDefaults() = runBlocking {
        enqueueJson(
            """
            {
              "period_type": "year",
              "period_label": "2026 年度",
              "start_month": "2026-01",
              "end_month": "2026-12",
              "total_expense_cents": 1234500,
              "total_income_cents": 2000000,
              "net_balance_cents": 765500,
              "transaction_count": 128,
              "monthly_series": [
                {"year_month": "2026-01", "expense_cents": 100000, "income_cents": 150000}
              ],
              "category_breakdown": [
                {"category": "外卖聚餐", "amount_cents": 300000, "ratio": 0.24, "count": 30}
              ],
              "latte_factor": {
                "takeout_count": 10,
                "takeout_cents": 200000,
                "drink_snack_count": 5,
                "drink_snack_cents": 50000,
                "combined_cents": 250000,
                "combined_ratio": 0.2
              },
              "top_merchants": [
                {"merchant": "瑞幸", "amount_cents": 80000, "count": 12}
              ],
              "max_expense_bill": {
                "bill_id": 88,
                "occurred_at": "2026-06-01T12:00:00Z",
                "merchant": "海底捞",
                "item_desc": "聚餐",
                "category": "外卖聚餐",
                "amount_cents": 42000
              },
              "most_expensive_day": {"date": "2026-06-01", "amount_cents": 52000}
            }
            """.trimIndent()
        )

        val result = planningRepository.getPeriodAnalytics("year", 2026)
        assertTrue("getPeriodAnalytics 应成功: ${result.exceptionOrNull()}", result.isSuccess)
        val period = result.getOrThrow()
        assertEquals("year", period.periodType)
        assertEquals("2026 年度", period.periodLabel)
        assertEquals("2026-01", period.startMonth)
        assertEquals("2026-12", period.endMonth)
        assertEquals(1234500L, period.totalExpenseCents)
        assertEquals(2000000L, period.totalIncomeCents)
        assertEquals(765500L, period.netBalanceCents)
        assertEquals(128, period.transactionCount)
        assertEquals(1, period.monthlySeries.size)
        assertEquals(100000L, period.monthlySeries[0].expenseCents)
        assertEquals("外卖聚餐", period.categoryBreakdown[0].category)
        assertEquals(0.24, period.categoryBreakdown[0].ratio, 0.0001)
        assertEquals(250000, period.latteFactor.combinedCents)
        assertEquals("瑞幸", period.topMerchants[0].merchant)
        assertEquals(80000L, period.topMerchants[0].amountCents)
        assertEquals(88, period.maxExpenseBill?.billId)
        assertEquals(42000L, period.maxExpenseBill?.amountCents)
        assertEquals("2026-06-01", period.mostExpensiveDay?.date)
        assertEquals(52000L, period.mostExpensiveDay?.amountCents)

        val recorded = server.takeRequest()
        val url = requireNotNull(recorded.requestUrl)
        assertEquals("/api/v1/analytics/period", url.encodedPath)
        assertEquals("year", url.queryParameter("period_type"))
        assertEquals("2026", url.queryParameter("year"))
        assertNull(url.queryParameter("semester"))

        enqueueJson(
            """
            {
              "period_type": "semester",
              "period_label": "2026 秋季学期",
              "start_month": "2026-09",
              "end_month": "2027-01"
            }
            """.trimIndent()
        )
        val semesterResult = planningRepository.getPeriodAnalytics("semester", 2026, "fall")
        assertTrue(semesterResult.isSuccess)
        val semester = semesterResult.getOrThrow()
        assertEquals("semester", semester.periodType)
        assertEquals("2026 秋季学期", semester.periodLabel)
        assertTrue(semester.monthlySeries.isEmpty())
        assertNull(semester.maxExpenseBill)
        assertNull(semester.mostExpensiveDay)
        val semesterRequest = server.takeRequest()
        assertEquals("fall", semesterRequest.requestUrl?.queryParameter("semester"))
    }

    // ---------------- 认证：修改密码 / 注销账号 ----------------

    @Test
    fun changePasswordPersistsNewTokenAndDeleteAccountClearsSession() = runBlocking {
        prefs.token = "tok_old"
        prefs.username = "old_name"
        enqueueJson(
            """
            {
              "access_token": "tok_new",
              "token_type": "bearer",
              "user": {"id": 1, "username": "tester", "created_at": "2026-01-01T00:00:00Z"}
            }
            """.trimIndent()
        )
        val changeResult = authRepository.changePassword("oldpass", "newpass1", "123456")
        assertTrue(changeResult.isSuccess)
        assertEquals("tok_new", changeResult.getOrThrow().accessToken)
        assertEquals("tok_new", prefs.token)
        assertEquals("tester", prefs.username)

        val changeRequest = server.takeRequest()
        assertEquals("POST", changeRequest.method)
        assertEquals("/api/v1/auth/change-password", changeRequest.requestUrl?.encodedPath)
        val changeBody = requestJson(changeRequest)
        assertEquals("oldpass", changeBody.get("old_password").asString)
        assertEquals("newpass1", changeBody.get("new_password").asString)
        assertEquals("123456", changeBody.get("email_code").asString)

        enqueueJson("""{"detail":"旧密码不正确"}""", code = 400)
        val failure = authRepository.changePassword("wrong", "newpass2", "123456")
        assertTrue(failure.isFailure)
        assertTrue(
            "错误文案应透传后端 detail，实际：${failure.exceptionOrNull()?.message}",
            failure.exceptionOrNull()?.message.orEmpty().contains("旧密码不正确")
        )
        assertEquals("失败时不应覆盖本地 token", "tok_new", prefs.token)
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(204))
        val deleteResult = authRepository.deleteAccount("newpass1")
        assertTrue(deleteResult.isSuccess)
        assertNull(prefs.token)
        assertNull(prefs.username)
        assertEquals(1, prefs.clearSessionCalls)

        val deleteRequest = server.takeRequest()
        assertEquals("POST", deleteRequest.method)
        assertEquals("/api/v1/auth/delete-account", deleteRequest.requestUrl?.encodedPath)
        assertEquals("newpass1", requestJson(deleteRequest).get("password").asString)
    }

    // ---------------- 分账：同步个人账本 ----------------

    @Test
    fun createSplitBillSendsSyncFieldsAndParsesSyncedTransactionId() = runBlocking {
        enqueueJson(
            """
            {
              "id": 11,
              "group_id": 3,
              "title": "周五外卖",
              "bill_date": "2026-12-01",
              "payer_name": "小明",
              "extra_fee_cents": 0,
              "total_cents": 3600,
              "is_settled": false,
              "is_demo": false,
              "items": [
                {"id": 1, "name": "黄焖鸡", "quantity": 1, "price_cents": 3600, "participants": ["小明", "小红"]}
              ],
              "per_person_cents": {"小明": 1800, "小红": 1800},
              "synced_transaction_id": 888,
              "created_at": "2026-12-01T10:00:00Z"
            }
            """.trimIndent()
        )

        val result = splitRepository.createSplitBill(
            groupId = 3,
            body = SplitBillCreate(
                title = "周五外卖",
                payerName = "小明",
                items = listOf(
                    SplitItemInput(
                        name = "黄焖鸡",
                        priceCents = 3600,
                        participants = listOf("小明", "小红")
                    )
                )
            ),
            syncToPersonalBill = true,
            selfMemberName = "小明",
            personalCategory = "外卖聚餐"
        )

        assertTrue("createSplitBill 应成功: ${result.exceptionOrNull()}", result.isSuccess)
        val bill = result.getOrThrow()
        assertEquals(888, bill.syncedTransactionId)
        assertEquals(3600, bill.totalCents)
        assertEquals(1800, bill.perPersonCents["小明"])

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v1/splits/groups/3/bills", recorded.requestUrl?.encodedPath)
        val body = requestJson(recorded)
        assertTrue(body.get("sync_to_personal_bill").asBoolean)
        assertEquals("小明", body.get("self_member_name").asString)
        assertEquals("外卖聚餐", body.get("personal_category").asString)
        assertEquals("周五外卖", body.get("title").asString)
        assertEquals("小明", body.get("payer_name").asString)
        assertEquals(1, body.getAsJsonArray("items").size())
    }

    // ---------------- AI：周期复盘 / 一句话速记 ----------------

    @Test
    fun analyzePeriodAndQuickParseSerializeAndDeserialize() = runBlocking {
        enqueueJson(
            """
            {
              "id": 31,
              "year_month": "2026 秋季学期",
              "title": "2026 秋季学期 消费复盘",
              "source_type": "period_db",
              "model_name": "deepseek-chat",
              "persona": "roast",
              "desensitized": true,
              "redaction_stats": null,
              "summary": {"total_expense_cents": 1234500},
              "report_markdown": "# 学期复盘\n\n你一共花了 ¥12,345.00",
              "created_at": "2026-12-31T10:00:00Z"
            }
            """.trimIndent()
        )

        val reportResult = aiRepository.analyzePeriod(
            AiPeriodAnalyzeRequest(
                periodType = "semester",
                year = 2026,
                semester = "fall",
                persona = "roast",
                customPersonaPrompt = "像严厉的学姐",
                desensitized = true,
                useOfflineFallback = false,
                baseUrl = "https://api.example.com/v1",
                apiKey = "sk-test",
                modelName = "deepseek-chat",
                enableThinking = false,
                reasoningEffort = "high",
                maxTokens = 16384,
                temperature = 0.4f
            )
        )
        assertTrue("analyzePeriod 应成功: ${reportResult.exceptionOrNull()}", reportResult.isSuccess)
        val report = reportResult.getOrThrow()
        assertEquals(31, report.id)
        assertEquals("period_db", report.sourceType)
        assertEquals("roast", report.persona)
        assertTrue(report.reportMarkdown.contains("学期复盘"))

        val analyzeRequest = server.takeRequest()
        assertEquals("POST", analyzeRequest.method)
        assertEquals("/api/v1/ai/analyze-period", analyzeRequest.requestUrl?.encodedPath)
        val analyzeBody = requestJson(analyzeRequest)
        assertEquals("semester", analyzeBody.get("period_type").asString)
        assertEquals(2026, analyzeBody.get("year").asInt)
        assertEquals("fall", analyzeBody.get("semester").asString)
        assertEquals("roast", analyzeBody.get("persona").asString)
        assertEquals("像严厉的学姐", analyzeBody.get("custom_persona_prompt").asString)
        assertTrue(analyzeBody.get("desensitized").asBoolean)
        assertFalse(analyzeBody.get("use_offline_fallback").asBoolean)
        assertEquals("https://api.example.com/v1", analyzeBody.get("base_url").asString)
        assertEquals("sk-test", analyzeBody.get("api_key").asString)
        assertEquals("deepseek-chat", analyzeBody.get("model_name").asString)
        assertFalse(analyzeBody.get("enable_thinking").asBoolean)
        assertEquals("high", analyzeBody.get("reasoning_effort").asString)
        assertEquals(16384, analyzeBody.get("max_tokens").asInt)
        assertEquals(0.4f, analyzeBody.get("temperature").asFloat, 0.001f)

        enqueueJson(
            """
            {
              "items": [
                {
                  "direction": "expense",
                  "amount_cents": 1850,
                  "category": "食堂正餐",
                  "merchant": "二食堂",
                  "item_desc": "午饭",
                  "occurred_date": "2026-12-01",
                  "note": "",
                  "tags": ["午饭"]
                }
              ],
              "engine_used": "local_rule",
              "fallback_reason": "未配置在线 AI Key，已回退本地规则"
            }
            """.trimIndent()
        )
        val parseResult = aiRepository.quickParse(
            QuickParseRequest(
                text = "今天中午二食堂吃饭18.5",
                referenceDate = "2026-12-01"
            )
        )
        assertTrue("quickParse 应成功: ${parseResult.exceptionOrNull()}", parseResult.isSuccess)
        val parsed = parseResult.getOrThrow()
        assertEquals("local_rule", parsed.engineUsed)
        assertNotNull(parsed.fallbackReason)
        assertEquals(1, parsed.items.size)
        assertEquals(1850L, parsed.items[0].amountCents)
        assertEquals("食堂正餐", parsed.items[0].category)
        assertEquals("2026-12-01", parsed.items[0].occurredDate)
        assertEquals(listOf("午饭"), parsed.items[0].tags)

        val quickRequest = server.takeRequest()
        assertEquals("POST", quickRequest.method)
        assertEquals("/api/v1/ai/quick-parse", quickRequest.requestUrl?.encodedPath)
        val quickBody = requestJson(quickRequest)
        assertEquals("今天中午二食堂吃饭18.5", quickBody.get("text").asString)
        assertEquals("2026-12-01", quickBody.get("reference_date").asString)
        assertFalse("未配置的在线凭据不应序列化", quickBody.has("api_key"))
    }

    // ---------------- 旧响应兼容默认值 ----------------

    @Test
    fun legacyResponsesFallbackToSafeDefaults() {
        val gson = Gson()

        val legacyBill = gson.fromJson(
            """
            {
              "id": 1,
              "occurred_at": "2024-05-01T00:00:00Z",
              "direction": "expense",
              "amount_cents": 100,
              "merchant": "食堂",
              "item_desc": "早饭",
              "category": "食堂正餐",
              "note": "",
              "source": "manual",
              "is_demo": false,
              "created_at": "2024-05-01T00:00:00Z"
            }
            """.trimIndent(),
            com.campusledger.app.data.remote.dto.BillOut::class.java
        )
        assertTrue(legacyBill.tags.isEmpty())

        val legacyAnalytics = gson.fromJson(
            """
            {
              "year_month": "2024-05",
              "total_expense_cents": 0,
              "total_income_cents": 0,
              "net_balance_cents": 0,
              "budget_limit_cents": 0,
              "budget_used_ratio": 0.0,
              "budget_status": "ok",
              "mom_expense_delta_ratio": null,
              "category_breakdown": [],
              "daily_trend": [],
              "latte_factor": {
                "takeout_count": 0,
                "takeout_cents": 0,
                "drink_snack_count": 0,
                "drink_snack_cents": 0,
                "combined_cents": 0,
                "combined_ratio": 0.0
              },
              "anomalies": [],
              "forecast": {
                "projected_expense_cents": 0,
                "projected_remaining_cents": 0,
                "confidence": "medium",
                "note": ""
              }
            }
            """.trimIndent(),
            MonthlyAnalyticsOut::class.java
        )
        assertTrue(legacyAnalytics.categoryBudgets.isEmpty())

        val legacySplit = gson.fromJson(
            """
            {
              "id": 2,
              "group_id": 1,
              "title": "旧分账",
              "bill_date": "2024-05-01",
              "payer_name": "小明",
              "extra_fee_cents": 0,
              "total_cents": 1000,
              "is_settled": false,
              "is_demo": false,
              "items": [],
              "per_person_cents": {"小明": 1000},
              "created_at": "2024-05-01T00:00:00Z"
            }
            """.trimIndent(),
            com.campusledger.app.data.remote.dto.SplitBillOut::class.java
        )
        assertNull(legacySplit.syncedTransactionId)

        val emptyPeriod = gson.fromJson("{}", com.campusledger.app.data.remote.dto.PeriodAnalyticsOut::class.java)
        assertEquals("year", emptyPeriod.periodType)
        assertEquals(0L, emptyPeriod.totalExpenseCents)
        assertTrue(emptyPeriod.monthlySeries.isEmpty())
        assertTrue(emptyPeriod.topMerchants.isEmpty())
    }

    // ---------------- 辅助 ----------------

    private fun enqueueJson(body: String, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        )
    }

    private fun requestJson(request: RecordedRequest): JsonObject =
        JsonParser.parseString(request.body.readUtf8()).asJsonObject

    /** 内存版 [AppPreferences]：仅覆盖现有测试依赖的字段，新增字段走接口默认实现 */
    private class InMemoryAppPreferences(
        override var token: String? = null,
        override var username: String? = null,
        override var serverBaseUrl: String = "http://localhost/",
        override var aiProviderPreset: String = "deepseek",
        override var aiBaseUrl: String = "https://api.deepseek.com/v1",
        override var aiApiKey: String = "",
        override var aiModelName: String = "deepseek-chat",
        override var aiPersona: String = "rational",
        override var aiDesensitized: Boolean = true
    ) : AppPreferences {

        var clearSessionCalls: Int = 0
            private set

        override fun clearSession() {
            clearSessionCalls++
            token = null
            username = null
        }
    }
}
