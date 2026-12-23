package com.wheellab.app

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
    private fun bitmapIcon(a:MainActivity,id:Int):Bitmap{
        val bmp=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
        val drawable=a.getDrawable(id)!!.mutate()
        drawable.setBounds(4,4,92,92)
        drawable.draw(Canvas(bmp));return bmp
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
        val names=listOf("微信","相机","文件管理","电话","日历","设置","音乐","地图","浏览器")
        val iconIds=listOf(android.R.drawable.ic_dialog_email,android.R.drawable.ic_menu_camera,
            android.R.drawable.ic_menu_agenda,android.R.drawable.ic_menu_call,android.R.drawable.ic_menu_today,
            android.R.drawable.ic_menu_preferences,android.R.drawable.ic_media_play,android.R.drawable.ic_dialog_map,
            android.R.drawable.ic_menu_search)
        val fixtures=names.mapIndexed{i,name->
            val id="fixture.app$i"
            AppEntry(id,name,searchKeys(name,name),ComponentName(id,"$id.MainActivity"),bitmapIcon(activity,iconIds[i]))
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
        advance(100)
        touch(view,MotionEvent.ACTION_UP,x,y,down);advance(500)
        assertTrue(view.isExpanded())
        snapshot(root,"02-expanded-first",w,h)
        down=SystemClock.uptimeMillis();touch(view,MotionEvent.ACTION_DOWN,x,y,down)
        for(i in 1..12){advance(12);touch(view,MotionEvent.ACTION_MOVE,x-i*13f,y,down)}
        touch(view,MotionEvent.ACTION_UP,x-156f,y,down);advance(800)
        assertTrue(view.isExpanded())
        snapshot(root,"03-expanded-scrolled",w,h)
        val track=field<RingTrack>(view,"trackCache")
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
        // Actual closing anim should not launch or leave stale visuals.
        view.closeWheel(true);advance(50);snapshot(root,"09-exit-in-progress",w,h)
        advance(300);assertFalse(view.isExpanded())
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
