package com.wheellab.app

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.wheellab.gesture.searchKeys
import com.wheellab.gesture.RingTrack
import com.wheellab.gesture.WheelEngine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class VisualQaTest {
    private fun <T> field(obj:Any,name:String):T {
        val f=obj.javaClass.getDeclaredField(name).apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") return f.get(obj) as T
    }
    private fun put(obj:Any,name:String,value:Any?){
        obj.javaClass.getDeclaredField(name).apply{isAccessible=true}.set(obj,value)
    }
    private fun advance(ms:Long)=Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS)
    // High-DPI representative launcher assets. These are deliberately generic fixtures,
    // not installed app icons or user phone data. The Activity/View render the actual UI.
    private fun fixtureIcon(index:Int):Bitmap {
        val bmp=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
        val c=Canvas(bmp);c.scale(2f,2f)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val colors=intArrayOf(0xff279760.toInt(),0xff30343c.toInt(),0xff3974c7.toInt(),
            0xff278d69.toInt(),0xfff4f1ee.toInt(),0xff59636f.toInt(),0xffa94f81.toInt(),
            0xff31697a.toInt(),0xff3a70b7.toInt())
        p.color=colors[index]
        c.drawRoundRect(4f,4f,92f,92f,22f,22f,p)
        p.color=if(index==4)0xff34373b.toInt() else Color.WHITE
        p.strokeCap=Paint.Cap.ROUND;p.strokeJoin=Paint.Join.ROUND;p.strokeWidth=5f
        when(index){
            0->{c.drawRoundRect(24f,27f,73f,62f,13f,13f,p);val tail=Path().apply{moveTo(33f,57f);lineTo(29f,70f);lineTo(46f,59f);close()};c.drawPath(tail,p);p.color=colors[0];for(x in listOf(36f,48f,60f))c.drawCircle(x,45f,3f,p)}
            1->{p.style=Paint.Style.STROKE;c.drawRoundRect(23f,31f,73f,67f,9f,9f,p);c.drawCircle(48f,49f,13f,p);c.drawLine(35f,31f,40f,24f,p);c.drawLine(40f,24f,56f,24f,p);c.drawLine(56f,24f,61f,31f,p)}
            2->{val folder=Path().apply{moveTo(23f,30f);lineTo(43f,30f);lineTo(49f,36f);lineTo(73f,36f);lineTo(73f,66f);lineTo(23f,66f);close()};c.drawPath(folder,p);p.color=0xffbfd8f4.toInt();c.drawRoundRect(21f,42f,75f,70f,5f,5f,p)}
            3->{p.style=Paint.Style.STROKE;p.strokeWidth=9f;val handset=Path().apply{moveTo(32f,30f);quadTo(31f,55f,56f,65f);lineTo(66f,58f)};c.drawPath(handset,p);p.style=Paint.Style.FILL;c.drawRoundRect(25f,24f,39f,39f,4f,4f,p);c.drawRoundRect(58f,51f,73f,65f,4f,4f,p)}
            4->{p.style=Paint.Style.STROKE;c.drawRoundRect(25f,29f,71f,72f,7f,7f,p);c.drawLine(26f,42f,70f,42f,p);c.drawLine(36f,23f,36f,34f,p);c.drawLine(60f,23f,60f,34f,p);p.style=Paint.Style.FILL;p.textSize=23f;p.typeface=android.graphics.Typeface.create("sans-serif-medium",0);p.textAlign=Paint.Align.CENTER;c.drawText("23",48f,65f,p)}
            5->{p.style=Paint.Style.STROKE;c.drawCircle(48f,48f,18f,p);c.drawCircle(48f,48f,6f,p);for(i in 0..7){val a=i*Math.PI/4;c.drawLine((48+20*kotlin.math.cos(a)).toFloat(),(48+20*kotlin.math.sin(a)).toFloat(),(48+26*kotlin.math.cos(a)).toFloat(),(48+26*kotlin.math.sin(a)).toFloat(),p)}}
            6->{p.style=Paint.Style.STROKE;c.drawLine(45f,63f,45f,33f,p);c.drawLine(45f,33f,63f,28f,p);c.drawLine(63f,28f,63f,56f,p);p.style=Paint.Style.FILL;c.drawOval(30f,57f,47f,70f,p);c.drawOval(48f,50f,65f,63f,p)}
            7->{val pin=Path().apply{moveTo(48f,73f);cubicTo(15f,44f,29f,23f,48f,23f);cubicTo(67f,23f,81f,44f,48f,73f);close()};c.drawPath(pin,p);p.color=colors[7];c.drawCircle(48f,43f,8f,p)}
            else->{p.style=Paint.Style.STROKE;c.drawCircle(48f,48f,24f,p);c.drawOval(36f,24f,60f,72f,p);c.drawLine(25f,48f,71f,48f,p)}
        }
        return bmp
    }
    private fun snapshot(v:View,name:String,w:Int=v.width,h:Int=v.height){
        assertTrue(w>0&&h>0)
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        v.layout(0,0,w,h)
        val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.WHITE);v.draw(Canvas(image))
        val out=File(System.getProperty("wheel.visual.out") ?: "build/visual-qa").apply{mkdirs()}
        File(out,"$name.png").outputStream().use{assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))}
        assertTrue(File(out,"$name.png").length()>1000)
        image.recycle()
    }
    private fun touch(v:View,action:Int,x:Float,y:Float,down:Long){
        val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0)
        val handled=v.dispatchTouchEvent(event);assertTrue("action=$action handled",handled);event.recycle()
    }
    @Test fun actualAppCanvasScreens(){
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity=controller.get()
        // Prevent an empty Robolectric package-manager result from overwriting
        // the deterministic fixture list. Runtime Activity and View remain unchanged.
        put(activity,"destroyed",true)
        field<java.util.concurrent.ExecutorService>(activity,"worker").shutdownNow()
        advance(50)
        val names=listOf("消息","相机","文件","电话","日历","设置","音乐","地图","浏览器")
        val fixtures=names.mapIndexed{i,name->
            val id="fixture.app$i"
            AppEntry(id,name,searchKeys(name,name),ComponentName(id,"$id.MainActivity"),fixtureIcon(i))
        }
        put(activity,"apps",fixtures)
        put(activity,"source",fixtures.first().id)
        put(activity,"pinned",fixtures.subList(1,4).map{it.id})
        field<TextView>(activity,"status").text="01 / ${fixtures.size} 个应用"
        val root=activity.findViewById<View>(android.R.id.content)
        val view=field<WheelView>(activity,"canvas")
        val w=1080;val h=2424
        snapshot(root,"01-idle",w,h)
        root.viewTreeObserver.dispatchOnGlobalLayout()
        val x=view.width*field<Float>(view,"cxFrac")
        val y=view.height*field<Float>(view,"cyFrac")
        val reported=activity.windowManager.maximumWindowMetrics.bounds
        @Suppress("DEPRECATION")
        val screen=if(reported.width()>0&&reported.height()>0)reported else android.graphics.Rect().apply{
            val size=android.graphics.Point()
            activity.windowManager.defaultDisplay.getRealSize(size)
            set(0,0,size.x,size.y)
        }
        assertTrue("fixture display has real screen bounds",screen.width()>0 && screen.height()>0)
        val location=IntArray(2);view.getLocationOnScreen(location)
        assertEquals(screen.left+screen.width()*.5f,location[0]+x,1.0f)
        assertEquals(screen.top+screen.height()*(1555f/2048f),location[1]+y,1.0f)
        var down=SystemClock.uptimeMillis()
        touch(view,MotionEvent.ACTION_DOWN,x,y,down)
        advance(300)
        assertTrue("actual hold opens wheel",view.isExpanded())
        snapshot(root,"07-entry-in-progress",w,h)
        advance(40);snapshot(root,"12-entry-mid",w,h)
        advance(60);snapshot(root,"13-entry-reveal-complete",w,h)
        touch(view,MotionEvent.ACTION_UP,x,y,down);advance(500)
        assertTrue(view.isExpanded())
        snapshot(root,"02-expanded-first",w,h)
        // The actual selected green icon rises vertically as a coherent rail.
        // Its x coordinate never slips due to a hidden scroll/entry offset.
        val trackAtRest=field<RingTrack>(view,"trackCache")
        val rv=IntArray(2);view.getLocationOnScreen(rv)
        val rr=IntArray(2);root.getLocationOnScreen(rr)
        val den=view.resources.displayMetrics.density
        val apexX=(trackAtRest.apex.x*den+rv[0]-rr[0]).toInt()
        val apexY=(trackAtRest.apex.y*den+rv[1]-rr[1]).toInt()
        fun greenCenter(name:String):Pair<Double,Double>{
            val output=File(System.getProperty("wheel.visual.out") ?: "build/visual-qa",name+".png")
            val img=BitmapFactory.decodeFile(output.absolutePath)
            val range=(trackAtRest.iconSize*den*.65).toInt()
            var sx=0.0;var sy=0.0;var n=0
            for(py in (apexY-range).coerceAtLeast(0)..(apexY+range+40).coerceAtMost(h-1))
                for(px in (apexX-range).coerceAtLeast(0)..(apexX+range).coerceAtMost(w-1)){
                    val c=img.getPixel(px,py)
                    if(Color.green(c)>Color.red(c)+28&&Color.green(c)>Color.blue(c)+16){sx+=px;sy+=py;n++}
                }
            img.recycle();assertTrue("green centered icon visible in $name",n>100)
            return sx/n to sy/n
        }
        val atEntry=greenCenter("07-entry-in-progress");val atMid=greenCenter("12-entry-mid");val rest=greenCenter("02-expanded-first")
        assertEquals("reveal must not shift belt angular position",rest.first,atEntry.first,2.0)
        assertEquals(rest.first,atMid.first,2.0)
        assertTrue("entry rises naturally",atEntry.second>atMid.second && atMid.second>rest.second)
        // The first item can compress outward without selecting a nonexistent item.
        val engineAtEdge=field<WheelEngine>(view,"engine")
        down=SystemClock.uptimeMillis();touch(view,MotionEvent.ACTION_DOWN,x,y,down)
        repeat(14){i->advance(8);touch(view,MotionEvent.ACTION_MOVE,x+(i+1)*9f,y,down)}
        assertEquals(0,engineAtEdge.selected);assertEquals(0.0,engineAtEdge.position,0.0)
        assertTrue(engineAtEdge.visualPosition<-.05)
        snapshot(root,"14-elastic-edge",w,h)
        touch(view,MotionEvent.ACTION_UP,x+126f,y,down)
        advance(700);assertEquals(0.0,engineAtEdge.visualPosition,.01)
        down=SystemClock.uptimeMillis();touch(view,MotionEvent.ACTION_DOWN,x,y,down)
        for(i in 1..12){advance(12);touch(view,MotionEvent.ACTION_MOVE,x-i*13f,y,down)}
        touch(view,MotionEvent.ACTION_UP,x-156f,y,down);advance(800)
        assertTrue(view.isExpanded())
        snapshot(root,"03-expanded-scrolled",w,h)
        val track=field<RingTrack>(view,"trackCache")
        val screenRoot=IntArray(2);root.getLocationOnScreen(screenRoot)
        val screenView=IntArray(2);view.getLocationOnScreen(screenView)
        val dp=view.resources.displayMetrics.density
        val minY=((track.layerTop*dp).toInt()+screenView[1]-screenRoot[1]).coerceIn(0,h-1)
        val maxY=((track.layerBottom*dp).toInt()+screenView[1]-screenRoot[1]).coerceIn(minY,h-1)
        val frame=BitmapFactory.decodeFile(File(System.getProperty("wheel.visual.out") ?: "build/visual-qa","03-expanded-scrolled.png").absolutePath)
        val paper=frame.getPixel(0,(minY-10).coerceAtLeast(0))
        val edgeWidth=(dp*4).toInt().coerceAtLeast(1)
        fun delta(c:Int)=maxOf(kotlin.math.abs(Color.red(c)-Color.red(paper)),
            kotlin.math.abs(Color.green(c)-Color.green(paper)),kotlin.math.abs(Color.blue(c)-Color.blue(paper)))
        var peak=0
        for(y in minY..maxY step 2) for(x in 0 until edgeWidth){
            peak=maxOf(peak,delta(frame.getPixel(x,y)),delta(frame.getPixel(w-1-x,y)))
        }
        assertTrue("outer 4dp must merge with the actual background; peak RGB delta=$peak",peak<=8)
        frame.recycle()
        val engine=field<WheelEngine>(view,"engine")
        assertTrue("visual track center is below canvas",track.origin.y>view.height/view.resources.displayMetrics.density)
        val density=view.resources.displayMetrics.density
        val before=engine.position
        down=SystemClock.uptimeMillis()
        touch(view,MotionEvent.ACTION_DOWN,(track.apex.x*density).toFloat(),(track.apex.y*density).toFloat(),down)
        // Reverse by one exact visual slot, without thumb gearing.
        for(i in 1..20){advance(15);val p=track.slot(i/20.0).center
            touch(view,MotionEvent.ACTION_MOVE,(p.x*density).toFloat(),(p.y*density).toFloat(),down)}
        assertEquals(before-1.0,engine.position,.035)
        touch(view,MotionEvent.ACTION_UP,(track.slot(1.0).center.x*density).toFloat(),(track.slot(1.0).center.y*density).toFloat(),down)
        advance(800);assertTrue(view.isExpanded())
        snapshot(root,"08-direct-track-regrab",w,h)
        // Native, batched MotionEvent samples: a deliberate vertical preview must
        // preserve the currently visible app, then let a sideways redirection win.
        val selectedBefore=engine.selected
        down=SystemClock.uptimeMillis()
        touch(view,MotionEvent.ACTION_DOWN,x,y,down)
        advance(8)
        val batch=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_MOVE,x,y-2*density,0)
        for(i in 2..10){advance(8);batch.addBatch(SystemClock.uptimeMillis(),x+(if(i%2==0).7f else -.7f)*density,
            y-i*2*density,1f,1f,0)}
        assertTrue(batch.historySize>=8);assertTrue(view.dispatchTouchEvent(batch));batch.recycle()
        assertTrue("vertical candidate must preview",engine.intentProgress>.20)
        assertEquals(selectedBefore,engine.selected)
        snapshot(root,"10-confirm-preview",w,h)
        // A tentative vertical move must not displace the selected icon.
        // Compare the center area in two actual Android Canvas renders,
        // not a mocked layout calculation.
        val output=File(System.getProperty("wheel.visual.out") ?: "build/visual-qa")
        val priorFrame=BitmapFactory.decodeFile(File(output,"08-direct-track-regrab.png").absolutePath)
        val previewFrame=BitmapFactory.decodeFile(File(output,"10-confirm-preview.png").absolutePath)
        val selectedSlot=track.slot(engine.selected-engine.position)
        val sx=(selectedSlot.center.x*dp+screenView[0]-screenRoot[0]).toInt()
        val sy=(selectedSlot.center.y*dp+screenView[1]-screenRoot[1]).toInt()
        val half=(track.iconSize*dp*.42).toInt()
        var changed=0
        for(py in (sy-half).coerceAtLeast(0)..(sy+half).coerceAtMost(h-1))
            for(px in (sx-half).coerceAtLeast(0)..(sx+half).coerceAtMost(w-1))
                if(priorFrame.getPixel(px,py)!=previewFrame.getPixel(px,py))changed++
        assertTrue("tentative vertical intent shifted or changed selected icon: $changed pixels",changed<=8)
        priorFrame.recycle();previewFrame.recycle()
        for(i in 1..15){advance(10);touch(view,MotionEvent.ACTION_MOVE,x-i*2*density,y-20*density,down)}
        assertEquals(0.0,engine.intentProgress,0.0)
        assertTrue("redirect cannot close or launch the wheel",view.isExpanded())
        assertTrue(engine.selected>=selectedBefore)
        touch(view,MotionEvent.ACTION_UP,x-30*density,y-20*density,down)
        advance(800);snapshot(root,"11-redirected-motion",w,h)
        // Close at a fractional detent, not only at a fully aligned stop.
        // The actual Canvas looks identical at the zero-time handoff: icon,
        // label dimming and rail pose must all be retained.
        down=SystemClock.uptimeMillis()
        touch(view,MotionEvent.ACTION_DOWN,(track.apex.x*density).toFloat(),(track.apex.y*density).toFloat(),down)
        val direction=if(engine.position>fixtures.lastIndex-.75)1.0 else -1.0
        for(i in 1..12){
            advance(12);val p=track.slot(direction*.45*i/12).center
            touch(view,MotionEvent.ACTION_MOVE,(p.x*density).toFloat(),(p.y*density).toFloat(),down)
        }
        assertTrue(kotlin.math.abs(engine.visualPosition-kotlin.math.round(engine.visualPosition))>.25)
        snapshot(root,"16-before-close",w,h)
        view.closeWheel(true);snapshot(root,"17-close-zero",w,h)
        val closeDir=File(System.getProperty("wheel.visual.out") ?: "build/visual-qa")
        val beforeClose=BitmapFactory.decodeFile(File(closeDir,"16-before-close.png").absolutePath)
        val closeZero=BitmapFactory.decodeFile(File(closeDir,"17-close-zero.png").absolutePath)
        var closeChanged=0;var maxDelta=0
        val y0=(minY-(56*density).toInt()).coerceAtLeast(0)
        for(py in y0..maxY step 2)for(px in 0 until w step 2){
            val a=beforeClose.getPixel(px,py);val b=closeZero.getPixel(px,py)
            val delta=maxOf(kotlin.math.abs(Color.red(a)-Color.red(b)),
                kotlin.math.abs(Color.green(a)-Color.green(b)),kotlin.math.abs(Color.blue(a)-Color.blue(b)),
                kotlin.math.abs(Color.alpha(a)-Color.alpha(b)))
            maxDelta=maxOf(maxDelta,delta)
            if(delta!=0)closeChanged++
        }
        // Native Canvas can round one composited color channel differently
        // between layers; permit only a single 8-bit quantization level,
        // not a shifted edge or a brightness transition.
        assertTrue("closing pose changed: $closeChanged pixels, RGB/A delta=$maxDelta",maxDelta<=1&&closeChanged<=120)
        beforeClose.recycle();closeZero.recycle()
        advance(50);snapshot(root,"09-exit-in-progress",w,h)
        advance(40);snapshot(root,"15-exit-late",w,h)
        advance(260);assertFalse(view.isExpanded())
        view.startCalibration();snapshot(root,"04-calibration",w,h);view.stopCalibration()
        // Actual activity settings UI, not a separate mock.
        field<TextView>(activity,"debugButton").performClick();advance(500)
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        val decor=dialog.window!!.decorView
        snapshot(decor,"05-debug",920,1900)
        dialog.dismiss()
        // Two taps through the real view -> real activity search dialog.
        down=SystemClock.uptimeMillis();touch(view,MotionEvent.ACTION_DOWN,x,y,down);advance(40);touch(view,MotionEvent.ACTION_UP,x,y,down)
        advance(90);down=SystemClock.uptimeMillis();touch(view,MotionEvent.ACTION_DOWN,x,y,down);advance(40);touch(view,MotionEvent.ACTION_UP,x,y,down)
        advance(500)
        val search=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertNotNull(search)
        assertNotSame(dialog,search);assertTrue(search.isShowing)
        snapshot(search.window!!.decorView,"06-search",920,1550)
        controller.pause().stop().destroy()
    }
}
