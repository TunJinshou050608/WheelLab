package com.wheellab.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.wheellab.calendar.SuperVisualMode
import com.wheellab.gesture.FingerprintAnchor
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
@Config(sdk = [35], qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CalendarVisualQaTest {

    private fun <T> field(obj: Any, name: String): T {
        val f = obj.javaClass.getDeclaredField(name).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") return f.get(obj) as T
    }

    private fun put(obj: Any, name: String, value: Any?) {
        obj.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(obj, value)
    }

    private fun advance(ms: Long) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun snapshot(v: View, name: String, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        v.draw(Canvas(bmp))
        val out = File(System.getProperty("wheel.visual.out") ?: "build/visual-qa").apply { mkdirs() }
        val file = File(out, "$name.png")
        file.outputStream().use { assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        assertTrue(file.length() > 1000)
        bmp.recycle()
    }

    private fun touch(v: View, action: Int, x: Float, y: Float, down: Long) {
        val ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        assertTrue(v.dispatchTouchEvent(ev))
        ev.recycle()
    }

    @Test
    fun renderCalendarStatesOnNativeCanvas() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        put(activity, "destroyed", true)
        field<java.util.concurrent.ExecutorService>(activity, "worker").shutdownNow()
        advance(50)

        val root = activity.findViewById<View>(android.R.id.content)
        val calBtn = field<TextView>(activity, "calendarButton")
        val calView = field<CalendarCardView>(activity, "calendarView")
        calView.setNowMinutesForTest(10 * 60 + 46)

        val w = 1080
        val h = 2424
        calBtn.performClick()
        advance(100)
        assertEquals(View.VISIBLE, calView.visibility)

        // Layout once so FingerprintAnchor aligns to the exact physical screen point
        snapshot(root, "cal-01-rest", w, h)
        root.viewTreeObserver.dispatchOnGlobalLayout()
        snapshot(root, "cal-01-rest", w, h)

        // Verify exact fingerprint alignment on physical display
        val loc = IntArray(2)
        calView.getLocationOnScreen(loc)
        val den = calView.resources.displayMetrics.density
        val g = calView.geometry()
        val screenOrbY = loc[1] + g.orbY * den
        assertEquals(h * FingerprintAnchor.SCREEN_Y.toDouble(), screenOrbY, 2.5)
        assertEquals(6.5, g.orbTopGapInDock, 0.01)
        assertEquals(6.5, g.orbBottomGapInDock, 0.01)

        // 2. Scroll down -> floating top island visible + solid black ↑ return orb!
        val store = field<com.wheellab.calendar.CalendarStore>(activity, "calendarStore")
        store.add(com.wheellab.calendar.CalendarEvent("qa-late-1", store.today, 23 * 60 + 5, 23 * 60 + 30, "复盘记录", "书房", ""))
        store.add(com.wheellab.calendar.CalendarEvent("qa-late-2", store.today, 23 * 60 + 35, 23 * 60 + 55, "明日准备", "家中", ""))
        calView.refresh()
        var down = SystemClock.uptimeMillis()
        val midX = (g.orbX * den).toFloat()
        val midY = ((g.top + 320.0) * den).toFloat()
        touch(calView, MotionEvent.ACTION_DOWN, midX, midY, down)
        for (i in 1..14) {
            advance(12)
            touch(calView, MotionEvent.ACTION_MOVE, midX, midY - i * 18f * den, down)
        }
        touch(calView, MotionEvent.ACTION_UP, midX, midY - 252f * den, down)
        advance(650)
        assertTrue("top floating island should be visible when scrolled", calView.engine.islandVisible)
        assertEquals(SuperVisualMode.RETURN_UP, calView.engine.superMode)
        snapshot(root, "cal-02-scrolled", w, h)

        // Tap Super orb -> returns smoothly to Today & Now
        val orbX = (g.orbX * den).toFloat()
        val orbY = (g.orbY * den).toFloat()
        down = SystemClock.uptimeMillis()
        touch(calView, MotionEvent.ACTION_DOWN, orbX, orbY, down)
        advance(30)
        touch(calView, MotionEvent.ACTION_UP, orbX, orbY, down)
        advance(650)
        assertEquals(SuperVisualMode.GROUNDED, calView.engine.superMode)

        // 3. Horizontal drag on the 59dp flush bottom dock -> scrub +2 days
        val dockStartX = ((g.orbX + 90.0) * den).toFloat()
        val dragStep = ((g.slotDp * 2.2) / 10.0 * den).toFloat()
        down = SystemClock.uptimeMillis()
        touch(calView, MotionEvent.ACTION_DOWN, dockStartX, orbY, down)
        for (i in 1..10) {
            advance(16)
            touch(calView, MotionEvent.ACTION_MOVE, dockStartX - i * dragStep, orbY, down)
        }
        touch(calView, MotionEvent.ACTION_UP, dockStartX - 10f * dragStep, orbY, down)
        advance(650)
        assertTrue(calView.engine.selectedDayOffset >= 2)
        assertEquals(SuperVisualMode.RETURN_TODAY, calView.engine.superMode)
        snapshot(root, "cal-03-scrubbed-day", w, h)

        // Return to Today then test upward drag on Super orb (armed '+' state)
        calView.returnToNow()
        advance(650)
        down = SystemClock.uptimeMillis()
        touch(calView, MotionEvent.ACTION_DOWN, orbX, orbY, down)
        for (i in 1..8) {
            advance(14)
            touch(calView, MotionEvent.ACTION_MOVE, orbX, orbY - i * 8f * den, down)
        }
        assertTrue("upward pull should arm Super orb", calView.engine.superArmed)
        assertEquals(SuperVisualMode.ARMED, calView.engine.superMode)
        snapshot(root, "cal-04-super-drag-up", w, h)
        touch(calView, MotionEvent.ACTION_CANCEL, orbX, orbY - 64f * den, down)
        advance(450)

        // 5. Tap inline date header -> opens inline Month Picker popover
        val hdrX = ((g.left + 64.0) * den).toFloat()
        val hdrY = ((g.top + 32.0) * den).toFloat()
        down = SystemClock.uptimeMillis()
        touch(calView, MotionEvent.ACTION_DOWN, hdrX, hdrY, down)
        advance(30)
        touch(calView, MotionEvent.ACTION_UP, hdrX, hdrY, down)
        advance(120)
        assertTrue("month picker should open on header tap", calView.isMonthPickerOpen())
        snapshot(root, "cal-05-month-picker", w, h)

        controller.pause().stop().destroy()
    }
}
