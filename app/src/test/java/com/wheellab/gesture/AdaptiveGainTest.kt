package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AdaptiveGainTest {
    private val o=Point(205.5,600.0)
    private val cfg=WheelConfig()
    private val track=RingTrack.layout(411.0,846.0,o,cfg)
    private fun simulate(duration:Long,interval:Long,release:Boolean):Double{
        val e=WheelEngine(cfg).apply{open(o,168);begin(track.apex,0,true,track)}
        var t=interval
        while(t<duration){
            assertEquals(Outcome.None,e.move(track.slot(-2.0*t/duration).center,t))
            t+=interval
        }
        assertEquals(Outcome.None,e.move(track.slot(-2.0).center,duration))
        val p=e.position
        if(!release)return p
        e.release(duration+10)
        repeat(180){e.tick(.016)}
        assertTrue(e.isOpen)
        return e.position
    }
    @Test fun fineDragIsOneToOneAndFasterFlickMovesFurther(){
        val slow=simulate(720,8,false);val fast=simulate(140,8,false);val veryFast=simulate(90,8,false)
        assertEquals(2.0,slow,.001)
        assertTrue(fast>slow*1.25)
        assertTrue(veryFast>fast)
        assertTrue(veryFast<=4.10)
        assertTrue(simulate(140,8,true)>fast)
    }
    @Test fun gainDoesNotDependOnTouchSamplingFrequency(){
        val samples=listOf(4L,8L,17L).map{simulate(140,it,false)}
        assertTrue(samples.max()-samples.min()<.17)
    }
    @Test fun gainChangesContinuouslyAndFallsAfterPause(){
        val g=ScrollGain()
        val inc=(1..120).map{i->g.direct(i*.075,.008)}
        assertTrue(inc.zipWithNext().all{(a,b)->b>=a && b-a<.07})
        assertTrue(inc.last()>1.7)
        g.reset();assertEquals(1.0,g.direct(1.0,.01),1e-9)
    }
}
