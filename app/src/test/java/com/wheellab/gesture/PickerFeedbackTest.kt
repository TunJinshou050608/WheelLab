package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class PickerFeedbackTest{
    private val o=Point(205.5,600.0)
    private val track=RingTrack.layout(411.0,846.0,o,WheelConfig())
    private fun middle()=WheelEngine().apply{
        open(o,168);begin(o,0)
        for(i in 1..90)move(Point(o.x-i*5.0,o.y),i*10L)
        release(1100);repeat(180){tick(.016)}
    }
    @Test fun freeLowerZoneUsesActualContactAsOrigin(){
        for(p in listOf(Point(35.0,780.0),Point(375.0,780.0),Point(35.0,565.0),Point(375.0,565.0))){
            val e=middle();val before=e.position
            e.beginFreeThumb(p,2000)
            for(i in 1..20)assertEquals(Outcome.None,e.move(Point(p.x-i*3,p.y+1.2*sin(i*.4)),2000+i*10L))
            assertTrue("fresh lower screen horizontal at $p",e.position-before>2.5)
            val mid=e.position
            for(i in 1..20)assertEquals(Outcome.None,e.move(Point(p.x-60+i*3,p.y),2200+i*10L))
            assertTrue(e.position<mid-2.5)
            val selected=e.selected
            e.release(2500);repeat(180){e.tick(.016)}
            val target=e.selected;e.beginFreeThumb(p,3000)
            var a:Outcome=Outcome.None
            for(i in 1..18){a=e.move(Point(p.x,p.y-4.0*i),3000+i*10L);if(a!=Outcome.None)break}
            assertEquals("launch from arbitrary lower contact ($selected)",Outcome.Launch(target),a)
        }
    }
    @Test fun directRailIgnoresRadialDriftDuringHorizontalSwipes(){
        fun drag(diagonal:Boolean):Double{
            val e=middle();val before=e.position
            val start=track.slot(1.0).center
            e.begin(start,2000,true,track)
            for(i in 1..20){
                val q=track.slot(1.0-2.0*i/20).center
                val p=if(diagonal)Point(q.x,q.y+(start.x-q.x)*.60) else q
                assertEquals(Outcome.None,e.move(p,2000+i*8L))
            }
            return e.position-before
        }
        val a=drag(false);val b=drag(true)
        assertEquals("same x path must not fight downward drift",a,b,.001)
        assertTrue(a>3.2)
    }
    @Test fun directPickerFlickHasLongerCoastButSlowPlacementIsPrecise(){
        val slow=WheelKinetics.planRail(80.2,5.0,168.0,80,4.6,22.0)
        val fast=WheelKinetics.planRail(80.2,30.0,168.0,80,4.6,22.0)
        val thumb=WheelKinetics.plan(80.2,30.0,168.0,80,4.6,22.0,true)
        assertTrue(slow.target-80.2 in .5..2.0)
        assertTrue("picker travel "+(fast.target-80.2),fast.target-80.2 in 18.0..24.0)
        assertTrue(fast.target-80.2>2.6*(thumb.target-80.2))
        assertEquals(30.0,fast.at(0.0).velocity,1e-8)
        val end=fast.endTime!!
        assertTrue(end in 1.7..2.5)
        var speed=30.0
        for(i in 1..3000){
            val now=fast.at(i/1000.0)
            assertTrue(now.velocity in -1e-8..speed+.0001)
            speed=now.velocity
        }
        assertEquals(fast.target,fast.at(end).position,0.0);assertEquals(0.0,fast.at(end).velocity,0.0)
    }
    @Test fun strongDirectFlickEndsAtRealBoundaryAndReturns(){
        val p=WheelKinetics.planRail(162.0,30.0,167.0,162,4.6,22.0)
        var peak=0.0;var reached=false
        for(i in 1..3000){
            val s=p.at(i/1000.0)
            if(s.position>=167){reached=true;peak=max(peak,WheelKinetics.visible(s.position,167.0)-167.0)}
            if(reached)assertTrue(s.position>=167-1e-8)
            assertTrue(WheelKinetics.visible(s.position,167.0)<=167+WheelKinetics.EDGE_LIMIT)
        }
        assertTrue(reached&&peak>.05);assertTrue(p.settled(3.0))
    }
    @Test fun terminalDirectTouchAffectsTransportButNeverLaunches(){
        val e=middle();val start=e.position
        e.begin(track.apex,2000,true,track)
        for(i in 1..4)assertEquals(Outcome.None,e.move(track.slot(-.14*i).center,2000+i*12L))
        val before=e.position
        e.finishRailContact(track.slot(-.85).center,2060)
        assertTrue(e.position>before+.15);assertTrue(e.position>start)
        val last=e.position
        val p=track.slot(-.85).center
        e.finishRailContact(Point(p.x,p.y-100),2070)
        assertEquals(last,e.position,0.0);assertTrue(e.isOpen)
        e.release(2072);repeat(200){e.tick(.016)}
        assertTrue(e.isOpen)
    }
}
