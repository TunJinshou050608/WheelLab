package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** Mirrored, reachable eccentric loops; the common tangent is ambiguous until
 * the user actually continues the curve or departs from it. */
class OneHandTransitionTest {
    private val o=Point(205.5,600.0)
    private val config=WheelConfig()
    private fun positioned():WheelEngine{
        val e=WheelEngine(config).apply{open(o,168)}
        // Begin at mid-list so neither rotation direction is concealed by a bound.
        repeat(10){j->
            val t=j*1500L;e.begin(o,t)
            for(i in 1..20)e.move(Point(o.x-i*5,o.y),t+i*60)
            e.release(t+1400);repeat(250){e.tick(.016)}
        }
        return e
    }
    private fun loop(e:WheelEngine,mirror:Int,rate:Long):Pair<Point,Int>{
        val cx=o.x+mirror*8;val cy=o.y+6
        fun p(f:Double)=Point(cx+mirror*29*cos(-2*PI*f),cy+36*sin(-2*PI*f))
        val start=p(0.0)
        assertTrue(hypot(start.x-o.x,start.y-o.y)<=FingerprintAnchor.HIT_RADIUS_DP)
        e.begin(start,4000)
        var t=rate
        while(t<=960){
            assertEquals(Outcome.None,e.move(p(t/960.0),4000+t));t+=rate
        }
        assertEquals(Outcome.None,e.move(p(1.0),4960))
        return start to e.selected
    }
    @Test fun mirroredLoopTangentsDoNotLaunchButClearDepartureConfirms(){
        for(mirror in listOf(-1,1))for(rate in listOf(8L,16L)){
            val curve=positioned();val (start,selected)=loop(curve,mirror,rate)
            val cx=o.x+mirror*8;val cy=o.y+6
            for(i in 1..80){
                val a=-i*.04
                assertEquals("mirror=$mirror curve sample=$i",Outcome.None,
                    curve.move(Point(cx+mirror*29*cos(a),cy+36*sin(a)),4960+i*rate))
            }
            assertTrue(curve.isOpen)
            val confirm=positioned();val (_,before)=loop(confirm,mirror,rate)
            assertEquals(selected,before)
            var elapsed=rate
            var previewIndex:Int?=null
            var launch:Int?=null
            while(elapsed<=500){
                val f=elapsed/500.0
                val p=Point(start.x+1.0*sin(6*PI*f),start.y-105*f)
                when(val a=confirm.move(p,4960+elapsed)){
                    is Outcome.Launch->{assertNull(launch);launch=a.index}
                    Outcome.Close->fail("unexpected close")
                    Outcome.None->if(confirm.intentProgress>.85)previewIndex=confirm.selected
                }
                elapsed+=rate
            }
            assertNotNull("mirror=$mirror rate=$rate deliberate departure did not confirm",launch)
            assertTrue("mirror=$mirror rate=$rate before=$before launch=$launch",abs(launch!!-before)<=1)
            assertEquals("preview must agree with actual target",launch,previewIndex)
            assertEquals(Outcome.None,confirm.move(Point(start.x,start.y-120),5600))
        }
    }
    @Test fun rapidDirectRegrabCancelsOldFlingAndRetainsDetent(){
        val e=positioned()
        val t=RingTrack.layout(411.0,846.0,o,config)
        e.begin(t.apex,4000,true,t)
        for(i in 1..20)assertEquals(Outcome.None,e.move(t.slot(-2.0*i/20).center,4000+i*7L))
        e.release(4150);e.tick(.037)
        val visible=e.position
        e.begin(t.apex,4190,true,t)
        assertEquals(visible,e.position,1e-9)
        // Opposite slow re-grab must move the belt immediately in the new
        // direction, without inheriting the earlier fast flick.
        for(i in 1..20)assertEquals(Outcome.None,e.move(t.slot(i/20.0).center,4190+i*20L))
        assertEquals(visible-1.0,e.position,.02)
        e.cancel();repeat(180){e.tick(.016)}
        assertEquals(e.selected.toDouble(),e.position,1e-6)
        assertTrue(e.isOpen)
    }
}
