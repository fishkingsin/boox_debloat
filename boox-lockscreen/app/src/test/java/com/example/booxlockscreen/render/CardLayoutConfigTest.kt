package com.example.booxlockscreen.render

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLayoutConfigTest {

    @Test fun orientationMapsAllFourSurfaceRotations() {
        val rot0 = CardOrientation.fromSurfaceRotation(Surface.ROTATION_0)
        assertEquals(CardOrientation.PORTRAIT, rot0)
        assertEquals(1264, rot0.width)
        assertEquals(1680, rot0.height)

        val rot90 = CardOrientation.fromSurfaceRotation(Surface.ROTATION_90)
        assertEquals(CardOrientation.LANDSCAPE, rot90)
        assertEquals(1680, rot90.width)
        assertEquals(1264, rot90.height)

        val rot180 = CardOrientation.fromSurfaceRotation(Surface.ROTATION_180)
        assertEquals(CardOrientation.PORTRAIT, rot180)
        assertEquals(1264, rot180.width)
        assertEquals(1680, rot180.height)

        val rot270 = CardOrientation.fromSurfaceRotation(Surface.ROTATION_270)
        assertEquals(CardOrientation.LANDSCAPE, rot270)
        assertEquals(1680, rot270.width)
        assertEquals(1264, rot270.height)
    }

    @Test fun themeMapsBlackModeToLightAndDarkPalettes() {
        val light = CardTheme.fromBlackMode(false)
        assertEquals(CardTheme.LIGHT, light)
        assertEquals(0xFFFFFFFF.toInt(), light.background)
        assertEquals(0xFF000000.toInt(), light.primary)
        assertEquals(0xFF444444.toInt(), light.secondary)

        val dark = CardTheme.fromBlackMode(true)
        assertEquals(CardTheme.DARK, dark)
        assertEquals(0xFF000000.toInt(), dark.background)
        assertEquals(0xFFFFFFFF.toInt(), dark.primary)
        assertEquals(0xFFBBBBBB.toInt(), dark.secondary)
    }

    @Test fun headerModeMapsReserveClockSpaceFlag() {
        assertEquals(CardHeaderMode.BOOX_CLOCK_SPACE, CardHeaderMode.fromReserveClockSpace(true))
        assertEquals(CardHeaderMode.DATE_HEADER, CardHeaderMode.fromReserveClockSpace(false))
    }

    @Test fun portraitBooxClockSpaceClearsOverlayAndFitsThreeLineTitle() {
        val metrics = DashboardRenderer.layoutMetrics(
            CardOrientation.PORTRAIT,
            CardHeaderMode.BOOX_CLOCK_SPACE,
        )
        assertEquals(1264, metrics.width)
        assertEquals(1680, metrics.height)
        assertEquals(80, metrics.margin)
        assertNull(metrics.dateBaseline)
        assertTrue(metrics.headerRuleY >= 432)
        assertEquals(470, metrics.headerRuleY)
        assertEquals(560, metrics.weatherLabelBaseline)
        assertEquals(626, metrics.weatherSummaryBaseline)
        assertEquals(680, metrics.middleRuleY)
        assertEquals(750, metrics.readingLabelBaseline)
        assertEquals(770, metrics.titleTop)
        assertEquals(40, metrics.barGap)
        assertEquals(24, metrics.barLabelGap)
        assertEquals(1530, metrics.footerRuleY)
        assertEquals(1592, metrics.footerBaseline)

        val worstCaseReadingBottom = metrics.titleTop + 210 + metrics.barGap + 28 + metrics.barLabelGap + 36
        assertTrue(worstCaseReadingBottom < metrics.footerRuleY)
    }

    @Test fun landscapeBooxClockSpaceClearsOverlayAndFitsThreeLineTitle() {
        val metrics = DashboardRenderer.layoutMetrics(
            CardOrientation.LANDSCAPE,
            CardHeaderMode.BOOX_CLOCK_SPACE,
        )
        assertEquals(1680, metrics.width)
        assertEquals(1264, metrics.height)
        assertEquals(80, metrics.margin)
        assertNull(metrics.dateBaseline)
        assertTrue(metrics.headerRuleY >= 375)
        assertEquals(408, metrics.headerRuleY)
        assertEquals(482, metrics.weatherLabelBaseline)
        assertEquals(544, metrics.weatherSummaryBaseline)
        assertEquals(594, metrics.middleRuleY)
        assertEquals(658, metrics.readingLabelBaseline)
        assertEquals(678, metrics.titleTop)
        assertEquals(36, metrics.barGap)
        assertEquals(24, metrics.barLabelGap)
        assertEquals(1114, metrics.footerRuleY)
        assertEquals(1176, metrics.footerBaseline)

        val worstCaseReadingBottom = metrics.titleTop + 210 + metrics.barGap + 28 + metrics.barLabelGap + 36
        assertTrue(worstCaseReadingBottom < metrics.footerRuleY)
    }

    @Test fun dateHeaderModesKeepExistingCoordinates() {
        val portrait = DashboardRenderer.layoutMetrics(
            CardOrientation.PORTRAIT,
            CardHeaderMode.DATE_HEADER,
        )
        assertEquals(1264, portrait.width)
        assertEquals(1680, portrait.height)
        assertEquals(80, portrait.margin)
        assertEquals(150, portrait.dateBaseline)
        assertEquals(190, portrait.headerRuleY)
        assertEquals(300, portrait.weatherLabelBaseline)
        assertEquals(356, portrait.weatherSummaryBaseline)
        assertEquals(410, portrait.middleRuleY)
        assertEquals(470, portrait.readingLabelBaseline)
        assertEquals(500, portrait.titleTop)
        assertEquals(40, portrait.barGap)
        assertEquals(24, portrait.barLabelGap)
        assertEquals(1530, portrait.footerRuleY)
        assertEquals(1592, portrait.footerBaseline)

        val landscape = DashboardRenderer.layoutMetrics(
            CardOrientation.LANDSCAPE,
            CardHeaderMode.DATE_HEADER,
        )
        assertEquals(1680, landscape.width)
        assertEquals(1264, landscape.height)
        assertEquals(80, landscape.margin)
        assertEquals(136, landscape.dateBaseline)
        assertEquals(172, landscape.headerRuleY)
        assertEquals(250, landscape.weatherLabelBaseline)
        assertEquals(312, landscape.weatherSummaryBaseline)
        assertEquals(362, landscape.middleRuleY)
        assertEquals(428, landscape.readingLabelBaseline)
        assertEquals(448, landscape.titleTop)
        assertEquals(36, landscape.barGap)
        assertEquals(24, landscape.barLabelGap)
        assertEquals(1114, landscape.footerRuleY)
        assertEquals(1176, landscape.footerBaseline)
    }
}
