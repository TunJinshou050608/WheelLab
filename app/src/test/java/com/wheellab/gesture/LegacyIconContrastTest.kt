package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test

class LegacyIconContrastTest {
    @Test fun paleTransparentLegacyGlyphNeedsHelp(){
        val samples=IntArray(100){if(it<30)0xffdedede.toInt() else 0}
        assertTrue(LegacyIconContrast.needsContrast(samples))
    }
    @Test fun opaqueAndAlreadyLegibleAssetsAreUnchanged(){
        assertFalse(LegacyIconContrast.needsContrast(IntArray(100){0xffeeeeee.toInt()}))
        assertFalse(LegacyIconContrast.needsContrast(IntArray(100){if(it<40)0xff333333.toInt() else 0}))
        assertFalse(LegacyIconContrast.needsContrast(IntArray(100){if(it<50)0xff305eb9.toInt() else 0}))
        assertFalse(LegacyIconContrast.needsContrast(IntArray(100)))
    }
}
