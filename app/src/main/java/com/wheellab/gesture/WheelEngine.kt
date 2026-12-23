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
    var intentProgress = 0.0; private set
    var intentDirection = 0; private set
    private var origin = Point(0.0,0.0)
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
    private var stopTarget = 0.0
    private var coastDamping=4.6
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
        position = 0.0; selected = 0; locked = false; down = false
        velocity = 0.0
        mode = if (isOpen) GestureMode.READY else GestureMode.CLOSED
        resetRecognition()
    }
    private fun resetRecognition(){
        vertical.reset();angular.reset();orbit.reset(last);gain.reset();intentProgress=0.0;intentDirection=0;activated=false;turnStart=null;rawSpeed=0.0;horizontalRun=0.0;cornerTravel=0.0;linearConfirm=null;linearDirection=0;scrollSamples=0
    }
    fun close() {
        isOpen=false;down=false;locked=false;velocity=0.0;mode=GestureMode.CLOSED
        directTrack=null;resetRecognition()
    }
    fun begin(p: Point, timeMs: Long, fromArc: Boolean = false, track: RingTrack? = null) {
        if (!isOpen || locked) return
        // Interrupt any free motion at the currently visible position: no rewind.
        last=p;touchStart=p;lastTime=timeMs;lastMotionTime=timeMs;down=true;arcDrag=fromArc
        directTrack=if(fromArc)track else null
        velocity=0.0;resetRecognition()
        activated=fromArc || radius(p)>FingerprintAnchor.HIT_RADIUS_DP
        if(activated && !fromArc)angular.reset(established=true)
        mode=if(fromArc) GestureMode.ARC_DRAG else GestureMode.READY
    }
    private fun radius(p: Point) = directTrack?.radiusAt(p) ?: hypot(p.x-origin.x,p.y-origin.y)
    private fun theta(p: Point) = directTrack?.angle(p) ?: atan2(p.y-origin.y,p.x-origin.x)
    private fun lastIndex()=(count-1).coerceAtLeast(0)
    private fun setPosition(value: Double) {
        position=value.coerceIn(0.0,lastIndex().toDouble())
        // Hysteresis keeps the selected item steady through tiny boundary reversals.
        while (selected < lastIndex() && position >= selected+0.58) selected++
        while (selected > 0 && position <= selected-0.58) selected--
    }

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
        if(o?.linearExit==true){angular.reset();mode=GestureMode.MICRO;horizontalRun=30.0;vertical.reset();turnStart=null}
        val decision=if(o?.active==true){
            vertical.reset();turnStart=null
            VerticalIntent.Decision(o.hold,o.preview,o.direction,o.confirm)
        }else tentative
        val wasVertical=intentProgress>0
        intentProgress=decision.progress;intentDirection=decision.direction
        if(decision.confirmedIndex!=null){
            locked=true;down=false;velocity=0.0
            selected=decision.confirmedIndex;position=selected.toDouble();mode=GestureMode.LOCKED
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
            velocity*=exp(-dt/.080)
            // Ease toward the detent captured at the start of a retrospective
            // straight departure, so preview and launch agree.
            o?.previewTarget?.takeIf { decision.progress>=.47 }?.let { target->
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
            if(abs(dy)>abs(dx)*1.4 && abs(ad)*(r0+r1)/2<abs(r1-r0)*.75)0.0
            else {
                val distance=ad*directTrack!!.radius
                -ad/directTrack!!.stepRadians*gain.direct(distance,dt)
            }
        }else if(o?.active==true){
            mode=GestureMode.ROTATION
            -o.distance/config.step*config.rotationGain*gain.thumb(o.distance,dt,config.acceleration)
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
        val prior=position
        setPosition(position+change)
        val actual=(position-prior)/dt
        // Continuous-time velocity estimator: same physical stroke at 60, 120,
        // or 240Hz has approximately the same hand-off momentum.
        val alpha=1-exp(-dt/.045)
        if(elapsed>=160)velocity=0.0
        // A genuine reversal shouldn't inherit a stale fling velocity.
        if(actual*velocity<0 && abs(actual)>3.0)velocity*=.25
        velocity=(velocity+(actual-velocity)*alpha).coerceIn(-65.0,65.0)
        if((position==0.0 && velocity<0)||(position==lastIndex().toDouble() && velocity>0))velocity=0.0
        return Outcome.None
    }

    // Release retains the wheel: only deliberate vertical confirmation launches.
    fun release(timeMs: Long) {
        if(!down || locked || !isOpen)return
        down=false
        val hadVertical=intentProgress>.40 || mode==GestureMode.VERTICAL && intentProgress>.20
        val age=(timeMs-lastMotionTime).coerceAtLeast(0L)
        val v=if(age>=110 || hadVertical || scrollSamples<2)0.0
            else velocity*exp(-age/95.0)
        resetRecognition()
        // Release transfers actual finger velocity, for both contact zones.
        // A slow placement or a stopped finger remains precise; a flick
        // coasts with exponential friction before the detent spring takes over.
        if(abs(v)>=4.2 && (v>0 && position<lastIndex() || v<0 && position>0)){
            velocity=v
            coastDamping=max(config.damping.coerceAtLeast(2.0),abs(v)/14.0)
            mode=GestureMode.INERTIA
        }else startSettling(selected.toDouble(),0.0,GestureMode.SNAP)
    }
    fun cancel() {
        if(!isOpen || locked)return
        down=false;resetRecognition();startSettling(selected.toDouble(),0.0,GestureMode.SNAP)
    }
    private fun startSettling(target:Double,initialVelocity:Double,newMode:GestureMode){
        stopTarget=target.coerceIn(0.0,lastIndex().toDouble())
        velocity=CriticalMotion.directedVelocity(position,initialVelocity,stopTarget,config.snap)
        mode=newMode
    }
    fun tick(seconds: Double): Boolean {
        if(!isOpen || down || locked || (mode!=GestureMode.INERTIA && mode!=GestureMode.SNAP))return false
        val dt=seconds.coerceIn(0.0,.25)
        if(mode==GestureMode.INERTIA){
            val decay=exp(-coastDamping*dt)
            val next=position+velocity*(1-decay)/coastDamping
            setPosition(next)
            velocity*=decay
            if(next<=0 || next>=lastIndex() || abs(velocity)<2.1){
                val target=(position+velocity/coastDamping).roundToInt().coerceIn(0,lastIndex()).toDouble()
                startSettling(target,velocity,GestureMode.SNAP)
            }
            return true
        }
        val state=CriticalMotion.step(position,velocity,stopTarget,config.snap,seconds.coerceIn(0.0,.25))
        setPosition(state.position);velocity=state.velocity
        if(abs(stopTarget-position)<.010 && abs(velocity)<.12){
            position=stopTarget;selected=stopTarget.toInt();velocity=0.0;mode=GestureMode.READY
            return false
        }
        return true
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
