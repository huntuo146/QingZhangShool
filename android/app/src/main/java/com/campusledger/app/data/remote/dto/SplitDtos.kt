package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 分账 / OCR DTO，严格对齐 `backend/app/schemas/splits.py`（蛇形命名）。
 */

/** OCR 识别出的一行商品，对应 `OcrItemOut` */
data class OcrItemOut(
    val name: String = "",
    val quantity: Int = 1,
    @SerializedName("price_cents") val priceCents: Int = 0,
    val confidence: Double = 0.0
)

/** 附加费或优惠项（优惠也以正数金额表示），对应 `OcrFeeOut` */
data class OcrFeeOut(
    val name: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0
)

/** 账单图片 OCR 解析结果，对应 `OcrResponse` */
data class OcrResponse(
    @SerializedName("detected_mode") val detectedMode: String = "receipt",
    val items: List<OcrItemOut> = emptyList(),
    @SerializedName("detected_fees") val detectedFees: List<OcrFeeOut> = emptyList(),
    @SerializedName("detected_discounts") val detectedDiscounts: List<OcrFeeOut> = emptyList(),
    @SerializedName("detected_extra_fee_cents") val detectedExtraFeeCents: Int = 0,
    @SerializedName("detected_total_cents") val detectedTotalCents: Int? = null,
    @SerializedName("diff_cents") val diffCents: Int? = null,
    @SerializedName("raw_lines") val rawLines: List<String> = emptyList(),
    val merchant: String? = null,
    @SerializedName("engine_used") val engineUsed: String = "local_ocr",
    @SerializedName("fallback_reason") val fallbackReason: String? = null
)

/** 新建分账组请求，对应 `SplitGroupCreate` */
data class SplitGroupCreate(
    val name: String = "",
    val members: List<String> = emptyList()
)

/** 分账组输出，对应 `SplitGroupOut` */
data class SplitGroupOut(
    val id: Int = 0,
    val name: String = "",
    val members: List<String> = emptyList(),
    @SerializedName("is_demo") val isDemo: Boolean = false,
    @SerializedName("unsettled_bill_count") val unsettledBillCount: Int = 0,
    @SerializedName("unsettled_total_cents") val unsettledTotalCents: Int = 0,
    @SerializedName("created_at") val createdAt: String = ""
)

/** 分账单中的商品行输入，对应 `SplitItemInput` */
data class SplitItemInput(
    val name: String = "",
    val quantity: Int = 1,
    @SerializedName("price_cents") val priceCents: Int = 0,
    val participants: List<String> = emptyList()
)

/** 分账单商品行输出，对应 `SplitItemOut` */
data class SplitItemOut(
    val id: Int = 0,
    val name: String = "",
    val quantity: Int = 1,
    @SerializedName("price_cents") val priceCents: Int = 0,
    val participants: List<String> = emptyList()
)

/** 新建分账单请求，对应 `SplitBillCreate` */
data class SplitBillCreate(
    @SerializedName("title") val title: String = "",
    @SerializedName("bill_date") val billDate: String? = null,
    @SerializedName("payer_name") val payerName: String = "",
    @SerializedName("extra_fee_cents") val extraFeeCents: Int = 0,
    @SerializedName("items") val items: List<SplitItemInput> = emptyList(),
    @SerializedName("sync_to_personal_bill") val syncToPersonalBill: Boolean = false,
    @SerializedName("self_member_name") val selfMemberName: String? = null,
    @SerializedName("personal_category") val personalCategory: String? = null
)

/** 分账单输出，对应 `SplitBillOut` */
data class SplitBillOut(
    val id: Int = 0,
    @SerializedName("group_id") val groupId: Int = 0,
    val title: String = "",
    @SerializedName("bill_date") val billDate: String = "",
    @SerializedName("payer_name") val payerName: String = "",
    @SerializedName("extra_fee_cents") val extraFeeCents: Int = 0,
    @SerializedName("total_cents") val totalCents: Int = 0,
    @SerializedName("is_settled") val isSettled: Boolean = false,
    @SerializedName("is_demo") val isDemo: Boolean = false,
    val items: List<SplitItemOut> = emptyList(),
    @SerializedName("per_person_cents") val perPersonCents: Map<String, Int> = emptyMap(),
    @SerializedName("synced_transaction_id") val syncedTransactionId: Int? = null,
    @SerializedName("created_at") val createdAt: String = ""
)

/** 最少转账清账中的一笔建议转账，对应 `TransferItemOut` */
data class TransferItemOut(
    @SerializedName("from_member") val fromMember: String = "",
    @SerializedName("to_member") val toMember: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0
)

/** 单笔还款记录请求，对应 `SplitSettlementCreate` */
data class SplitSettlementCreate(
    @SerializedName("from_member") val fromMember: String = "",
    @SerializedName("to_member") val toMember: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0
)

/** 单笔还款记录输出，对应 `SplitSettlementOut` */
data class SplitSettlementOut(
    val id: Int = 0,
    @SerializedName("group_id") val groupId: Int = 0,
    @SerializedName("from_member") val fromMember: String = "",
    @SerializedName("to_member") val toMember: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0,
    @SerializedName("is_archived") val isArchived: Boolean = false,
    @SerializedName("settled_at") val settledAt: String = ""
)

/** 整组清账结算输出，对应 `GroupSettlementOut` */
data class GroupSettlementOut(
    @SerializedName("group_id") val groupId: Int = 0,
    @SerializedName("group_name") val groupName: String = "",
    @SerializedName("unsettled_bill_count") val unsettledBillCount: Int = 0,
    @SerializedName("unsettled_total_cents") val unsettledTotalCents: Int = 0,
    @SerializedName("net_balances") val netBalances: Map<String, Int> = emptyMap(),
    val transfers: List<TransferItemOut> = emptyList(),
    @SerializedName("naive_transfer_count") val naiveTransferCount: Int = 0,
    @SerializedName("optimized_transfer_count") val optimizedTransferCount: Int = 0,
    @SerializedName("recorded_settlements") val recordedSettlements: List<SplitSettlementOut> = emptyList(),
    @SerializedName("share_text") val shareText: String = ""
)

/** 整组一键结清结果，对应 `SettleAllResponse` */
data class SettleAllResponse(
    @SerializedName("bills_settled") val billsSettled: Int = 0,
    @SerializedName("settlements_archived") val settlementsArchived: Int = 0
)
