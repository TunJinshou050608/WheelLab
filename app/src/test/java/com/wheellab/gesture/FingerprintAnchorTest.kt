package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test

class FingerprintAnchorTest {
    @Test fun originalScreenshot() {
        val f=FingerprintAnchor.inCanvas(0,0,943,2048,0,0,943,2048)!!
        assertEquals(471.5f,f.x*943,.01f)
        assertEquals(1555f,f.y*2048,.01f)
    }

    @Test fun scaledScreenshotWithHeaderAndInsets() {
        val f=FingerprintAnchor.inCanvas(0,0,1080,2424,0,201,1080,2223)!!
        assertEquals(540f,f.x*1080,.01f)
        assertEquals(2424*1555f/2048,201+f.y*2223,.01f)
    }

    @Test fun nonzeroOriginsAndSideInsets() {
        val f=FingerprintAnchor.inCanvas(20,30,1080,2424,50,241,1010,2140)!!
        assertEquals(560f,50+f.x*1010,.01f)
        assertEquals(30+2424*1555f/2048,241+f.y*2140,.01f)
    }

    @Test fun notLaidOutAndSmallWindow() {
        assertNull(FingerprintAnchor.inCanvas(0,0,943,2048,0,0,0,0))
        val f=FingerprintAnchor.inCanvas(0,0,943,2048,0,0,200,300)!!
        assertEquals(.90f,f.x,0f)
        assertEquals(.97f,f.y,0f)
    }

    @Test fun legacyDefaultAndManualCalibration() {
        assertFalse(FingerprintAnchor.isLegacyManual(.50f,.82f))
        assertTrue(FingerprintAnchor.isLegacyManual(.50f,.71f))
        assertTrue(FingerprintAnchor.isLegacyManual(.51f,.82f))
        assertFalse(FingerprintAnchor.isLegacyManual(Float.NaN,.82f))
    }
}
