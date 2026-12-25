package com.campusledger.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LedgerLayoutSpec] 平板与大屏断点判定纯 JVM 单元测试。
 */
class AdaptiveLayoutSpecTest {

    @Test
    fun compactPhoneUsesBottomBarAndSinglePane() {
        val spec = LedgerLayoutSpec.fromWindowSize(widthDp = 390, heightDp = 844)
        assertEquals(LedgerWindowWidthClass.Compact, spec.widthClass)
        assertFalse(spec.isTablet)
        assertFalse(spec.isExpanded)
        assertFalse(spec.useNavigationRail)
        assertFalse(spec.useExpandedRail)
        assertFalse(spec.useTwoPane)
        assertEquals(20, spec.horizontalPaddingDp)
    }

    @Test
    fun mediumTabletPortraitUsesCompactSideRailAndCenteredColumn() {
        val spec = LedgerLayoutSpec.fromWindowSize(widthDp = 768, heightDp = 1024)
        assertEquals(LedgerWindowWidthClass.Medium, spec.widthClass)
        assertTrue(spec.isTablet)
        assertFalse(spec.isExpanded)
        assertTrue(spec.useNavigationRail)
        assertFalse(spec.useExpandedRail)
        assertFalse(spec.useTwoPane)
        assertEquals(720, spec.singleColumnMaxWidthDp)
        assertEquals(480, spec.authMaxWidthDp)
    }

    @Test
    fun expandedTabletEnablesTwoPaneAndExpandedRailOnLargeWidth() {
        val mediumExpanded = LedgerLayoutSpec.fromWindowSize(widthDp = 900, heightDp = 640)
        assertEquals(LedgerWindowWidthClass.Expanded, mediumExpanded.widthClass)
        assertTrue(mediumExpanded.isTablet)
        assertTrue(mediumExpanded.isExpanded)
        assertTrue(mediumExpanded.useNavigationRail)
        assertFalse(mediumExpanded.useExpandedRail)
        assertTrue(mediumExpanded.useTwoPane)
        assertTrue(mediumExpanded.isLandscape)

        val largeTablet = LedgerLayoutSpec.fromWindowSize(widthDp = 1280, heightDp = 800)
        assertEquals(LedgerWindowWidthClass.Expanded, largeTablet.widthClass)
        assertTrue(largeTablet.useNavigationRail)
        assertTrue(largeTablet.useExpandedRail)
        assertTrue(largeTablet.useTwoPane)
        assertEquals(1140, largeTablet.dashboardMaxWidthDp)
        assertEquals(1220, largeTablet.twoPaneMaxWidthDp)
    }

    @Test
    fun exactBoundaryValuesMatchMaterialBreakpoints() {
        assertEquals(
            LedgerWindowWidthClass.Compact,
            LedgerLayoutSpec.fromWindowSize(599, 800).widthClass
        )
        assertEquals(
            LedgerWindowWidthClass.Medium,
            LedgerLayoutSpec.fromWindowSize(600, 800).widthClass
        )
        assertEquals(
            LedgerWindowWidthClass.Medium,
            LedgerLayoutSpec.fromWindowSize(839, 800).widthClass
        )
        assertEquals(
            LedgerWindowWidthClass.Expanded,
            LedgerLayoutSpec.fromWindowSize(840, 800).widthClass
        )
        assertFalse(LedgerLayoutSpec.fromWindowSize(1039, 800).useExpandedRail)
        assertTrue(LedgerLayoutSpec.fromWindowSize(1040, 800).useExpandedRail)
    }
}
