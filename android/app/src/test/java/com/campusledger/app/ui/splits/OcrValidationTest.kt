package com.campusledger.app.ui.splits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SplitFormValidator] 纯 JVM 单元测试（Review Focus #4）。
 *
 * 覆盖：空标题 / 垫付人越界 / 空商品 / 价格非法 / 参与人非法 / 负优惠过界 /
 * 合法外卖拼单的整数分守恒。
 */
class OcrValidationTest {

    private val members = listOf("小明", "小红", "小刚")

    // ---------------- 基础校验 ----------------

    @Test
    fun rejectsBlankTitle() {
        val result = SplitFormValidator.validate(
            title = "   ",
            payerName = "小明",
            groupMembers = members,
            items = listOf(item(1, "可乐", "3.00", setOf("小明"))),
            extraFeeCents = 0
        )
        assertInvalid(result, expectedIndex = null, keyword = "标题")
    }

    @Test
    fun rejectsPayerOutsideGroup() {
        val result = SplitFormValidator.validate(
            title = "宿舍夜宵",
            payerName = "隔壁老王",
            groupMembers = members,
            items = listOf(item(1, "可乐", "3.00", setOf("小明"))),
            extraFeeCents = 0
        )
        assertInvalid(result, expectedIndex = null, keyword = "垫付人")
    }

    @Test
    fun rejectsEmptyItemList() {
        val result = SplitFormValidator.validate(
            title = "宿舍夜宵",
            payerName = "小明",
            groupMembers = members,
            items = emptyList(),
            extraFeeCents = 0
        )
        assertInvalid(result, expectedIndex = null, keyword = "至少添加")
    }

    // ---------------- 商品行价格 ----------------

    @Test
    fun rejectsInvalidItemPriceWithIndex() {
        val badPrices = listOf("0", "-10", "abc", "1.234")
        for (badPrice in badPrices) {
            val result = SplitFormValidator.validate(
                title = "宿舍夜宵",
                payerName = "小明",
                groupMembers = members,
                items = listOf(
                    item(1, "可乐", "3.00", setOf("小明")),
                    item(2, "烧烤", badPrice, setOf("小明", "小红"))
                ),
                extraFeeCents = 0
            )
            assertInvalid(result, expectedIndex = 1, keyword = "金额")
        }
    }

    // ---------------- 参与人 ----------------

    @Test
    fun rejectsItemWithoutParticipants() {
        val result = SplitFormValidator.validate(
            title = "宿舍夜宵",
            payerName = "小明",
            groupMembers = members,
            items = listOf(
                item(1, "可乐", "3.00", setOf("小明")),
                item(2, "烧烤", "20.00", emptySet())
            ),
            extraFeeCents = 0
        )
        assertInvalid(result, expectedIndex = 1, keyword = "参与人")
    }

    @Test
    fun rejectsItemWithOutsiderParticipant() {
        val result = SplitFormValidator.validate(
            title = "宿舍夜宵",
            payerName = "小明",
            groupMembers = members,
            items = listOf(
                item(1, "外卖", "35.00", setOf("小明", "隔壁老王"))
            ),
            extraFeeCents = 0
        )
        assertInvalid(result, expectedIndex = 0, keyword = "不在分账组")
    }

    // ---------------- 负优惠 ------------

    @Test
    fun rejectsDiscountEqualToOrGreaterThanItems() {
        // 商品促销后实付为 0
        val zeroResult = SplitFormValidator.validate(
            title = "满减测试",
            payerName = "小明",
            groupMembers = members,
            items = listOf(item(1, "外卖", "20.00", setOf("小明", "小红", "小刚"))),
            extraFeeCents = -2000
        )
        assertInvalid(zeroResult, expectedIndex = null, keyword = "实付总金额")

        // 优惠大于商品总额，实付为负
        val negativeResult = SplitFormValidator.validate(
            title = "满减测试",
            payerName = "小明",
            groupMembers = members,
            items = listOf(item(1, "外卖", "20.00", setOf("小明", "小红", "小刚"))),
            extraFeeCents = -2500
        )
        assertInvalid(negativeResult, expectedIndex = null, keyword = "实付总金额")
    }

    // ---------------- 合法拼单 ----------------

    @Test
    fun acceptsTakeoutOrderWithDiscountAndKeepsCentsConserved() {
        val result = SplitFormValidator.validate(
            title = "美团外卖",
            payerName = "小明",
            groupMembers = members,
            items = listOf(
                item(1, "黄焖鸡米饭", "20.00", setOf("小明", "小红", "小刚")),
                item(2, "奶茶两杯", "12.00", setOf("小明", "小红"))
            ),
            extraFeeCents = -600
        )

        val valid = assertValid(result)
        assertEquals(2600, valid.totalCents)
        assertEquals(2600, valid.previewPerPersonCents.values.sum())
        assertTrue(valid.previewPerPersonCents.values.all { it >= 0 })
        // 与后端最大余数法一致的精确分摊
        assertEquals(1029, valid.previewPerPersonCents["小明"])
        assertEquals(1030, valid.previewPerPersonCents["小红"])
        assertEquals(541, valid.previewPerPersonCents["小刚"])
    }

    @Test
    fun acceptsPositiveDeliveryFeeWithIntegerConservation() {
        val result = SplitFormValidator.validate(
            title = "配送费不能整除",
            payerName = "小刚",
            groupMembers = members,
            items = listOf(
                item(1, "炸鸡", "10.00", setOf("小明", "小红")),
                item(2, "可乐", "10.00", setOf("小明", "小红", "小刚"))
            ),
            extraFeeCents = 500
        )

        val valid = assertValid(result)
        assertEquals(2500, valid.totalCents)
        assertEquals(2500, valid.previewPerPersonCents.values.sum())
        assertTrue(valid.previewPerPersonCents.values.all { it >= 0 })
    }

    @Test
    fun acceptsSingleParticipantItemAndPositiveFee() {
        val result = SplitFormValidator.validate(
            title = "单人加餐",
            payerName = "小明",
            groupMembers = members,
            items = listOf(
                item(1, "夜宵泡面", "9.99", setOf("小明"), quantity = 1),
                item(2, "宿舍饮水", "30.00", setOf("小明", "小红", "小刚"))
            ),
            extraFeeCents = 0
        )

        val valid = assertValid(result)
        assertEquals(3999, valid.totalCents)
        assertEquals(3999, valid.previewPerPersonCents.values.sum())
        assertEquals(999 + 1000, valid.previewPerPersonCents["小明"])
        assertEquals(1000, valid.previewPerPersonCents["小红"])
        assertEquals(1000, valid.previewPerPersonCents["小刚"])
    }

    // ---------------- 辅助 ----------------

    private fun item(
        localId: Long,
        name: String,
        priceYuan: String,
        participants: Set<String>,
        quantity: Int = 1
    ) = EditableSplitItem(
        localId = localId,
        name = name,
        quantity = quantity,
        priceYuan = priceYuan,
        participants = participants
    )

    private fun assertValid(result: SplitValidationResult): SplitValidationResult.Valid {
        val valid = result as? SplitValidationResult.Valid
        assertNotNull(
            "期望校验通过，实际失败: ${(result as? SplitValidationResult.Invalid)?.message}",
            valid
        )
        return valid!!
    }

    private fun assertInvalid(
        result: SplitValidationResult,
        expectedIndex: Int?,
        keyword: String?
    ) {
        val invalid = result as? SplitValidationResult.Invalid
        assertNotNull("期望校验失败，实际通过", invalid)
        assertEquals("itemIndex 不符", expectedIndex, invalid!!.itemIndex)
        if (keyword != null) {
            assertTrue(
                "错误文案应包含「$keyword」，实际为「${invalid.message}」",
                invalid.message.contains(keyword)
            )
        }
    }
}
