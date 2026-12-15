package com.campusledger.app.ui.splits

import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.SplitBillCreate
import com.campusledger.app.data.remote.dto.SplitItemInput

/**
 * 微调页里一行可编辑商品。
 *
 * `priceYuan` 是**该行小计金额**（元），与后端 `SplitItemInput.price_cents` 语义一致；
 * `quantity` 仅用于展示。
 */
data class EditableSplitItem(
    val localId: Long,
    val name: String,
    val quantity: Int = 1,
    val priceYuan: String,
    val participants: Set<String>
)

/** 表单校验结果 */
sealed class SplitValidationResult {

    data class Valid(
        val request: SplitBillCreate,
        val totalCents: Int,
        val previewPerPersonCents: Map<String, Int>
    ) : SplitValidationResult()

    data class Invalid(
        val message: String,
        val itemIndex: Int? = null
    ) : SplitValidationResult()
}

/**
 * 分账表单校验器（纯 Kotlin，零 Android SDK 依赖，可纯 JVM 单测）。
 *
 * 金额分摊算法与后端 `calculate_bill_shares` 完全一致：
 * 1. 每行金额按参与人平均分，余数（最大 `n-1` 分）按**组成员顺序**优先补给前面的人；
 * 2. 附加费 / 满减按各人子总额占比分摊，余数按「余数大者优先、成员顺序次之」补齐；
 * 3. 最终每人金额之和严格等于实付总额。
 */
object SplitFormValidator {

    fun validate(
        title: String,
        payerName: String,
        groupMembers: List<String>,
        items: List<EditableSplitItem>,
        extraFeeCents: Int,
        billDate: String? = null,
        syncToPersonalBill: Boolean = false,
        selfMemberName: String? = null,
        personalCategory: String? = null
    ): SplitValidationResult {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            return SplitValidationResult.Invalid("请填写分账标题")
        }

        if (groupMembers.isEmpty()) {
            return SplitValidationResult.Invalid("分账组还没有成员")
        }

        val payer = payerName.trim()
        if (payer.isEmpty()) {
            return SplitValidationResult.Invalid("请选择垫付人")
        }
        if (payer !in groupMembers) {
            return SplitValidationResult.Invalid("垫付人「$payer」不在分账组成员中")
        }

        val selfMember = selfMemberName?.trim().orEmpty()
        val personalCat = personalCategory?.trim().orEmpty()
        if (syncToPersonalBill) {
            if (selfMember.isEmpty()) {
                return SplitValidationResult.Invalid("开启同步入账时请选择你在分账组中的成员身份")
            }
            if (selfMember !in groupMembers) {
                return SplitValidationResult.Invalid("所选本人成员「$selfMember」不在分账组成员中")
            }
            if (personalCat.isEmpty()) {
                return SplitValidationResult.Invalid("开启同步入账时请选择个人记账分类")
            }
        }

        if (items.isEmpty()) {
            return SplitValidationResult.Invalid("请至少添加一件商品")
        }

        val itemInputs = mutableListOf<SplitItemInput>()
        items.forEachIndexed { index, item ->
            val name = item.name.trim()
            if (name.isEmpty()) {
                return SplitValidationResult.Invalid("第 ${index + 1} 行商品名称不能为空", index)
            }
            if (item.quantity < 1) {
                return SplitValidationResult.Invalid("第 ${index + 1} 行数量必须大于等于 1", index)
            }
            val priceCents = MoneyFormat.parseYuanToCents(item.priceYuan)
                ?: return SplitValidationResult.Invalid(
                    "第 ${index + 1} 行金额无效，请输入大于 0 的金额（最多两位小数）",
                    index
                )
            if (item.participants.isEmpty()) {
                return SplitValidationResult.Invalid("第 ${index + 1} 行请至少选择一位参与人", index)
            }
            val outsider = item.participants.firstOrNull { it !in groupMembers }
            if (outsider != null) {
                return SplitValidationResult.Invalid(
                    "第 ${index + 1} 行参与人「$outsider」不在分账组成员中",
                    index
                )
            }

            itemInputs += SplitItemInput(
                name = name,
                quantity = item.quantity,
                priceCents = priceCents,
                participants = item.participants.toList()
            )
        }

        var itemsSumLong = 0L
        itemInputs.forEach { itemsSumLong += it.priceCents.toLong() }
        val totalLong = itemsSumLong + extraFeeCents.toLong()

        if (totalLong <= 0L) {
            return SplitValidationResult.Invalid("实付总金额必须大于 ¥0.00，请检查优惠金额")
        }
        if (totalLong > Int.MAX_VALUE.toLong()) {
            return SplitValidationResult.Invalid("金额过大，请检查输入")
        }

        val totalCents = totalLong.toInt()
        val preview = calculatePerPersonCents(itemInputs, extraFeeCents, groupMembers)
            ?: return SplitValidationResult.Invalid("分账金额守恒校验失败，请检查商品与优惠金额")

        return SplitValidationResult.Valid(
            request = SplitBillCreate(
                title = trimmedTitle,
                billDate = billDate?.trim()?.takeIf { it.isNotEmpty() },
                payerName = payer,
                extraFeeCents = extraFeeCents,
                items = itemInputs,
                syncToPersonalBill = syncToPersonalBill,
                selfMemberName = if (syncToPersonalBill) selfMember else null,
                personalCategory = if (syncToPersonalBill) personalCat else null
            ),
            totalCents = totalCents,
            previewPerPersonCents = preview
        )
    }

    /**
     * 与后端一致的最大余数法整数分试算，返回 `成员 -> 应付分`（按组成员顺序）；
     * 守恒校验失败返回 null。
     */
    fun calculatePerPersonCents(
        items: List<SplitItemInput>,
        extraFeeCents: Int,
        memberOrder: List<String>
    ): Map<String, Int>? {
        if (memberOrder.isEmpty() || items.isEmpty()) return null

        val memberIndex = memberOrder.withIndex().associate { (index, name) -> name to index }
        val subtotal = LinkedHashMap<String, Int>().apply {
            memberOrder.forEach { put(it, 0) }
        }

        for (item in items) {
            val participants = item.participants
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (participants.isEmpty()) return null
            if (participants.any { it !in memberIndex }) return null

            val ordered = participants.sortedBy { memberIndex.getValue(it) }
            val base = item.priceCents / ordered.size
            val remainder = item.priceCents % ordered.size
            ordered.forEachIndexed { index, member ->
                subtotal[member] = subtotal.getValue(member) + base + if (index < remainder) 1 else 0
            }
        }

        val itemsSum = subtotal.values.sum()
        val totalCents = itemsSum + extraFeeCents
        if (totalCents <= 0) return null

        val perPerson = LinkedHashMap(subtotal)
        if (extraFeeCents != 0 && itemsSum > 0) {
            val active = memberOrder.filter { subtotal.getValue(it) > 0 }
            val sign = if (extraFeeCents > 0) 1 else -1
            val absExtra = kotlin.math.abs(extraFeeCents.toLong())

            val allocated = LinkedHashMap<String, Long>()
            val remainders = LinkedHashMap<String, Long>()
            for (member in active) {
                val weighted = absExtra * subtotal.getValue(member).toLong()
                allocated[member] = weighted / itemsSum
                remainders[member] = weighted % itemsSum
            }

            var remaining = absExtra - allocated.values.sum()
            if (remaining > 0) {
                val ranked = active.sortedWith(
                    compareByDescending<String> { remainders.getValue(it) }
                        .thenBy { memberIndex.getValue(it) }
                )
                for (member in ranked) {
                    if (remaining <= 0L) break
                    allocated[member] = allocated.getValue(member) + 1L
                    remaining -= 1L
                }
            }

            for (member in active) {
                val delta = sign * allocated.getValue(member)
                perPerson[member] = perPerson.getValue(member) + delta.toInt()
            }
        }

        val result = LinkedHashMap<String, Int>()
        memberOrder.forEach { result[it] = perPerson[it] ?: 0 }

        if (result.values.sum() != totalCents) return null
        if (result.values.any { it < 0 }) return null
        return result
    }
}
