package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class MotionTransferTest {
    private val o=Point(205.5,600.0)
    private val track=RingTrack.layout(411.0,846.0,o,WheelConfig())
    private fun interior():WheelEngine{
        val e=WheelEngine().apply{open(o,300)}
        // Establish a known interior fixture independently of the gain/flight
        // profile; otherwise the faster new transport can hit a list boundary
        // during test setup and conceal clockwise/counterclockwise behavior.
        e.javaClass.getDeclaredMethod("setPosition",Double::class.javaPrimitiveType).apply{isAccessible=true}
            .invoke(e,110.0)
        return e
    }
    private fun controlled(zone:Int,duration:Long):Pair<Double,Double>{
        val e=interior()
        fun point(f:Double)=when(zone){
            0 -> Point(o.x-80*f,o.y)
            1 -> Point(o.x+28*(cos(-2*PI*f)-1),o.y+22*sin(-2*PI*f))
            else -> track.slot(-2*f).center
        }
        e.begin(point(0.0),0,zone==2,if(zone==2)track else null)
        var t=8L
        var prior=e.visualPosition
        while(t<duration){
            assertEquals(Outcome.None,e.move(point(t.toDouble()/duration),t))
            assertTrue("no reverse in smooth continuous stroke",e.visualPosition>=prior-.05)
            assertTrue("bounded visible transfer per 8ms",abs(e.visualPosition-prior)<=3.61)
            prior=e.visualPosition;t+=8
        }
        e.move(point(1.0),duration)
        val lift=e.visualPosition
        e.release(duration+5)
        for(i in 1..480)e.tick(.016)
        assertEquals(e.selected.toDouble(),e.position,.001)
        return (lift-110) to (e.visualPosition-lift)
    }
    @Test fun equalPhysicalDistanceRespondsToSpeedInEveryZone(){
        for(zone in 0..2){
            val slow=controlled(zone,1200).first
            val normal=controlled(zone,600).first
            val quick=controlled(zone,240).first
            val strong=controlled(zone,120).first
            assertTrue("zone=$zone slow=$slow normal=$normal quick=$quick strong=$strong",slow<=normal+.05 && quick>=normal*1.35 && strong>=quick-.10)
            assertTrue("zone=$zone strong acceleration",strong>=slow*1.7)
        }
    }
    @Test fun directRailNaturalDiagonalCannotBecomeVerticalCommand(){
        val e=interior()
        val start=track.slot(1.0).center
        e.begin(start,0,true,track)
        var prior=e.visualPosition
        for(i in 1..28){
            val q=track.slot(1.0-2.3*i/28).center
            val x=start.x-q.x
            // Intermittent downward tangent at the end of a diagonal flick.
            // Net direction is horizontal, not an intentional vertical command.
            val y=.55*x+3.0*sin(i*.43)
            assertEquals(Outcome.None,e.move(Point(q.x,q.y+y),i*7L))
            assertTrue("direct rail transport lost attested input",e.visualPosition>=prior)
            assertTrue(e.mode!=GestureMode.VERTICAL)
            prior=e.visualPosition
        }
        assertTrue(e.position>114.0)
    }
    @Test fun directionChangeResetsSpeedEvidenceButNotDisplacement(){
        val g=ScrollGain()
        var maxGain=0.0
        repeat(24){maxGain=g.thumb(-5.0,.008,.38)}
        assertTrue(maxGain>2.5)
        // No stale high gear from the opposite direction.
        val gear=g.thumb(.8,.008,.38)
        assertTrue(gear<maxGain*.72)
        val v=ReleaseVelocity()
        repeat(10){v.update(1.0,.010)}
        assertTrue(v.update(-.5,.010)<0)
    }
    @Test fun releaseClockHasLongGlideAndImmediateCatch(){
        val p=WheelKinetics.planRail(100.25,30.0,299.0,100,4.6,22.0)
        assertTrue(p.target-100.25 in 27.0..33.0)
        assertTrue(p.endTime!! in 2.7..3.4)
        val vigorous=WheelKinetics.planRail(100.25,85.0,299.0,100,4.6,22.0)
        assertTrue(vigorous.target-p.start>2.0*(p.target-p.start))
        assertTrue("stronger flick must not hit an arbitrary short coast cap",vigorous.endTime!!>2.3)
        var old=p.at(0.0)
        for(i in 1..400){
            val q=p.at(i*.010)
            assertTrue(q.position>=old.position-1e-8)
            assertTrue(q.velocity in -1e-8..old.velocity+1e-8)
            old=q
        }
        val e=interior()
        e.beginFreeThumb(Point(70.0,760.0),0)
        for(i in 1..16)e.move(Point(70.0-i*4,760.0),i*9L)
        e.release(149);e.tick(.12)
        val wait=e.visualPosition
        assertTrue(e.mode==GestureMode.INERTIA)
        e.beginFreeThumb(Point(360.0,760.0),270)
        assertEquals(wait,e.visualPosition,0.0)
        e.tick(.50);assertEquals(wait,e.visualPosition,0.0)
        for(i in 1..15)e.move(Point(360.0+i*2,760.0),270+i*24L)
        assertTrue(e.visualPosition<wait)
    }
}
