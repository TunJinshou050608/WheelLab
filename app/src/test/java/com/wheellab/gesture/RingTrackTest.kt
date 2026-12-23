package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class RingTrackTest {
    private val finger=Point(205.5,620.0)
    private val track=RingTrack.layout(411.0,846.0,finger,WheelConfig())
    @Test fun independentCentersAndShallowArc(){
        assertTrue(track.origin.y>track.viewportHeight)
        assertTrue(track.apex.y<finger.y)
        assertEquals(track.viewportWidth/2,track.origin.x,1e-8)
        assertNotEquals(finger,track.origin)
        assertEquals(track.apex,track.slot(0.0).center)
        assertEquals(0.0,track.slot(0.0).tiltDegrees,1e-8)
        assertTrue(track.radius>track.viewportWidth*.75)
        assertTrue(track.slot(2.0).center.y-track.apex.y<45)
    }
    @Test fun raisedApexCreatesMoreSpaceWithoutMovingFingerprint(){
        val old=RingTrack.layout(411.0,846.0,finger,WheelConfig(ringLiftDp=116.0))
        assertTrue(old.apex.y-track.apex.y>=30.0)
        assertTrue(track.origin.y>track.viewportHeight)
        assertFalse(track.contains(finger))
    }
    @Test fun migrateOnlyOldDefaultAndPreserveManualValues(){
        assertEquals(148.0,RingTrack.migratedLift(116.0,0),0.0)
        assertEquals(139.0,RingTrack.migratedLift(139.0,0),0.0)
        assertEquals(116.0,RingTrack.migratedLift(116.0,1),0.0)
    }
    @Test fun constantSlotGeometryAndMirrorSymmetry(){
        for(i in 1..3){
            val a=track.slot(i.toDouble());val b=track.slot(-i.toDouble())
            assertEquals(2*track.origin.x,a.center.x+b.center.x,1e-8)
            assertEquals(a.center.y,b.center.y,1e-8)
            assertEquals(a.tiltDegrees,-b.tiltDegrees,1e-8)
            assertEquals(track.stepRadians*i,track.angle(a.center),1e-8)
            assertEquals(track.radius,track.radiusAt(a.center),1e-8)
            val prior=track.slot(i-1.0).center
            assertEquals(track.iconSize+track.gap,hypot(a.center.x-prior.x,a.center.y-prior.y),1e-8)
        }
    }
    @Test fun responsiveAndReachable(){
        for((w,h) in listOf(320.0 to 580.0,360.0 to 770.0,411.0 to 846.0,430.0 to 940.0,600.0 to 900.0,800.0 to 420.0)){
            val f=Point(w/2,h*.74)
            val t=RingTrack.layout(w,h,f,WheelConfig())
            assertTrue("viewport $w x $h",t.origin.y>h && t.apex.y>t.iconSize/2 && t.apex.y<f.y)
            assertTrue(t.iconSize>=48 && t.fadeWidth in 40.0..54.0)
            assertTrue(t.layerBottom>t.layerTop)
            assertTrue(t.contains(t.apex))
            assertFalse(t.contains(f))
            assertFalse(t.contains(Point(-5.0,t.apex.y)))
            assertTrue(t.visibleSlots in 2.0..10.0)
        }
    }
    @Test fun originIsOutsidePhysicalDisplayEvenWithNavigationInset(){
        val t=RingTrack.layout(411.0,846.0,finger,WheelConfig(),displayBottom=894.0)
        assertTrue(t.origin.y>=918.0)
        assertEquals(track.apex.x,t.apex.x,1e-8);assertEquals(track.apex.y,t.apex.y,1e-8)
    }
    @Test fun directDragFollowsActualTrackOneToOne(){
        val e=WheelEngine().apply{open(finger,30)}
        e.begin(track.apex,100,true,track)
        for(i in 1..20) {
            val result=e.move(track.slot(-i/20.0).center,100+i*20L)
            assertEquals(Outcome.None,result)
        }
        assertEquals(1.0,e.position,1e-6)
        assertEquals(1,e.selected)
        for(i in 1..20)e.move(track.slot(-1+i/20.0).center,500+i*20L)
        assertEquals(0.0,e.position,1e-6)
        assertEquals(0,e.selected)
    }
    @Test fun directRadialConfirmationNotTangential(){
        val e=WheelEngine().apply{open(finger,30);begin(track.apex,0,true,track)}
        var result:Outcome=Outcome.None
        for(i in 1..20) {
            val next=e.move(Point(track.apex.x,track.apex.y-i*4),i*12L)
            if(next!=Outcome.None)result=next
        }
        assertEquals(Outcome.Launch(0),result)
    }
    @Test fun inputAnchorGearingStaysIndependent(){
        val e=WheelEngine().apply{open(finger,40);begin(finger,0,false,track)}
        for(i in 1..20)e.move(Point(finger.x-i*5,finger.y),i*60L)
        assertTrue(e.selected in 5..6)
    }
    @Test fun transitionNeverOvershootsAndReducedMotionIsImmediate(){
        val enter=RingMotion.entering(0);assertEquals(RingMotion.ENTER_OFFSET,enter.offset,0.0)
        var prev=enter
        for(t in 1L..220){val f=RingMotion.entering(t);assertTrue(f.offset<=prev.offset&&f.alpha>=prev.alpha);prev=f}
        assertFalse(prev.running);assertEquals(0.0,prev.offset,1e-8);assertEquals(1.0,prev.alpha,1e-8)
        assertTrue("feedback must show early after the hold",RingMotion.entering(40).alpha>.45)
        assertEquals(1.0,RingMotion.entering(140).alpha,1e-9)
        assertTrue(RingMotion.entering(140).running)
        assertFalse(RingMotion.entering(0,false).running)
        assertEquals(1.0,RingMotion.entering(0,false).alpha,0.0)
        val close=RingMotion.exiting(0);assertEquals(1.0,close.alpha,0.0)
        assertFalse(RingMotion.exiting(140).running);assertEquals(0.0,RingMotion.exiting(140).alpha,0.0)
        assertFalse(RingMotion.exiting(0,false).running)
    }
    @Test fun reducedMotionSettlesSelectionWithoutLaunch(){
        val e=WheelEngine().apply{open(finger,20);begin(finger,0)}
        e.move(Point(finger.x-27.0,finger.y),100)
        e.release(105);e.settleImmediately()
        assertEquals(GestureMode.READY,e.mode);assertEquals(e.selected.toDouble(),e.position,0.0)
        assertTrue(e.isOpen)
    }
}
