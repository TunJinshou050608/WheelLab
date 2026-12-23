package com.wheellab.gesture

import kotlin.math.*

/** Shared finite-time scalar segment. Unlike a duration cut on an
 * asymptotic spring, the endpoint has exactly zero speed and acceleration. */
internal object QuinticMotion {
    data class Sample(val x:Double,val v:Double,val a:Double)
    fun sample(elapsed:Double,duration:Double,x:Double,v:Double,a:Double,target:Double):Sample {
        if(elapsed>=duration)return Sample(target,0.0,0.0)
        val t=duration.coerceAtLeast(1e-5);val u=(elapsed/t).coerceIn(0.0,1.0)
        val b0=x;val b1=v*t;val b2=a*t*t/2
        val d=target-b0-b1-b2
        val b3=10*d+4*b1+7*b2
        val b4=-15*d-7*b1-12*b2
        val b5=6*d+3*b1+5*b2
        return Sample(b0+u*(b1+u*(b2+u*(b3+u*(b4+u*b5)))),
            (b1+u*(2*b2+u*(3*b3+u*(4*b4+u*5*b5))))/t,
            (2*b2+u*(6*b3+u*(12*b4+u*20*b5)))/(t*t))
    }
}

/**
 * Slot coordinates are the single mechanical state of the belt. Friction is
 * applied only after release, never to the finger's displacement. The target
 * is predicted from the measured velocity, not from a separate animation.
 * A free flight lands on a detent with an analytic curve; at an actual list
 * boundary, velocity is transferred into a compressible elastic edge.
 */
internal object WheelKinetics {
    const val EDGE_LIMIT=.44
    const val MAX_COAST_SLOTS=14.0
    const val MIN_FLING_SPEED=4.2
    data class State(val position:Double,val velocity:Double)
    private fun critical(p:Double,v:Double,target:Double,w:Double,t:Double):State {
        val s=CriticalMotion.step(p,v,target,w,t)
        return State(s.position,s.velocity)
    }
    fun smooth(t:Double):Double {
        val u=t.coerceIn(0.0,1.0)
        return u*u*u*(10+u*(-15+6*u))
    }
    // Immediate lifts preserve velocity; a stationary finger gradually loses
    // the right to fling. This is evidence freshness, not physical friction.
    fun freshness(ageMs:Long)=1-smooth((ageMs-16.0)/100.0)
    fun rubber(over:Double):Double=EDGE_LIMIT*over/(EDGE_LIMIT+abs(over))
    fun inverseRubber(over:Double):Double {
        val x=over.coerceIn(-EDGE_LIMIT*.999999,EDGE_LIMIT*.999999)
        return EDGE_LIMIT*x/(EDGE_LIMIT-abs(x))
    }
    fun rubberDerivative(over:Double):Double=(EDGE_LIMIT/(EDGE_LIMIT+abs(over))).pow(2)
    fun visible(raw:Double,max:Double):Double {
        val bound=raw.coerceIn(0.0,max)
        return bound+rubber(raw-bound)
    }
    // Outward drag has a progressively smaller marginal response. Inward
    // motion consumes only the *visible* compression; no hidden resistance
    // to re-grabbing or reversing at the boundary.
    fun drag(visible:Double,delta:Double,max:Double):Double {
        var x=visible
        var d=delta
        val b=x.coerceIn(0.0,max)
        val over=x-b
        if(over!=0.0&&over*d<0.0){
            val used=min(abs(over),abs(d))*sign(d)
            x+=used;d-=used
        }
        if(d==0.0)return x
        val bound=x.coerceIn(0.0,max)
        val other=x-bound
        if(other!=0.0){
            val previous=inverseRubber(other)
            val limit=max(1.8,abs(previous))
            val raw=(previous+d).coerceIn(-limit,limit)
            return bound+rubber(raw)
        }
        val desired=x+d;val inside=desired.coerceIn(0.0,max)
        return inside+rubber((desired-inside).coerceIn(-1.8,1.8))
    }
    /** Absolute-time trajectory, so frame cadence cannot change the result. */
    class Flight internal constructor(
        val start:Double,val initialVelocity:Double,val target:Double,
        val friction:Double,val spring:Double,val fling:Boolean,
        private val impactTime:Double?=null,private val impactVelocity:Double=0.0,
        private val railDuration:Double?=null,private val railDistance:Double=0.0
    ) {
        private val edgeStiffness=max(19.0,friction*.58)
        private val halfDrag=friction*.5
        private val frequency=sqrt(max(1.0,edgeStiffness*edgeStiffness-halfDrag*halfDrag))
        private val peakTime=atan2(frequency,halfDrag)/frequency
        private val peak=impactVelocity/frequency*exp(-halfDrag*peakTime)*sin(frequency*peakTime)
        private data class Capture(val time:Double,val duration:Double,val start:State,val acceleration:Double)
        private val capture=makeCapture()
        private fun makeCapture():Capture?{
            // Only use a finite detent landing for a substantial free flight.
            // The remaining half-slot is the actual detent neighborhood, not
            // an arbitrary velocity threshold or a second animation restart.
            if(railDuration!=null||impactTime!=null||!fling||abs(target-start)<.75||initialVelocity*(target-start)<=0)return null
            var lo=0.0;var hi=3.0
            repeat(42){
                val mid=(lo+hi)*.5
                val p=critical(start,initialVelocity,target,spring,mid)
                if((target-p.position)*sign(initialVelocity)>.58)lo=mid else hi=mid
            }
            val entry=critical(start,initialVelocity,target,spring,hi)
            val d=target-entry.position
            if(abs(d)<.05||entry.velocity*d<=0)return null
            val a=-2*spring*entry.velocity+spring*spring*d
            val duration=(2*abs(d/entry.velocity)).coerceIn(.14,.60)
            // Validate the single landing curve itself before using it. It
            // must stay on the same side of the detent and not re-accelerate.
            var last=abs(entry.velocity)
            for(i in 1..32){
                val p=QuinticMotion.sample(duration*i/32,duration,entry.position,entry.velocity,a,target)
                if((target-p.x)*d< -1e-7||p.v*d< -1e-7||abs(p.v)>last+.00001)return null
                last=abs(p.v)
            }
            return Capture(hi,duration,entry,a)
        }
        val captureTime:Double? get()=capture?.time
        val endTime:Double? get()=if(railDuration!=null&&impactTime==null)railDuration else capture?.let{it.time+it.duration}
        fun at(seconds:Double):State {
            val t=seconds.coerceAtLeast(0.0)
            val impact=impactTime
            // Direct-list flight uses a finite picker-style speed envelope.
            // Initial velocity is exactly the last visible touch velocity,
            // decreasing quadratically to zero. Land with zero acceleration
            // instead of attaching a second fast snap.
            val duration=railDuration
            if(duration!=null&&(impact==null||t<=impact)){
                if(t>=duration)return State(target,0.0)
                val remaining=(1-t/duration).coerceIn(0.0,1.0)
                return State(start+railDistance*(1-remaining.pow(3)),initialVelocity*remaining*remaining)
            }
            if(impact==null){
                capture?.let{c->
                    if(t>=c.time+c.duration)return State(target,0.0)
                    if(t>=c.time){
                        val s=QuinticMotion.sample(t-c.time,c.duration,c.start.position,c.start.velocity,c.acceleration,target)
                        return State(s.x,s.v)
                    }
                }
                return critical(start,initialVelocity,target,spring,t)
            }
            if(t<=impact){
                val decay=exp(-friction*t)
                return State(start+initialVelocity*(1-decay)/friction,initialVelocity*decay)
            }
            val u=t-impact
            if(u<=peakTime){
                // Harmonically compliant edge: compression starts with exact
                // impact velocity AND acceleration -friction * velocity.
                val a=exp(-halfDrag*u)
                val x=impactVelocity/frequency*a*sin(frequency*u)
                val v=impactVelocity*a*(cos(frequency*u)-halfDrag/frequency*sin(frequency*u))
                return State(target+x,v)
            }
            // At maximum compression v=0. Match spring stiffness and
            // acceleration, then return once, without bouncing into the list.
            return critical(target+peak,0.0,target,edgeStiffness,u-peakTime)
        }
        fun settled(t:Double,state:State=at(t))=
            (capture==null||t>=capture.time+capture.duration)&&
                (railDuration==null||impactTime!=null||t>=railDuration)&&
                (impactTime==null||t>=impactTime+peakTime)&&abs(target-state.position)<.006&&abs(state.velocity)<.085
    }
    /** Shared visible-velocity flight for rail and thumb input. Low speeds
     * settle nearby while vigorous flicks coast over many app slots. The
     * finite monotone profile and friction control are independent of gain. */
    fun planRail(raw:Double,v:Double,upper:Double,selected:Int,friction:Double,snap:Double):Flight{
        val speed=abs(v)
        if(speed<MIN_FLING_SPEED||raw !in 0.0..upper)
            return plan(raw,v,upper,selected,friction,snap,true)
        // At 30 slots/s the default projection lasts about a second of
        // initial-speed-equivalent travel. Low speed placement retains a
        // short coast. Friction is applied only after the finger leaves.
        val projectionTime=(.27+.73*smooth((speed-5.0)/19.0))*4.6/friction.coerceIn(2.0,14.0)
        // At very high speeds, use gradual compression rather than a
        // fixed slot-count cap that made the strongest fling stop earliest.
        // The actual list endpoints still provide the physical bumper.
        val highSpeedCompression=(35.0/max(35.0,speed)).pow(.20)
        val travel=min(speed*projectionTime*highSpeedCompression,speed*1.25)
        val direction=sign(v);val projected=raw+direction*travel
        if(projected<0.0||projected>upper){
            val boundary=if(v<0)0.0 else upper
            val fraction=(abs(boundary-raw)/travel).coerceIn(0.0,.999999)
            val remaining=(1-fraction).pow(1.0/3)
            val duration=3*travel/speed
            val impact=duration*(1-remaining)
            val impactV=v*remaining*remaining
            // Carry the incoming derivative into the same compliant bumper.
            // As the natural stop approaches, remaining impact energy vanishes.
            val edgeDrag=(2/(duration*remaining)).coerceAtMost(80.0)
            return Flight(raw,v,boundary,edgeDrag,snap,true,impact,impactV,duration,direction*travel)
        }
        val target=projected.roundToInt().toDouble().coerceIn(0.0,upper)
        val d=target-raw
        if(v*d<=0||abs(d)<.35)return plan(raw,v,upper,selected,friction,snap,true)
        val duration=3*abs(d/v)
        return Flight(raw,v,target,friction,snap,true,railDuration=duration,railDistance=d)
    }
    fun plan(raw:Double,v:Double,upper:Double,selected:Int,friction:Double,snap:Double,allowFling:Boolean):Flight {
        val f=max(friction.coerceIn(2.0,14.0),abs(v)/MAX_COAST_SLOTS)
        val stiffness=snap.coerceIn(6.0,30.0)
        val fling=allowFling&&abs(v)>=MIN_FLING_SPEED
        val projected=raw+if(fling)v/f else 0.0
        val target=if(fling)projected.roundToInt().toDouble().coerceIn(0.0,upper)
            else selected.toDouble().coerceIn(0.0,upper)
        // A real boundary is not a detent with a very stiff spring. Let it
        // be reached at the physically predicted speed, then absorb momentum.
        if(fling&&raw in 0.0..upper&&((projected<0&&v<0)||(projected>upper&&v>0))){
            val boundary=if(v<0)0.0 else upper
            val d=abs(boundary-raw)
            val fraction=(d*f/abs(v)).coerceIn(0.0,.999999)
            val time=-ln(1-fraction)/f
            return Flight(raw,v,boundary,f,stiffness,true,time,v*exp(-f*time))
        }
        val distance=target-raw
        // Match velocity to the predicted detent. Where rounding has little
        // influence, this is exactly exponential friction. There is no
        // mid-flight velocity clamp or abrupt change to a snap animation.
        val w=if(fling&&v*distance>0&&abs(distance)>=.35)
            (abs(v/distance)).coerceIn(f*.75,f*1.60)
        else stiffness
        return Flight(raw,v,target,f,w,fling)
    }
}
