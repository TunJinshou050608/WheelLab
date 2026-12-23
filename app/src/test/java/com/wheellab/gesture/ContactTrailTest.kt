package com.wheellab.gesture

import org.junit.Assert.*
import org.junit.Test

class ContactTrailTest {
    @Test fun longGestureRetainsStartAndEndInsteadOfDroppingOldSamples(){
        val trail=ContactTrail()
        val start=Point(0.0,0.0);trail.begin(start)
        for(i in 1..1600)trail.add(Point(i.toDouble(),(i%7).toDouble()))
        assertEquals(start,trail.points.first())
        assertEquals(Point(1600.0,4.0),trail.points.last())
        assertTrue(trail.points.size>240)
    }
    @Test fun boundedCompactionPreservesEndpointsAndOrder(){
        val trail=ContactTrail(limit=64,spacing=.5)
        trail.begin(Point(0.0,0.0))
        for(i in 1..2000){trail.add(Point(i.toDouble(),0.0));assertTrue(trail.points.size<=64)}
        assertEquals(Point(0.0,0.0),trail.points.first())
        assertEquals(Point(2000.0,0.0),trail.points.last())
        assertTrue(trail.points.zipWithNext().all{(a,b)->a.x<b.x})
    }
    @Test fun stationarySamplesDoNotConsumeMemory(){
        val trail=ContactTrail();val p=Point(32.0,14.0);trail.begin(p)
        repeat(20000){assertEquals(ContactTrail.Change.NONE,trail.add(Point(p.x+.2,p.y-.2)))}
        assertEquals(listOf(p),trail.points)
        trail.begin(Point(2.0,3.0));assertEquals(listOf(Point(2.0,3.0)),trail.points)
    }
}
