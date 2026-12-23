package com.wheellab.gesture

import kotlin.math.*

/**
 * Parallel recognizer for deliberate vertical actions. A stroke is evaluated by
 * net displacement, path direction/coherence, radial departure, and sustained
 * redirection; individual samples cannot alone decide to launch an app.
 */
internal class VerticalIntent {
    data class Decision(
        val suppressScroll:Boolean=false,
        val progress:Double=0.0,
        val direction:Int=0,
        val confirmedIndex:Int?=null
    )
    private data class Candidate(
        val start:Point, val direction:Int, val nearInput:Boolean,
        var selection:Int, var minRadius:Double,var maxRadius:Double,
        var forward:Double=0.0,var backward:Double=0.0,var horizontal:Double=0.0,
        var lateralRun:Double=0.0,var armed:Boolean=false,var orbital:Boolean=false,
        val establishedOrbit:Boolean=orbital
    )
    private var candidate:Candidate?=null
    fun reset(){candidate=null}

    fun update(old:Point,p:Point,r0:Double,r1:Double,selected:Int,config:WheelConfig,rotating:Boolean):Decision{
        val dx=p.x-old.x;val dy=p.y-old.y
        val xStep=abs(dx);val yStep=abs(dy)
        fun start(orbit:Boolean=rotating):Candidate? =
            if(yStep>.10 && yStep>=xStep*1.12)
                Candidate(old,if(dy>0)1 else -1,r0<max(18.0,config.deadZone*3.0),
                    selected,r0,r0,orbital=orbit)
            else null
        var c=candidate?:start()
        if(c==null)return Decision()
        // Established rotary motion may pass through a vertical tangent without
        // becoming a confirmation. A new radial departure proposes a new stroke
        // at the currently visible selection, rather than carrying an old tangent.
        if(c.orbital && yStep>=xStep*1.25 && abs(r1-r0)>max(.035,yStep*.09)){
            if(c.establishedOrbit)c=start(false)?:c
            else c.orbital=false // keep the initial stroke evidence of a tentative straight swipe
        }
        fun accumulate(a:Candidate){
            val flow=dy*a.direction
            a.forward+=max(0.0,flow);a.backward+=max(0.0,-flow)
            a.horizontal+=xStep
            a.minRadius=min(a.minRadius,r1);a.maxRadius=max(a.maxRadius,r1)
            a.lateralRun=if(xStep>yStep*1.3) a.lateralRun+xStep else max(0.0,a.lateralRun-yStep*2.0)
        }
        accumulate(c)
        fun netY(a:Candidate)=(p.y-a.start.y)*a.direction
        fun netX(a:Candidate)=abs(p.x-a.start.x)
        var y=netY(c)
        // A few noisy points do not kill a stroke. A deliberate sideways turn or
        // vertical reversal does, immediately returning control to the wheel.
        val reject=y < -3.0 ||
            c.backward>max(6.0,c.forward*.38) ||
            c.lateralRun>max(6.0,config.deadZone*1.25) ||
            netX(c)>max(12.0,y*.70+5.0) ||
            c.horizontal>max(13.0,c.forward*.88+8.0)
        if(reject){
            c=start()
            if(c==null){candidate=null;return Decision()}
            accumulate(c);y=netY(c)
        }
        candidate=c
        val x=netX(c)
        val radial=c.maxRadius-c.minRadius
        val coherent=y>=6.5 && x<=max(9.0,y*.54+3.0) &&
            c.horizontal<=y*.72+8.0 && c.backward<=y*.25+4.0
        val radialReady=c.nearInput || radial>=max(3.0,y*.17)
        // A straight stroke is held from its first credible sample; a circular
        // tangent proves itself by changing x while staying almost constant in r.
        if(!c.armed && !c.nearInput && y>=12.0 &&
            radial<max(2.2,y*.13) && x>=max(1.0,y*.065)){
            c.orbital=true
        }
        if(c.orbital)return Decision()
        if(!c.armed && coherent && radialReady)c.armed=true
        val threshold=config.swipeDistance
        val isStraight=y>=threshold && x<=y*.42+4.0 &&
            c.horizontal<=y*.65+6.0 && c.backward<=y*.20+4.0
        val departed=radial>=max(11.0,threshold*.26) || c.nearInput
        if(c.armed && isStraight && departed)
            return Decision(true,1.0,c.direction,c.selection)
        if(c.armed)
            return Decision(true,(y/threshold).coerceIn(0.0,.99),c.direction)
        // Pending vertical evidence is a reversible hold. It must not silently
        // rotate to a different app while the user is trying to confirm.
        return Decision(y>=0 && yStep>=xStep*.85)
    }
}

/** Ramped transport between a thumb's linear micro motion and polar rotation. */
internal class AngularIntent {
    private var confidence=0.0
    fun reset(established:Boolean=false){confidence=if(established)1.0 else 0.0}
    fun blend(r0:Double,r1:Double,angle:Double,deadZone:Double,dt:Double):Double{
        val floor=max(16.0,deadZone*3.0)
        val radiusWeight=RingEdge.smooth((min(r0,r1)-floor)/20.0)
        val tangent=abs(angle)*(r0+r1)/2
        val radial=abs(r1-r0)
        val evidence=if(tangent+radial>1e-6)tangent/(tangent+radial) else 0.0
        val target=radiusWeight*RingEdge.smooth((evidence-.52)/.33)
        val adaptation=1-exp(-dt/.030)
        confidence+=(target-confidence)*adaptation
        // Never let the accumulated confidence turn a passage through the touch
        // origin into an arbitrarily large change in polar angle.
        return min(radiusWeight,confidence).coerceIn(0.0,1.0)
    }
}

/** Monotone critical spring, solved analytically; independent of frame rate. */
internal object CriticalMotion {
    data class State(val position:Double,val velocity:Double)
    fun step(position:Double,velocity:Double,target:Double,omega:Double,seconds:Double):State{
        val w=omega.coerceAtLeast(1.0);val t=seconds.coerceAtLeast(0.0)
        val displacement=position-target
        val b=velocity+w*displacement
        val decay=exp(-w*t)
        return State(target+(displacement+b*t)*decay,(velocity-w*b*t)*decay)
    }
    // Preserve directed momentum when possible; at boundaries or a selected
    // detent, constrain velocity so it cannot overshoot or switch apps unasked.
    fun directedVelocity(position:Double,velocity:Double,target:Double,omega:Double):Double{
        val delta=target-position
        if(delta==0.0 || velocity*delta<=0.0)return 0.0
        return sign(delta)*min(abs(velocity),abs(delta)*omega)
    }
}
