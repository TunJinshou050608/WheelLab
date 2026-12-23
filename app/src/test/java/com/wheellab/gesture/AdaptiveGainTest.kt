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
        assertTrue("two slots with maximum 2.45x direct transport",veryFast<=4.90)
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
    @Test fun heldThumbTremorAfterRotationDoesNotCreepOrLaunch(){
        val e=WheelEngine().apply{open(o,168);begin(Point(o.x+33,o.y),0)}
        for(i in 1..240){
            val a=-i*2*Math.PI/240
            assertEquals(Outcome.None,e.move(Point(o.x+33*cos(a),o.y+33*sin(a)),i*8L))
        }
        val selected=e.selected
        for(i in 1..300){
            val p=Point(o.x+33+1.6*sin(i*.73),o.y+1.6*cos(i*.61))
            assertEquals(Outcome.None,e.move(p,1920+i*8L))
        }
        assertTrue("stationary thumb moved detents: $selected -> "+e.selected,abs(e.selected-selected)<=1)
    }

}
