package com.wheellab.gesture

import kotlin.math.*

/**
 * Recognition uses the moving thumb's path, not the fingerprint's screen
 * coordinate. A small spatially resampled history detects coherent bends and
 * estimates a local center. The estimate persists through a tangent or pause;
 * only a sustained straight departure can transfer ownership to confirmation.
 */
internal class ThumbOrbit {
    data class Motion(val active:Boolean,val distance:Double,val preview:Double=0.0,
                      val direction:Int=0,val confirm:Int?=null,val hold:Boolean=false,val previewTarget:Int?=null,val linear:Boolean=false)
    private data class Departure(val start:Point,val center:Point,val selected:Int,val direction:Int,
                                 val paused:Boolean,val startingRadius:Double, val low:Double,val high:Double,
                                 var lateral:Double=0.0,var backward:Double=0.0,var forward:Double=0.0,
                                 var minRadius:Double=startingRadius,var maxRadius:Double=startingRadius,
                                 val path:MutableList<Point> = mutableListOf(start))
    private val points=ArrayDeque<Point>()
    private var center:Point?=null
    private var linearMode=false
    private var linearY=0.0
    // Only a *completed* observed loop can establish a trusted envelope for
    // early confirmation. Before that, the unseen side might be yet to come.
    private var cycleStart=Point(0.0,0.0)
    private var cycleStartDistance=0.0
    private var cycleMinX=0.0
    private var cycleMaxX=0.0
    private var cycleMinY=0.0
    private var cycleMaxY=0.0
    private var knownLoop=false
    private var knownLow=0.0
    private var knownHigh=0.0
    private var knownLeft=0.0
    private var knownRight=0.0
    private fun observeCycle(p:Point){
        cycleMinX=min(cycleMinX,p.x);cycleMaxX=max(cycleMaxX,p.x)
        cycleMinY=min(cycleMinY,p.y);cycleMaxY=max(cycleMaxY,p.y)
        val sx=cycleMaxX-cycleMinX;val sy=cycleMaxY-cycleMinY
        if(min(sx,sy)>=16.0&&pathDistance-cycleStartDistance>=max(72.0,1.35*(sx+sy))&&dist(p,cycleStart)<=7.0){
            knownLoop=true;knownLow=cycleMinY;knownHigh=cycleMaxY;knownLeft=cycleMinX;knownRight=cycleMaxX
            cycleStart=p;cycleStartDistance=pathDistance
            cycleMinX=p.x;cycleMaxX=p.x;cycleMinY=p.y;cycleMaxY=p.y
        }
    }
    private var radius=0.0
    private var winding=0.0
    private var reverseTravel=0.0
    private var oppositeBends=0
    private var reverseSamples=0
    private var retraceHits=0
    private var remainder=0.0
    private var departure:Departure?=null
    private var paused=false
    private var straightTrial:Point?=null
    private var trialDirection=0
    private var minY=0.0
    private var maxY=0.0
    private var pathDistance=0.0
    private data class SelectionSample(val distance:Double,val point:Point,val index:Int)
    private val selections=ArrayDeque<SelectionSample>()
    private fun corridorSelection(end:Point,direction:Int,fallback:Int):Int{
        // Work backwards over a bounded recent corridor. Direction is only
        // observable retrospectively when a tangent straightens; keep the
        // detent at the start of that stroke, not the later radial threshold.
        for((i,a) in selections.withIndex()){
            val dy=(end.y-a.point.y)*direction;val dx=end.x-a.point.x
            val chord=hypot(dx,dy)
            if(dy !in 15.0..62.0||abs(dx)>max(4.0,dy*.20)||chord<1.0)continue
            var straight=true
            for(j in i+1 until selections.size){
                val q=selections[j].point
                val deviation=abs(dx*(q.y-a.point.y)-(end.y-a.point.y)*(q.x-a.point.x))/chord
                if(deviation>2.8 || (q.y-a.point.y)*direction< -2.5){straight=false;break}
            }
            if(straight){
                // A few points from the preceding curved tangent can satisfy a
                // loose straight-chord fit. Advance into the fitted corridor by
                // roughly three spatial samples to avoid selecting the prior detent.
                val inset=min(18.0,chord*.38)
                val pick=selections.drop(i).firstOrNull{it.distance-a.distance>=inset}?.index?:a.index
                // A tangent with no observed reversal is intrinsically
                // ambiguous. Do not rewind several detents to a speculative
                // pre-turn point: pin a nearby visible choice instead.
                return if(knownLoop)pick.coerceIn(fallback-2,fallback+2) else pick
            }
        }
        return fallback
    }
    /**
     * A deliberately reversed vertical branch (down, then up, or reverse
     * configured) carries stronger command evidence than a circular tangent.
     * Recover its *actual turning point* from the measured path instead of
     * beginning the confirmation clock when a fitted circle finally notices.
     * Require departure beyond the previous observed branch; merely tracing
     * an ellipse backwards must never launch.
     */
    private fun retrospectiveCommand(p:Point,direction:Int,config:WheelConfig,selected:Int):Motion?{
        if((direction<0)==config.reverse || selections.size<8)return null
        val history=selections.toList()
        val all=history+SelectionSample(pathDistance,p,selected)
        var best:Motion?=null;var bestY=0.0
        for(i in 2 until history.size){
            val a=history[i];val y=(p.y-a.point.y)*direction;val x=p.x-a.point.x
            if(y<16.0||y>86.0||abs(x)>y*.30+3.0||y<=bestY)continue
            var reversal=false
            // The pre-turn movement must itself be vertically opposed and
            // relatively straight, not just the changing y sign of an arc.
            for(j in i-1 downTo 0){
                val q=history[j].point;val by=(q.y-a.point.y)*direction
                if(by>27.0)break
                if(by<7.5||abs(q.x-a.point.x)>by*.64+2.0)continue
                val path=history[i].distance-history[j].distance
                if(path<=by*1.42+4.0){reversal=true;break}
            }
            if(!reversal)continue
            // Check the entire corridor including the turning-point prefix.
            val chord=hypot(x,y)
            var back=0.0;var sideways=0.0;var deviation=0.0
            for(j in i+1 until all.size){
                val q=all[j].point;val prev=all[j-1].point
                back+=max(0.0,(prev.y-q.y)*direction);sideways+=abs(q.x-prev.x)
                deviation=max(deviation,abs(x*(q.y-a.point.y)-(p.y-a.point.y)*(q.x-a.point.x))/chord)
            }
            if(back>max(3.0,y*.12)||sideways>y*.45+5.0||deviation>max(3.6,y*.095))continue
            val earlier=history.subList(0,i+1)
            var extreme=if(direction<0)earlier.minOf{it.point.y} else earlier.maxOf{it.point.y}
            if(knownLoop)extreme=if(direction<0)min(extreme,knownLow) else max(extreme,knownHigh)
            val beyond=(p.y-extreme)*direction
            val required=max(35.0,config.swipeDistance*.86)
            val outside=9.0
            if(beyond<3.5)continue
            val confirmed=y>=required&&beyond>=outside
            val progress=if(confirmed)1.0 else (y/required).coerceIn(0.0,.98)
            best=Motion(true,0.0,progress,direction,if(confirmed)a.index else null,true,a.index)
            bestY=y
        }
        return best
    }
    val active get()=center!=null

    fun reset(p:Point){
        points.clear();points.add(p);remainder=0.0;minY=p.y;maxY=p.y;pathDistance=0.0;selections.clear()
        cycleStart=p;cycleStartDistance=0.0;cycleMinX=p.x;cycleMaxX=p.x;cycleMinY=p.y;cycleMaxY=p.y;knownLoop=false
        center=null;linearMode=false;linearY=p.y;radius=0.0;winding=0.0;reverseTravel=0.0;oppositeBends=0;reverseSamples=0;retraceHits=0;paused=false;departure=null;straightTrial=null
    }
    fun pause(p:Point){
        points.clear();points.add(p);remainder=0.0
        departure=null;paused=center!=null;straightTrial=null;selections.clear()
    }
    private fun dist(a:Point,b:Point)=hypot(a.x-b.x,a.y-b.y)
    private fun heading(a:Point,b:Point)=atan2(b.y-a.y,b.x-a.x)
    private fun fit(a:Point,b:Point,c:Point):Pair<Point,Double>?{
        val bx=b.x-a.x;val by=b.y-a.y;val cx=c.x-a.x;val cy=c.y-a.y
        val den=2*(bx*cy-by*cx)
        if(abs(den)<1e-3)return null
        val b2=bx*bx+by*by;val c2=cx*cx+cy*cy
        val p=Point(a.x+(cy*b2-by*c2)/den,a.y+(bx*c2-cx*b2)/den)
        val r=dist(p,b)
        return if(r in 12.0..150.0)p to r else null
    }
    private fun sample(from:Point,to:Point):Boolean{
        val len=dist(from,to)
        if(len<=1e-9)return false
        var next=5.0-remainder
        var added=false
        while(next<=len+1e-9){
            val t=(next/len).coerceAtMost(1.0)
            val sample=Point(from.x+(to.x-from.x)*t,from.y+(to.y-from.y)*t)
            points.addLast(sample);if(points.size>17)points.removeFirst()
            next+=5.0;added=true
        }
        remainder=(remainder+len)%5.0
        return added
    }
    private data class Bend(val center:Point,val radius:Double,val sign:Double,val broad:Boolean)
    private fun broadGeometry():Bend?{
        if(points.size<9)return null
        // A distributed turn over 40–80 physical dp is very different from
        // an L-shaped instruction or a handful of noisy points at its corner.
        for(n in listOf(17,15,13,11,9)){
            if(points.size<n)continue
            val i=points.size-n
            val recent=(i until points.size).map{points[it]}
            if(min(recent.maxOf{it.x}-recent.minOf{it.x},recent.maxOf{it.y}-recent.minOf{it.y})<16)continue
            val headings=(0 until n-2 step 2).map{heading(recent[it],recent[it+2])}
            val turns=headings.zipWithNext().map{(a,b)->wrapAngle(b-a)}
            val total=turns.sum();val energy=turns.sumOf{abs(it)}
            if(abs(total)<.66||energy<=0||abs(total)/energy<.79||
                turns.maxOf{abs(it)}>energy*.58||turns.count{it*sign(total)>.085}<3)continue
            val fit=fit(recent.first(),recent[n/2],recent.last())?:continue
            return Bend(fit.first,fit.second,sign(total),true)
        }
        return null
    }
    private fun geometry():Bend?{
        if(center==null)broadGeometry()?.let{return it}
        if(points.size<7)return null
        // A vertical or horizontal stroke with small tremor cannot establish
        // an orbit. Require a meaningful extent on both axes and a genuine
        // reversal of one axis over the recent spatial history (a bent path).
        val spanX=points.maxOf{it.x}-points.minOf{it.x}
        val spanY=points.maxOf{it.y}-points.minOf{it.y}
        var reversed=false
        if(center==null){
            if(min(spanX,spanY)<16.0)return null
            var px=0.0;var nx=0.0;var py=0.0;var ny=0.0
            for(j in 1 until points.size){
                val dx=points[j].x-points[j-1].x;val dy=points[j].y-points[j-1].y
                px+=max(0.0,dx);nx+=max(0.0,-dx);py+=max(0.0,dy);ny+=max(0.0,-dy)
            }
            reversed=min(px,nx)>=max(9.0,spanX*.22)||min(py,ny)>=max(9.0,spanY*.22)
        }
        val i=points.size-7
        val a=points[i];val b=points[i+2];val c=points[i+4];val d=points[i+6]
        val u=wrapAngle(heading(b,c)-heading(a,b))
        val v=wrapAngle(heading(c,d)-heading(b,c))
        // A single corner, a noisy straight stroke, or a reversal is not an orbit.
        if(u*v<=0||abs(u+v)<.58||min(abs(u),abs(v))<.12||
            max(abs(u),abs(v))>1.35||min(abs(u),abs(v))/max(abs(u),abs(v))<.24)return null
        // Early coherent curvature can precede an axis reversal. The stricter
        // early gate rejects a single corner and noise around a straight path.
        if(center==null&&!reversed&&
            (abs(u+v)<.73||min(abs(u),abs(v))<.20||min(abs(u),abs(v))/max(abs(u),abs(v))<.44))return null
        val fit=fit(a,b,d)?:return null
        return Bend(fit.first,fit.second,sign(u+v),false)
    }
    private fun tangential(c:Point,from:Point,to:Point):Double{
        val x=(from.x+to.x)*.5-c.x;val y=(from.y+to.y)*.5-c.y
        val r=hypot(x,y)
        return if(r<5.0)0.0 else (x*(to.y-from.y)-y*(to.x-from.x))/r
    }
    fun update(old:Point,p:Point,selected:Int,config:WheelConfig,allowAcquire:Boolean=true,forceLinear:Boolean=false):Motion{
        val dx=p.x-old.x;val dy=p.y-old.y;val len=hypot(dx,dy)
        pathDistance+=len
        if(selections.isEmpty()||pathDistance-selections.last().distance>=2.0||selections.last().index!=selected)
            selections.addLast(SelectionSample(pathDistance,old,selected))
        while(selections.size>1&&(selections.first().distance<pathDistance-85.0||selections.size>64))selections.removeFirst()
        val added=sample(old,p)
        // A pause followed by a vertical departure is a new command. A pause
        // followed by side movement is still a horizontal re-start; retain
        // ownership rather than falling back to the old rotational winding.
        if(paused&&abs(dy)>=abs(dx)*1.20)linearMode=false
        if(center!=null&&departure==null&&!paused&&!linearMode)observeCycle(p)
        // A long, genuinely horizontal corridor is a different gesture, not
        // the tangent of the previous orbit. Measure the entire segment so
        // a shallow arc or a brief reversal cannot steal rotary ownership.
        if(center!=null && points.size>=5 && abs(dx)>abs(dy)*1.5){
            val c0=center!!
            fun horizontalCorridor(n:Int,fast:Boolean):Boolean{
                if(points.size<n)return false
                val recent=points.toList().takeLast(n)
                val a=recent.first();val b=recent.last()
                val x=b.x-a.x;val y=b.y-a.y
                val path=recent.zipWithNext().sumOf{(u,v)->dist(u,v)}
                val turn=abs(wrapAngle(heading(recent[n-3],b)-heading(a,recent[2])))
                val spread=recent.maxOf{it.y}-recent.minOf{it.y}
                val radial=abs(dist(c0,b)-dist(c0,a))
                return abs(x)>=path*.92 && spread<=(if(fast)4.5 else 6.5) &&
                    abs(y)<=abs(x)*.18 && turn<(if(fast).17 else .20) &&
                    abs(x)>=(if(fast)18.0 else 27.0) && (!fast||radial>=abs(x)*.48)
            }
            val outsideLoop=knownLoop&&(p.x<knownLeft-7.0||p.x>knownRight+7.0)
            val lateralDeparture=abs(dist(c0,p)-dist(c0,points[points.size-5]))>=12.0
            // A horizontal tangent inside a completed loop is not a new
            // linear gesture. Wait for a real lateral departure, a pause,
            // or a longer straight corridor beyond the local tangent.
            val genuineStraight=points.size>=9&&horizontalCorridor(9,false)&&lateralDeparture
            val eligible=paused||linearMode||outsideLoop||genuineStraight||
                (!knownLoop&&lateralDeparture&&pathDistance-cycleStartDistance>=90.0&&horizontalCorridor(7,false))
            if(eligible&&(horizontalCorridor(5,true)||horizontalCorridor(7,false))){
                if(!linearMode){linearMode=true;departure=null;straightTrial=null}
                linearY=old.y
            }
        }
        // Stay with a proven side-to-side stroke through a thumb reversal
        // (where dx may be almost zero) and through shallow hand drift.
        // A sustained vertical chord, not a single noisy frame, ends this mode.
        val verticalChord=if(points.size>=4){
            val q=points[points.size-4]
            val x=abs(p.x-q.x);val y=abs(p.y-q.y)
            y>=12.0&&y>=x*1.55
        }else false
        val pushHorizontal=linearMode&&center!=null&&!verticalChord&&
            (abs(p.y-linearY)<=15.0||abs(dx)>abs(dy)*1.9)
        if(!pushHorizontal)linearMode=false
        else if(abs(dx)>abs(dy)*1.9)linearY+=(p.y-linearY)*.20
        // Continue fitting the orbit even while transporting horizontally:
        // the latent winding and envelope still protect the next curved turn.
        if(pushHorizontal){departure=null;straightTrial=null;paused=false}
        val bend=if(added)geometry() else null
        val globalBend=if(added&&center!=null)broadGeometry() else null
        var c=center
        if(c==null&&bend!=null&&!forceLinear&&(allowAcquire||bend.broad)){
            c=bend.center;center=c;linearMode=false;radius=bend.radius;winding=bend.sign
        } else if(c!=null){
            // A local ellipse fit can briefly turn the wrong way. Reverse only
            // after sustained opposing tangent motion together with evidence
            // of actual backtracking or a distributed opposite bend.
            val tangent=tangential(c,old,p)
            val opposing=tangent*winding<0&&abs(tangent)>=len*.48
            if(opposing)reverseTravel+=len
            else reverseTravel=max(0.0,reverseTravel-len*1.6)
            val n=points.size
            val retrace=n>=5&&(max(0,n-8)..n-4).any{dist(points[it],points.last())<6.0}
            if(added){
                reverseSamples=if(opposing)reverseSamples+1 else 0
                retraceHits=if(opposing&&retrace)retraceHits+1 else max(0,retraceHits-1)
                oppositeBends=if(globalBend!=null&&globalBend.sign!=winding)oppositeBends+1
                    else max(0,oppositeBends-1)
            }
            // A single large outlier or migrated local center is not a
            // reversal. Require temporally distributed opposing motion AND
            // either physical backtracking or independent bend evidence.
            val reversal=reverseTravel>=18.0 && reverseSamples>=3 &&
                (retraceHits>=2 || oppositeBends>=4)
            if(reversal){
                winding=-winding;reverseTravel=0.0;oppositeBends=0;reverseSamples=0;retraceHits=0
            }

        }
        if(c!=null&&bend!=null&&bend.sign==winding&&departure==null&&!paused){
            val fit=bend.center
            // An eccentric ellipse has a migrating local center. Limit each
            // update rather than snapping to an unstable three-point estimate.
            val diff=dist(c,fit)
            val a=(.30*len/5.0).coerceIn(.04,.32)*min(1.0,40.0/max(40.0,diff))
            c=Point(c.x+(fit.x-c.x)*a,c.y+(fit.y-c.y)*a)
            center=c;radius+=(bend.radius-radius)*a
        }
        if(c==null){minY=min(minY,p.y);maxY=max(maxY,p.y);return Motion(false,0.0,linear=linearMode)}
        if(pushHorizontal){
            minY=min(minY,p.y);maxY=max(maxY,p.y)
            return Motion(true,dx,linear=true)
        }
        val r0=dist(c,old);val r1=dist(c,p)
        val radial=abs(r1-r0)
        val vertical=abs(dy)>abs(dx)*1.20
        val direction=if(dy<0)-1 else 1
        if(vertical&&bend==null){
            retrospectiveCommand(p,direction,config,selected)?.let{return it}
        }
        val n=points.size
        val localStraight=if(n>=7)abs(wrapAngle(heading(points[n-4],points[n-1])-
            heading(points[n-7],points[n-4])))<.25 else false
        if(!vertical || bend!=null || !localStraight || trialDirection!=direction)straightTrial=null
        if(vertical&&bend==null&&localStraight&&straightTrial==null){
            straightTrial=points[n-4]
            // A departure becomes observable after several dp. Refer to the
            // selection at the beginning of the straight corridor, not the
            // later point at which radial confidence finally crosses a gate.
            trialDirection=direction
        }
        var d=departure
        if(d==null && vertical && (paused || (localStraight && radial>=len*.30 && bend==null))){
            val target=if(paused)selected else corridorSelection(old,direction,selected)
            d=Departure(old,c,target,direction,paused,r0,min(minY,c.y-radius),max(maxY,c.y+radius))
            departure=d
        }
        if(paused && !vertical)paused=false
        if(d!=null){
            if(dist(d.path.last(),p)>=3.0)d.path.add(p)
            val flow=dy*d.direction
            d.forward+=max(0.0,flow);d.backward+=max(0.0,-flow);d.lateral+=abs(dx)
            val rd=dist(d.center,p)
            d.minRadius=min(d.minRadius,rd);d.maxRadius=max(d.maxRadius,rd)
            val y=(p.y-d.start.y)*d.direction;val x=abs(p.x-d.start.x)
            val chord=hypot(p.x-d.start.x,p.y-d.start.y)
            val deviation=if(chord<1e-6)0.0 else d.path.maxOf{q->
                abs((p.x-d.start.x)*(q.y-d.start.y)-(p.y-d.start.y)*(q.x-d.start.x))/chord
            }
            // If a suspected departure bends around the thumb's orbit, give
            // control back to rotary transport before it can reach threshold.
            val curved=(!d.paused&&bend!=null&&y<config.swipeDistance*.8)||
                (y>=18.0&&deviation>max(4.5,y*.15))
            val reject=curved||y< -3.0||d.backward>max(5.0,d.forward*.22)||
                x>max(9.0,y*.50+4.0)||d.lateral>max(12.0,y*.65+5.0)
            if(reject){departure=null;paused=false}
            else {
                val span=d.maxRadius-d.minRadius
                val required=config.swipeDistance+if(d.paused)0.0 else if(x<=5.0&&deviation<=2.2)8.0 else 16.0
                val straight=y>=required&&d.backward<=y*.15+3.0&&
                    (if(d.paused) x<=y*.40+4.0&&d.lateral<=y*.60+4.0&&deviation<=y*.13+1.0
                    else x<=y*.18+2.0&&d.lateral<=y*.30+4.0&&deviation<=max(3.5,y*.085))
                val departureSize=max(17.0,config.swipeDistance*.45)
                val offOrbit=abs(rd-radius)>=max(13.0,radius*.30) || rd<=max(7.0,radius*.45)
                val outside=if(d.direction<0)p.y<d.low-12.0 else p.y>d.high+12.0
                val radialStraight=span>=y*.65&&abs(rd-d.startingRadius)>=y*.55&&deviation<max(2.5,y*.065)
                // A straight stroke beyond the actual completed-loop envelope has
                // stronger evidence than an extrapolated local circle fit.
                // Keep the conservative gate for incomplete or unseen loops.
                val beyondKnown=knownLoop&&if(d.direction<0)p.y<knownLow-20.0 else p.y>knownHigh+20.0
                val knownExit=!d.paused&&beyondKnown&&offOrbit&&span>=departureSize&&bend==null&&
                    y>=config.swipeDistance&&x<=y*.27+2.0&&d.lateral<=y*.36+3.0&&
                    deviation<=max(2.7,y*.06)&&d.backward<=y*.12+2.0
                if(knownExit||straight&&(d.paused||span>=departureSize&&offOrbit&&(outside||radialStraight)))
                    return Motion(true,0.0,1.0,d.direction,d.selected,true)
                // A clear radial departure previews and freezes the selected
                // item. An ordinary arc tangent keeps moving instead.
                val corridor=(d.paused||span>=max(8.0,y*.46)&&x<=y*.22+2.0)
                val credible=corridor&&y>=(if(d.paused)8.0 else if(knownLoop&&!beyondKnown)20.0 else 14.0)
                if(credible)return Motion(true,0.0,(y/required).coerceIn(0.0,.98),d.direction,hold=true,previewTarget=d.selected)
                // Ignore the first few ambiguous dp to avoid changing the app
                // at the beginning of a deliberate radial stroke.
                if(d.paused)return Motion(true,0.0,hold=true)
            }
        }
        if(departure==null){minY=min(minY,p.y);maxY=max(maxY,p.y)}
        val t=tangential(c,old,p)
        // Length-based transport is continuous and bounded even if the path
        // crosses the physical fingerprint. Actual tangent sign permits reversal.
        val fraction=(abs(t)/max(len,1e-6)).coerceIn(0.0,1.0)
        val trial=straightTrial
        val trialOutside=knownLoop&&(p.y<knownLow-7.0||p.y>knownHigh+7.0)
        val soften=if(trial!=null&&vertical&&bend==null&&(!knownLoop||trialOutside))
            1.0-.45*RingEdge.smooth((dist(old,trial)-8.0)/20.0)*RingEdge.smooth((radial/max(len,1e-6)-.18)/.44)
            else 1.0
        // Near-radial noise must not creep the belt in the previous winding
        // direction. Use signed tangential displacement unless a current bend
        // supplies affirmative rotational evidence.
        val coherence=if(points.size>=3)RingEdge.smooth((dist(points[points.size-3],points.last())-3.0)/3.5) else 0.0
        val nPoints=points.size
        val backtrack=nPoints>=5&&(max(0,nPoints-8)..nPoints-4).any{dist(points[it],points.last())<6.0}
        val reversalBraking=if(reverseTravel>4.0&&backtrack)
            1.0-.80*RingEdge.smooth((reverseTravel-4.0)/12.0) else 1.0
        val orbitDistance=winding*len*(.88+.12*fraction)*reversalBraking
        // Fade spatial evidence continuously. Above the noise floor an
        // opposing one-frame fit must not reverse the displayed transport.
        val tangentDistance=if(coherence<.12&&len<1.5)t*.10
            else if(t*winding<0)0.0 else t
        val distance=(tangentDistance*(1-coherence)+orbitDistance*coherence)*soften
        return Motion(true,distance)
    }
}

/** Speed-sensitive gearing: fine motion remains physical, flicks get smoothly
 * increasing gain. The EMA is in wall time, not per sample count. */
internal class ScrollGain {
    private var speed=0.0
    private var previousDirection=0.0
    fun reset(){speed=0.0;previousDirection=0.0}

    // A cursor-like adaptive velocity-to-gain curve: estimate speed over
    // several samples in wall time and integrate gain over each displacement.
    // Filter the multiplier, NOT the displacement. Reversal moves immediately
    // in the new direction; it cannot inherit the previous fling's gain.
    private fun factor(distance:Double,dt:Double,acceleration:Double,rail:Boolean):Double{
        val elapsed=dt.coerceIn(.001,.250)
        val physical=abs(distance)
        val direction=sign(distance)
        if(physical>.25&&previousDirection!=0.0&&direction!=previousDirection)
            speed*=.25
        if(physical>.25)previousDirection=direction
        val v=(physical/elapsed).coerceAtMost(1600.0)
        val old=speed
        val tau=if(v>old).020 else .032
        fun at(t:Double)=v+(old-v)*exp(-t/tau)
        val strength=(if(acceleration<=.38)acceleration/.38 else 1.0+.49*(acceleration-.38)/.82).coerceIn(0.0,1.49)
        // Physically direct rail retains one-to-one slow movement; a thumb
        // control has a shorter base pitch and reaches acceleration earlier.
        val start=if(rail)205.0 else 95.0
        val end=if(rail)880.0 else 530.0
        fun gear(s:Double)=1.0+min(3.5,(if(rail)2.35 else 2.15)*strength)*
            RingEdge.smooth((s-start)/(end-start))
        speed=at(elapsed)
        return (gear(old)+4*gear(at(elapsed*.5))+gear(speed))/6
    }

    fun direct(distance:Double,dt:Double,acceleration:Double=.38)=factor(distance,dt,acceleration,true)
    fun thumb(distance:Double,dt:Double,acceleration:Double)=factor(distance,dt,acceleration,false)
}

/** Recent signed, visible transport; independent of sample cadence and
 * separate from gain. Measure over a bounded time window, resetting on
 * meaningful reversal rather than carrying stale momentum across a turn. */
internal class ReleaseVelocity {
    private data class Sample(val delta:Double,val time:Double)
    private val samples=ArrayDeque<Sample>()
    private var direction=0.0
    private var windowDuration=0.0
    fun reset(){samples.clear();direction=0.0;windowDuration=0.0}
    fun update(delta:Double,dt:Double):Double{
        val elapsed=dt.coerceIn(.001,.250)
        if(elapsed>.085)reset()
        val sign=sign(delta)
        if(abs(delta)>.065&&direction!=0.0&&sign!=direction)reset()
        if(abs(delta)>.065)direction=sign
        samples.addLast(Sample(delta,elapsed));windowDuration+=elapsed
        var duration=0.0;var travel=0.0
        for(i in samples.lastIndex downTo 0){
            val s=samples[i]
            val take=min(s.time,.050-duration)
            if(take<=0.0)break
            travel+=s.delta*(take/s.time);duration+=take
        }
        while(samples.size>1&&windowDuration-samples.first().time>=.050)windowDuration-=samples.removeFirst().time
        return (travel/max(duration,.008)).coerceIn(-100.0,100.0)
    }
}
