package com.wheellab.gesture

import kotlin.math.*

data class Point(val x: Double, val y: Double)
data class WheelConfig(
    val radius: Double = 116.0,
    val deadZone: Double = 5.0,
    val step: Double = 18.0,
    val rotationGain: Double = 1.0,
    val acceleration: Double = 0.38,
    val damping: Double = 4.6,
    val snap: Double = 22.0,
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
    private var edgeOffset=0.0
    private var lockedVisual=0.0
    val visualPosition:Double get()=if(locked)lockedVisual else position+edgeOffset
    var intentProgress = 0.0; private set
    var intentDirection = 0; private set
    private var origin = Point(0.0,0.0)
    private var inputOrigin=origin
    private var last = origin
    private var touchStart = origin
    private var lastTime = 0L
    private var lastMotionTime = 0L
    private var down = false
    private var arcDrag = false
    private var activated=false
    private var directTrack: RingTrack? = null
    private var locked = false
    private var velocity = 0.0
    private var flight:WheelKinetics.Flight?=null
    private var flightTime=0.0
    private var scrollSamples=0
    private var rawSpeed=0.0
    private var turnStart:Point?=null
    private var horizontalRun=0.0
    private var cornerTravel=0.0
    private var linearConfirm:Point?=null
    private var linearDirection=0
    private val vertical=VerticalIntent()
    private val angular=AngularIntent()
    private val orbit=ThumbOrbit()
    private val gain=ScrollGain()

    fun open(center: Point, size: Int) {
        origin = center; count = size.coerceAtLeast(0)
        isOpen = count > 0
        position = 0.0;edgeOffset=0.0;selected = 0; locked = false; down = false
        flight=null;flightTime=0.0
        velocity = 0.0
        mode = if (isOpen) GestureMode.READY else GestureMode.CLOSED
        resetRecognition()
    }
    private fun resetRecognition(){
        vertical.reset();angular.reset();orbit.reset(last);gain.reset();intentProgress=0.0;intentDirection=0;activated=false;turnStart=null;rawSpeed=0.0;horizontalRun=0.0;cornerTravel=0.0;linearConfirm=null;linearDirection=0;scrollSamples=0
    }
    fun close() {
        isOpen=false;down=false;locked=false;velocity=0.0;mode=GestureMode.CLOSED;edgeOffset=0.0;flight=null
        directTrack=null;resetRecognition()
    }
    fun begin(p: Point, timeMs: Long, fromArc: Boolean = false, track: RingTrack? = null) {
        beginInternal(p,timeMs,fromArc,track,false)
    }
    /** An already open picker accepts a new touch anywhere in its lower
     * surface. A fresh local coordinate avoids a faraway phantom polar center. */
    fun beginFreeThumb(p:Point,timeMs:Long){
        beginInternal(p,timeMs,false,null,true)
    }
    private fun beginInternal(p:Point,timeMs:Long,fromArc:Boolean,track:RingTrack?,freeThumb:Boolean){
        if (!isOpen || locked) return
        inputOrigin=if(freeThumb)p else origin
        // Interrupt any free motion at the currently visible position: no rewind.
        last=p;touchStart=p;lastTime=timeMs;lastMotionTime=timeMs;down=true;arcDrag=fromArc
        directTrack=if(fromArc)track else null
        velocity=0.0;flight=null;flightTime=0.0;resetRecognition()
        activated=fromArc || radius(p)>FingerprintAnchor.HIT_RADIUS_DP
        if(activated && !fromArc)angular.reset(established=true)
        mode=if(fromArc) GestureMode.ARC_DRAG else GestureMode.READY
    }
    private fun radius(p: Point) = directTrack?.radiusAt(p) ?: hypot(p.x-inputOrigin.x,p.y-inputOrigin.y)
    private fun theta(p: Point) = directTrack?.angle(p) ?: atan2(p.y-inputOrigin.y,p.x-inputOrigin.x)
    private fun lastIndex()=(count-1).coerceAtLeast(0)
    private fun setPosition(value: Double) {
        position=value.coerceIn(0.0,lastIndex().toDouble())
        // Hysteresis keeps the selected item steady through tiny boundary reversals.
        while (selected < lastIndex() && position >= selected+0.58) selected++
        while (selected > 0 && position <= selected-0.58) selected--
    }

    private fun setVisible(value:Double){
        setPosition(value)
        edgeOffset=value-position
    }
    private fun dragBy(delta:Double){
        setVisible(WheelKinetics.drag(position+edgeOffset,delta,lastIndex().toDouble()))
    }
    private fun rawPosition()=position+WheelKinetics.inverseRubber(edgeOffset)
    private fun setRaw(value:Double)=setVisible(WheelKinetics.visible(value,lastIndex().toDouble()))

    fun move(p: Point, timeMs: Long): Outcome {
        if (!isOpen || !down || locked || timeMs<lastTime) return Outcome.None
        val old=last
        lastTime=timeMs
        val dx=p.x-old.x;val dy=p.y-old.y
        // Some drivers report pressure or duplicate positional samples while the
        // finger is still. Event time and last actual movement are distinct:
        // duplicate samples must neither refresh a paused hypothesis nor fling.
        if(hypot(dx,dy)<1e-7)return Outcome.None
        val elapsed=(timeMs-lastMotionTime).coerceIn(1L,250L)
        val dt=elapsed/1000.0
        last=p;lastMotionTime=timeMs
        val r0=radius(old);val r1=radius(p)
        val speed=hypot(dx,dy)/dt
        if(elapsed>=85L){
            vertical.reset();angular.reset();orbit.pause(old);gain.reset();velocity=0.0;turnStart=null;rawSpeed=0.0
            mode=if(arcDrag)GestureMode.ARC_DRAG else GestureMode.READY
            horizontalRun=0.0;cornerTravel=0.0;linearConfirm=null
        }
        // A sustained horizontal micro stroke followed by an abrupt vertical
        // departure is a command, not a rounded turn around the thumb.
        if(!arcDrag&&!orbit.active){
            val ax=abs(dx);val ay=abs(dy)
            val start=linearConfirm
            if(start!=null){
                val v=(p.y-start.y)*linearDirection
                if(v< -4.0||abs(p.x-start.x)>max(12.0,v*.55+5.0)){
                    linearConfirm=null;horizontalRun=0.0;cornerTravel=0.0
                }
            }
            if(linearConfirm==null){
                if(ax>=ay*1.8){
                    if(mode==GestureMode.ROTATION)horizontalRun=0.0 else horizontalRun+=ax
                    cornerTravel=0.0
                }else if(ay>=ax*1.3){
                    if(horizontalRun>=16.0&&cornerTravel<=7.0&&mode!=GestureMode.ROTATION){
                        linearConfirm=old;linearDirection=if(dy<0)-1 else 1
                    }
                    horizontalRun=0.0;cornerTravel=0.0
                }else{
                    cornerTravel+=hypot(dx,dy)
                    if(cornerTravel>7.0)horizontalRun=0.0
                }
            }
        }
        // A thumb slows as it changes its mind. Detect a material slowdown with
        // a vertical component, and briefly retain the current detent until
        // the next few physical dp establish the new direction, not a timer.
        if(!arcDrag && activated && turnStart==null && elapsed<85L &&
            mode==GestureMode.MICRO &&
            rawSpeed>=100.0 && speed<rawSpeed*.50 && abs(dy)>abs(dx)*.15){
            turnStart=old
        }
        rawSpeed=speed
        // Vertical and rotary evidence run in parallel on the raw path, before
        // transport is applied, so a change of mind never waits for a mode switch.
        val tentative=if(!orbit.active||arcDrag)vertical.update(old,p,r0,r1,selected,config,mode==GestureMode.ROTATION,
                !arcDrag && radius(touchStart)>18.0 && linearConfirm==null,linearConfirm!=null||arcDrag)
            else VerticalIntent.Decision()
        val o=if(!arcDrag)orbit.update(old,p,selected,config,!tentative.suppressScroll,linearConfirm!=null) else null
        val decision=if(o?.active==true){
            vertical.reset();turnStart=null
            VerticalIntent.Decision(o.hold,o.preview,o.direction,o.confirm)
        }else tentative
        val wasVertical=intentProgress>0
        intentProgress=decision.progress;intentDirection=decision.direction
        if(decision.confirmedIndex!=null){
            lockedVisual=visualPosition;locked=true;down=false;velocity=0.0;flight=null
            selected=decision.confirmedIndex;position=selected.toDouble();edgeOffset=0.0;mode=GestureMode.LOCKED
            val confirm=(decision.direction<0)!=config.reverse
            return if(confirm)Outcome.Launch(selected) else Outcome.Close
        }
        var effectiveOld=old
        if(!activated){
            val offsetX=p.x-touchStart.x;val offsetY=p.y-touchStart.y
            val net=hypot(offsetX,offsetY)
            if(net<=config.deadZone){
                mode=if(decision.suppressScroll)GestureMode.VERTICAL else GestureMode.READY
                return Outcome.None
            }
            activated=true
            // Apply the excess beyond the slop once. Net displacement, not sample
            // count or total jitter distance, determines when tracking begins.
            effectiveOld=Point(touchStart.x+offsetX/net*config.deadZone,
                touchStart.y+offsetY/net*config.deadZone)
        }
        val turn=turnStart
        var turning=false
        if(turn!=null){
            val gx=abs(p.x-turn.x);val gy=abs(p.y-turn.y)
            // Vertical recognizer owns the stroke once armed; otherwise a
            // decisive horizontal continuation/reversal wins without waiting.
            if(decision.progress>0.0 || gy>8.0 && gy>gx*1.1 || gx>max(6.0,config.deadZone) && gx>gy*1.7)
                turnStart=null
            else turning=true
        }
        if(decision.suppressScroll||turning){
            mode=if(decision.suppressScroll)GestureMode.VERTICAL else GestureMode.MICRO
            velocity*=exp(-dt/.080);edgeOffset*=exp(-dt/.065)
            // Ease toward the detent captured at the start of a retrospective
            // straight departure, so preview and launch agree.
            o?.previewTarget?.let { target->
                setPosition(position+(target-position)*(1-exp(-dt/.032)))
                if(abs(position-target)<.04)setPosition(target.toDouble())
            }
            if(intentProgress>0)angular.reset()
            return Outcome.None
        }
        if(wasVertical){angular.reset();velocity=0.0}
        val ad=wrapAngle(theta(p)-theta(effectiveOld))
        val deltaX=p.x-effectiveOld.x
        val change=if(directTrack!=null){
            mode=GestureMode.ARC_DRAG
            railDelta(effectiveOld,p,dt)
        }else if(o?.active==true){
            mode=if(o.linear)GestureMode.MICRO else GestureMode.ROTATION
            -o.distance/config.step*(if(o.linear)1.0 else config.rotationGain*gain.thumb(o.distance,dt,config.acceleration))
        }else{
            val polarWeight=angular.blend(radius(effectiveOld),r1,ad,config.deadZone,dt)
            val weight=if(o?.linear==true || horizontalRun>=16.0 && abs(deltaX)>abs(dy)*2.2 && !orbit.active)0.0 else polarWeight
            mode=if(weight>=.5)GestureMode.ROTATION else if(arcDrag)GestureMode.ARC_DRAG else GestureMode.MICRO
            val linear=-deltaX/config.step
            val angularSpeed=abs(ad)/dt
            val multiplier=1.0+config.acceleration*(angularSpeed/7.0).coerceIn(0.0,1.75)
            // Bound the geometric fallback before the moving orbit is established.
            val rotary=-ad*min(config.radius,(radius(effectiveOld)+r1)*.5)/config.step*config.rotationGain*multiplier
            linear*(1-weight)+rotary*weight
        }
        if(abs(change)>.001)scrollSamples++
        val prior=visualPosition
        dragBy(change)
        val actual=(visualPosition-prior)/dt
        // Continuous-time velocity estimator: same physical stroke at 60, 120,
        // or 240Hz has approximately the same hand-off momentum.
        val alpha=1-exp(-dt/(if(directTrack!=null).020 else .045))
        if(elapsed>=160)velocity=0.0
        // A genuine reversal shouldn't inherit a stale fling velocity.
        if(actual*velocity<0 && abs(actual)>3.0)velocity*=.25
        velocity=(velocity+(actual-velocity)*alpha).coerceIn(-65.0,65.0)
        return Outcome.None
    }

    private fun railDelta(old:Point,p:Point,dt:Double):Double {
        val track=directTrack?:return 0.0
        val ad=track.horizontalAngle(p)-track.horizontalAngle(old)
        return -ad/track.stepRadians*gain.direct(ad*track.radius,dt)
    }
    /** The final point of a horizontal flick can arrive with ACTION_UP rather
     * than MOVE. Include it in transport and speed, but never route it through
     * the command recognizer. Merely lifting is still not a launch instruction. */
    fun finishRailContact(p:Point,timeMs:Long){
        if(!down||locked||!isOpen||directTrack==null||scrollSamples<1||
            mode!=GestureMode.ARC_DRAG||intentProgress>.15)return
        val elapsed=timeMs-lastMotionTime
        val dx=p.x-last.x;val dy=p.y-last.y
        if(elapsed !in 1..50||abs(dx)<.30||abs(dx)<abs(dy)*.85||hypot(dx,dy)>65)return
        val dt=elapsed/1000.0
        val before=visualPosition;dragBy(railDelta(last,p,dt))
        val actual=(visualPosition-before)/dt
        if(actual*velocity<0&&abs(actual)>3.0)velocity*=.25
        velocity=(velocity+(actual-velocity)*(1-exp(-dt/.020))).coerceIn(-65.0,65.0)
        last=p;lastMotionTime=timeMs;lastTime=timeMs;scrollSamples++
    }

    // Release retains the wheel: only deliberate vertical confirmation launches.
    fun release(timeMs: Long) {
        if(!down || locked || !isOpen)return
        down=false
        val hadVertical=intentProgress>.40 || mode==GestureMode.VERTICAL && intentProgress>.20
        val age=(timeMs-lastMotionTime).coerceAtLeast(0L)
        val fresh=WheelKinetics.freshness(age)
        val v=if(hadVertical || scrollSamples<2)0.0 else velocity*fresh
        resetRecognition()
        startFlight(v,!hadVertical)
    }
    fun cancel() {
        if(!isOpen || locked)return
        down=false;resetRecognition();startFlight(0.0,false)
    }
    private fun startFlight(visibleVelocity:Double,fling:Boolean){
        val raw=rawPosition()
        val derivative=WheelKinetics.rubberDerivative(raw-position)
        val v=(visibleVelocity/derivative.coerceAtLeast(1e-8)).coerceIn(-65.0,65.0)
        val p=if(directTrack!=null&&fling)
            WheelKinetics.planRail(raw,v,lastIndex().toDouble(),selected,config.damping,config.snap)
        else WheelKinetics.plan(raw,v,lastIndex().toDouble(),selected,config.damping,config.snap,fling)
        flight=p;flightTime=0.0;velocity=v
        mode=if(p.fling)GestureMode.INERTIA else GestureMode.SNAP
        if(abs(p.target-raw)<.006&&abs(v)<.085){setRaw(p.target);velocity=0.0;flight=null;mode=GestureMode.READY}
    }
    fun tick(seconds: Double): Boolean {
        if(!isOpen || down || locked || (mode!=GestureMode.INERTIA && mode!=GestureMode.SNAP))return false
        val p=flight?:return false
        flightTime+=seconds.coerceAtLeast(0.0)
        val s=p.at(flightTime)
        setRaw(s.position);velocity=s.velocity
        if(p.settled(flightTime,s)){
            setRaw(p.target);selected=position.toInt();velocity=0.0;flight=null;mode=GestureMode.READY
            return false
        }
        return true
    }
    fun settleImmediately() {
        if(isOpen && !down && !locked){position=selected.toDouble();edgeOffset=0.0;velocity=0.0;flight=null;mode=GestureMode.READY}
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
        if(candidate && !held && now-currentDown>=holdMs){held=true;lastTap=Long.MIN_VALUE;return true}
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
