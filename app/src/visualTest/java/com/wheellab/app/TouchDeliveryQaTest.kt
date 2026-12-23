package com.wheellab.app

import android.app.Activity
import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.wheellab.gesture.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

/** Exercise the real MotionEvent adapter with fake app destinations, not a mock recognizer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="w411dp-h923dp-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TouchDeliveryQaTest {
    private fun advance(ms:Long)=Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS)
    private fun <T> field(obj:Any,name:String):T {
        val f=obj.javaClass.getDeclaredField(name).apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") return f.get(obj) as T
    }

    private inner class Rig(traceEnabled:Boolean=false) {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val activity=controller.get()
        val launches=mutableListOf<String>()
        var searches=0
        val entries=(0..19).map { i->
            val id="qa.app$i"
            WheelItem(AppEntry(id,"App $i",searchKeys("App $i","app$i"),ComponentName(id,"$id.Main"),null))
        }
        val view=WheelView(activity,WheelConfig(haptics=false,trace=traceEnabled),.5f,.76f,
            {entries},{searches++},{ item->launches+=item.app.id;true},{},{_,_->})
        val density=view.resources.displayMetrics.density
        val x get()=view.width*.5f
        val y get()=view.height*.76f
        val engine=field<WheelEngine>(view,"engine")
        var down=0L
        init {
            activity.setContentView(view)
            view.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200,View.MeasureSpec.EXACTLY))
            view.layout(0,0,1080,2200)
        }
        fun send(action:Int,px:Float=x,py:Float=y){
            if(action==MotionEvent.ACTION_DOWN)down=SystemClock.uptimeMillis()
            val e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,px,py,0)
            assertTrue(view.dispatchTouchEvent(e));e.recycle()
        }
        fun tap(){send(MotionEvent.ACTION_DOWN);advance(40);send(MotionEvent.ACTION_UP)}
        fun hold(){send(MotionEvent.ACTION_DOWN);advance(280);assertTrue(view.isExpanded())}
        fun open(){hold();send(MotionEvent.ACTION_UP);advance(400)}
        fun points(points:List<Pair<Float,Float>>,batched:Boolean,step:Long=8){
            if(!batched)points.forEach{(dx,dy)->advance(step);send(MotionEvent.ACTION_MOVE,x+dx*density,y+dy*density)}
            else for(group in points.chunked(5)){
                var event:MotionEvent?=null
                for((dx,dy) in group){
                    advance(step)
                    val time=SystemClock.uptimeMillis()
                    if(event==null)event=MotionEvent.obtain(down,time,MotionEvent.ACTION_MOVE,x+dx*density,y+dy*density,0)
                    else event.addBatch(time,x+dx*density,y+dy*density,1f,1f,0)
                }
                assertTrue(view.dispatchTouchEvent(event!!));event.recycle()
            }
        }
        fun secondPointer(action:Int=MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),primaryX:Float=x,primaryY:Float=y){
            val props=Array(2){i->MotionEvent.PointerProperties().apply{id=i;toolType=MotionEvent.TOOL_TYPE_FINGER}}
            val coords=Array(2){i->MotionEvent.PointerCoords().apply{x=primaryX+i*10;y=primaryY;pressure=1f;size=1f}}
            val e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),
                action,
                2,props,coords,0,0,1f,1f,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0)
            assertTrue(view.dispatchTouchEvent(e));e.recycle()
        }
        fun finish(){controller.pause().stop().destroy()}
    }

    @Test fun identicalTurnPauseConfirmWithIndividualAndBatchedEvents(){
        fun run(batched:Boolean,stationary:Boolean):String{
            val r=Rig()
            try {
                r.open();r.send(MotionEvent.ACTION_DOWN)
                r.points((1..14).map{(-it*5f) to 0f},batched)
                val selected=r.engine.selected
                assertTrue(selected>0)
                if(stationary)r.points(List(15){-70f to 0f},batched) else advance(120)
                r.points((1..20).map{(-70f+(if(it%2==0).4f else -.4f)) to (-it*4f)},batched)
                // A complete or stale terminal event can never repeat the launch.
                r.send(MotionEvent.ACTION_UP,r.x-70*r.density,r.y-80*r.density)
                assertEquals(listOf(r.entries[selected].app.id),r.launches)
                assertFalse(r.view.isExpanded())
                return r.launches.single()
            }finally{r.finish()}
        }
        val first=run(false,false)
        assertEquals(first,run(true,false))
        assertEquals(first,run(false,true))
        assertEquals(first,run(true,true))
    }

    @Test fun cancelAndSecondPointerCannotConfirm(){
        for(multitouch in listOf(false,true)){
            val r=Rig()
            try{
                r.open();r.send(MotionEvent.ACTION_DOWN)
                r.points((1..10).map{0f to (-it*3f)},true)
                assertTrue(r.engine.intentProgress>.2)
                if(multitouch)r.secondPointer() else r.send(MotionEvent.ACTION_CANCEL)
                r.points((11..24).map{0f to (-it*3f)},true)
                r.send(MotionEvent.ACTION_UP,r.x,r.y-80*r.density)
                advance(500)
                assertTrue(r.launches.isEmpty());assertTrue(r.view.isExpanded())
                assertEquals(0.0,r.engine.intentProgress,0.0)
            }finally{r.finish()}
        }
    }

    @Test fun longBatchedTraceRetainsWholeContactAndContinuesScrolling(){
        val r=Rig(traceEnabled=true)
        try{
            r.open();r.send(MotionEvent.ACTION_DOWN)
            val path=(1..960).map { i->
                val a=-(i*2*Math.PI/160)
                (30*(kotlin.math.cos(a)-1)).toFloat() to (30*kotlin.math.sin(a)).toFloat()
            }
            r.points(path,true)
            val trace=field<ContactTrail>(r.view,"trace")
            assertTrue("must not discard earlier touch samples",trace.points.size>240)
            assertEquals(r.x/r.density.toDouble(),trace.points.first().x,1e-5)
            assertEquals(r.y/r.density.toDouble(),trace.points.first().y,1e-5)
            assertEquals(0,field<Int>(r.view,"activePointer"))
            assertTrue(r.engine.selected>0);assertTrue(r.view.isExpanded())
            assertTrue(r.launches.isEmpty())
            r.send(MotionEvent.ACTION_CANCEL)
            assertEquals("system cancellation marked distinctly","系统取消",field<String>(r.view,"traceStatus"))
            assertTrue("cancel must retain historical diagnostic trail",trace.points.size>240)
            assertEquals(-1,field<Int>(r.view,"activePointer"))
            r.points(listOf(0f to -90f),false)
            assertTrue(r.launches.isEmpty())
        }finally{r.finish()}
    }

    @Test fun secondaryContactDoesNotStealOriginalPointer(){
        val r=Rig(traceEnabled=true)
        try{
            r.open();r.send(MotionEvent.ACTION_DOWN)
            r.points((1..14).map{(-it*4f) to 0f},true)
            val px=r.x-56*r.density;val py=r.y
            val prior=r.engine.position
            r.secondPointer(primaryX=px,primaryY=py)
            val trace=field<ContactTrail>(r.view,"trace")
            assertTrue(trace.points.size>1)
            assertEquals(0,field<Int>(r.view,"activePointer"))
            assertTrue(field<Boolean>(r.view,"primarySuspended"))
            // Primary movement during ambiguous contacts cannot launch.
            r.secondPointer(action=MotionEvent.ACTION_MOVE,primaryX=px,primaryY=py-80*r.density)
            assertTrue(r.launches.isEmpty())
            assertEquals(prior,r.engine.position,1e-9)
            // Secondary leaves; the *original* pointer resumes at the latest position.
            r.secondPointer(action=MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),primaryX=px,primaryY=py-80*r.density)
            assertFalse(field<Boolean>(r.view,"primarySuspended"))
            val resumed=r.engine.position
            for(i in 1..12){advance(10);r.send(MotionEvent.ACTION_MOVE,px-i*4*r.density,py-80*r.density)}
            assertTrue(r.engine.position>resumed)
            assertTrue(r.view.isExpanded());assertTrue(r.launches.isEmpty())
            assertTrue(trace.points.size>15)
            val selected=r.engine.selected;advance(150)
            for(i in 1..18){
                advance(10);r.send(MotionEvent.ACTION_MOVE,px-48*r.density,py-(80+i*4)*r.density)
                if(r.launches.isNotEmpty())break
            }
            assertEquals(listOf(r.entries[selected].app.id),r.launches)
        }finally{r.finish()}
    }

    @Test fun primaryLiftDoesNotTransferControlToSecondary(){
        val r=Rig(traceEnabled=true)
        try{
            r.open();r.send(MotionEvent.ACTION_DOWN)
            r.points((1..12).map{(-it*4f) to 0f},false)
            r.secondPointer(primaryX=r.x-48*r.density)
            r.secondPointer(action=MotionEvent.ACTION_POINTER_UP,primaryX=r.x-48*r.density)
            assertEquals(-1,field<Int>(r.view,"activePointer"))
            assertEquals("主触点离开",field<String>(r.view,"traceStatus"))
            r.points((1..20).map{0f to (-it*4f)},false)
            r.send(MotionEvent.ACTION_UP)
            assertTrue(r.launches.isEmpty());assertTrue(r.view.isExpanded())
        }finally{r.finish()}
    }

    @Test fun tapThenHoldAndTerminalTapDisplacement(){
        val r=Rig()
        try {
            r.tap();advance(80)
            r.hold();r.send(MotionEvent.ACTION_UP);advance(400)
            assertEquals(0,r.searches)
            r.view.closeWheel()
            r.tap();advance(80);r.send(MotionEvent.ACTION_DOWN);advance(50)
            r.send(MotionEvent.ACTION_UP,r.x+22*r.density,r.y)
            assertEquals("a displaced terminal position is not a second tap",0,r.searches)
            assertFalse(r.view.isExpanded())
            advance(350)
            r.tap();advance(80);r.tap()
            assertEquals(1,r.searches)
        }finally{r.finish()}
    }

    @Test fun backgroundContactDoesNotFreezeInertia(){
        val r=Rig()
        try {
            r.open()
            val track=r.view.javaClass.getDeclaredMethod("ringTrack").apply{isAccessible=true}
                .invoke(r.view) as RingTrack
            r.send(MotionEvent.ACTION_DOWN,(track.apex.x*r.density).toFloat(),(track.apex.y*r.density).toFloat())
            for(i in 1..20){
                advance(5)
                val p=track.slot(-i/10.0).center
                r.send(MotionEvent.ACTION_MOVE,(p.x*r.density).toFloat(),(p.y*r.density).toFloat())
            }
            val end=track.slot(-2.0).center
            r.send(MotionEvent.ACTION_UP,(end.x*r.density).toFloat(),(end.y*r.density).toFloat())
            val prior=r.engine.position
            r.send(MotionEvent.ACTION_DOWN,30f,30f);advance(200)
            assertTrue("unrelated touch should leave free motion running",r.engine.position>prior+.05)
            r.send(MotionEvent.ACTION_UP,30f,30f);advance(600)
            assertTrue(r.view.isExpanded());assertTrue(r.launches.isEmpty())
        }finally{r.finish()}
    }
    @Test fun enlargedAnchorAcceptsRelaxedOffCenterPressButNotBackground(){
        for((dx,dy) in listOf(40f to 0f,-35f to 24f,0f to -43f)){
            val r=Rig()
            try {
                advance(100)
                val startX=r.x+dx*r.density;val startY=r.y+dy*r.density
                r.send(MotionEvent.ACTION_DOWN,startX,startY)
                advance(280)
                assertTrue("off-center hold $dx,$dy should open",r.view.isExpanded())
                // A straight swipe from the actual landing point must not rotate
                // around the old fingerprint center before confirmation.
                for(i in 1..20){
                    advance(10)
                    r.send(MotionEvent.ACTION_MOVE,startX,startY-i*4*r.density)
                }
                assertEquals("off-center $dx,$dy mode="+r.engine.mode+" progress="+r.engine.intentProgress,listOf(r.entries[0].app.id),r.launches)
            }finally{r.finish()}
        }
        val r=Rig()
        try{
            r.send(MotionEvent.ACTION_DOWN,r.x+52*r.density,r.y)
            advance(400);assertFalse(r.view.isExpanded())
        }finally{r.finish()}
    }

    @Test fun videoDerivedPathsThroughActualViewNeverLaunch(){
        for((index,path) in VideoDerivedGestureTest().paths.withIndex()){
            val r=Rig()
            try{
                r.open()
                val samples=path.split(";").map{it.split(",").map(String::toDouble)}
                val first=samples.first()
                r.send(MotionEvent.ACTION_DOWN,r.x+first[1].toFloat()*r.density,r.y+first[2].toFloat()*r.density)
                for((a,b) in samples.zipWithNext()){
                    val n=kotlin.math.ceil((b[0]-a[0])/12).toInt().coerceAtLeast(1)
                    for(i in 1..n){
                        val u=i.toDouble()/n
                        advance(((b[0]-a[0])/n).toLong().coerceAtLeast(1))
                        val x=(a[1]+(b[1]-a[1])*u).toFloat()
                        val y=(a[2]+(b[2]-a[2])*u).toFloat()
                        r.send(MotionEvent.ACTION_MOVE,r.x+x*r.density,r.y+y*r.density)
                        assertTrue("video path $index must not dismiss",r.view.isExpanded())
                        assertTrue("video path $index must not launch",r.launches.isEmpty())
                    }
                }
                r.send(MotionEvent.ACTION_CANCEL);advance(500)
                assertTrue(r.view.isExpanded());assertTrue(r.launches.isEmpty())
            }finally{r.finish()}
        }
    }

    @Test fun expandedLowerRegionAcceptsFreshContactsWithoutAnchor(){
        for(fraction in listOf(.18f,.82f)){
            val r=Rig()
            try{
                val px=r.view.width*fraction
                val py=r.view.height*.88f
                r.send(MotionEvent.ACTION_DOWN,px,py)
                advance(350)
                assertFalse(r.view.isExpanded())
                r.send(MotionEvent.ACTION_UP,px,py)
                r.open()
                r.send(MotionEvent.ACTION_DOWN,px,py)
                assertEquals(0,field<Int>(r.view,"activePointer"))
                for(i in 1..22){
                    advance(10);r.send(MotionEvent.ACTION_MOVE,px-i*3*r.density,py)
                }
                val high=r.engine.position
                assertTrue(high>2.0)
                for(i in 1..12){
                    advance(10);r.send(MotionEvent.ACTION_MOVE,px-(66-i*3)*r.density,py)
                }
                assertTrue(r.engine.position<high-1.0)
                assertTrue(r.launches.isEmpty())
                r.send(MotionEvent.ACTION_UP,px-30*r.density,py)
                advance(1800)
                val target=r.engine.selected
                r.send(MotionEvent.ACTION_DOWN,px,py)
                for(i in 1..22){
                    advance(10);r.send(MotionEvent.ACTION_MOVE,px,py-i*4*r.density)
                    if(r.launches.isNotEmpty())break
                }
                assertEquals(listOf(r.entries[target].app.id),r.launches)
            }finally{r.finish()}
        }
    }

    @Test fun directFlickCanBeCaughtAndPreciselyChosenFromFreeLowerRegion(){
        for(confirm in listOf(false,true)){
            val r=Rig()
            try {
                r.open()
                val track=r.view.javaClass.getDeclaredMethod("ringTrack").apply{isAccessible=true}.invoke(r.view) as RingTrack
                r.send(MotionEvent.ACTION_DOWN,(track.apex.x*r.density).toFloat(),(track.apex.y*r.density).toFloat())
                for(i in 1..20){
                    advance(5)
                    val p=track.slot(-i/10.0).center
                    r.send(MotionEvent.ACTION_MOVE,(p.x*r.density).toFloat(),(p.y*r.density).toFloat())
                }
                val end=track.slot(-2.0).center
                r.send(MotionEvent.ACTION_UP,(end.x*r.density).toFloat(),(end.y*r.density).toFloat())
                val released=r.engine.visualPosition
                assertEquals("flick starts a real coast",GestureMode.INERTIA,r.engine.mode)
                // Step the analytic motion clock explicitly: Robolectric Choreographer
                // can drain all posted animation callbacks during an idleFor.
                val inFlight=r.engine.tick(.048)
                val caught=r.engine.visualPosition
                assertTrue("must be a live coast",caught>released+.2)
                assertTrue("expected an active coast, released=$released caught=$caught mode="+r.engine.mode,inFlight && r.engine.mode==GestureMode.INERTIA)
                val px=r.view.width*.80f
                val py=r.view.height*.88f
                r.send(MotionEvent.ACTION_DOWN,px,py)
                assertEquals("catch must not jump",caught,r.engine.visualPosition,1e-9)
                advance(150)
                assertEquals("catch must stop flight",caught,r.engine.visualPosition,1e-9)
                for(i in 1..16){
                    advance(22);r.send(MotionEvent.ACTION_MOVE,px-i*2*r.density,py)
                }
                assertTrue(r.engine.visualPosition>caught+.5)
                assertTrue(r.launches.isEmpty())
                val target=r.engine.selected
                if(confirm){
                    advance(120)
                    for(i in 1..20){
                        advance(10);r.send(MotionEvent.ACTION_MOVE,px-32*r.density,py-i*4*r.density)
                        if(r.launches.isNotEmpty())break
                    }
                    r.send(MotionEvent.ACTION_UP,px-32*r.density,py-80*r.density)
                    assertEquals(listOf(r.entries[target].app.id),r.launches)
                }else{
                    r.send(MotionEvent.ACTION_UP,px-32*r.density,py)
                    advance(1800)
                    assertTrue(r.view.isExpanded())
                    assertTrue(r.launches.isEmpty())
                }
            } finally {r.finish()}
        }
    }

    @Test fun directTrackGainIsObservableThroughActualMotionEvents(){
        fun run(step:Long):Pair<Double,Double>{
            val r=Rig()
            try{
                r.open()
                val track=r.view.javaClass.getDeclaredMethod("ringTrack").apply{isAccessible=true}.invoke(r.view) as RingTrack
                r.send(MotionEvent.ACTION_DOWN,(track.apex.x*r.density).toFloat(),(track.apex.y*r.density).toFloat())
                for(i in 1..20){
                    advance(step)
                    val p=track.slot(-i/10.0).center
                    r.send(MotionEvent.ACTION_MOVE,(p.x*r.density).toFloat(),(p.y*r.density).toFloat())
                }
                val before=r.engine.position
                val end=track.slot(-2.0).center
                r.send(MotionEvent.ACTION_UP,(end.x*r.density).toFloat(),(end.y*r.density).toFloat())
                advance(900)
                assertTrue(r.view.isExpanded());assertTrue(r.launches.isEmpty())
                return before to r.engine.position
            }finally{r.finish()}
        }
        val slow=run(40);val quick=run(7)
        assertEquals(2.0,slow.first,.02)
        assertTrue(quick.first>slow.first*1.25)
        assertTrue(quick.second>quick.first)
    }

}
