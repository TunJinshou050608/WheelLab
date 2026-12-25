package com.wheellab.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import com.wheellab.calendar.*
import java.time.LocalDate
import kotlin.math.*

/**
 * Native Android Canvas implementation of the Sovereign Calendar Card.
 * Shares WheelLab's aesthetic restraint (paper/white/ink + Signal Vermilion NOW,
 * concentric R32 geometry, 59dp flush bottom dock locked to FingerprintAnchor,
 * compact floating top island on scroll, zero idle redraw, zero external UI libs).
 */
class CalendarCardView(
    context: Context,
    private val store: CalendarStore,
    xFrac: Float,
    yFrac: Float,
    private val onRequestCreate: (LocalDate, Int) -> Unit,
    private val onStoreChanged: () -> Unit,
    private val onStatus: (String) -> Unit
) : View(context) {

    private val d = resources.displayMetrics.density
    private var cxFrac = xFrac
    private var cyFrac = yFrac
    private var hapticsEnabled = true
    private var fixedNowMinutes: Int? = null

    val engine = CalendarEngine()

    // WheelLab unified neutral palette + Material 3 / Apple tonal surface separation
    private val paper = Color.rgb(250, 250, 249)
    private val cardSurface = Color.WHITE
    private val tonalSurface = Color.rgb(245, 245, 247)
    private val ink = Color.rgb(29, 29, 29)
    private val ink2 = Color.rgb(110, 110, 115)
    private val ink3 = Color.rgb(174, 174, 178)
    private val accent = Color.rgb(224, 58, 43)
    private val accentSoft = Color.argb(24, 224, 58, 43)
    private val accentTrack = Color.argb(38, 224, 58, 43)
    private val accentElapsed = Color.argb(102, 224, 58, 43)
    private val hairline = Color.argb(13, 0, 0, 0)
    private val spineColor = Color.argb(24, 0, 0, 0)
    private val cardBorder = Color.argb(15, 0, 0, 0)
    private val dockBg = tonalSurface
    private val islandBg = tonalSurface
    private val solidBg = Color.rgb(22, 22, 24)

    private val normalFace = Typeface.create("sans-serif", Typeface.NORMAL)
    private val mediumFace = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardPath = Path()
    private val cardRect = RectF()
    private val tempRect = RectF()
    private val dockMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var dockMaskWidth = Float.NaN
    private var dockMaskLeft = Float.NaN

    // Interactive UI state
    private var expandedEventId: String? = null
    private var monthPickerOpen = false
    private var pickerYear = store.today.year
    private var pickerMonth = store.today.monthValue

    // Cached layout hit-targets (dp coordinates relative to View)
    private data class HitTarget(val rect: RectF, val kind: String, val payload: String = "")
    private val hitTargets = mutableListOf<HitTarget>()
    private var cachedGeom: CardGeometry? = null
    private var lastContentHeightDp = 0.0
    private var lastNowContentYDp: Double? = null

    // Touch state
    private enum class TouchZone { NONE, SUPER, TAPE, TIMELINE, PICKER }
    private var touchZone = TouchZone.NONE
    private var activePointer = -1
    private var downX = 0.0
    private var downY = 0.0
    private var lastX = 0.0
    private var lastY = 0.0
    private var touchMoved = false
    private var velocityTracker: VelocityTracker? = null
    private var lastHapticMs = 0L

    // Frame animation loop (stops completely when idle)
    private var animRunning = false
    private var lastFrameMs = 0L
    private val frameTask = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastFrameMs).coerceIn(0L, 50L)) / 1000.0
            lastFrameMs = now
            val prevDay = engine.selectedDayOffset
            val again = engine.tick(dt)
            if (engine.selectedDayOffset != prevDay) {
                expandedEventId = null
                engine.resetDayScroll()
                emitStatus()
            }
            updateGeometryAndDisplacement()
            invalidate()
            if (again) {
                postOnAnimation(this)
            } else {
                animRunning = false
            }
        }
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "极简叙事时间轴日历卡片"
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private fun motionEnabled() = ValueAnimator.areAnimatorsEnabled()

    fun selectedDate(): LocalDate = store.today.plusDays(engine.selectedDayOffset.toLong())

    fun nowMinutes(): Int = fixedNowMinutes ?: CalendarFormat.nowMinutes()

    fun setNowMinutesForTest(minutes: Int?) {
        fixedNowMinutes = minutes
        updateGeometryAndDisplacement()
        invalidate()
    }

    fun configure(xFrac: Float, yFrac: Float, haptics: Boolean) {
        cxFrac = xFrac
        cyFrac = yFrac
        hapticsEnabled = haptics
        cachedGeom = null
        updateGeometryAndDisplacement()
        invalidate()
    }

    fun isMonthPickerOpen(): Boolean = monthPickerOpen

    fun closeMonthPicker() {
        if (!monthPickerOpen) return
        monthPickerOpen = false
        invalidate()
    }

    fun refresh() {
        updateGeometryAndDisplacement()
        emitStatus()
        invalidate()
    }

    fun returnToNow() {
        monthPickerOpen = false
        expandedEventId = null
        engine.selectDayOffset(0, animate = motionEnabled(), briefPreview = false)
        engine.smoothScrollToTop(animate = motionEnabled())
        startAnim()
        emitStatus()
        invalidate()
    }

    private fun startAnim() {
        if (!motionEnabled()) {
            engine.settleImmediately()
            updateGeometryAndDisplacement()
            invalidate()
            return
        }
        if (!animRunning) {
            animRunning = true
            lastFrameMs = SystemClock.uptimeMillis()
            postOnAnimation(frameTask)
        }
    }

    private fun stopAnim() {
        removeCallbacks(frameTask)
        animRunning = false
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) {
            cachedGeom = null
            updateGeometryAndDisplacement()
        }
    }

    fun geometry(): CardGeometry {
        val w = (width / d).toDouble().coerceAtLeast(240.0)
        val h = (height / d).toDouble().coerceAtLeast(320.0)
        return cachedGeom ?: CardGeometry.layout(w, h, w * cxFrac, h * cyFrac).also { cachedGeom = it }
    }

    private fun emitStatus() {
        val dt = selectedDate()
        val off = engine.selectedDayOffset
        val suffix = when {
            off == 0 -> CalendarFormat.hhmm(nowMinutes())
            off > 0 -> "+${off}天"
            else -> "${off}天"
        }
        onStatus("日历 · ${CalendarFormat.monthDayCn(dt)} ${CalendarFormat.weekdayCn(dt)} · $suffix")
    }

    private fun tickHaptic(confirm: Boolean = false) {
        if (!hapticsEnabled) return
        val now = SystemClock.uptimeMillis()
        if (!confirm && now - lastHapticMs < 28L) return
        lastHapticMs = now
        val code = when {
            confirm && Build.VERSION.SDK_INT >= 30 -> HapticFeedbackConstants.CONFIRM
            Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.SEGMENT_TICK
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
        performHapticFeedback(code)
    }

    private fun updateGeometryAndDisplacement() {
        if (width <= 0 || height <= 0) return
        val geom = geometry()
        val schedule = store.scheduleFor(selectedDate(), nowMinutes())
        measureScheduleContent(geom, schedule)
        engine.updateScrollBounds(lastContentHeightDp, geom.height)
        val nowRel = lastNowContentYDp?.let { it - engine.visualScrollY }
        engine.updateNowDisplacement(nowRel, geom.height)
    }

    private fun measureScheduleContent(geom: CardGeometry, schedule: DaySchedule) {
        val isToday = engine.selectedDayOffset == 0
        var y = 22.0 + 24.0 + 18.0 // editorial header (22 top + 24 title + 18 group gap)
        var nowY: Double? = null

        if (schedule.totalCount == 0) {
            if (isToday) {
                nowY = y + 20.0
                y += 40.0
            }
            y += 72.0
        } else {
            if (schedule.past.isNotEmpty()) {
                if (isToday && engine.collapsePast) {
                    y += 36.0
                } else {
                    for (ev in schedule.past) {
                        y += 36.0 + if (ev.id == expandedEventId) expandedHeight(ev, geom.width - 108.0) else 0.0
                    }
                }
            }
            if (isToday) {
                val ong = schedule.ongoing
                if (ong != null) {
                    nowY = y + 25.0
                    y += 90.0 + if (ong.id == expandedEventId) expandedHeight(ong, geom.width - 126.0) else 0.0
                } else {
                    nowY = y + 20.0
                    y += 40.0
                }
            }
            for (ev in schedule.upcoming) {
                y += 62.0 + if (ev.id == expandedEventId) expandedHeight(ev, geom.width - 108.0) else 0.0
            }
            y += 34.0 // footer "今日共 N 项"
        }
        lastNowContentYDp = nowY
        lastContentHeightDp = y + CardGeometry.DOCK_HEIGHT_DP + 14.0
    }

    private fun expandedHeight(ev: CalendarEvent, availW: Double): Double {
        val hasNote = ev.note.isNotBlank()
        return if (hasNote) 56.0 else 36.0
    }

    // --- Touch Routing ---

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val geom = geometry()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                activePointer = e.getPointerId(0)
                val x = e.x / d.toDouble()
                val y = e.y / d.toDouble()
                downX = x; downY = y; lastX = x; lastY = y; touchMoved = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(e) }

                touchZone = when {
                    monthPickerOpen -> TouchZone.PICKER
                    geom.containsOrb(x, y) -> {
                        engine.beginSuperDrag()
                        TouchZone.SUPER
                    }
                    geom.containsDock(x, y) -> {
                        engine.beginTapeDrag()
                        TouchZone.TAPE
                    }
                    geom.containsCard(x, y) -> {
                        engine.beginScrollDrag()
                        TouchZone.TIMELINE
                    }
                    else -> TouchZone.NONE
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch safety: never trigger create/delete on secondary contact.
                cancelActiveTouch()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (activePointer == -1) return true
                val idx = e.findPointerIndex(activePointer)
                if (idx < 0) { cancelActiveTouch(); return true }
                velocityTracker?.addMovement(e)
                val x = e.getX(idx) / d.toDouble()
                val y = e.getY(idx) / d.toDouble()
                val dx = x - lastX
                val dy = y - lastY
                if (hypot(x - downX, y - downY) > 5.0) touchMoved = true
                lastX = x; lastY = y

                when (touchZone) {
                    TouchZone.SUPER -> {
                        if (touchMoved) {
                            val armedFlipped = engine.updateSuperPull(y - downY)
                            if (armedFlipped && engine.superArmed) tickHaptic(confirm = false)
                            invalidate()
                        }
                    }
                    TouchZone.TAPE -> {
                        if (touchMoved) {
                            val dayChanged = engine.dragTape(dx, geom.slotDp)
                            if (dayChanged) {
                                expandedEventId = null
                                engine.resetDayScroll()
                                tickHaptic()
                                emitStatus()
                            }
                            updateGeometryAndDisplacement()
                            invalidate()
                        }
                    }
                    TouchZone.TIMELINE -> {
                        if (touchMoved) {
                            engine.dragScroll(dy)
                            updateGeometryAndDisplacement()
                            startAnim()
                            invalidate()
                        }
                    }
                    TouchZone.PICKER, TouchZone.NONE -> {}
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (activePointer == -1) return true
                val idx = e.findPointerIndex(activePointer)
                val upX = if (idx >= 0) e.getX(idx) / d.toDouble() else lastX
                val upY = if (idx >= 0) e.getY(idx) / d.toDouble() else lastY
                velocityTracker?.addMovement(e)
                velocityTracker?.computeCurrentVelocity(1000)
                val vxDp = (velocityTracker?.getXVelocity(activePointer) ?: 0f) / d.toDouble()
                val vyDp = (velocityTracker?.getYVelocity(activePointer) ?: 0f) / d.toDouble()
                val zone = touchZone
                val moved = touchMoved
                cleanupTouch()

                when (zone) {
                    TouchZone.PICKER -> handlePickerTap(upX, upY)
                    TouchZone.SUPER -> {
                        val armed = engine.releaseSuperDrag()
                        startAnim()
                        if (armed) {
                            tickHaptic(confirm = true)
                            val nextHour = min(22, ((nowMinutes() + 59) / 60).coerceAtLeast(8))
                            onRequestCreate(selectedDate(), nextHour * 60)
                        } else if (!moved) {
                            onSuperTap()
                        }
                        invalidate()
                    }
                    TouchZone.TAPE -> {
                        if (!moved) {
                            // Clean tap on a visible numeral smoothly glides that day to center
                            val relSlots = ((upX - geom.orbX) / geom.slotDp).roundToInt()
                            val target = (engine.dayFloat.roundToInt() + relSlots)
                                .coerceIn(engine.minDayOffset, engine.maxDayOffset)
                            engine.selectDayOffset(target, animate = motionEnabled(), briefPreview = true)
                            expandedEventId = null
                            engine.resetDayScroll()
                            tickHaptic()
                            emitStatus()
                        } else {
                            engine.releaseTape(vxDp, animate = motionEnabled(), slotDp = geom.slotDp)
                        }
                        startAnim()
                        invalidate()
                    }
                    TouchZone.TIMELINE -> {
                        if (!moved) {
                            engine.releaseScroll(0.0)
                            handleTimelineTap(upX, upY)
                        } else {
                            engine.releaseScroll(vyDp)
                            startAnim()
                        }
                        invalidate()
                    }
                    TouchZone.NONE -> {}
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelActiveTouch()
                return true
            }
        }
        return true
    }

    private fun cancelActiveTouch() {
        when (touchZone) {
            TouchZone.SUPER -> engine.cancelSuperDrag()
            TouchZone.TAPE -> engine.releaseTape(0.0, animate = motionEnabled())
            TouchZone.TIMELINE -> engine.releaseScroll(0.0)
            else -> {}
        }
        cleanupTouch()
        startAnim()
        invalidate()
    }

    private fun cleanupTouch() {
        activePointer = -1
        touchZone = TouchZone.NONE
        touchMoved = false
        velocityTracker?.recycle()
        velocityTracker = null
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun onSuperTap() {
        if (engine.selectedDayOffset != 0 || engine.displacement != NowDisplacement.GROUNDED) {
            returnToNow()
            tickHaptic()
        } else {
            engine.collapsePast = !engine.collapsePast
            updateGeometryAndDisplacement()
            tickHaptic()
            invalidate()
        }
    }

    private fun handleTimelineTap(x: Double, y: Double) {
        val xf = x.toFloat()
        val yf = y.toFloat()
        // Check highest-z targets first (floating island -> remove pills -> rows -> inline header)
        for (i in hitTargets.lastIndex downTo 0) {
            val t = hitTargets[i]
            if (!t.rect.contains(xf, yf)) continue
            when (t.kind) {
                "header", "island" -> {
                    val dt = selectedDate()
                    pickerYear = dt.year
                    pickerMonth = dt.monthValue
                    monthPickerOpen = !monthPickerOpen
                    tickHaptic()
                    return
                }
                "expand_past" -> {
                    engine.collapsePast = false
                    updateGeometryAndDisplacement()
                    tickHaptic()
                    return
                }
                "remove" -> {
                    if (store.remove(t.payload)) {
                        expandedEventId = null
                        onStoreChanged()
                        updateGeometryAndDisplacement()
                        tickHaptic()
                    }
                    return
                }
                "event" -> {
                    expandedEventId = if (expandedEventId == t.payload) null else t.payload
                    updateGeometryAndDisplacement()
                    return
                }
            }
        }
    }

    private fun handlePickerTap(x: Double, y: Double) {
        val xf = x.toFloat()
        val yf = y.toFloat()
        for (i in hitTargets.lastIndex downTo 0) {
            val t = hitTargets[i]
            if (!t.rect.contains(xf, yf)) continue
            when (t.kind) {
                "picker_prev" -> {
                    val ym = LocalDate.of(pickerYear, pickerMonth, 1).minusMonths(1)
                    pickerYear = ym.year; pickerMonth = ym.monthValue
                    invalidate(); return
                }
                "picker_next" -> {
                    val ym = LocalDate.of(pickerYear, pickerMonth, 1).plusMonths(1)
                    pickerYear = ym.year; pickerMonth = ym.monthValue
                    invalidate(); return
                }
                "picker_day" -> {
                    val chosen = LocalDate.parse(t.payload)
                    val offset = CalendarFormat.dayOffset(store.today, chosen)
                        .coerceIn(engine.minDayOffset, engine.maxDayOffset)
                    monthPickerOpen = false
                    expandedEventId = null
                    engine.selectDayOffset(offset, animate = motionEnabled(), briefPreview = true)
                    engine.resetDayScroll()
                    tickHaptic()
                    emitStatus()
                    startAnim()
                    invalidate()
                    return
                }
                "picker_box" -> return // tap inside box without hitting a control keeps it open
            }
        }
        monthPickerOpen = false
        invalidate()
    }

    // --- Native Canvas Rendering ---

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(paper)
        if (width <= 0 || height <= 0) return

        val geom = geometry()
        val dt = selectedDate()
        val schedule = store.scheduleFor(dt, nowMinutes())
        measureScheduleContent(geom, schedule)
        engine.updateScrollBounds(lastContentHeightDp, geom.height)
        engine.updateNowDisplacement(lastNowContentYDp?.let { it - engine.visualScrollY }, geom.height)
        hitTargets.clear()

        c.save()
        c.scale(d, d)

        val l = geom.left.toFloat()
        val t = geom.top.toFloat()
        val r = geom.right.toFloat()
        val b = geom.bottom.toFloat()
        val rad = geom.radius.toFloat()
        cardRect.set(l, t, r, b)

        // LAYER 0: Sovereign Card refined two-step downward elevation (crisp contact + soft lift, zero muddy halo)
        shadowPen.reset()
        shadowPen.isAntiAlias = true
        shadowPen.style = Paint.Style.FILL
        shadowPen.color = cardSurface
        shadowPen.setShadowLayer(18f, 0f, 8f, Color.argb(14, 0, 0, 0))
        c.drawRoundRect(cardRect, rad, rad, shadowPen)
        shadowPen.setShadowLayer(4f, 0f, 1.5f, Color.argb(10, 0, 0, 0))
        c.drawRoundRect(cardRect, rad, rad, shadowPen)
        shadowPen.clearShadowLayer()

        // LAYER 1: Clipped Sovereign Card interior (bulletproof R28 concentric clip)
        cardPath.reset()
        cardPath.addRoundRect(cardRect, rad, rad, Path.Direction.CW)
        val clipSave = c.save()
        c.clipPath(cardPath)
        pen.style = Paint.Style.FILL
        pen.color = cardSurface
        c.drawRect(cardRect, pen)

        drawTimelineStream(c, geom, dt, schedule)
        drawTopFloatingIsland(c, geom, dt)
        drawFlushBottomDock(c, geom)
        drawSuperOrb(c, geom, dt)
        if (monthPickerOpen) drawMonthPicker(c, geom, dt)

        c.restoreToCount(clipSave)

        // Whisper perimeter hairline outside clip so rounded border is crisp on pure paper
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.6f
        pen.color = cardBorder
        c.drawRoundRect(cardRect, rad, rad, pen)

        c.restore()
    }

    private fun drawTimelineStream(c: Canvas, geom: CardGeometry, dt: LocalDate, schedule: DaySchedule) {
        val isToday = engine.selectedDayOffset == 0
        val nowM = nowMinutes()
        val nowStr = CalendarFormat.hhmm(nowM)
        val scroll = engine.visualScrollY.toFloat()
        val contentLeft = (geom.left + 22.0).toFloat()
        val contentRight = (geom.right - 20.0).toFloat()
        val timeRight = contentLeft + 41f
        val spineX = contentLeft + 52f
        val bodyLeft = contentLeft + 70f

        val baseTop = geom.top.toFloat() - scroll
        var y = baseTop + 22f

        // 1. Scrollable Editorial Date Heading with clear group separation (Proximity Law)
        val dateText = CalendarFormat.monthDayCn(dt)
        val weekText = CalendarFormat.weekdayCn(dt)
        pen.style = Paint.Style.FILL
        pen.typeface = mediumFace
        pen.textSize = 23f
        pen.letterSpacing = -0.028f
        pen.textAlign = Paint.Align.LEFT
        pen.fontFeatureSettings = "tnum"
        pen.color = ink
        val dateWidth = pen.measureText(dateText)
        c.drawText(dateText, contentLeft, y + 21f, pen)

        pen.letterSpacing = 0f
        pen.typeface = normalFace
        pen.textSize = 13.5f
        pen.color = ink2
        val weekWidth = pen.measureText(weekText)
        c.drawText(weekText, contentLeft + dateWidth + 9f, y + 21f, pen)

        if (y + 30f > geom.top && y < geom.dockTop) {
            hitTargets.add(HitTarget(RectF(contentLeft - 4f, y - 4f, contentLeft + dateWidth + weekWidth + 16f, y + 30f), "header"))
        }
        y += 42f

        val spineStartY = y + 17f
        val nowNodeY = lastNowContentYDp?.let { geom.top.toFloat() - scroll + it.toFloat() }
        val footerDotY = geom.top.toFloat() - scroll + (lastContentHeightDp - CardGeometry.DOCK_HEIGHT_DP - 14.0 - 16.0).toFloat()

        // 2. Continuous Vertical Hairline Spine + Elapsed Vermilion Thread
        if (schedule.totalCount > 0 && footerDotY > spineStartY) {
            pen.style = Paint.Style.STROKE
            pen.strokeCap = Paint.Cap.ROUND
            pen.strokeWidth = 1f
            pen.color = spineColor
            c.drawLine(spineX, spineStartY, spineX, footerDotY, pen)
        }
        if (schedule.totalCount > 0 && isToday && nowNodeY != null && nowNodeY > spineStartY) {
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 1.5f
            pen.color = accentElapsed
            c.drawLine(spineX, spineStartY, spineX, nowNodeY, pen)
        }

        // Empty Day
        if (schedule.totalCount == 0) {
            if (isToday) {
                drawStandaloneNowRow(c, y, timeRight, spineX, bodyLeft, contentRight, nowStr, null)
                y += 40f
            }
            drawHollowOrDotNode(c, spineX, y + 20f, 3f, ink3, hollow = false)
            pen.style = Paint.Style.FILL
            pen.typeface = normalFace
            pen.textSize = 15f
            pen.color = ink2
            pen.textAlign = Paint.Align.LEFT
            c.drawText("今日暂无安排", bodyLeft, y + 20f, pen)
            pen.textSize = 13f
            pen.color = ink3
            c.drawText("向上拖动底部 Now 即可快速新建", bodyLeft, y + 39f, pen)
            return
        }

        // 3. Past Events (or compact collapsed line)
        if (schedule.past.isNotEmpty()) {
            if (isToday && engine.collapsePast) {
                val cy = y + 17f
                drawRightText(c, CalendarFormat.hhmm(schedule.past.first().startMin), timeRight, cy + 4.5f, 12.5f, ink3, false)
                drawHollowOrDotNode(c, spineX, cy, 3f, accent, hollow = true)
                pen.style = Paint.Style.FILL
                pen.typeface = normalFace
                pen.textSize = 13f
                pen.color = ink3
                pen.textAlign = Paint.Align.LEFT
                c.drawText("已过 ${schedule.past.size} 项 · 展开", bodyLeft, cy + 4.5f, pen)
                hitTargets.add(HitTarget(RectF(bodyLeft - 4f, y, contentRight, y + 34f), "expand_past"))
                y += 36f
            } else {
                for (ev in schedule.past) {
                    val cy = y + 17f
                    drawRightText(c, CalendarFormat.hhmm(ev.startMin), timeRight, cy + 4.5f, 12.5f, ink3, false)
                    drawHollowOrDotNode(c, spineX, cy, 3f, ink3, hollow = true)
                    pen.style = Paint.Style.FILL
                    pen.typeface = normalFace
                    pen.textSize = 14.5f
                    pen.color = ink3
                    pen.textAlign = Paint.Align.LEFT
                    c.drawText(ellipsize(ev.title, contentRight - bodyLeft, pen), bodyLeft, cy + 5f, pen)
                    var rowH = 36f
                    if (ev.id == expandedEventId) {
                        rowH += drawInlineDetails(c, ev, bodyLeft, y + 34f, contentRight)
                    }
                    if (y + rowH > geom.top && y < geom.dockTop) {
                        hitTargets.add(HitTarget(RectF(bodyLeft - 6f, y, contentRight, y + rowH), "event", ev.id))
                    }
                    y += rowH
                }
            }
        }

        // 4. Live NOW Anchor — Clean Tonal Inset Container (ZERO nested drop shadow / card-in-card clutter!)
        if (isToday) {
            val ong = schedule.ongoing
            if (ong != null) {
                val cy = y + 25f
                drawRightText(c, nowStr, timeRight, cy + 4.5f, 13f, accent, true)
                drawHollowOrDotNode(c, spineX, cy, 4f, accent, hollow = false)

                val expH = if (ong.id == expandedEventId) expandedHeight(ong, (contentRight - bodyLeft - 28f).toDouble()).toFloat() else 0f
                val cardH = 74f + expH
                tempRect.set(bodyLeft - 4f, y + 8f, contentRight, y + 8f + cardH)

                pen.style = Paint.Style.FILL
                pen.color = tonalSurface
                c.drawRoundRect(tempRect, 16f, 16f, pen)

                val padL = tempRect.left + 14f
                val padR = tempRect.right - 14f
                pen.style = Paint.Style.FILL
                pen.typeface = mediumFace
                pen.textSize = 15f
                pen.color = ink
                pen.textAlign = Paint.Align.LEFT
                c.drawText(ellipsize(ong.title, padR - padL, pen), padL, tempRect.top + 25f, pen)

                val rem = (ong.endMin - nowM).coerceAtLeast(1)
                val remText = "剩 $rem 分钟"
                pen.textSize = 12.5f
                pen.typeface = mediumFace
                pen.color = accent
                val remW = pen.measureText(remText)
                pen.textAlign = Paint.Align.RIGHT
                c.drawText(remText, padR, tempRect.top + 45f, pen)

                pen.typeface = normalFace
                pen.color = ink2
                pen.textAlign = Paint.Align.LEFT
                val sub = ong.location.ifBlank { "${CalendarFormat.hhmm(ong.startMin)} – ${CalendarFormat.hhmm(ong.endMin)}" }
                c.drawText(ellipsize(sub, (padR - padL - remW - 10f).coerceAtLeast(40f), pen), padL, tempRect.top + 45f, pen)

                // Crisp inset 2.4dp vermilion progress bar
                val pct = ((nowM - ong.startMin).toFloat() / ong.durationMin.toFloat()).coerceIn(0.06f, 0.94f)
                val barY = tempRect.top + 60f
                pen.style = Paint.Style.FILL
                pen.color = accentTrack
                c.drawRoundRect(padL, barY, padR, barY + 2.4f, 1.2f, 1.2f, pen)
                pen.color = accent
                c.drawRoundRect(padL, barY, padL + (padR - padL) * pct, barY + 2.4f, 1.2f, 1.2f, pen)

                if (ong.id == expandedEventId) {
                    drawInlineDetails(c, ong, padL, tempRect.top + 70f, padR)
                }
                if (tempRect.bottom > geom.top && tempRect.top < geom.dockTop) {
                    hitTargets.add(HitTarget(RectF(tempRect), "event", ong.id))
                }
                y += 90f + expH
            } else {
                drawStandaloneNowRow(c, y, timeRight, spineX, bodyLeft, contentRight, nowStr, schedule.upcoming.firstOrNull())
                y += 40f
            }
        }

        // 5. Upcoming Borderless Rows with Whisper Inset Hairlines
        for ((idx, ev) in schedule.upcoming.withIndex()) {
            val cy = y + 21f
            drawRightText(c, CalendarFormat.hhmm(ev.startMin), timeRight, cy + 4.5f, 13f, ink2, false)
            drawHollowOrDotNode(c, spineX, cy, 3f, Color.argb(165, 29, 29, 29), hollow = false)

            pen.style = Paint.Style.FILL
            pen.typeface = mediumFace
            pen.textSize = 15f
            pen.color = ink
            pen.textAlign = Paint.Align.LEFT
            c.drawText(ellipsize(ev.title, contentRight - bodyLeft, pen), bodyLeft, y + 26f, pen)

            pen.typeface = normalFace
            pen.textSize = 12.5f
            pen.color = ink2
            val dur = CalendarFormat.durationCn(ev.durationMin)
            val meta = if (ev.location.isNotBlank()) "${ev.location} · $dur" else dur
            c.drawText(ellipsize(meta, contentRight - bodyLeft, pen), bodyLeft, y + 45f, pen)

            var rowH = 62f
            if (ev.id == expandedEventId) {
                rowH += drawInlineDetails(c, ev, bodyLeft, y + 56f, contentRight)
            }
            if (idx < schedule.upcoming.lastIndex) {
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = 0.6f
                pen.color = hairline
                c.drawLine(bodyLeft, y + rowH - 0.5f, contentRight, y + rowH - 0.5f, pen)
            }
            if (y + rowH > geom.top && y < geom.dockTop) {
                hitTargets.add(HitTarget(RectF(bodyLeft - 6f, y, contentRight, y + rowH), "event", ev.id))
            }
            y += rowH
        }

        // 6. Quiet Day Summary Footer
        val fDotY = y + 18f
        drawHollowOrDotNode(c, spineX, fDotY, 2f, Color.argb(145, 174, 174, 178), hollow = false)
        pen.style = Paint.Style.FILL
        pen.typeface = normalFace
        pen.textSize = 12f
        pen.color = ink3
        pen.textAlign = Paint.Align.LEFT
        c.drawText("${if (isToday) "今日" else "当日"}共 ${schedule.totalCount} 项", bodyLeft, fDotY + 4f, pen)
    }

    private fun drawStandaloneNowRow(
        c: Canvas, y: Float, timeRight: Float, spineX: Float, bodyLeft: Float, contentRight: Float,
        nowStr: String, nextEv: CalendarEvent?
    ) {
        val cy = y + 20f
        drawRightText(c, nowStr, timeRight, cy + 4.5f, 13f, accent, true)
        drawHollowOrDotNode(c, spineX, cy, 4f, accent, hollow = false)
        val label = when {
            nextEv != null && nextEv.startMin > nowMinutes() -> "${CalendarFormat.durationCn(nextEv.startMin - nowMinutes())}后开始"
            nextEv == null -> "今日日程已结束"
            else -> "此刻"
        }
        pen.style = Paint.Style.FILL
        pen.typeface = mediumFace
        pen.textSize = 13f
        pen.color = accent
        pen.textAlign = Paint.Align.LEFT
        c.drawText(label, bodyLeft, cy + 4.5f, pen)
        val lw = pen.measureText(label)
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 1f
        pen.color = Color.argb(62, 224, 58, 43)
        c.drawLine(bodyLeft + lw + 10f, cy, contentRight, cy, pen)
    }

    private fun drawInlineDetails(c: Canvas, ev: CalendarEvent, left: Float, top: Float, right: Float): Float {
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.6f
        pen.color = hairline
        c.drawLine(left, top, right, top, pen)
        var cy = top + 16f
        if (ev.note.isNotBlank()) {
            pen.style = Paint.Style.FILL
            pen.typeface = normalFace
            pen.textSize = 12.5f
            pen.color = ink2
            pen.textAlign = Paint.Align.LEFT
            c.drawText(ellipsize(ev.note, right - left, pen), left, cy, pen)
            cy += 20f
        }
        pen.style = Paint.Style.FILL
        pen.typeface = normalFace
        pen.textSize = 12f
        pen.color = ink3
        pen.textAlign = Paint.Align.LEFT
        c.drawText("${CalendarFormat.hhmm(ev.startMin)} – ${CalendarFormat.hhmm(ev.endMin)}", left, cy + 4f, pen)

        // Subtle vermilion remove pill
        val pillW = 44f
        val pillH = 22f
        val pillRect = RectF(right - pillW, cy - 11f, right, cy - 11f + pillH)
        pen.color = accentSoft
        c.drawRoundRect(pillRect, 11f, 11f, pen)
        pen.typeface = mediumFace
        pen.textSize = 12f
        pen.color = accent
        pen.textAlign = Paint.Align.CENTER
        c.drawText("移除", pillRect.centerX(), pillRect.centerY() + 4f, pen)
        hitTargets.add(HitTarget(RectF(pillRect.left - 6f, pillRect.top - 4f, pillRect.right + 4f, pillRect.bottom + 4f), "remove", ev.id))
        return if (ev.note.isNotBlank()) 56f else 36f
    }

    private fun drawTopFloatingIsland(c: Canvas, geom: CardGeometry, dt: LocalDate) {
        val p = engine.islandProgress.toFloat()
        if (p <= 0.01f) return

        // Short 42dp silky white feather at the very top curve so scrolling text dissolves
        // gracefully before entering the floating island zone (never harshly amputated!).
        val fadeH = 44f
        val topY = geom.top.toFloat()
        pen.style = Paint.Style.FILL
        pen.shader = LinearGradient(
            0f, topY, 0f, topY + fadeH,
            intArrayOf(
                Color.argb((255 * p).roundToInt(), 255, 255, 255),
                Color.argb((240 * p).roundToInt(), 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(geom.left.toFloat(), topY, geom.right.toFloat(), topY + fadeH, pen)
        pen.shader = null

        val dateStr = CalendarFormat.monthDayCn(dt)
        val weekStr = CalendarFormat.weekdayCn(dt)
        pen.typeface = mediumFace
        pen.textSize = 12.5f
        val wDate = pen.measureText(dateStr)
        pen.typeface = normalFace
        pen.textSize = 12f
        val wWeek = pen.measureText(weekStr)
        val pillW = wDate + wWeek + 36f
        val pillH = CardGeometry.TOP_ISLAND_HEIGHT_DP.toFloat()
        val cx = ((geom.left + geom.right) * 0.5).toFloat()
        val top = (geom.top + CardGeometry.TOP_ISLAND_TOP_DP).toFloat() - (1f - p) * 10f
        val scale = 0.94f + 0.06f * p

        val save = c.save()
        c.scale(scale, scale, cx, top + pillH * 0.5f)
        tempRect.set(cx - pillW * 0.5f, top, cx + pillW * 0.5f, top + pillH)

        // Clean tonal pill (zero heavy shadow box)
        pen.style = Paint.Style.FILL
        pen.color = Color.argb((255 * p).roundToInt(), Color.red(islandBg), Color.green(islandBg), Color.blue(islandBg))
        c.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, pen)

        val baseY = tempRect.centerY() + 4.2f
        val startX = tempRect.left + 12f
        pen.style = Paint.Style.FILL
        pen.textAlign = Paint.Align.LEFT
        pen.typeface = mediumFace
        pen.textSize = 12.5f
        pen.color = Color.argb((255 * p).roundToInt(), 29, 29, 29)
        c.drawText(dateStr, startX, baseY, pen)

        pen.typeface = normalFace
        pen.textSize = 11f
        pen.color = Color.argb((255 * p).roundToInt(), 174, 174, 178)
        c.drawText("·", startX + wDate + 4.5f, baseY - 0.5f, pen)

        pen.textSize = 12f
        pen.color = Color.argb((255 * p).roundToInt(), 110, 110, 115)
        c.drawText(weekStr, startX + wDate + 12f, baseY, pen)

        c.restoreToCount(save)

        if (p > 0.4f) {
            hitTargets.add(HitTarget(RectF(tempRect.left - 8f, tempRect.top - 6f, tempRect.right + 8f, tempRect.bottom + 6f), "island"))
        }
    }

    private fun drawFlushBottomDock(c: Canvas, geom: CardGeometry) {
        val dl = geom.left.toFloat()
        val dt = geom.dockTop.toFloat()
        val dr = geom.right.toFloat()
        val db = geom.bottom.toFloat()
        val dw = dr - dl

        // Pure Apple / Material 3 tonal surface separation — ZERO hard horizontal divider rule!
        pen.style = Paint.Style.FILL
        pen.color = dockBg
        c.drawRect(dl, dt, dr, db, pen)

        // Continuous date numerals inside a narrow compositing layer with WheelLab's smooth DST_IN edge mask
        val layer = c.saveLayer(dl, dt, dr, db, null)
        val centerIdx = engine.dayFloat.roundToInt()
        val lo = max(engine.minDayOffset, centerIdx - 5)
        val hi = min(engine.maxDayOffset, centerIdx + 5)
        val textY = geom.orbY.toFloat() + 5f

        pen.style = Paint.Style.FILL
        pen.textAlign = Paint.Align.CENTER
        pen.textSize = 14f
        pen.fontFeatureSettings = "tnum"

        for (dayOff in lo..hi) {
            val x = (geom.orbX + (dayOff - engine.dayFloat) * geom.slotDp).toFloat()
            if (x < dl - 24f || x > dr + 24f) continue
            val cellAlpha = engine.tapeCellOpacity(dayOff)
            if (cellAlpha <= 0.01) continue

            val isTodayCell = dayOff == 0
            val baseColor = when {
                isTodayCell -> accent
                engine.tapeCellPrimary(dayOff) -> ink
                else -> ink2
            }
            pen.typeface = if (isTodayCell) mediumFace else normalFace
            pen.color = Color.argb((255.0 * cellAlpha).roundToInt().coerceIn(0, 255),
                Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            val label = CalendarFormat.tapeLabel(store.today.plusDays(dayOff.toLong()))
            c.drawText(label, x, textY, pen)
        }

        // Smooth edge fade identical to WheelView.applyEdgeMask
        if (dockMaskWidth != dw || dockMaskLeft != dl) {
            dockMaskWidth = dw
            dockMaskLeft = dl
            val span = (28f / dw).coerceAtMost(0.45f)
            val stops = floatArrayOf(0f, span * 0.25f, span * 0.5f, span * 0.75f, span,
                1f - span, 1f - span * 0.75f, 1f - span * 0.5f, 1f - span * 0.25f, 1f)
            val alphas = intArrayOf(0, 40, 128, 215, 255, 255, 215, 128, 40, 0)
            dockMaskPaint.shader = LinearGradient(dl, 0f, dr, 0f,
                IntArray(alphas.size) { Color.argb(alphas[it], 0, 0, 0) }, stops, Shader.TileMode.CLAMP)
        }
        c.drawRect(dl, dt, dr, db, dockMaskPaint)
        c.restoreToCount(layer)
    }

    private fun drawSuperOrb(c: Canvas, geom: CardGeometry, dt: LocalDate) {
        val mode = engine.superMode
        val pull = engine.superPullDp.toFloat()
        val cx = geom.orbX.toFloat()
        val cy = geom.orbY.toFloat() + pull
        val scale = if (pull < 0f) 1f + min(0.08f, abs(pull) / 480f) else 1f
        val r = geom.orbRadius.toFloat() * scale

        // Floating upward-drag armed hint pill ("松手新建日程")
        if (engine.superArmed) {
            val hint = "松手新建日程"
            pen.typeface = mediumFace
            pen.textSize = 12f
            val hw = pen.measureText(hint) + 26f
            val hh = 28f
            val hy = cy - r - 12f - hh
            tempRect.set(cx - hw * 0.5f, hy, cx + hw * 0.5f, hy + hh)
            shadowPen.reset()
            shadowPen.isAntiAlias = true
            shadowPen.style = Paint.Style.FILL
            shadowPen.color = solidBg
            shadowPen.setShadowLayer(10f, 0f, 4f, Color.argb(40, 0, 0, 0))
            c.drawRoundRect(tempRect, hh * 0.5f, hh * 0.5f, shadowPen)
            shadowPen.clearShadowLayer()
            pen.style = Paint.Style.FILL
            pen.color = Color.WHITE
            pen.textAlign = Paint.Align.CENTER
            c.drawText(hint, cx, tempRect.centerY() + 4.2f, pen)
        }

        val groundedWhite = mode == SuperVisualMode.GROUNDED ||
            (mode == SuperVisualMode.SCRUBBING && engine.selectedDayOffset == 0)

        shadowPen.reset()
        shadowPen.isAntiAlias = true
        shadowPen.style = Paint.Style.FILL
        shadowPen.color = if (groundedWhite) cardSurface else solidBg
        shadowPen.setShadowLayer(
            if (groundedWhite) 7f else 10f,
            0f,
            if (groundedWhite) 2f else 3.5f,
            Color.argb(if (groundedWhite) 22 else 44, 0, 0, 0)
        )
        c.drawCircle(cx, cy, r, shadowPen)
        shadowPen.clearShadowLayer()

        if (groundedWhite) {
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 0.6f
            pen.color = Color.argb(20, 0, 0, 0)
            c.drawCircle(cx, cy, r, pen)
        }

        // Single crisp centered element per state (zero multi-row clutter)
        when (mode) {
            SuperVisualMode.ARMED -> {
                pen.style = Paint.Style.STROKE
                pen.strokeCap = Paint.Cap.ROUND
                pen.strokeWidth = 2f
                pen.color = Color.WHITE
                c.drawLine(cx - 6f, cy, cx + 6f, cy, pen)
                c.drawLine(cx, cy - 6f, cx, cy + 6f, pen)
            }
            SuperVisualMode.SCRUBBING -> {
                pen.style = Paint.Style.FILL
                pen.typeface = mediumFace
                pen.textSize = 15f
                pen.textAlign = Paint.Align.CENTER
                pen.fontFeatureSettings = "tnum"
                pen.color = if (groundedWhite) accent else Color.WHITE
                c.drawText("${dt.dayOfMonth}", cx, cy + 5.2f, pen)
            }
            SuperVisualMode.RETURN_UP, SuperVisualMode.RETURN_DOWN -> {
                val up = mode == SuperVisualMode.RETURN_UP
                pen.style = Paint.Style.STROKE
                pen.strokeCap = Paint.Cap.ROUND
                pen.strokeJoin = Paint.Join.ROUND
                pen.strokeWidth = 1.85f
                pen.color = Color.WHITE
                c.drawLine(cx, cy - 4.8f, cx, cy + 4.8f, pen)
                if (up) {
                    c.drawLine(cx - 4.2f, cy - 0.6f, cx, cy - 4.8f, pen)
                    c.drawLine(cx + 4.2f, cy - 0.6f, cx, cy - 4.8f, pen)
                } else {
                    c.drawLine(cx - 4.2f, cy + 0.6f, cx, cy + 4.8f, pen)
                    c.drawLine(cx + 4.2f, cy + 0.6f, cx, cy + 4.8f, pen)
                }
            }
            SuperVisualMode.RETURN_TODAY -> {
                pen.style = Paint.Style.FILL
                pen.typeface = mediumFace
                pen.textSize = 12.5f
                pen.textAlign = Paint.Align.CENTER
                pen.color = Color.WHITE
                c.drawText("Now", cx, cy + 4.4f, pen)
            }
            SuperVisualMode.GROUNDED -> {
                pen.style = Paint.Style.FILL
                pen.typeface = mediumFace
                pen.textSize = 12.5f
                pen.textAlign = Paint.Align.CENTER
                pen.color = accent
                c.drawText(if (engine.collapsePast) "全天" else "Now", cx, cy + 4.4f, pen)
            }
        }
    }

    private fun drawMonthPicker(c: Canvas, geom: CardGeometry, selDate: LocalDate) {
        val pl = (geom.left + 16.0).toFloat()
        val pr = (geom.right - 16.0).toFloat()
        val pt = (geom.top + 48.0).toFloat()
        val first = LocalDate.of(pickerYear, pickerMonth, 1)
        val firstOffset = first.dayOfWeek.value - 1 // Mon = 0 .. Sun = 6
        val daysInMonth = first.lengthOfMonth()
        val rows = ceil((firstOffset + daysInMonth) / 7.0).toInt()
        val cellH = 31f
        val pb = pt + 54f + rows * cellH + 10f
        val box = RectF(pl, pt, pr, pb)

        shadowPen.reset()
        shadowPen.isAntiAlias = true
        shadowPen.style = Paint.Style.FILL
        shadowPen.color = cardSurface
        shadowPen.setShadowLayer(18f, 0f, 8f, Color.argb(34, 0, 0, 0))
        c.drawRoundRect(box, 22f, 22f, shadowPen)
        shadowPen.clearShadowLayer()

        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.75f
        pen.color = cardBorder
        c.drawRoundRect(box, 22f, 22f, pen)
        hitTargets.add(HitTarget(RectF(box), "picker_box"))

        // Header row: YYYY年M月 + 上月 / 下月
        pen.style = Paint.Style.FILL
        pen.typeface = mediumFace
        pen.textSize = 13.5f
        pen.color = ink
        pen.textAlign = Paint.Align.LEFT
        c.drawText("${pickerYear}年${pickerMonth}月", pl + 16f, pt + 28f, pen)

        pen.typeface = normalFace
        pen.textSize = 12.5f
        pen.color = ink2
        pen.textAlign = Paint.Align.RIGHT
        c.drawText("下月", pr - 16f, pt + 28f, pen)
        c.drawText("上月", pr - 58f, pt + 28f, pen)
        hitTargets.add(HitTarget(RectF(pr - 88f, pt + 8f, pr - 48f, pt + 40f), "picker_prev"))
        hitTargets.add(HitTarget(RectF(pr - 46f, pt + 8f, pr - 6f, pt + 40f), "picker_next"))

        // 7-column day grid
        val innerL = pl + 12f
        val colW = (pr - pl - 24f) / 7f
        val gridTop = pt + 48f
        pen.textAlign = Paint.Align.CENTER
        pen.textSize = 13f
        pen.fontFeatureSettings = "tnum"

        for (day in 1..daysInMonth) {
            val slot = firstOffset + day - 1
            val col = slot % 7
            val row = slot / 7
            val cx = innerL + (col + 0.5f) * colW
            val cy = gridTop + (row + 0.5f) * cellH
            val date = LocalDate.of(pickerYear, pickerMonth, day)
            val isSel = date == selDate
            val isTod = date == store.today
            if (isSel) {
                pen.style = Paint.Style.FILL
                pen.color = if (isTod) accent else solidBg
                c.drawCircle(cx, cy, 13.5f, pen)
                pen.color = Color.WHITE
                pen.typeface = mediumFace
            } else {
                pen.color = if (isTod) accent else ink
                pen.typeface = if (isTod) mediumFace else normalFace
            }
            c.drawText("$day", cx, cy + 4.5f, pen)
            hitTargets.add(HitTarget(RectF(cx - colW * 0.5f, cy - cellH * 0.5f, cx + colW * 0.5f, cy + cellH * 0.5f), "picker_day", date.toString()))
        }
    }

    private fun drawHollowOrDotNode(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, hollow: Boolean) {
        // White cutout halo around spine line
        pen.style = Paint.Style.FILL
        pen.color = cardSurface
        c.drawCircle(cx, cy, r + 3.2f, pen)
        if (hollow) {
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 1.4f
            pen.color = color
            c.drawCircle(cx, cy, r, pen)
        } else {
            pen.style = Paint.Style.FILL
            pen.color = color
            c.drawCircle(cx, cy, r, pen)
        }
    }

    private fun drawRightText(c: Canvas, text: String, rightX: Float, baselineY: Float, size: Float, color: Int, medium: Boolean) {
        pen.style = Paint.Style.FILL
        pen.typeface = if (medium) mediumFace else normalFace
        pen.textSize = size
        pen.color = color
        pen.textAlign = Paint.Align.RIGHT
        pen.fontFeatureSettings = "tnum"
        c.drawText(text, rightX, baselineY, pen)
    }

    private fun ellipsize(text: String, maxWidth: Float, paint: Paint): String {
        if (maxWidth <= 8f || paint.measureText(text) <= maxWidth) return text
        var s = text
        while (s.length > 1 && paint.measureText("$s…") > maxWidth) s = s.dropLast(1)
        return "$s…"
    }
}
