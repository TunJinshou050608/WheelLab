package com.wheellab.calendar

import com.wheellab.gesture.FingerprintAnchor
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CalendarEngineTest {

    @Test
    fun cardGeometryLocksFlushDockToFingerprintCenter() {
        val screenW = 411.0
        val screenH = 923.0
        val headerH = 72.0
        val canvasH = screenH - headerH
        val frac = FingerprintAnchor.inCanvas(0, 0, screenW.toInt(), screenH.toInt(), 0, headerH.toInt(), screenW.toInt(), canvasH.toInt())!!
        val fingerX = screenW * frac.x
        val fingerY = canvasH * frac.y

        val g = CardGeometry.layout(screenW, canvasH, fingerX, fingerY)
        assertEquals(fingerX, g.orbX, 0.01)
        assertEquals(fingerY, g.orbY, 0.01)
        assertEquals(CardGeometry.DOCK_HEIGHT_DP, g.dockHeight, 0.001)
        // Exact 6.5dp concentric vertical symmetry inside the 59dp flush bottom dock
        assertEquals(6.5, g.orbTopGapInDock, 0.001)
        assertEquals(6.5, g.orbBottomGapInDock, 0.001)
        // Zero dead space below the flush dock inside the card
        assertEquals(g.bottom, g.dockTop + g.dockHeight, 0.001)
        // Sleek portrait card proportion (not squat)
        val ratio = g.height / g.width
        assertTrue("card H/W should be sleek portrait, was $ratio", ratio in 1.50..1.72)
    }

    @Test
    fun horizontalTapeDragsTracksDayAndLandsCleanly() {
        val engine = CalendarEngine()
        engine.beginTapeDrag()
        // Dragging left by 2 full slots advances +2 days
        val changed = engine.dragTape(-CardGeometry.SLOT_DP * 2.0)
        assertTrue(changed)
        assertEquals(2, engine.selectedDayOffset)
        assertEquals(SuperVisualMode.SCRUBBING, engine.superMode)

        // Release with small leftward flick -> lands cleanly on integer detent
        engine.releaseTape(-180.0, animate = true)
        var ticks = 0
        while (engine.tick(0.016) && ticks < 200) ticks++
        assertFalse(engine.tapeScrubbing)
        assertEquals(engine.selectedDayOffset.toDouble(), engine.dayFloat, 0.001)
        assertTrue(engine.selectedDayOffset >= 2)
        assertEquals(SuperVisualMode.RETURN_TODAY, engine.superMode)
    }

    @Test
    fun upwardSuperDragArmsAndTriggersCreateWithoutAccidentalTap() {
        val engine = CalendarEngine()
        engine.beginSuperDrag()
        // Small jitter below threshold does not arm
        engine.updateSuperPull(-12.0)
        assertFalse(engine.superArmed)
        assertEquals(SuperVisualMode.GROUNDED, engine.superMode)

        // Deliberate upward drag past -28dp arms '+' mode
        val flipped = engine.updateSuperPull(-62.0)
        assertTrue(flipped)
        assertTrue(engine.superArmed)
        assertEquals(SuperVisualMode.ARMED, engine.superMode)

        // Release triggers creation and smoothly springs back to 0dp
        assertTrue(engine.releaseSuperDrag())
        assertFalse(engine.superArmed)
        var ticks = 0
        while (engine.tick(0.016) && ticks < 120) ticks++
        assertEquals(0.0, engine.superPullDp, 0.2)
    }

    @Test
    fun scrollRevealsTopFloatingIslandAndTracksNowDisplacement() {
        val engine = CalendarEngine()
        engine.updateScrollBounds(contentHeightDp = 760.0, viewportHeightDp = 500.0)
        assertFalse(engine.islandVisible)

        engine.beginScrollDrag()
        engine.dragScroll(-140.0) // finger drags up -> scrolls down 140dp
        engine.releaseScroll(0.0)
        assertTrue(engine.scrollY > 100.0)
        assertTrue(engine.islandVisible)

        var ticks = 0
        while (engine.tick(0.016) && ticks < 120) ticks++
        assertEquals(1.0, engine.islandProgress, 0.02)

        engine.updateNowDisplacement(nowRelTopDp = -20.0, viewportHeightDp = 500.0)
        assertEquals(NowDisplacement.ABOVE, engine.displacement)
        assertEquals(SuperVisualMode.RETURN_UP, engine.superMode)
    }

    @Test
    fun storePartitionsScheduleAndRoundTripsCodec() {
        val today = LocalDate.of(2026, 12, 25)
        val store = CalendarStore(today)
        val sched = store.scheduleFor(today, 10 * 60 + 46)
        assertEquals(2, sched.past.size)
        assertNotNull(sched.ongoing)
        assertEquals("叙事时间轴与手势评审", sched.ongoing!!.title)
        assertTrue(sched.upcoming.size >= 4)

        val added = CalendarEvent("u-1", today, 15 * 60 + 15, 15 * 60 + 45, "实机验收", "工位", "核对 120Hz 手感")
        store.add(added)
        val encoded = store.encode()
        val decoded = CalendarStore.decode(encoded, today)
        assertNotNull(decoded)
        assertTrue(decoded!!.eventsFor(today).any { it.id == "u-1" && it.title == "实机验收" })
        assertTrue(decoded.remove("u-1"))
        assertFalse(decoded.eventsFor(today).any { it.id == "u-1" })
    }
}
