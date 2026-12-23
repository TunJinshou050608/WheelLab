package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class WheelKineticsTest {
    @Test fun projectedDetentFlightIsContinuousAndFinite(){
        for(v in listOf(-50.0,-24.0,-8.0,8.0,24.0,50.0)){
            val p=WheelKinetics.plan(42.23,v,120.0,42,4.6,22.0,true)
            val first=p.at(0.0)
            assertEquals(42.23,first.position,1e-9);assertEquals(v,first.velocity,1e-9)
            assertEquals(round(42.23+v/max(4.6,abs(v)/14)),p.target,0.0)
            val c=p.captureTime
            assertNotNull("finite detent capture for v=$v",c)
            val eps=1e-5;val mid=c!!
            val l=p.at(mid-eps);val r=p.at(mid+eps);val m=p.at(mid)
            assertEquals(m.velocity,(r.position-l.position)/(2*eps),1e-4)
            assertEquals((m.velocity-l.velocity)/eps,(r.velocity-m.velocity)/eps,.02)
            var old=abs(v)
            for(i in 1..2400){
                val s=p.at(i/1000.0)
                assertTrue("no direction reversal $v",s.velocity*v>=-1e-8)
                assertTrue("no abrupt acceleration at $v, $i",abs(s.velocity)<=old+.0001)
                old=abs(s.velocity)
            }
            assertTrue(p.settled(p.endTime!!));assertEquals(p.target,p.at(p.endTime!!).position,0.0)
            assertTrue("no long imperceptible tail",p.endTime!!<1.35)
        }
    }

    @Test fun boundaryImpactPreservesMomentumAndAccelerationThenReturns(){
        val v=32.0;val start=117.8;val boundary=120.0;val f=4.6
        val p=WheelKinetics.plan(start,v,boundary,118,f,22.0,true)
        assertEquals(boundary,p.target,0.0)
        val impact=-ln(1-(boundary-start)*f/v)/f
        val eps=1e-5;val m=p.at(impact);val l=p.at(impact-eps);val r=p.at(impact+eps)
        assertEquals(boundary,m.position,1e-9)
        assertEquals(v*exp(-f*impact),m.velocity,1e-8)
        assertEquals(m.velocity,(r.position-l.position)/(2*eps),.001)
        assertEquals((m.velocity-l.velocity)/eps,(r.velocity-m.velocity)/eps,.2)
        var peak=0.0
        for(i in 1..1500){
            val t=impact+i/1000.0
            val raw=p.at(t).position
            val shown=WheelKinetics.visible(raw,boundary)
            assertTrue("edge remains compressed, never changes selection",raw>=boundary-1e-8)
            assertTrue(shown<=boundary+WheelKinetics.EDGE_LIMIT)
            peak=max(peak,shown-boundary)
        }
        assertTrue(peak>.08);assertTrue(p.settled(impact+1.0))
    }

    @Test fun fingerEdgeResistanceIsContinuousBoundedAndReversible(){
        var p=0.0
        for(i in 1..2000){
            val old=p;p=WheelKinetics.drag(p,-.05,100.0)
            assertTrue(p<=old+1e-9)
            assertTrue(p>=-WheelKinetics.EDGE_LIMIT)
        }
        assertTrue(p<-.15)
        val dx=.12
        val next=WheelKinetics.drag(p,dx,100.0)
        assertEquals(p+dx,next,1e-9)
        assertEquals(1.0,WheelKinetics.drag(0.0,1.0,100.0),1e-9)
        val e=WheelEngine().apply{open(Point(200.0,600.0),30);begin(Point(200.0,600.0),0)}
        for(i in 1..20)e.move(Point(200.0+i*4,600.0),i*8L)
        assertEquals(0,e.selected);assertEquals(0.0,e.position,0.0)
        assertTrue(e.visualPosition<-.1)
        e.release(165);e.tick(.024)
        val visible=e.visualPosition
        e.begin(Point(200.0,600.0),200)
        assertEquals(visible,e.visualPosition,1e-10)
        for(i in 1..10)e.move(Point(200.0-i*4,600.0),200+i*10L)
        assertTrue(e.position>0.5)
    }

    @Test fun releaseFreshnessAndWeakPlacementKeepContinuousVelocity(){
        assertEquals(1.0,WheelKinetics.freshness(0),0.0)
        assertEquals(1.0,WheelKinetics.freshness(16),0.0)
        assertEquals(0.0,WheelKinetics.freshness(116),0.0)
        for(t in 0L..116)assertTrue(WheelKinetics.freshness(t)>=WheelKinetics.freshness(t+1))
        val p=WheelKinetics.plan(7.15,1.4,30.0,7,4.6,22.0,true)
        assertFalse(p.fling);assertEquals(1.4,p.at(0.0).velocity,1e-9)
        assertTrue(p.at(.01).position>7.15)
        assertTrue(p.settled(.9));assertEquals(7.0,p.target,0.0)
    }

    @Test fun engineFlightIndependentOfRefreshRateAndNoFinalJump(){
        fun engine():WheelEngine{
            val e=WheelEngine().apply{open(Point(200.0,600.0),100);begin(Point(200.0,600.0),0)}
            for(i in 1..32)e.move(Point(200.0-i*4,600.0),i*8L)
            e.release(260)
            return e
        }
        val engines=listOf(60,90,120,144).map{fps->
            val e=engine();repeat(fps/3){e.tick(1.0/fps)};e
        }
        assertTrue(engines.maxOf{it.visualPosition}-engines.minOf{it.visualPosition}<1e-7)
        val done=engines.map{e->repeat(400){e.tick(.01)};e.position}
        assertTrue(done.all{it==done.first()})
        val e=engine();var last=e.visualPosition
        repeat(300){
            e.tick(.008)
            if(e.mode==GestureMode.READY)assertTrue(abs(e.visualPosition-last)<.01)
            last=e.visualPosition
        }
    }

    @Test fun sameVisibleDetentFreshReleaseCoastsAndDeliberateStopDoesNot(){
        val o=Point(205.5,600.0);val track=RingTrack.layout(411.0,846.0,o,WheelConfig())
        for(zone in 0..2){
            fun path(f:Double)=when(zone){
                0->Point(o.x-115*f,o.y)
                1->Point(o.x+28*cos(2*PI*f),o.y-32*sin(2*PI*f))
                else->track.slot(-2.5*f).center
            }
            fun drive():WheelEngine{
                val e=WheelEngine().apply{open(o,200);begin(o,0)}
                for(i in 1..120)e.move(Point(o.x-i*5,o.y),i*12L)
                e.release(1600);repeat(180){e.tick(.016)}
                e.begin(path(0.0),2000,zone==2,if(zone==2)track else null)
                for(i in 1..32)assertEquals(Outcome.None,e.move(path(i/32.0),2000+i*8L))
                return e
            }
            val fresh=drive();val stopped=drive();val lift=fresh.visualPosition
            assertEquals(lift,stopped.visualPosition,1e-9)
            fresh.release(2262)
            repeat(12){stopped.move(path(1.0),2256+(it+1)*16L)}
            stopped.release(2450)
            fresh.tick(.005);stopped.tick(.005)
            val fastVelocity=(fresh.visualPosition-lift)/.005
            val stoppedVelocity=(stopped.visualPosition-lift)/.005
            assertTrue("zone=$zone visible release speed=$fastVelocity",fastVelocity>5)
            assertTrue("held finger must not fling",abs(stoppedVelocity)<2)
            repeat(240){fresh.tick(.01);stopped.tick(.01)}
            assertTrue("zone=$zone released movement",fresh.visualPosition-lift>1)
            assertTrue("zone=$zone stopped movement",abs(stopped.visualPosition-lift)<=.58)
            val regrab=drive();regrab.release(2262);regrab.tick(.075)
            val visible=regrab.visualPosition
            regrab.begin(o,2350)
            assertEquals(visible,regrab.visualPosition,1e-9)
            for(i in 1..12)regrab.move(Point(o.x+i*2, o.y),2350+i*12L)
            assertTrue(regrab.visualPosition<visible-.5)
        }
    }

    @Test fun revealInterruptionPreservesPoseAndNeverBrightensWhenClosing(){
        for(t in 0L..220 step 5){
            val f=RingMotion.entering(t)
            val exit=RingMotion.exiting(0,true,f.offset,f.velocity,f.alpha,f.alphaVelocity,f.acceleration)
            assertEquals(f.offset,exit.offset,1e-9);assertEquals(f.velocity,exit.velocity,1e-9)
            assertEquals(f.acceleration,exit.acceleration,1e-8);assertEquals(f.alpha,exit.alpha,1e-9)
            var alpha=f.alpha
            for(elapsed in 1L..RingMotion.EXIT_MS){
                val s=RingMotion.exiting(elapsed,true,f.offset,f.velocity,f.alpha,f.alphaVelocity,f.acceleration)
                assertTrue(s.alpha<=alpha+1e-8);alpha=s.alpha
                assertTrue("plausible whole-belt pose $s",s.offset in -.025.. .35)
            }
            if(f.offset>.018){
                val initial=RingMotion.redirected(0,f.offset,f.velocity,f.acceleration)
                assertEquals(f.offset,initial.offset,1e-9);assertEquals(f.velocity,initial.velocity,1e-9)
                assertEquals(f.acceleration,initial.acceleration,1e-8)
                for(elapsed in 1L..140){
                    val s=RingMotion.redirected(elapsed,f.offset,f.velocity,f.acceleration)
                    assertTrue("no redirect bounce $t $elapsed $s",s.offset in -.015..RingMotion.ENTER_OFFSET+.001)
                }
            }
        }
        assertEquals(1.0,RingMotion.labelOpacity(1.0),1e-9)
        assertEquals(RingMotion.labelOpacity(.499),RingMotion.labelOpacity(.501),1e-9)
        assertEquals(1.0,RingMotion.labelOpacity(.5,1.0),1e-9)
    }
}
