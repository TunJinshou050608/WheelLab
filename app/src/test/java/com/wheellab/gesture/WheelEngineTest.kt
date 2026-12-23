package com.wheellab.gesture
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class WheelEngineTest {
    private val origin=Point(250.0,700.0)
    private fun engine(c:WheelConfig=WheelConfig(),n:Int=60)=WheelEngine(c).apply{open(origin,n)}
    private fun pt(x:Double,y:Double)=Point(origin.x+x,origin.y+y)
    private fun polar(r:Double,t:Double)=pt(r*cos(t),r*sin(t))
    private fun move(e:WheelEngine,p:Point,t:Long)=e.move(p,t)

    @Test fun smallJitterDoesNotSwitch(){
        val e=engine();e.begin(origin,0)
        repeat(15){i->assertEquals(Outcome.None,move(e,pt(if(i%2==0)2.0 else -2.0,0.0),i*10L+10))}
        assertEquals(0,e.selected)
    }
    @Test fun microLeftAdvancesAndReverseReturns(){
        val e=engine();e.begin(origin,0)
        for(i in 1..20)move(e,pt(-i*5.0,0.0),i*60L)
        assertTrue(e.selected in 5..6)
        for(i in 1..20)move(e,pt(-100.0+i*5.0,0.0),1200+i*60L)
        assertEquals(0,e.selected)
    }
    @Test fun firstItemUpwardsLaunchesOnce(){
        val e=engine();e.begin(origin,0)
        var launches=mutableListOf<Outcome>()
        for(i in 1..20){val v=move(e,pt(0.0,-i*4.0),i*10L);if(v!=Outcome.None)launches.add(v)}
        assertEquals(listOf(Outcome.Launch(0)),launches)
        e.release(210);assertEquals(Outcome.None,move(e,pt(0.0,-100.0),220))
    }
    @Test fun reverseDirectionDownLaunchesUpCloses(){
        val e=engine(WheelConfig(reverse=true));e.begin(origin,0)
        var action:Outcome=Outcome.None
        for(i in 1..20){val v=move(e,pt(0.0,i*4.0),i*10L);if(v!=Outcome.None)action=v}
        assertEquals(Outcome.Launch(0),action)
        val f=engine(WheelConfig(reverse=true));f.begin(origin,0)
        for(i in 1..20){val v=move(f,pt(0.0,-i*4.0),i*10L);if(v!=Outcome.None)action=v}
        assertEquals(Outcome.Close,action)
    }
    @Test fun circularMotionWrapsAndReversesWithoutLaunch(){
        val e=engine();val r=55.0;val start=-2.96;e.begin(polar(r,start),0)
        for(i in 1..90){assertEquals(Outcome.None,move(e,polar(r,start-i*.045),i*16L))}
        val prior=e.selected
        assertTrue("rotation result $prior",prior>=10)
        for(i in 1..50){assertEquals(Outcome.None,move(e,polar(r,start-90*.045+i*.045),1440+i*16L))}
        assertTrue(e.selected<prior)
    }
    @Test fun fullCircleVerticalTangentsDoNotConfirm(){
        val e=engine();val r=90.0;e.begin(polar(r,0.0),0)
        for(i in 1..240){assertEquals("index $i",Outcome.None,move(e,polar(r,-i*Math.PI/60),i*12L))}
        assertTrue(e.selected>0)
    }
    @Test fun deliberateUpFromSelectedRadialDepartureLocksSelection(){
        val e=engine();e.begin(origin,0)
        for(i in 1..14)move(e,pt(-i*5.0,0.0),i*60L)
        val before=e.selected
        var action:Outcome=Outcome.None
        for(i in 1..24){val v=move(e,pt(-70.0,-i*4.0),140+i*10L);if(v!=Outcome.None)action=v}
        assertEquals(Outcome.Launch(before),action)
    }
    @Test fun releaseAndCancelNeverLaunchAndKeepOpen(){
        val e=engine();e.begin(origin,0);move(e,pt(-60.0,0.0),50)
        val selected=e.selected;e.release(60)
        repeat(120){e.tick(.016)}
        assertTrue(e.isOpen);assertEquals(selected,e.selected)
        e.begin(pt(0.0,-116.0),500,true);move(e,pt(-20.0,-112.0),520);e.cancel()
        assertEquals(Outcome.None,move(e,pt(-20.0,-240.0),600))
        assertTrue(e.isOpen)
    }
    @Test fun arcRegrabSupportsInertiaAndSnap(){
        val e=engine();e.begin(pt(0.0,-116.0),100,true)
        for(i in 1..12)move(e,pt(-i*4.0,-116.0),100+i*10L)
        val selected=e.selected;e.release(225)
        assertTrue(e.mode==GestureMode.INERTIA||e.mode==GestureMode.SNAP)
        repeat(300){e.tick(.016)}
        assertTrue(e.selected>=selected);assertEquals(e.selected.toDouble(),e.position,.02)
        assertEquals(GestureMode.READY,e.mode)
    }
    @Test fun angleWrapBothDirectionsNoJump(){
        val e=engine(WheelConfig(acceleration=0.0))
        val degrees=listOf(179.0,-178.0,-170.0,-168.0)
        val increments=degrees.zipWithNext().sumOf{(a,b)->Math.toDegrees(wrapAngle(Math.toRadians(b-a)))}
        val reverse=degrees.reversed().zipWithNext().sumOf{(a,b)->Math.toDegrees(wrapAngle(Math.toRadians(b-a)))}
        assertEquals(13.0,increments,1e-8);assertEquals(-13.0,reverse,1e-8)
        // Pre-position away from the lower bound so both directions are observable.
        e.begin(origin,0)
        for(i in 1..40)move(e,pt(-i*5.0,0.0),i*60L)
        e.release(405); repeat(100){e.tick(.016)}
        val start=e.position
        e.begin(polar(70.0,Math.toRadians(degrees.first())),500)
        for(i in 1..3)assertEquals(Outcome.None,move(e,polar(70.0,Math.toRadians(degrees[i])),500+i*50L))
        assertTrue(kotlin.math.abs(e.position-start)<2.0)
        val forward=e.position
        for(i in 2 downTo 0)assertEquals(Outcome.None,move(e,polar(70.0,Math.toRadians(degrees[i])),700+(2-i)*50L))
        assertTrue(kotlin.math.abs(e.position-forward)<2.0)
        assertTrue(kotlin.math.abs(e.position-start)<0.5)
    }
    @Test fun microTransitionsToCircularWithoutJump(){
        val e=engine(WheelConfig(acceleration=0.0))
        e.begin(origin,0)
        for(i in 1..12)move(e,pt(-i*5.0,0.0),10L*i)
        val before=e.position
        for(i in 1..40){
            val previous=e.position
            assertEquals(Outcome.None,move(e,polar(60.0,Math.PI-i*.06),120L+i*12L))
            assertTrue(abs(e.position-previous)<1.0)
        }
        assertTrue(e.position>before)
        e.cancel();assertEquals(Outcome.None,move(e,pt(-60.0,-120.0),780))
        assertTrue(e.isOpen)
    }
    @Test fun multipleCircularTrajectoriesNoSpuriousLaunch(){
        val radii=listOf(32.0,55.0,90.0,116.0)
        for(r in radii)for(dir in listOf(-1.0,1.0))for(step in listOf(.035,.10,.17)){
            val e=engine(n=500); e.begin(polar(r,0.0),0)
            for(i in 1..(2*PI/step).toInt()){
                val a=dir*i*step
                val radius=r+2.0*sin(3*a)
                assertEquals("r=$r dir=$dir step=$step i=$i",Outcome.None,move(e,polar(radius,a),i*12L))
            }
        }
    }
    @Test fun fasterRotationAdvancesFurther(){
        fun run(dt:Long):Double{
            val e=engine(n=500);e.begin(polar(65.0,-PI/2),0)
            for(i in 1..40)assertEquals(Outcome.None,move(e,polar(65.0,-PI/2-i*.07),i*dt))
            return e.position
        }
        assertTrue(run(8)>run(50))
    }
    @Test fun deliberateUpFromOuterArc(){
        val e=engine();e.begin(pt(116.0,0.0),0,true)
        var action:Outcome=Outcome.None
        for(i in 1..25){val v=move(e,pt(116.0,-i*4.0),i*10L);if(v!=Outcome.None)action=v}
        assertEquals(Outcome.Launch(0),action)
    }
    @Test fun defaultDownClosesWithoutLaunch(){
        val e=engine();e.begin(origin,0)
        var action:Outcome=Outcome.None
        for(i in 1..20){val v=move(e,pt(0.0,i*5.0),i*10L);if(v!=Outcome.None)action=v}
        assertEquals(Outcome.Close,action)
    }
    @Test fun emptyListAndEndBoundsSafe(){
        val empty=engine(n=0);assertFalse(empty.isOpen);assertEquals(Outcome.None,move(empty,origin,10))
        val e=engine(n=2);e.begin(origin,0)
        for(i in 1..50)move(e,pt(-i*5.0,0.0),10L*i)
        assertEquals(1,e.selected)
    }
    @Test fun tapDoubleTapHoldAndInterruption(){
        val g=PressGate()
        g.down(origin,1000);assertFalse(g.hold(1100));assertFalse(g.up(1110))
        g.down(origin,1220);assertFalse(g.hold(1230));assertTrue(g.up(1260))
        g.down(origin,2000);assertTrue(g.hold(2260));assertFalse(g.up(2310))
        g.down(origin,3000);g.move(pt(40.0,0.0));assertFalse(g.hold(3300));assertFalse(g.up(3350))
        g.down(origin,4000);g.cancel();assertFalse(g.hold(4300));assertFalse(g.up(4350))
        // A prior quick tap must not prevent a new deliberate long press.
        g.down(origin,5000);assertFalse(g.up(5040))
        g.down(origin,5100);assertTrue(g.hold(5360));assertFalse(g.up(5400))
    }
}
