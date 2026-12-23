package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Deterministic, synthetic touch paths; deliberately not claimed as recorded user traces. */
class GestureIntentReplayTest {
    private val origin=Point(205.5,600.0)
    private val config=WheelConfig()
    private fun engine(n:Int=120)=WheelEngine(config).apply { open(origin,n) }
    private fun point(x:Double,y:Double)=Point(origin.x+x,origin.y+y)

    private fun trace(e:WheelEngine,duration:Long,interval:Long,start:Long=0,path:(Double)->Point):List<Outcome>{
        val actions=mutableListOf<Outcome>()
        var t=interval
        while(t<duration){
            val a=e.move(path(t.toDouble()/duration),start+t)
            if(a!=Outcome.None)actions+=a
            t+=interval
        }
        val end=e.move(path(1.0),start+duration)
        if(end!=Outcome.None)actions+=end
        return actions
    }
    private fun settle(e:WheelEngine,dt:Double=.016){
        repeat(300){e.tick(dt)}
        assertEquals(GestureMode.READY,e.mode)
        assertEquals(e.selected.toDouble(),e.position,.001)
    }

    @Test fun boundedJitterNeverLeavesNetSlop(){
        val e=engine();e.begin(origin,0)
        for(i in 1..300)assertEquals(Outcome.None,e.move(point(2.7*sin(i*.7),2.2*cos(i*.91)),4L*i))
        assertEquals(0,e.selected);assertEquals(0.0,e.position,1e-9)
    }
    @Test fun noisyHorizontalMicroIsSamplingRateStable(){
        val values=listOf(17L,8L,4L).map{ h ->
            val e=engine();e.begin(origin,0)
            val actions=trace(e,380,h){t->point(-97*t,3*sin(9*PI*t)+2*t)}
            assertTrue(actions.isEmpty());assertTrue("adaptive medium-speed motion",e.selected in 6..13)
            e.position
        }
        assertTrue(values.max()-values.min()<.25)
    }
    @Test fun deliberateNoisyUpAndDownRecognizedAcrossSpeedsAndSampleRates(){
        for(interval in listOf(17L,8L,4L))for(duration in listOf(95L,260L,650L))for(direction in listOf(-1.0,1.0)){
            val e=engine();e.begin(origin,0)
            val actions=trace(e,duration,interval){t->point(5*t+1.8*sin(t*8*PI),direction*(70*t+1.1*sin(t*6*PI)))}
            assertEquals("interval=$interval duration=$duration direction=$direction",
                listOf(if(direction<0)Outcome.Launch(0) else Outcome.Close),actions)
            assertEquals(Outcome.None,e.move(point(0.0,100.0),duration+20))
        }
    }
    @Test fun diagonalAndCurvedSwipesDoNotConfirm(){
        for(interval in listOf(17L,8L,4L)){
            val e=engine();e.begin(origin,0)
            assertTrue(trace(e,300,interval){t->point(-48*t,66*t)}.isEmpty())
            e.cancel();settle(e)
            val f=engine();f.begin(point(66.0,0.0),0)
            assertTrue(trace(f,900,interval){t->
                val a=-2*PI*t;val r=66+1.7*sin(7*a)
                point(r*cos(a),r*sin(a))
            }.isEmpty())
            assertTrue(f.selected>0)
        }
    }
    @Test fun rotateNearVerticalTangentsWithoutLaunchingThenRedirect(){
        val e=engine(200);e.begin(point(70.0,0.0),0)
        assertTrue(trace(e,800,8){t->val a=-2*PI*t;point(70*cos(a),70*sin(a))}.isEmpty())
        val before=e.selected
        // From the current point at the side of the circle, a straight upward
        // stroke with a radial departure must be allowed to become confirmation.
        val results=trace(e,500,8,800){t->point(70+1.0*sin(8*PI*t),-105*t)}
        assertTrue("before=$before actions=$results",results.singleOrNull() is Outcome.Launch)
        val target=(results.single() as Outcome.Launch).index
        assertTrue("target=$target before=$before",abs(target-before)<=1)
    }
    @Test fun briefVerticalHesitationCanRedirectToHorizontal(){
        val e=engine();e.begin(origin,0)
        assertTrue(trace(e,150,8){t->point(-58*t,1.0*sin(PI*t))}.isEmpty())
        val before=e.selected
        assertTrue(trace(e,150,8,150){t->point(-58+1.2*sin(5*PI*t),-20*t)}.isEmpty())
        assertTrue(trace(e,220,8,300){t->point(-58-53*t,-20.0+1.7*sin(4*PI*t))}.isEmpty())
        assertTrue(e.selected>before)
        e.release(530);settle(e);assertTrue(e.isOpen)
    }
    @Test fun microThenNoisyConfirmUsesTheDeliberateSelection(){
        for(interval in listOf(17L,8L,4L)){
            val e=engine();e.begin(origin,0)
            assertTrue(trace(e,280,interval){t->point(-70*t,1.0*sin(PI*t))}.isEmpty())
            val before=e.selected
            val a=trace(e,350,interval,280){t->point(-70+1.1*sin(t*6*PI),-86*t)}
            assertEquals("interval=$interval selected=$before",listOf(Outcome.Launch(before)),a)
        }
    }
    @Test fun releaseCannotLaunchAndDirectRingPreservesMomentum(){
        val t=RingTrack.layout(411.0,846.0,origin,config)
        val selections=listOf(17L,8L,4L).map{ interval->
            val e=engine();e.begin(t.apex,0,fromArc=true,track=t)
            assertTrue(trace(e,140,interval){f->t.slot(-2.0*f).center}.isEmpty())
            assertTrue("faster drag should gain",e.position>2.0 && e.position<=6.7)
            val before=e.selected
            e.release(145);assertTrue(e.isOpen);settle(e)
            assertTrue(e.selected>before)
            e.selected
        }
        assertTrue(selections.max()-selections.min()<=1)
    }
    @Test fun regrabDuringSpringPreservesVisiblePosition(){
        val e=engine();e.begin(origin,0)
        trace(e,140,8){t->point(-60*t,0.0)}
        e.release(145);e.tick(.031)
        val before=e.position
        e.begin(origin,180)
        assertEquals(before,e.position,1e-9)
        assertTrue(trace(e,120,8,180){t->point(28*t,0.0)}.isEmpty())
        assertTrue(e.position<before)
    }
    @Test fun springContinuousAndFrameRateIndependent(){
        val initial=CriticalMotion.State(.35,4.0)
        val target=2.0; val omega=22.0
        fun simulate(steps:Int):CriticalMotion.State{
            var a=initial
            repeat(steps){ a=CriticalMotion.step(a.position,a.velocity,target,omega,.20/steps) }
            return a
        }
        val a=simulate(12);val b=simulate(24);val c=simulate(48)
        assertEquals(a.position,b.position,1e-9);assertEquals(a.velocity,c.velocity,1e-9)
        val atStart=CriticalMotion.step(initial.position,initial.velocity,target,omega,0.0)
        assertEquals(initial.position,atStart.position,1e-10);assertEquals(initial.velocity,atStart.velocity,1e-10)
        val entry=RingMotion.entering(55)
        val redirect=RingMotion.redirected(0,entry.offset,entry.velocity)
        assertEquals(entry.offset,redirect.offset,1e-9);assertEquals(entry.velocity,redirect.velocity,1e-9)
        val exit=RingMotion.exiting(0,true,entry.offset,entry.velocity)
        assertEquals(entry.offset,exit.offset,1e-9);assertEquals(entry.velocity,exit.velocity,1e-9)
    }
}
