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

/** Short, non-overshooting, interruptible visual transition; not input physics. */
object RingMotion {
    const val ENTER_MS=220L
    const val EXIT_MS=140L
    const val ENTER_OFFSET=.65
    const val EXIT_OFFSET=.44
    data class Frame(val offset: Double,val alpha: Double,val running:Boolean)
    fun entering(elapsed:Long, enabled:Boolean=true):Frame {
        val t=if(enabled)(elapsed.toDouble()/ENTER_MS).coerceIn(0.0,1.0) else 1.0
        val settle=1-(1-t).pow(3)
        return Frame(ENTER_OFFSET*(1-settle), 1-(1-t).pow(2),t<1)
    }
    fun exiting(elapsed:Long,enabled:Boolean=true):Frame {
        val t=if(enabled)(elapsed.toDouble()/EXIT_MS).coerceIn(0.0,1.0) else 1.0
        return Frame(EXIT_OFFSET*t*t,(1-t)*(1-t),t<1)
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
