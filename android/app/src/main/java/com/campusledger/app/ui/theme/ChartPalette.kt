package com.campusledger.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeliveryDining
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.abs

/**
 * Canvas 图表 8 色调色板与分类固定色/图标映射（Spec 2.2.5 & 2.2.6）。
 *
 * 规则：
 * 1) 内置分类跨月固定绑定色相（形成长期记忆）；
 * 2) 自定义分类按 hash 稳定映射到 C1–C7；
 * 3) C8（雾灰）专用于「其他」合并项。
 */
object ChartPalette {

    val lightPalette: List<Color> = listOf(
        Color(0xFFD9952B), // C1 Amber   餐饮
        Color(0xFFC2645A), // C2 Clay    外卖
        Color(0xFF8A6A9E), // C3 Plum    奶茶零食
        Color(0xFF5E9FD1), // C4 Sky     交通
        Color(0xFF2D5B8C), // C5 Ink     购物
        Color(0xFF2A8C82), // C6 Teal    学习
        Color(0xFF7FA05A), // C7 Sage    日用/娱乐
        Color(0xFF9AA0A8)  // C8 Mist    其他
    )

    val darkPalette: List<Color> = listOf(
        Color(0xFFE9AE4E), // C1 Amber
        Color(0xFFE0857A), // C2 Clay
        Color(0xFFAE8FC2), // C3 Plum
        Color(0xFF84BDE8), // C4 Sky
        Color(0xFF7FA8D6), // C5 Ink
        Color(0xFF4FB5A9), // C6 Teal
        Color(0xFF9DBE78), // C7 Sage
        Color(0xFF7C838D)  // C8 Mist
    )

    private fun palette(isDark: Boolean): List<Color> = if (isDark) darkPalette else lightPalette

    /** 返回分类对应的调色板索引（0..7），用于单测与跨月稳定配色 */
    fun colorIndexForCategory(category: String): Int {
        val normalized = category.trim()
        return when {
            normalized == "其他" || normalized == "其他支出" || normalized == "其他收入" -> 7
            normalized.contains("外卖") -> 1
            normalized.contains("餐饮") || normalized.contains("食堂") || normalized.contains("正餐") -> 0
            normalized.contains("奶茶") || normalized.contains("零食") || normalized.contains("饮品") || normalized.contains("咖啡") -> 2
            normalized.contains("交通") || normalized.contains("出行") || normalized.contains("地铁") || normalized.contains("打车") -> 3
            normalized.contains("购物") || normalized.contains("网购") || normalized.contains("服饰") -> 4
            normalized.contains("学习") || normalized.contains("教材") || normalized.contains("课程") || normalized.contains("文具") -> 5
            normalized.contains("日用") || normalized.contains("生活") || normalized.contains("娱乐") || normalized.contains("电影") || normalized.contains("游戏") -> 6
            normalized.contains("医疗") || normalized.contains("医药") -> 1
            normalized.contains("通讯") || normalized.contains("话费") || normalized.contains("流量") -> 3
            normalized.contains("生活费") || normalized.contains("奖学金") || normalized.contains("兼职") || normalized.contains("退款") || normalized.contains("红包") -> 5
            normalized.isEmpty() -> 7
            else -> abs(normalized.hashCode()) % 7
        }
    }

    fun colorForCategory(category: String, isDark: Boolean): Color =
        palette(isDark)[colorIndexForCategory(category)]

    /** 按前 6 项冲突去重分配颜色（娱乐与日用同屏时自动错开），C8 永留「其他」 */
    fun assignDistinctColors(categories: List<String>, isDark: Boolean): List<Color> {
        val colors = palette(isDark)
        val used = mutableSetOf<Int>()
        return categories.map { name ->
            val preferred = colorIndexForCategory(name)
            if (preferred == 7) {
                colors[7]
            } else {
                var idx = preferred
                var attempts = 0
                while (idx in used && attempts < 7) {
                    idx = (idx + 1) % 7
                    attempts++
                }
                used.add(idx)
                colors[idx]
            }
        }
    }

    /** 分账成员头像底/字颜色（来自 C1–C7，稳定映射） */
    fun avatarColor(name: String, isDark: Boolean): Color {
        val colors = palette(isDark)
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return colors[4]
        return colors[abs(trimmed.hashCode()) % 7]
    }

    /** 分类图标（Material Symbols Rounded，严格无 Emoji） */
    fun iconForCategory(category: String, isIncome: Boolean = false): ImageVector {
        val normalized = category.trim()
        if (isIncome) {
            return when {
                normalized.contains("生活费") -> Icons.Rounded.AccountBalanceWallet
                normalized.contains("兼职") || normalized.contains("工资") -> Icons.Rounded.Work
                normalized.contains("奖学金") || normalized.contains("补助") -> Icons.Rounded.School
                normalized.contains("红包") || normalized.contains("转账") -> Icons.Rounded.Redeem
                normalized.contains("退款") -> Icons.Rounded.Undo
                else -> Icons.Rounded.Add
            }
        }
        return when {
            normalized.contains("外卖") -> Icons.Rounded.DeliveryDining
            normalized.contains("餐饮") || normalized.contains("食堂") || normalized.contains("正餐") -> Icons.Rounded.Restaurant
            normalized.contains("奶茶") || normalized.contains("零食") || normalized.contains("饮品") || normalized.contains("咖啡") -> Icons.Rounded.LocalCafe
            normalized.contains("交通") || normalized.contains("出行") || normalized.contains("地铁") || normalized.contains("打车") -> Icons.Rounded.DirectionsBus
            normalized.contains("购物") || normalized.contains("网购") || normalized.contains("服饰") -> Icons.Rounded.ShoppingBag
            normalized.contains("学习") || normalized.contains("教材") || normalized.contains("文具") || normalized.contains("考试") -> Icons.Rounded.MenuBook
            normalized.contains("娱乐") || normalized.contains("游戏") || normalized.contains("电影") -> Icons.Rounded.SportsEsports
            normalized.contains("日用") || normalized.contains("生活") || normalized.contains("超市") -> Icons.Rounded.ShoppingBasket
            normalized.contains("通讯") || normalized.contains("话费") || normalized.contains("流量") -> Icons.Rounded.PhoneAndroid
            normalized.contains("医疗") || normalized.contains("医药") || normalized.contains("体检") -> Icons.Rounded.MedicalServices
            else -> Icons.Rounded.MoreHoriz
        }
    }
}
