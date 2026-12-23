package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test

class PauseDeliveryTest {
    private val o=Point(200.0,600.0)

    @Test fun stationarySamplesAndNoEventsHaveSamePauseSemantics(){
        fun replay(stationary:Boolean):Pair<List<Outcome>,Double>{
            val engine=WheelEngine().apply{open(o,30);begin(o,0)}
            val actions=mutableListOf<Outcome>()
            fun sample(x:Double,y:Double,t:Long){
                val result=engine.move(Point(o.x+x,o.y+y),t)
                if(result!=Outcome.None)actions+=result
            }
            val selected=engine.selected
            for(i in 1..6)sample(0.0,-i*4.0,i*10L)
            assertTrue(engine.intentProgress>0)
            if(stationary)for(i in 1..12)sample(0.0,-24.0,60+i*10L)
            // Neither a first half-stroke nor another after a long pause should confirm.
            for(i in 1..7)sample(0.0,-24.0-i*4.0,180+i*10L)
            assertTrue(actions.isEmpty())
            assertEquals(selected,engine.selected)
            return actions to engine.intentProgress
        }
        assertEquals(replay(false),replay(true))
    }

    @Test fun stationarySamplesDoNotKeepOldFlingAlive(){
        val cfg=WheelConfig()
        val track=RingTrack.layout(411.0,846.0,o,cfg)
        fun replay(stationary:Boolean):Pair<Int,Double>{
            val engine=WheelEngine(cfg).apply{open(o,50);begin(track.apex,0,true,track)}
            for(i in 1..20)engine.move(track.slot(-i/10.0).center,i*5L)
            val selectedAtRest=engine.selected
            val atRest=track.slot(-2.0).center
            if(stationary)for(i in 1..15)engine.move(atRest,100+i*10L)
            engine.release(255)
            repeat(160){engine.tick(.016)}
            assertEquals(selectedAtRest,engine.selected)
            return engine.selected to engine.position
        }
        val settled=replay(false);assertEquals(settled.first.toDouble(),settled.second,0.001);assertTrue(settled.first in 2..7)
        assertEquals(replay(false),replay(true))
    }
}
