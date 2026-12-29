package com.campusledger.app.core

import android.content.Context
import androidx.annotation.StringRes
import com.campusledger.app.R

/**
 * 预设分类与货币本地化展示名映射：
 * - 数据库与后端 API 始终保留中文 canonical key（不破坏历史账单与 ML 分类器）
 * - UI 层通过本类映射成当前语言文本；用户自定义分类原样透传
 */
object CategoryLocalization {

    @StringRes
    fun categoryLabelResOrNull(rawCategory: String): Int? = when (rawCategory.trim()) {
        "食堂正餐", "餐饮" -> R.string.cat_canteen
        "外卖聚餐", "外卖" -> R.string.cat_takeout
        "奶茶零食" -> R.string.cat_drinks_snacks
        "学习资料", "学习" -> R.string.cat_study
        "日用百货", "日用" -> R.string.cat_daily
        "交通出行", "交通" -> R.string.cat_transport
        "休闲娱乐", "娱乐" -> R.string.cat_entertainment
        "购物" -> R.string.cat_shopping
        "生活缴费" -> R.string.cat_utilities
        "房租" -> R.string.cat_rent
        "通讯" -> R.string.cat_telecom
        "其他", "其他支出" -> R.string.cat_other_expense
        "未分类" -> R.string.cat_uncategorized
        "生活费" -> R.string.cat_allowance
        "奖学金", "补助", "补贴" -> R.string.cat_scholarship
        "兼职收入", "兼职" -> R.string.cat_part_time
        "红包" -> R.string.cat_red_packet
        "其他收入" -> R.string.cat_other_income
        else -> null
    }

    fun displayCategory(context: Context, rawCategory: String): String {
        val resId = categoryLabelResOrNull(rawCategory) ?: return rawCategory
        return context.getString(resId)
    }

    @StringRes
    fun currencyNameResOrNull(code: String): Int? = when (code.trim().uppercase()) {
        "CNY" -> R.string.currency_name_cny
        "HKD" -> R.string.currency_name_hkd
        "MOP" -> R.string.currency_name_mop
        "TWD" -> R.string.currency_name_twd
        "USD" -> R.string.currency_name_usd
        "EUR" -> R.string.currency_name_eur
        "JPY" -> R.string.currency_name_jpy
        "GBP" -> R.string.currency_name_gbp
        "KRW" -> R.string.currency_name_krw
        "SGD" -> R.string.currency_name_sgd
        "AUD" -> R.string.currency_name_aud
        "CAD" -> R.string.currency_name_cad
        "CHF" -> R.string.currency_name_chf
        "NZD" -> R.string.currency_name_nzd
        "MYR" -> R.string.currency_name_myr
        "THB" -> R.string.currency_name_thb
        "VND" -> R.string.currency_name_vnd
        "IDR" -> R.string.currency_name_idr
        "PHP" -> R.string.currency_name_php
        "INR" -> R.string.currency_name_inr
        "RUB" -> R.string.currency_name_rub
        "MXN" -> R.string.currency_name_mxn
        "BRL" -> R.string.currency_name_brl
        "SEK" -> R.string.currency_name_sek
        else -> null
    }

    fun displayCurrencyName(context: Context, spec: CurrencySpec): String {
        val resId = currencyNameResOrNull(spec.code) ?: return spec.englishName
        return context.getString(resId)
    }
}
