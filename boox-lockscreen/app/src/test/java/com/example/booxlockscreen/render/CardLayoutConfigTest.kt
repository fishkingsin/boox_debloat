package com.example.booxlockscreen.render

import android.view.Surface
import org.junit.Assert.assertEquals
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
}
