package com.wheellab.gesture

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class FeedbackRegressionTest {
    private val o=Point(205.5,600.0)
    private fun p(x:Double,y:Double)=Point(o.x+x,o.y+y)
    private fun positioned()=WheelEngine().apply {
        open(o,300);begin(o,0)
        for(i in 1..120)move(p(-i*5.0,0.0),i*12L)
        release(1600);repeat(180){tick(.016)}
    }
    @Test fun horizontalDragAfterOrbitAndReversals() {
        for(m in listOf(-1.0,1.0))for(dt in listOf(8L,16L)) {
            val e=positioned()
            fun loop(t:Double)=p(m*(15+27*cos(t)),4+32*sin(t))
            e.begin(loop(0.0),2000)
            for(i in 1..180)assertEquals(Outcome.None,e.move(loop(-i*2*PI/180),2000+i*dt))
            val start=loop(0.0)
            var time=2000+180*dt
            // Approximation of the video: from a narrow loop, immediately
            // drag far left and right along an almost horizontal thumb path.
            var x=start.x
            for(direction in listOf(-1.0,1.0,-1.0,1.0)){
                val before=e.position
                val deltas=mutableListOf<Double>()
                repeat(30){i->
                    val previous=e.position
                    x+=direction*3.0;time+=dt
                    assertEquals(Outcome.None,e.move(Point(x,start.y+1.7*sin((i+1)*PI/30)),time))
                    if(i>=12)deltas.add(e.position-previous)
                }
                assertTrue("direction=$direction m=$m delta="+(e.position-before),(e.position-before)*direction< -1.5)
                assertTrue("wrong direction after horizontal recognition: $deltas",deltas.all{it*direction<=.001})
            }
        }
    }
    @Test fun freshHorizontalDragFromBothSidesOfAnchor(){
        for(y0 in listOf(-25.0,25.0))for(direction in listOf(-1.0,1.0)){
            val e=positioned();val before=e.position
            e.begin(p(8.0,y0),2000)
            for(i in 1..28){
                val prev=e.position
                assertEquals(Outcome.None,e.move(p(8+direction*i*3,y0+2*sin(i*.24)),2000+i*12L))
                if(i>=9)assertTrue("off-center direction $direction y=$y0",(e.position-prev)*direction<=.001)
            }
            assertTrue((e.position-before)*direction< -3.0)
        }
    }
    @Test fun horizontalThenResumeCurvingWithoutAccidentalConfirmation(){
        for(m in listOf(-1.0,1.0)){
            val e=positioned()
            val start=p(m*32,0.0)
            e.begin(start,2000)
            var time=2000L
            repeat(160){i->
                time+=8;val a=-(i+1)*2*PI/160
                assertEquals(Outcome.None,e.move(p(m*(4+28*cos(a)),32*sin(a)),time))
            }
            var endpoint=start
            repeat(25){i->
                time+=8;endpoint=Point(start.x-(i+1)*3.0,start.y)
                assertEquals(Outcome.None,e.move(endpoint,time))
            }
            val prior=e.position
            repeat(160){i->
                time+=8;val a=-(i+1)*2*PI/160
                assertEquals(Outcome.None,e.move(Point(endpoint.x+m*28*(cos(a)-1),endpoint.y+32*sin(a)),time))
            }
            assertTrue("resumed curve must scroll: $m",abs(e.position-prior)>2.0)
        }
    }
    @Test fun pauseAfterHorizontalRecognizesBothRestartAndUp(){
        val e=positioned();val start=p(32.0,0.0)
        e.begin(start,2000);var time=2000L
        repeat(160){i->
            time+=8;val a=-(i+1)*2*PI/160
            assertEquals(Outcome.None,e.move(p(4+28*cos(a),32*sin(a)),time))
        }
        repeat(30){i->
            time+=8;assertEquals(Outcome.None,e.move(Point(start.x-(i+1)*3,start.y),time))
        }
        val stop=Point(start.x-90,start.y)
        val before=e.position;time+=150
        repeat(15){i->
            val prev=e.position;time+=12
            assertEquals(Outcome.None,e.move(Point(stop.x+(i+1)*3,stop.y),time))
            assertTrue("horizontal restart moved backwards",e.position<=prev+.001)
        }
        assertTrue(e.position<before)
        val chosen=e.selected;val end=Point(stop.x+45,stop.y)
        time+=150;var result:Outcome=Outcome.None
        for(i in 1..15){
            time+=12;result=e.move(Point(end.x,end.y-i*5),time)
            if(result!=Outcome.None)break
        }
        assertEquals(Outcome.Launch(chosen),result)
    }
    @Test fun bothThumbAndRailFlickCoastButPausedOrHeldRemainPrecise(){
        for(zone in 0..2)for(dt in listOf(8L,16L)) {
            val e=positioned()
            val track=RingTrack.layout(411.0,846.0,o,WheelConfig())
            fun path(f:Double)=when(zone){
                0->p(-115*f,0.0)
                1->p(28*cos(2*PI*f),32*sin(-2*PI*f))
                else->track.slot(-2.5*f).center
            }
            e.begin(path(0.0),2000,zone==2,if(zone==2)track else null)
            var t=dt
            while(t<256){assertEquals(Outcome.None,e.move(path(t/256.0),2000+t));t+=dt}
            assertEquals(Outcome.None,e.move(path(1.0),2256))
            val before=e.position
            e.release(2262)
            val mode=e.mode
            e.tick(.033);val first=e.position
            e.tick(.10);val second=e.position
            repeat(300){e.tick(.016)}
            assertEquals("zone=$zone dt=$dt",GestureMode.INERTIA,mode)
            assertTrue("zone=$zone before=$before first=$first second=$second",first>before&&second>first)
            assertTrue("zone=$zone distance="+(e.position-before),e.position-before>1.0)
            assertEquals(e.selected.toDouble(),e.position,.001)
        }
    }
    @Test fun stoppedThumbDoesNotFling(){
        val e=positioned();e.begin(o,2000)
        for(i in 1..15)e.move(p(-i*6.0,0.0),2000+i*8L)
        val selected=e.selected
        // A stationary hold must not cause continued scroll.
        repeat(12){i->e.move(p(-90.0,0.0),2120+16L*(i+1))}
        e.release(2350);repeat(180){e.tick(.016)}
        assertEquals(selected,e.selected)
    }
}
