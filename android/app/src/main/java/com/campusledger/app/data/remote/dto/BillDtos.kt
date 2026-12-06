package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 账单 / 自定义分类 / 预算 DTO，严格对齐 `backend/app/schemas/bills.py`（蛇形命名）。
 *
 * 全部字段提供安全默认值：即使后端字段缺失也不会因构造报错；
 * 反序列化走 Gson，缺失字段会退化为 JVM 默认值（null / 0 / false）。
 */

/** 账单对外输出，对应 `BillOut` */
data class BillOut(
    val id: Int = 0,
    @SerializedName("occurred_at") val occurredAt: String = "",
    val direction: String = "expense",
    @SerializedName("amount_cents") val amountCents: Int = 0,
    val merchant: String = "",
    @SerializedName("item_desc") val itemDesc: String = "",
    val category: String = "",
    val note: String = "",
    val source: String = "",
    @SerializedName("is_demo") val isDemo: Boolean = false,
    @SerializedName("created_at") val createdAt: String = ""
)

/** 分页账单列表，对应 `BillListResponse` */
data class BillListResponse(
    val total: Int = 0,
    val items: List<BillOut> = emptyList()
)

/** 账单文件导入结果，对应 `ImportResult` */
data class ImportResult(
    @SerializedName("detected_source") val detectedSource: String = "",
    @SerializedName("imported_count") val importedCount: Int = 0,
    @SerializedName("duplicate_count") val duplicateCount: Int = 0,
    @SerializedName("skipped_count") val skippedCount: Int = 0,
    @SerializedName("skipped_reasons") val skippedReasons: Map<String, Int> = emptyMap()
)

/** 手写自定义收支请求，对应 `BillCreateRequest` */
data class BillCreateRequest(
    @SerializedName("occurred_at") val occurredAt: String? = null,
    val direction: String = "expense",
    @SerializedName("amount_cents") val amountCents: Int = 0,
    @SerializedName("item_desc") val itemDesc: String = "",
    val merchant: String = "",
    val category: String = "",
    val note: String = ""
)

/** 账单局部更新请求，对应 `BillPatchRequest`；`null` 表示不修改该字段 */
data class BillPatchRequest(
    @SerializedName("occurred_at") val occurredAt: String? = null,
    val direction: String? = null,
    @SerializedName("amount_cents") val amountCents: Int? = null,
    val merchant: String? = null,
    @SerializedName("item_desc") val itemDesc: String? = null,
    val category: String? = null,
    val note: String? = null,
    @SerializedName("remember_rule") val rememberRule: Boolean = false,
    @SerializedName("apply_to_history") val applyToHistory: Boolean = false
)

/** 账单更新结果，对应 `BillPatchResponse` */
data class BillPatchResponse(
    val bill: BillOut = BillOut(),
    @SerializedName("retroactively_updated_count") val retroactivelyUpdatedCount: Int = 0
)

/** 新建自定义分类请求，对应 `CustomCategoryCreate` */
data class CustomCategoryCreate(
    val direction: String = "expense",
    val name: String = ""
)

/** 自定义分类输出，对应 `CustomCategoryOut` */
data class CustomCategoryOut(
    val id: Int = 0,
    val direction: String = "expense",
    val name: String = "",
    @SerializedName("created_at") val createdAt: String = ""
)

/** 预设分类与用户自定义分类，对应 `CategoriesResponse` */
data class CategoriesResponse(
    @SerializedName("expense_presets") val expensePresets: List<String> = emptyList(),
    @SerializedName("income_presets") val incomePresets: List<String> = emptyList(),
    @SerializedName("custom_categories") val customCategories: List<CustomCategoryOut> = emptyList()
)

/** 预算新增/更新请求，对应 `BudgetUpsertRequest`（`year_month` 形如 `2024-05`） */
data class BudgetUpsertRequest(
    @SerializedName("year_month") val yearMonth: String = "",
    @SerializedName("limit_cents") val limitCents: Int = 0
)

/** 月度预算输出，对应 `BudgetOut` */
data class BudgetOut(
    @SerializedName("year_month") val yearMonth: String = "",
    @SerializedName("limit_cents") val limitCents: Int = 0,
    @SerializedName("is_default") val isDefault: Boolean = false
)
