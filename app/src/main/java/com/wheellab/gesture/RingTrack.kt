package com.wheellab.gesture

import kotlin.math.*

/**
 * A virtual circular belt whose rotation origin is below the viewport.
 * The fingerprint is an input anchor only, never this track's rotation origin.
 * Distances are dp; slot centres have constant chord spacing and tangent orientation.
 */
data class RingTrack(
    val viewportWidth: Double,
    val viewportHeight: Double,
    val origin: Point,
    val radius: Double,
    val iconSize: Double,
    val gap: Double,
    val stepRadians: Double,
    val fadeWidth: Double
) {
    val apex get() = Point(origin.x,origin.y-radius)
    val maxAngle get() = asin(((viewportWidth/2 + iconSize*.76)/radius).coerceIn(0.0,.94))
    val visibleSlots get() = maxAngle/stepRadians
    val layerTop get() = apex.y-iconSize*.76-3.0
    val layerBottom get() = origin.y-radius*cos(maxAngle)+iconSize*.76+3.0

    data class Slot(val center: Point, val tiltDegrees: Double)
    fun slot(offset: Double): Slot {
        val theta=offset*stepRadians
        return Slot(Point(origin.x+radius*sin(theta),origin.y-radius*cos(theta)),Math.toDegrees(theta))
    }
    fun angle(p: Point) = atan2(p.x-origin.x,origin.y-p.y)
    fun radiusAt(p: Point) = hypot(p.x-origin.x,p.y-origin.y)
    // A thumb may naturally drift diagonally across the on-screen row.
    // Project its horizontal coordinate onto the actual rail: radial drift
    // is not allowed to cancel a horizontal drag. An on-rail drag remains exact.
    fun horizontalAngle(p:Point)=asin(((p.x-origin.x)/radius).coerceIn(-.98,.98))
    fun lowerInputContains(p:Point):Boolean =
        p.x in 0.0..viewportWidth && p.y in (apex.y+iconSize*.44)..viewportHeight
    fun contains(p: Point): Boolean =
        p.x in 0.0..viewportWidth && p.y in 0.0..viewportHeight &&
            abs(angle(p))<=maxAngle && abs(radiusAt(p)-radius)<=max(30.0,iconSize*.66)

    companion object {
        const val DEFAULT_LIFT_DP=148.0
        // Old versions persisted their default when unrelated settings were changed.
        fun migratedLift(saved:Double,revision:Int):Double =
            if(revision==0 && saved==116.0)DEFAULT_LIFT_DP else saved

        fun layout(width: Double,height: Double,finger: Point,config: WheelConfig,displayBottom:Double=height): RingTrack {
            require(width>0 && height>0)
            // Comfortable distance from the thumb, plus space for a single focal label.
            val icon=(config.ringIconDp*(width/400.0).coerceIn(.90,1.07)).coerceIn(48.0,68.0)
            val lift=(config.ringLiftDp*(width/400.0).coerceIn(.88,1.15))
                .coerceAtMost(max(40.0,finger.y-icon*.72-50.0))
            val apexY=(finger.y-lift).coerceIn(min(height*.40,icon*.72+50.0),max(min(height*.40,icon*.72+50.0),height-icon*.76))
            // Larger shallow arc on tall/narrow screens; keep its centre off-screen.
            val radius=max(width*config.ringRadiusRatio,max(height,displayBottom)+24.0-apexY)
            val gap=config.ringGapDp
            val step=2*asin(((icon+gap)/(2*radius)).coerceIn(0.001,.45))
            return RingTrack(width,height,Point(width/2,apexY+radius),radius,icon,gap,step,
                (width*.12).coerceIn(40.0,54.0))
        }
    }
}

/** The reveal occupies a short vertical approach to the rail, never a
 * hidden angular offset in the scrolling coordinate. Spatial and opacity
 * channels use finite, continuous curves; the current velocity is carried
 * through an interruption or reversal. The label and icons share the pose. */
object RingMotion {
    const val ENTER_MS=220L
    const val EXIT_MS=140L
    const val ENTER_OFFSET=.24 // fraction of icon width, about 13dp on a phone
    const val EXIT_OFFSET=.28
    data class Frame(val offset: Double,val alpha: Double,val running:Boolean,val velocity:Double=0.0,
                     val alphaVelocity:Double=0.0,val acceleration:Double=0.0)
    private fun segment(elapsed:Long,duration:Long,x:Double,v:Double,a:Double,target:Double)=
        QuinticMotion.sample(elapsed.coerceAtLeast(0L)/1000.0,duration/1000.0,x,v,a,target)
    fun entering(elapsed:Long,enabled:Boolean=true):Frame {
        if(!enabled||elapsed>=ENTER_MS)return Frame(0.0,1.0,false)
        val p=segment(elapsed,ENTER_MS,ENTER_OFFSET,0.0,0.0,0.0)
        val u=(elapsed.toDouble()/140).coerceIn(0.0,1.0)
        val alpha=1-(1-u).pow(3)
        val av=3*(1-u).pow(2)/.140
        return Frame(p.x,alpha,true,p.v,av,p.a)
    }
    fun redirected(elapsed:Long,offset:Double,velocity:Double,acceleration:Double=0.0):Frame {
        // A shorter retarget only when the initial velocity can carry it, not
        // a fixed restart. Retain the spatial pose and first two derivatives.
        val duration=(if(velocity<-.01)min(140.0,max(65.0,2_000*abs(offset/velocity))) else 140.0).roundToLong()
        val p=segment(elapsed,duration,offset,velocity,acceleration,0.0)
        return Frame(p.x,1.0,elapsed<duration,p.v,0.0,p.a)
    }
    /** Label stays anchored. Dim only between detents, independently of the
     * discrete selection flip, then restore full readability during confirm. */
    fun labelOpacity(position:Double,confirmProgress:Double=0.0):Double {
        val d=abs(position-round(position))
        val alignment=1-WheelKinetics.smooth((d-.16)/.34)
        val normal=.55+.45*alignment
        return normal+(1-normal)*WheelKinetics.smooth((confirmProgress-.25)/.45)
    }
    fun exiting(elapsed:Long,enabled:Boolean=true,offset:Double=0.0,velocity:Double=0.0,
                initialAlpha:Double=1.0,initialAlphaVelocity:Double=0.0,acceleration:Double=0.0):Frame {
        if(!enabled||elapsed>=EXIT_MS)return Frame(EXIT_OFFSET,0.0,false)
        val p=segment(elapsed,EXIT_MS,offset,velocity,acceleration,EXIT_OFFSET)
        // Opacity is a non-mechanical effect: retain its exact value,
        // but never brighten a UI after the user has dismissed it.
        val f=segment(elapsed,EXIT_MS,initialAlpha,initialAlphaVelocity.coerceAtMost(0.0),0.0,0.0)
        return Frame(p.x,f.x.coerceIn(0.0,1.0),true,p.v,if(f.x in 0.0..1.0)f.v else 0.0,p.a)
    }
}

/**
 * Two independent attenuation stages. Item opacity follows its distance to the
 * display rim, then a fixed spatial alpha mask removes the cutting line.
 * Compositing onto the current surface mixes every pixel with THAT surface,
 * including a future non-white or dynamic background, rather than a white overlay.
 */
object RingEdge {
    fun smooth(t:Double):Double {
        val x=t.coerceIn(0.0,1.0)
        return x*x*(3.0-2.0*x)
    }
    fun itemAlpha(track:RingTrack,x:Double):Double {
        val distance=min(x,track.viewportWidth-x)
        val lead=track.iconSize*.10
        val depth=(track.iconSize*1.55).coerceIn(72.0,104.0)
        return smooth((distance+lead)/(depth+lead))
    }
    fun maskAlpha(track:RingTrack,x:Double):Double =
        smooth(min(x,track.viewportWidth-x)/track.fadeWidth)
}
