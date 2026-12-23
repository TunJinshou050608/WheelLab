package com.wheellab.gesture

import kotlin.math.*

data class Point(val x: Double, val y: Double)
data class WheelConfig(
    val radius: Double = 116.0,
    val deadZone: Double = 5.0,
    val step: Double = 18.0,
    val rotationGain: Double = 1.0,
    val acceleration: Double = 0.38,
    val damping: Double = 5.8,
    val snap: Double = 17.0,
    val swipeDistance: Double = 47.0,
    val haptics: Boolean = true,
    val reverse: Boolean = false,
    val trace: Boolean = false,
    val ringRadiusRatio: Double = .90,
    val ringLiftDp: Double = RingTrack.DEFAULT_LIFT_DP,
    val ringIconDp: Double = 56.0,
    val ringGapDp: Double = 16.0
)

internal fun wrapAngle(delta: Double): Double = atan2(sin(delta),cos(delta))

enum class GestureMode { CLOSED, READY, MICRO, ROTATION, ARC_DRAG, VERTICAL, INERTIA, SNAP, LOCKED }
sealed interface Outcome {
    data object None : Outcome
    data class Launch(val index: Int) : Outcome
    data object Close : Outcome
}

class WheelEngine(var config: WheelConfig = WheelConfig()) {
    var mode = GestureMode.CLOSED; private set
    var isOpen = false; private set
    var count = 0; private set
    var position = 0.0; private set
    var selected = 0; private set
    private var origin = Point(0.0,0.0)
    private var last = origin
    private var lastTime = 0L
    private var down = false
    private var arcDrag = false
    private var directTrack: RingTrack? = null
    private var locked = false
    private var velocity = 0.0
    private var motionAccum = 0.0
    private var vStart: Point? = null
    private var vSelection = 0
    private var vSign = 0.0
    private var vPathX = 0.0
    private var vPathY = 0.0
    private var vRadiusMin = 0.0
    private var vRadiusMax = 0.0
    private var stopTarget = 0.0

    fun open(center: Point, size: Int) {
        origin = center; count = size.coerceAtLeast(0)
        isOpen = count > 0
        position = 0.0; selected = 0; locked = false; down = false
        velocity = 0.0; motionAccum = 0.0
        mode = if (isOpen) GestureMode.READY else GestureMode.CLOSED
        clearVertical()
    }
    fun close() {isOpen=false; down=false; locked=false; velocity=0.0; mode=GestureMode.CLOSED; clearVertical()}
    fun begin(p: Point, timeMs: Long, fromArc: Boolean = false, track: RingTrack? = null) {
        if (!isOpen || locked) return
        last=p; lastTime=timeMs; down=true; arcDrag=fromArc; directTrack=if(fromArc)track else null
        velocity=0.0; motionAccum=0.0; clearVertical()
        mode=if(fromArc) GestureMode.ARC_DRAG else GestureMode.READY
    }
    private fun radius(p: Point) = directTrack?.radiusAt(p) ?: hypot(p.x-origin.x,p.y-origin.y)
    private fun theta(p: Point) = directTrack?.angle(p) ?: atan2(p.y-origin.y,p.x-origin.x)
    private fun clearVertical() { vStart=null; vSign=0.0; vPathX=0.0; vPathY=0.0; vRadiusMin=0.0; vRadiusMax=0.0 }
    private fun setPosition(value: Double) {
        position=value.coerceIn(0.0, (count-1).coerceAtLeast(0).toDouble())
        // hysteresis guarantees tiny motion near a boundary does not chatter.
        while (selected < count-1 && position >= selected+0.58) selected++
        while (selected > 0 && position <= selected-0.58) selected--
    }

    fun move(p: Point, timeMs: Long): Outcome {
        if (!isOpen || !down || locked) return Outcome.None
        val dx=p.x-last.x; val dy=p.y-last.y
        val distance=hypot(dx,dy)
        if(distance<0.20) return Outcome.None
        val dt=(timeMs-lastTime).coerceIn(4,100)/1000.0
        val old=last
        val r0=radius(old); val r1=radius(p)
        val ad=wrapAngle(theta(p)-theta(old))
        last=p; lastTime=timeMs
        motionAccum+=distance
        // A straight vertical intention is tracked independently from rotation.
        // A tangent on a circular orbit changes angle, but hardly changes radius.
        val vertical=abs(dy)>abs(dx)*1.6 && abs(dy)>0.35
        if (vertical) {
            val sign=if(dy>0) 1.0 else -1.0
            if(vStart==null || sign!=vSign) {
                vStart=old; vSelection=selected; vSign=sign; vPathX=0.0; vPathY=0.0
                vRadiusMin=r0; vRadiusMax=r0
            }
            vPathX+=abs(dx); vPathY+=abs(dy)
            vRadiusMin=min(vRadiusMin,r1); vRadiusMax=max(vRadiusMax,r1)
            val st=vStart!!
            val y=abs(p.y-st.y); val x=abs(p.x-st.x)
            val radial=vRadiusMax-vRadiusMin
            val departure=max(9.0,min(19.0,config.swipeDistance*0.25))
            if(y>=config.swipeDistance && x<y*0.42 && vPathX<y*0.5 &&
                vPathY<y*1.22 && (radial>=departure || radius(st)<config.deadZone*3.0)) {
                locked=true; down=false; velocity=0.0; selected=vSelection
                position=selected.toDouble(); mode=GestureMode.LOCKED
                val confirm=(dy<0)!=config.reverse
                return if(confirm) Outcome.Launch(selected) else Outcome.Close
            }
        } else if(abs(dx)>0.45 || abs(dy)>0.65) clearVertical()

        if(motionAccum<config.deadZone && directTrack==null) return Outcome.None
        val rotationFloor=max(18.0,config.deadZone*3.0)
        val tangent=abs(ad)*(r0+r1)/2
        // Blend across the transition; no angle reset or accumulated delta jump.
        // In an arc re-grab, horizontal displacement maps naturally to item motion.
        val rotation= r0>rotationFloor && r1>rotationFloor &&
            tangent>abs(r1-r0)*0.75 && abs(ad)>0.001
        var change=if(directTrack!=null) {
            // A physical grab of the visible belt follows its true angular displacement.
            // Neither the tiny thumb-motion gearing nor acceleration applies here.
            mode=GestureMode.ARC_DRAG
            if(vertical && tangent<abs(r1-r0)*.75) 0.0 else -ad/directTrack!!.stepRadians
        } else if(rotation) {
            mode=GestureMode.ROTATION
            val angularSpeed=abs(ad)/dt
            val multiplier=1.0+config.acceleration*(angularSpeed/7.0).coerceIn(0.0,2.0)
            -ad*config.radius/config.step*config.rotationGain*multiplier
        } else {
            mode=if(arcDrag) GestureMode.ARC_DRAG else GestureMode.MICRO
            -dx/config.step
        }
        // A radial swipe should not scroll the list while being recognized.
        if(vertical && !rotation && directTrack==null) { mode=GestureMode.VERTICAL; change=0.0 }
        val prior=position
        setPosition(position+change)
        val actual=(position-prior)/dt
        velocity=(velocity*0.62+actual*0.38).coerceIn(-40.0,40.0)
        return Outcome.None
    }

    // A release does not launch. Only a later deliberate swipe can launch.
    fun release(timeMs: Long) {
        if(!down || locked || !isOpen) return
        down=false
        clearVertical()
        if(arcDrag && abs(velocity)>1.2 && timeMs-lastTime<110) mode=GestureMode.INERTIA
        else startSnap()
    }
    fun cancel() {
        if(!isOpen || locked) return
        down=false; velocity=0.0; clearVertical(); startSnap()
    }
    private fun startSnap() { stopTarget=selected.toDouble(); mode=GestureMode.SNAP }
    fun tick(seconds: Double): Boolean {
        if(!isOpen || down || locked) return false
        val dt=seconds.coerceIn(0.0,0.050)
        if(mode==GestureMode.INERTIA){
            val prev=position
            setPosition(position+velocity*dt)
            velocity*=exp(-config.damping*dt)
            if(abs(velocity)<0.6 || abs(position-prev)<0.001) startSnap()
            return true
        }
        if(mode==GestureMode.SNAP){
            val delta=stopTarget-position
            if(abs(delta)<0.015){position=stopTarget;mode=GestureMode.READY;return false}
            position+=delta*(1-exp(-config.snap*dt))
            return true
        }
        return false
    }
    fun settleImmediately() {
        if(isOpen && !down && !locked){position=selected.toDouble();velocity=0.0;mode=GestureMode.READY}
    }
    fun unlockAfterFailure() { if(isOpen){locked=false;mode=GestureMode.READY} }
}

/** Press policy used by the view: tap never changes app selection or launches. */
class PressGate(private val doubleMs: Long=300L, private val holdMs: Long=260L, private val slop: Double=12.0){
    private var lastTap = Long.MIN_VALUE
    private var currentDown=0L
    private var pos=Point(0.0,0.0)
    private var candidate=false
    private var held=false
    private var second=false
    fun down(p:Point,time:Long){
        pos=p; currentDown=time; candidate=true; held=false
        second=lastTap!=Long.MIN_VALUE && time-lastTap in 0..doubleMs
    }
    fun move(p:Point){if(hypot(p.x-pos.x,p.y-pos.y)>slop){candidate=false;lastTap=Long.MIN_VALUE}}
    fun hold(now:Long):Boolean{
        if(candidate && !second && !held && now-currentDown>=holdMs){held=true;lastTap=Long.MIN_VALUE;return true}
        return false
    }
    fun up(now:Long):Boolean{
        val search=candidate && !held && second && now-currentDown<holdMs
        if(search) lastTap=Long.MIN_VALUE
        else if(candidate && !held && now-currentDown<holdMs) lastTap=now
        else lastTap=Long.MIN_VALUE
        candidate=false;return search
    }
    fun cancel(){candidate=false;held=false;second=false;lastTap=Long.MIN_VALUE}
}
