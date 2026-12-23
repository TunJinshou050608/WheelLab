package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test

class RingEdgeTest {
    private val t=RingTrack.layout(411.0,846.0,Point(205.5,620.0),WheelConfig())

    @Test fun rimItemsMeltBeforeTheyAreClipped(){
        assertEquals(1.0,RingEdge.itemAlpha(t,t.apex.x),1e-9)
        assertTrue(RingEdge.itemAlpha(t,t.slot(1.0).center.x)>.98)
        assertTrue(RingEdge.itemAlpha(t,t.slot(2.0).center.x) in .65..0.95)
        assertTrue(RingEdge.itemAlpha(t,0.0)<.02)
        assertTrue(RingEdge.itemAlpha(t,10.0)<.12)
        assertEquals(0.0,RingEdge.itemAlpha(t,-t.iconSize),1e-9)
    }

    @Test fun fadeIsSmoothSymmetricAndMonotonic(){
        var prev=-1.0;var prevMask=-1.0
        for(i in 0..205){
            val x=i.toDouble()
            val a=RingEdge.itemAlpha(t,x);val m=RingEdge.maskAlpha(t,x)
            assertTrue(a>=prev && m>=prevMask)
            assertEquals(a,RingEdge.itemAlpha(t,t.viewportWidth-x),1e-9)
            assertEquals(m,RingEdge.maskAlpha(t,t.viewportWidth-x),1e-9)
            prev=a;prevMask=m
        }
        assertEquals(0.0,RingEdge.maskAlpha(t,0.0),1e-9)
        assertEquals(.5,RingEdge.maskAlpha(t,t.fadeWidth/2),1e-9)
        assertEquals(1.0,RingEdge.maskAlpha(t,t.fadeWidth),1e-9)
        assertTrue(RingEdge.maskAlpha(t,t.fadeWidth*.10)<.04)
    }

    @Test fun layersAreIndependentAndDoNotAffectGeometry(){
        val centerDist=25.0
        val item=RingEdge.itemAlpha(t,centerDist)
        val perPixel=RingEdge.maskAlpha(t,5.0)
        assertTrue(item in .1..0.5 && perPixel<.05)
        assertTrue(item*perPixel<.025)
        assertEquals(0.0,item*RingEdge.maskAlpha(t,0.0),1e-9)
        val slot=t.slot(2.0)
        assertEquals(t.radius,t.radiusAt(slot.center),1e-8)
    }
}
