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
        val establishedOrbit:Boolean=orbital,
        val ambiguousStart:Boolean=false,
        val path:MutableList<Point> = mutableListOf(start)
    )
    private var candidate:Candidate?=null
    fun reset(){candidate=null}

    fun update(old:Point,p:Point,r0:Double,r1:Double,selected:Int,config:WheelConfig,rotating:Boolean,ambiguousStart:Boolean=false,straightCommand:Boolean=false,strictRail:Boolean=false,turnTarget:Int?=null):Decision{
        val dx=p.x-old.x;val dy=p.y-old.y
        val xStep=abs(dx);val yStep=abs(dy)
        fun start(orbit:Boolean=rotating):Candidate? =
            if(yStep>.10 && yStep>=xStep*1.12)
                Candidate(old,if(dy>0)1 else -1,r0<max(18.0,config.deadZone*3.0),
                    selected,r0,r0,orbital=orbit,ambiguousStart=ambiguousStart)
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
            if(hypot(p.x-a.path.last().x,p.y-a.path.last().y)>=3.0)a.path.add(p)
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
        // A curved candidate may return to its original x coordinate and
        // look vertical by net displacement. Inspect the entire chord instead.
        val chord=hypot(p.x-c.start.x,p.y-c.start.y)
        val deviation=if(chord<=1e-6)0.0 else c.path.maxOf{q->
            abs((p.x-c.start.x)*(q.y-c.start.y)-(p.y-c.start.y)*(q.x-c.start.x))/chord
        }
        // Compare three long chords, not adjacent noisy samples. A genuine
        // continuously bending side of an ellipse can have little net x.
        var coherentCurve=false
        if(y>=28.0&&c.path.size>=5&&deviation>=3.1){
            val one=c.path.minByOrNull{abs((it.y-c.start.y)*c.direction-y/3)}!!
            val two=c.path.minByOrNull{abs((it.y-c.start.y)*c.direction-y*2/3)}!!
            val a1=atan2(one.y-c.start.y,one.x-c.start.x)
            val a2=atan2(two.y-one.y,two.x-one.x)
            val a3=atan2(p.y-two.y,p.x-two.x)
            val u=wrapAngle(a2-a1);val v=wrapAngle(a3-a2)
            coherentCurve=u*v>0&&min(abs(u),abs(v))>.07&&abs(u+v)>.42
        }
        if(y>=22.0&&deviation>max(5.8,y*.14) || !straightCommand&&(c.ambiguousStart||c.establishedOrbit)&&coherentCurve){
            candidate=null
            return Decision()
        }
        candidate=c
        if(turnTarget!=null&&straightCommand)c.selection=turnTarget
        val x=netX(c)
        val radial=c.maxRadius-c.minRadius
        val coherent=if(strictRail)
            y>=13.0&&x<=y*.23+2.5&&c.horizontal<=y*.34+3.0&&c.backward<=y*.15+2.5
            else y>=6.5 && x<=max(9.0,y*.54+3.0) &&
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
        val lateralSpan=c.path.maxOf{it.x}-c.path.minOf{it.x}
        val uncertainFirst=!straightCommand&&!c.ambiguousStart&&c.nearInput&&y>=28&&deviation>3.0&&lateralSpan>5.0
        val threshold=config.swipeDistance+
            (if(c.ambiguousStart)12.0+(if(deviation>2.5||x>8.0)10.0 else 0.0) else 0.0)+
            if(uncertainFirst)9.0 else 0.0
        val isStraight=y>=threshold && x<=y*(if(c.ambiguousStart).32 else .42)+4.0 &&
            (!c.ambiguousStart||deviation<=max(3.8,y*.075)) &&
            c.horizontal<=y*.65+6.0 && c.backward<=y*.20+4.0
        val departed=radial>=max(11.0,threshold*.26) || c.nearInput
        if(c.armed && isStraight && departed)
            return Decision(true,1.0,c.direction,c.selection)
        if(c.armed){
            // After a rail drag has acquired transport, a slightly diagonal
            // stroke cannot take over merely because a local sample is vertical.
            if(strictRail&&(x>y*.35+3.0||c.horizontal>y*.48+3.0||c.backward>y*.21+3.0)){
                candidate=null;return Decision()
            }
            return Decision(true,(y/threshold).coerceIn(0.0,.99),c.direction)
        }
        // Pending vertical evidence is a reversible hold. It must not silently
        // rotate to a different app while the user is trying to confirm.
        return Decision(!strictRail&&y>=3.0&&x<=y*.32+1.5&&yStep>=xStep*1.35)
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
}
