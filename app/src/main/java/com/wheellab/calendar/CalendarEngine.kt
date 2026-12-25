package com.wheellab.calendar

import com.wheellab.gesture.CriticalMotion
import com.wheellab.gesture.QuinticMotion
import com.wheellab.gesture.RingEdge
import com.wheellab.gesture.WheelKinetics
import kotlin.math.*

enum class NowDisplacement { GROUNDED, ABOVE, BELOW, OTHER_DAY }

enum class SuperVisualMode { GROUNDED, RETURN_UP, RETURN_DOWN, RETURN_TODAY, SCRUBBING, ARMED }

/**
 * Pure dp geometry for the sovereign calendar card anchored directly on the
 * physical fingerprint center. The 59dp flush bottom dock conforms to the card
 * bottom R32 edge with zero dead void below, keeping the 46dp Super orb centered
 * at exactly (fingerX, fingerY) with 6.5dp top & bottom symmetry.
 */
data class CardGeometry(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val radius: Double,
    val dockTop: Double,
    val dockHeight: Double,
    val orbX: Double,
    val orbY: Double,
    val orbDiameter: Double
) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val orbRadius: Double get() = orbDiameter * 0.5
    val slotDp: Double get() = (width / 7.2).coerceIn(44.0, 56.0)
    val orbTopGapInDock: Double get() = (orbY - orbRadius) - dockTop
    val orbBottomGapInDock: Double get() = bottom - (orbY + orbRadius)

    fun containsCard(x: Double, y: Double): Boolean = x in left..right && y in top..bottom
    fun containsDock(x: Double, y: Double): Boolean = x in left..right && y in dockTop..bottom
    fun containsOrb(x: Double, y: Double): Boolean = hypot(x - orbX, y - orbY) <= orbRadius + 8.0

    companion object {
        const val SIDE_MARGIN_DP = 16.0
        const val CARD_RADIUS_DP = 28.0
        const val DOCK_HEIGHT_DP = 56.0
        const val ORB_DIAMETER_DP = 44.0
        const val SLOT_DP = 46.0
        const val TOP_ISLAND_HEIGHT_DP = 28.0
        const val TOP_ISLAND_TOP_DP = 8.0

        fun layout(canvasWidth: Double, canvasHeight: Double, fingerX: Double, fingerY: Double): CardGeometry {
            val w = canvasWidth.coerceAtLeast(240.0)
            val h = canvasHeight.coerceAtLeast(320.0)
            val margin = SIDE_MARGIN_DP.coerceAtMost(w * 0.06)
            val cardWidth = (w - margin * 2.0).coerceAtLeast(200.0)
            val halfDock = DOCK_HEIGHT_DP * 0.5
            // Lock bottom edge flush to the 56dp tonal dock centered on the physical fingerprint.
            val orbY = fingerY.coerceIn(DOCK_HEIGHT_DP + 140.0, h - halfDock - 6.0)
            val bottom = orbY + halfDock
            val dockTop = bottom - DOCK_HEIGHT_DP
            // Classical 1.54 portrait card proportion (matching optical vertical balance:
            // quiet ~14-15% upper framing against ~20% lower base below the fingerprint).
            val targetHeight = cardWidth * 1.54
            val minTop = 52.0.coerceAtMost((dockTop - 220.0).coerceAtLeast(12.0))
            val top = (bottom - targetHeight).coerceIn(minTop, (dockTop - 180.0).coerceAtLeast(minTop))
            val orbX = fingerX.coerceIn(margin + ORB_DIAMETER_DP, w - margin - ORB_DIAMETER_DP)
            return CardGeometry(
                left = margin,
                top = top,
                right = w - margin,
                bottom = bottom,
                radius = CARD_RADIUS_DP,
                dockTop = dockTop,
                dockHeight = DOCK_HEIGHT_DP,
                orbX = orbX,
                orbY = orbY,
                orbDiameter = ORB_DIAMETER_DP
            )
        }
    }
}

/**
 * Pure-Kotlin gesture & physics state machine for the calendar card:
 * - Continuous 1:1 horizontal date tape with analytic finite-time landing
 * - Vertical timeline scrolling with friction coast & elastic boundaries
 * - Upward rubber-band drag on the Super Now orb to invoke event creation
 * - Floating top island visibility & live Now displacement tracking
 */
class CalendarEngine(
    val minDayOffset: Int = -30,
    val maxDayOffset: Int = 30
) {
    // Horizontal date tape state
    var dayFloat: Double = 0.0; private set
    var selectedDayOffset: Int = 0; private set
    var tapeDragging: Boolean = false; private set
    var tapeScrubbing: Boolean = false; private set
    private var tapeFlightStart = 0.0
    private var tapeFlightVel = 0.0
    private var tapeFlightTarget = 0.0
    private var tapeFlightDuration = 0.0
    private var tapeFlightElapsed = 0.0
    private var tapeFlightActive = false
    private var tapeSettleHoldSec = 0.0

    // Vertical timeline scroll state (dp)
    var scrollY: Double = 0.0; private set
    var maxScrollY: Double = 0.0; private set
    var scrollVelocity: Double = 0.0; private set
    var scrollDragging: Boolean = false; private set
    private var scrollOverscroll: Double = 0.0
    private var scrollTarget: Double? = null

    // Top floating island (0..1 smooth progress)
    var islandVisible: Boolean = false; private set
    var islandProgress: Double = 0.0; private set

    // Super orb state & upward rubber-band drag
    var displacement: NowDisplacement = NowDisplacement.GROUNDED; private set
    var superDragging: Boolean = false; private set
    var superArmed: Boolean = false; private set
    var superPullDp: Double = 0.0; private set // negative = pulled upward
    private var superPullVel: Double = 0.0
    var collapsePast: Boolean = false

    val visualScrollY: Double get() = scrollY + scrollOverscroll

    val superMode: SuperVisualMode
        get() = when {
            superArmed -> SuperVisualMode.ARMED
            tapeScrubbing -> SuperVisualMode.SCRUBBING
            selectedDayOffset != 0 -> SuperVisualMode.RETURN_TODAY
            displacement == NowDisplacement.ABOVE -> SuperVisualMode.RETURN_UP
            displacement == NowDisplacement.BELOW -> SuperVisualMode.RETURN_DOWN
            else -> SuperVisualMode.GROUNDED
        }

    fun updateScrollBounds(contentHeightDp: Double, viewportHeightDp: Double) {
        maxScrollY = (contentHeightDp - viewportHeightDp).coerceAtLeast(0.0)
        if (!scrollDragging && scrollTarget == null) {
            scrollY = scrollY.coerceIn(0.0, maxScrollY)
        }
        updateIslandFlag()
    }

    fun updateNowDisplacement(nowRelTopDp: Double?, viewportHeightDp: Double) {
        displacement = when {
            selectedDayOffset != 0 -> NowDisplacement.OTHER_DAY
            nowRelTopDp == null -> NowDisplacement.GROUNDED
            nowRelTopDp < 44.0 -> NowDisplacement.ABOVE
            nowRelTopDp > viewportHeightDp - CardGeometry.DOCK_HEIGHT_DP - 5.0 -> NowDisplacement.BELOW
            else -> NowDisplacement.GROUNDED
        }
    }

    // --- Horizontal Date Tape ---

    fun beginTapeDrag() {
        tapeDragging = true
        tapeFlightActive = false
        tapeSettleHoldSec = 0.0
    }

    /** Move tape by horizontal finger delta in dp. Dragging left (dx < 0) advances into future days. */
    fun dragTape(deltaXDp: Double, slotDp: Double = CardGeometry.SLOT_DP): Boolean {
        if (!tapeDragging) return false
        tapeScrubbing = true
        val prevSelected = selectedDayOffset
        val next = (dayFloat - deltaXDp / slotDp.coerceAtLeast(32.0))
            .coerceIn(minDayOffset.toDouble(), maxDayOffset.toDouble())
        dayFloat = next
        selectedDayOffset = next.roundToInt().coerceIn(minDayOffset, maxDayOffset)
        return selectedDayOffset != prevSelected
    }

    /** Release tape with signed finger horizontal velocity (dp/s). */
    fun releaseTape(velocityXDpPerSec: Double, animate: Boolean = true, slotDp: Double = CardGeometry.SLOT_DP) {
        tapeDragging = false
        val dayVel = (-velocityXDpPerSec / slotDp.coerceAtLeast(32.0)).coerceIn(-18.0, 18.0)
        val projected = (dayFloat + dayVel * 0.16).roundToInt().coerceIn(minDayOffset, maxDayOffset)
        glideTapeTo(projected, dayVel, animate, briefPreview = true)
    }

    fun selectDayOffset(offset: Int, animate: Boolean = true, briefPreview: Boolean = true): Boolean {
        val target = offset.coerceIn(minDayOffset, maxDayOffset)
        val changed = target != selectedDayOffset
        glideTapeTo(target, 0.0, animate, briefPreview)
        return changed
    }

    private fun glideTapeTo(target: Int, initialVel: Double, animate: Boolean, briefPreview: Boolean) {
        val clamped = target.coerceIn(minDayOffset, maxDayOffset)
        selectedDayOffset = clamped
        if (!animate || (abs(clamped - dayFloat) < 0.005 && abs(initialVel) < 0.05)) {
            dayFloat = clamped.toDouble()
            tapeFlightActive = false
            tapeScrubbing = false
            tapeSettleHoldSec = 0.0
            return
        }
        tapeFlightStart = dayFloat
        tapeFlightVel = initialVel
        tapeFlightTarget = clamped.toDouble()
        tapeFlightDuration = (0.24 + min(0.18, abs(clamped - dayFloat) * 0.045)).coerceIn(0.22, 0.42)
        tapeFlightElapsed = 0.0
        tapeFlightActive = true
        tapeScrubbing = briefPreview
        tapeSettleHoldSec = if (briefPreview) 0.22 else 0.0
    }

    fun resetDayScroll() {
        scrollY = 0.0
        scrollOverscroll = 0.0
        scrollVelocity = 0.0
        scrollTarget = null
        updateIslandFlag()
    }

    // --- Vertical Timeline Scroll ---

    fun beginScrollDrag() {
        scrollDragging = true
        scrollVelocity = 0.0
        scrollTarget = null
    }

    /** Drag timeline vertically; finger moving up (dy < 0) increases scrollY. */
    fun dragScroll(deltaYDp: Double) {
        if (!scrollDragging) return
        val desired = scrollY + scrollOverscroll - deltaYDp
        val clamped = desired.coerceIn(0.0, maxScrollY)
        val over = desired - clamped
        scrollY = clamped
        scrollOverscroll = if (over == 0.0) 0.0 else sign(over) * 36.0 * abs(over) / (36.0 + abs(over))
        updateIslandFlag()
    }

    /** Release timeline with signed finger Y velocity (dp/s); upward flick (vy < 0) coasts downward. */
    fun releaseScroll(velocityYDpPerSec: Double) {
        scrollDragging = false
        scrollVelocity = (-velocityYDpPerSec).coerceIn(-3200.0, 3200.0)
        if (abs(scrollVelocity) < 45.0) scrollVelocity = 0.0
    }

    fun smoothScrollToTop(animate: Boolean = true) {
        if (!animate) {
            resetDayScroll()
            return
        }
        scrollDragging = false
        scrollVelocity = 0.0
        scrollTarget = 0.0
    }

    // --- Super Anchor Upward Drag ---

    fun beginSuperDrag() {
        superDragging = true
        superArmed = false
        superPullVel = 0.0
    }

    /** Update Super orb pull from total vertical finger delta (dy < 0 means upward). */
    fun updateSuperPull(totalDyDp: Double): Boolean {
        if (!superDragging) return false
        val prevArmed = superArmed
        if (totalDyDp < 0.0) {
            // Smooth rubber-band lift up to -52dp
            val raw = -totalDyDp * 0.72
            superPullDp = -52.0 * raw / (52.0 + raw * 0.35)
            superArmed = superPullDp <= -28.0
        } else {
            superPullDp = min(6.0, totalDyDp * 0.16)
            superArmed = false
        }
        return superArmed != prevArmed
    }

    /** Returns true if released while armed (should open New Event creator). */
    fun releaseSuperDrag(): Boolean {
        val triggered = superArmed
        superDragging = false
        superArmed = false
        return triggered
    }

    fun cancelSuperDrag() {
        superDragging = false
        superArmed = false
    }

    /** Advance all analytic animations by dt seconds. Returns true while more frames are needed. */
    fun tick(dtSeconds: Double): Boolean {
        val dt = dtSeconds.coerceIn(0.0, 0.05)
        var running = false

        // 1. Horizontal tape finite-time quintic landing
        if (tapeFlightActive) {
            tapeFlightElapsed += dt
            val sample = QuinticMotion.sample(
                tapeFlightElapsed, tapeFlightDuration,
                tapeFlightStart, tapeFlightVel, 0.0, tapeFlightTarget
            )
            dayFloat = sample.x
            selectedDayOffset = dayFloat.roundToInt().coerceIn(minDayOffset, maxDayOffset)
            if (tapeFlightElapsed >= tapeFlightDuration) {
                dayFloat = tapeFlightTarget
                selectedDayOffset = tapeFlightTarget.roundToInt()
                tapeFlightActive = false
                if (tapeScrubbing && tapeSettleHoldSec > 0.0) running = true
            } else {
                running = true
            }
        } else if (tapeScrubbing && !tapeDragging) {
            tapeSettleHoldSec -= dt
            if (tapeSettleHoldSec <= 0.0) {
                tapeScrubbing = false
            } else {
                running = true
            }
        }

        // 2. Vertical timeline coast / spring return
        if (!scrollDragging) {
            val target = scrollTarget
            if (target != null) {
                val s = CriticalMotion.step(scrollY, scrollVelocity, target, 18.0, dt)
                scrollY = s.position.coerceIn(0.0, maxScrollY)
                scrollVelocity = s.velocity
                if (abs(scrollY - target) < 0.4 && abs(scrollVelocity) < 4.0) {
                    scrollY = target
                    scrollVelocity = 0.0
                    scrollTarget = null
                } else {
                    running = true
                }
            } else if (abs(scrollOverscroll) > 0.25) {
                val s = CriticalMotion.step(scrollOverscroll, 0.0, 0.0, 22.0, dt)
                scrollOverscroll = if (abs(s.position) < 0.25) 0.0 else s.position
                scrollVelocity = 0.0
                if (scrollOverscroll != 0.0) running = true
            } else if (abs(scrollVelocity) > 8.0) {
                val friction = 4.6
                val decay = exp(-friction * dt)
                val step = scrollVelocity * (1.0 - decay) / friction
                val next = scrollY + step
                if (next < 0.0 || next > maxScrollY) {
                    scrollY = next.coerceIn(0.0, maxScrollY)
                    scrollOverscroll = ((next - scrollY) * 0.22).coerceIn(-18.0, 18.0)
                    scrollVelocity = 0.0
                    running = true
                } else {
                    scrollY = next
                    scrollVelocity *= decay
                    if (abs(scrollVelocity) > 8.0) running = true else scrollVelocity = 0.0
                }
            } else {
                scrollVelocity = 0.0
                scrollOverscroll = 0.0
            }
            updateIslandFlag()
        }

        // 3. Top floating island smooth fade/spring
        val islandTarget = if (islandVisible) 1.0 else 0.0
        if (abs(islandProgress - islandTarget) > 0.008) {
            val rate = 1.0 - exp(-dt / 0.065)
            islandProgress += (islandTarget - islandProgress) * rate
            if (abs(islandProgress - islandTarget) <= 0.008) islandProgress = islandTarget
            else running = true
        } else {
            islandProgress = islandTarget
        }

        // 4. Super orb spring settle back into flush dock
        if (!superDragging && (abs(superPullDp) > 0.15 || abs(superPullVel) > 1.0)) {
            val s = CriticalMotion.step(superPullDp, superPullVel, 0.0, 24.0, dt)
            superPullDp = s.position
            superPullVel = s.velocity
            if (abs(superPullDp) <= 0.15 && abs(superPullVel) <= 1.0) {
                superPullDp = 0.0
                superPullVel = 0.0
            } else {
                running = true
            }
        }

        return running
    }

    /** Optical distance tapering for tape numerals around center Super orb. */
    fun tapeCellOpacity(dayOffset: Int): Double {
        val dist = abs(dayOffset - dayFloat)
        return when {
            dist < 0.55 -> 0.0
            dist < 1.5 -> 0.92
            dist < 2.5 -> 0.72
            dist < 3.5 -> 0.46
            else -> 0.24
        }
    }

    /** Return whether a cell should use primary ink (adjacent ±1) vs secondary ink. */
    fun tapeCellPrimary(dayOffset: Int): Boolean = abs(dayOffset - dayFloat) < 1.5

    /** Optical smooth fade near left/right dock walls, reusing WheelLab's RingEdge.smooth. */
    fun dockEdgeAlpha(localX: Double, dockWidth: Double): Double {
        val fade = 28.0
        return RingEdge.smooth(min(localX, dockWidth - localX) / fade)
    }

    /** Smoothly settle all active animations immediately (when system animations are disabled). */
    fun settleImmediately() {
        if (tapeFlightActive) {
            dayFloat = tapeFlightTarget
            selectedDayOffset = tapeFlightTarget.roundToInt()
            tapeFlightActive = false
        }
        tapeScrubbing = false
        scrollTarget?.let { scrollY = it.coerceIn(0.0, maxScrollY); scrollTarget = null }
        scrollVelocity = 0.0
        scrollOverscroll = 0.0
        superPullDp = 0.0
        superPullVel = 0.0
        islandProgress = if (islandVisible) 1.0 else 0.0
    }

    private fun updateIslandFlag() {
        islandVisible = scrollY > 32.0
    }

    /** Normalized [0..1] progress of upward drag toward armed threshold. */
    fun superPullProgress(): Double = WheelKinetics.smooth((-superPullDp / 28.0).coerceIn(0.0, 1.0))
}
