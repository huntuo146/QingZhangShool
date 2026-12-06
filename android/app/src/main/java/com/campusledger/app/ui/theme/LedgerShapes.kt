package com.campusledger.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** 圆角层级 Token（Spec 2.4.2） */
object LedgerRadius {
    val xs = 6.dp
    val tooltip = 8.dp
    val sm = 10.dp
    val segmented = 12.dp
    val md = 14.dp
    val lg = 20.dp
    val dialog = 24.dp
    val xl = 28.dp
}

object LedgerShapes {
    val xs = RoundedCornerShape(LedgerRadius.xs)
    val tooltip = RoundedCornerShape(LedgerRadius.tooltip)
    val sm = RoundedCornerShape(LedgerRadius.sm)
    val segmented = RoundedCornerShape(LedgerRadius.segmented)
    val md = RoundedCornerShape(LedgerRadius.md)
    val lg = RoundedCornerShape(LedgerRadius.lg)
    val dialog = RoundedCornerShape(LedgerRadius.dialog)
    val sheetTop = RoundedCornerShape(topStart = LedgerRadius.xl, topEnd = LedgerRadius.xl)
    val pill = CircleShape
}

val LedgerMaterialShapes = Shapes(
    extraSmall = LedgerShapes.xs,
    small = LedgerShapes.sm,
    medium = LedgerShapes.md,
    large = LedgerShapes.lg,
    extraLarge = RoundedCornerShape(LedgerRadius.xl)
)

/** 4dp 网格间距 Token（Spec 2.4.1） */
object LedgerSpacing {
    val s2 = 2.dp
    val s4 = 4.dp
    val s8 = 8.dp
    val s12 = 12.dp
    val s16 = 16.dp
    val s20 = 20.dp
    val s24 = 24.dp
    val s28 = 28.dp
    val s40 = 40.dp
}

/** 动效时长 Token（Spec 2.4.4） */
object LedgerMotion {
    const val SHORT_MS = 150
    const val MEDIUM_MS = 250
    const val LONG_MS = 400
    const val CHART_MS = 700
}
