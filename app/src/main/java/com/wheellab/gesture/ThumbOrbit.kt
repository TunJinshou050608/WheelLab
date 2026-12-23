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
                      val direction:Int=0,val confirm:Int?=null,val hold:Boolean=false)
    private data class Departure(val start:Point,val center:Point,val selected:Int,val direction:Int,
                                 val paused:Boolean,val startingRadius:Double,
                                 var lateral:Double=0.0,var backward:Double=0.0,var forward:Double=0.0,
                                 var minRadius:Double=startingRadius,var maxRadius:Double=startingRadius,
                                 val path:MutableList<Point> = mutableListOf(start))
    private val points=ArrayDeque<Point>()
    private var center:Point?=null
    private var radius=0.0
    private var winding=0.0
    private var remainder=0.0
    private var departure:Departure?=null
    private var paused=false
    val active get()=center!=null

    fun reset(p:Point){
        points.clear();points.add(p);remainder=0.0
        center=null;radius=0.0;winding=0.0;paused=false;departure=null
    }
    fun pause(p:Point){
        points.clear();points.add(p);remainder=0.0
        departure=null;paused=center!=null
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
            points.addLast(sample);if(points.size>13)points.removeFirst()
            next+=5.0;added=true
        }
        remainder=(remainder+len)%5.0
        return added
    }
    private fun geometry():Pair<Pair<Point,Double>,Double>?{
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
        return fit to sign(u+v)
    }
    private fun tangential(c:Point,from:Point,to:Point):Double{
        val x=(from.x+to.x)*.5-c.x;val y=(from.y+to.y)*.5-c.y
        val r=hypot(x,y)
        return if(r<5.0)0.0 else (x*(to.y-from.y)-y*(to.x-from.x))/r
    }
    fun update(old:Point,p:Point,selected:Int,config:WheelConfig,allowAcquire:Boolean=true):Motion{
        val dx=p.x-old.x;val dy=p.y-old.y;val len=hypot(dx,dy)
        val added=sample(old,p)
        val bend=if(added)geometry() else null
        var c=center
        if(c==null&&bend!=null&&allowAcquire){
            c=bend.first.first;center=c;radius=bend.first.second;winding=bend.second
        } else if(c!=null&&bend!=null&&departure==null&&!paused){
            val fit=bend.first.first
            // An eccentric ellipse has a migrating local center. Limit each
            // update rather than snapping to an unstable three-point estimate.
            val diff=dist(c,fit)
            val a=(.30*len/5.0).coerceIn(.04,.32)*min(1.0,40.0/max(40.0,diff))
            c=Point(c.x+(fit.x-c.x)*a,c.y+(fit.y-c.y)*a)
            center=c;radius+=(bend.first.second-radius)*a
            winding=bend.second
        }
        if(c==null)return Motion(false,0.0)
        val r0=dist(c,old);val r1=dist(c,p)
        val radial=abs(r1-r0)
        val vertical=abs(dy)>abs(dx)*1.20
        var d=departure
        if(d==null && vertical && (paused || (radial>=len*.58 && bend==null))){
            d=Departure(old,c,selected,if(dy<0)-1 else 1,paused,r0)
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
                val straight=y>=config.swipeDistance&&x<=y*.40+4.0&&d.lateral<=y*.60+4.0&&d.backward<=y*.15+3.0&&deviation<=y*.13+1.0
                val departureSize=max(17.0,config.swipeDistance*.45)
                val offOrbit=abs(rd-radius)>=max(13.0,radius*.30) || rd<=max(7.0,radius*.45)
                if(straight&&(d.paused||span>=departureSize&&offOrbit))
                    return Motion(true,0.0,1.0,d.direction,d.selected,true)
                // A clear radial departure previews and freezes the selected
                // item. An ordinary arc tangent keeps moving instead.
                val credible=(d.paused||span>=max(6.0,y*.42))&&y>=5.0
                if(credible)return Motion(true,0.0,(y/config.swipeDistance).coerceIn(0.0,.98),d.direction,hold=true)
                // Ignore the first few ambiguous dp to avoid changing the app
                // at the beginning of a deliberate radial stroke.
                if(d.paused||radial>=len*.65)return Motion(true,0.0,hold=true)
            }
        }
        val t=tangential(c,old,p)
        // Length-based transport is continuous and bounded even if the path
        // crosses the physical fingerprint. Actual tangent sign permits reversal.
        val sign=if(abs(t)>len*.20)sign(t) else winding
        val distance=sign*len*(.65+.35*(abs(t)/max(len,1e-6)).coerceIn(0.0,1.0))
        return Motion(true,distance)
    }
}

/** Speed-sensitive gearing: fine motion remains physical, flicks get smoothly
 * increasing gain. The EMA is in wall time, not per sample count. */
internal class ScrollGain {
    private var speed=0.0
    fun reset(){speed=0.0}
    fun direct(distance:Double,dt:Double):Double{
        val v=abs(distance)/max(dt,.001)
        speed+=(v-speed)*(1-exp(-dt/.035))
        return 1.0+1.05*RingEdge.smooth((speed-310.0)/790.0)
    }
    fun thumb(distance:Double,dt:Double,acceleration:Double):Double{
        val v=abs(distance)/max(dt,.001)
        speed+=(v-speed)*(1-exp(-dt/.045))
        return 1.0+acceleration*RingEdge.smooth((speed-150.0)/650.0)
    }
}
