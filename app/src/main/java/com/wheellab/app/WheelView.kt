package com.wheellab.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.Toast
import com.wheellab.gesture.*
import com.wheellab.gesture.Point
import kotlin.math.*

class WheelView(context: Context, config: WheelConfig, x:Float, y:Float,
                private val items:()->List<WheelItem>,
                private val openSearch:()->Unit,
                private val onLaunch:(WheelItem)->Boolean,
                private val onStatus:(String)->Unit,
                private val onCalibrate:(Float,Float)->Unit) : View(context) {
    private val d=resources.displayMetrics.density
    private var cxFrac=x; private var cyFrac=y
    private val engine=WheelEngine(config)
    private val gate=PressGate()
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val handler=Handler(Looper.getMainLooper())
    private var snapshot:List<WheelItem> = emptyList()
    private var activePointer=-1
    private var primarySuspended=false
    private var primaryFromArc=false
    private var primaryFreeThumb=false
    private var traceStatus="无触点"
    private var downPoint=Point(0.0,0.0)
    private var lastPoint=downPoint
    private var allowHold=false
    private val trace=ContactTrail()
    private val tracePath=Path()
    private fun clearTrace(){trace.clear();tracePath.reset()}
    private fun beginTrace(p:Point){
        trace.begin(p);tracePath.reset();tracePath.moveTo(p.x.toFloat(),p.y.toFloat())
    }
    private fun appendTrace(p:Point){
        if(!engine.config.trace)return
        when(trace.add(p)){
            ContactTrail.Change.NONE->{}
            ContactTrail.Change.APPEND->tracePath.lineTo(p.x.toFloat(),p.y.toFloat())
            ContactTrail.Change.REBUILD->{
                tracePath.reset()
                for((i,q) in trace.points.withIndex()){
                    if(i==0)tracePath.moveTo(q.x.toFloat(),q.y.toFloat())
                    else tracePath.lineTo(q.x.toFloat(),q.y.toFloat())
                }
            }
        }
    }
    private var frameTime=0L
    private var openStarted=0L
    private var closeStarted=0L
    private var enteringInterruptedAt=-1L
    private var enteringInterruptedOffset=0.0
    private var enteringInterruptedVelocity=0.0
    private var enteringInterruptedAcceleration=0.0
    private var closingInitialOffset=0.0
    private var closingInitialVelocity=0.0
    private var closingInitialAlpha=1.0
    private var closingInitialAlphaVelocity=0.0
    private var closingInitialAcceleration=0.0
    private var closingIntentProgress=0.0
    private var closingLabelOpacity=1.0
    private var closingPosition=0.0
    private var closingSelected=0
    private var closingItems:List<WheelItem> = emptyList()
    private var lastHaptic=0L
    private val reflectedLight=Paint(Paint.ANTI_ALIAS_FLAG)
    private val normalFace=Typeface.create("sans-serif",Typeface.NORMAL)
    private val mediumFace=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private var trackCache:RingTrack?=null
    private var trackAnchorY=Double.NaN
    private val maskPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var maskWidth=Float.NaN
    private var maskFade=Float.NaN
    private val screenLocation=IntArray(2)
    private fun motionEnabled()=ValueAnimator.areAnimatorsEnabled()
    private fun ringTrack():RingTrack{
        val finger=center()
        val w=(width/d).toDouble().coerceAtLeast(1.0)
        val h=(height/d).toDouble().coerceAtLeast(1.0)
        val previous=trackCache
        if(previous!=null&&previous.viewportWidth==w&&previous.viewportHeight==h&&trackAnchorY==finger.y)return previous
        trackAnchorY=finger.y
        return RingTrack.layout(w,h,finger,engine.config,displayBottomLocal(h)).also{trackCache=it}
    }
    @Suppress("DEPRECATION")
    private fun displayBottomLocal(canvasHeight:Double):Double{
        val wm=context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds=if(android.os.Build.VERSION.SDK_INT>=30)wm.maximumWindowMetrics.bounds else null
        val bottom=if(bounds!=null&&bounds.width()>0&&bounds.height()>0)bounds.bottom else {
            val size=android.graphics.Point();wm.defaultDisplay.getRealSize(size);size.y
        }
        getLocationOnScreen(screenLocation)
        return max(canvasHeight,(bottom-screenLocation[1])/d.toDouble())
    }
    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int){
        super.onLayout(changed,left,top,right,bottom)
        if(changed)trackCache=null
    }
    private fun applyEdgeMask(c:Canvas,track:RingTrack,y1:Float,y2:Float){
        val w=track.viewportWidth.toFloat();val fade=track.fadeWidth.toFloat().coerceAtMost(w*.49f)
        if(maskWidth!=w||maskFade!=fade){
            maskWidth=w;maskFade=fade
            // Sample an eased, symmetric edge profile. Zero slope at both ends
            // prevents a visible seam where the fade starts or meets the screen.
            val span=fade/w
            val stops=floatArrayOf(0f,span*.25f,span*.5f,span*.75f,span,
                1f-span,1f-span*.75f,1f-span*.5f,1f-span*.25f,1f)
            val alpha=intArrayOf(0,40,128,215,255,255,215,128,40,0)
            maskPaint.shader=LinearGradient(0f,0f,w,0f,
                IntArray(alpha.size){Color.argb(alpha[it],0,0,0)},stops,Shader.TileMode.CLAMP)
        }
        c.drawRect(0f,y1,w,y2,maskPaint)
    }
    private fun entryFrame(now:Long):RingMotion.Frame{
        val frame=RingMotion.entering(now-openStarted,motionEnabled())
        if(enteringInterruptedAt<0L||!motionEnabled())return frame
        val redirect=RingMotion.redirected(now-enteringInterruptedAt,enteringInterruptedOffset,enteringInterruptedVelocity,enteringInterruptedAcceleration)
        return frame.copy(offset=redirect.offset,velocity=redirect.velocity,acceleration=redirect.acceleration,running=frame.running||redirect.running)
    }
    private fun interruptEntry(){
        if(enteringInterruptedAt>=0L)return
        val now=android.os.SystemClock.uptimeMillis()
        val f=entryFrame(now)
        if(f.running&&abs(f.offset)>.018){enteringInterruptedAt=now;enteringInterruptedOffset=f.offset;enteringInterruptedVelocity=f.velocity;enteringInterruptedAcceleration=f.acceleration}
    }
    private var calibrating=false
    private var calibrationPointer=-1
    private val paper=Color.rgb(250,250,249)
    private val ink=Color.rgb(29,29,29)
    private val soft=Color.rgb(131,131,128)
    private val frame=object:Runnable{
        override fun run(){
            val now=android.os.SystemClock.uptimeMillis()
            val old=engine.selected
            val again=engine.tick((now-frameTime).coerceAtLeast(0)/1000.0)
            frameTime=now
            if(old!=engine.selected)clickHaptic()
            invalidate()
            if(again)postOnAnimation(this)
        }
    }
    private val hold=Runnable{
        if(allowHold && activePointer!=-1 && gate.hold(android.os.SystemClock.uptimeMillis())){
            closingItems=emptyList();closeStarted=0L
            snapshot=items()
            engine.open(center(),snapshot.size)
            if(!engine.isOpen){Toast.makeText(context,"没有可启动应用",Toast.LENGTH_SHORT).show();return@Runnable}
            primaryFromArc=false;primaryFreeThumb=false
            engine.begin(lastPoint,android.os.SystemClock.uptimeMillis())
            openStarted=android.os.SystemClock.uptimeMillis()
            enteringInterruptedAt=-1L;enteringInterruptedOffset=0.0;enteringInterruptedVelocity=0.0;enteringInterruptedAcceleration=0.0
            if(engine.config.haptics){performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);lastHaptic=openStarted}
            onStatus("波轮 · ${snapshot.size} 项")
            invalidate()
        }
    }

    init { isClickable=true; isFocusable=true; contentDescription="单手应用波轮。长按圆心展开，双击搜索。" }
    private fun center()=Point(width/d*cxFrac.toDouble(),height/d*cyFrac.toDouble())
    private fun point(e:MotionEvent,index:Int=0)=Point(e.getX(index)/d.toDouble(),e.getY(index)/d.toDouble())
    private fun isNear(p:Point,q:Point,limit:Double)=hypot(p.x-q.x,p.y-q.y)<=limit
    fun configure(config:WheelConfig,x:Float,y:Float){closeWheel();engine.config=config;cxFrac=x;cyFrac=y;trackCache=null;invalidate()}
    fun isExpanded()=engine.isOpen
    fun isCalibrating()=calibrating
    fun startCalibration(){
        closeWheel();calibrating=true;calibrationPointer=-1
        contentDescription="拖动或点击以校准圆心";invalidate()
    }
    fun stopCalibration(){
        calibrating=false;calibrationPointer=-1
        contentDescription="单手应用波轮。长按圆心展开，双击搜索。";invalidate()
    }
    private fun moveCalibration(e:MotionEvent,index:Int){
        if(width<=0||height<=0)return
        cxFrac=(e.getX(index)/width).coerceIn(.10f,.90f)
        cyFrac=(e.getY(index)/height).coerceIn(.30f,.97f)
        invalidate()
    }
    private fun calibrationTouch(e:MotionEvent):Boolean{
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{calibrationPointer=e.getPointerId(0);moveCalibration(e,0)}
            MotionEvent.ACTION_MOVE->{val i=e.findPointerIndex(calibrationPointer);if(i>=0)moveCalibration(e,i)}
            MotionEvent.ACTION_UP->{val i=e.findPointerIndex(calibrationPointer);if(i>=0)moveCalibration(e,i)
                calibrationPointer=-1;onCalibrate(cxFrac,cyFrac)}
            MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_CANCEL->{calibrationPointer=-1;onCalibrate(cxFrac,cyFrac)}
        }
        return true
    }
    fun closeWheel(animate:Boolean=false){
        if(animate && engine.isOpen && motionEnabled()){
            closeStarted=android.os.SystemClock.uptimeMillis()
            val current=entryFrame(closeStarted)
            closingInitialOffset=current.offset;closingInitialVelocity=current.velocity;closingInitialAlpha=current.alpha
            closingInitialAlphaVelocity=current.alphaVelocity;closingInitialAcceleration=current.acceleration
            closingIntentProgress=engine.intentProgress
            closingLabelOpacity=RingMotion.labelOpacity(engine.visualPosition,engine.intentProgress)
            closingPosition=engine.visualPosition;closingSelected=engine.selected;closingItems=snapshot
        }else{closingItems=emptyList();closeStarted=0L}
        handler.removeCallbacks(hold);removeCallbacks(frame);engine.close();gate.cancel()
        activePointer=-1;primarySuspended=false;allowHold=false;parent?.requestDisallowInterceptTouchEvent(false);snapshot=emptyList();clearTrace();traceStatus="结束";invalidate()
        onStatus("01 · 单手应用波轮")
    }
    fun suspendGesture(keepTrace:Boolean=false,reason:String="已暂停"){
        handler.removeCallbacks(hold);removeCallbacks(frame);gate.cancel();engine.cancel()
        activePointer=-1;primarySuspended=false;allowHold=false;parent?.requestDisallowInterceptTouchEvent(false)
        if(!keepTrace)clearTrace()
        traceStatus=reason;invalidate()
    }
    fun resumeSettling(){if(engine.isOpen&&!calibrating)animateSettle()}
    private fun clickHaptic(){
        val now=android.os.SystemClock.uptimeMillis()
        if(!engine.config.haptics || now-lastHaptic<32L)return
        val frequent=now-lastHaptic<80L
        lastHaptic=now
        performHapticFeedback(
            if(android.os.Build.VERSION.SDK_INT>=34)
                if(frequent)HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.SEGMENT_TICK
            else HapticFeedbackConstants.CLOCK_TICK)
    }
    private fun animateSettle(){
        removeCallbacks(frame)
        if(!motionEnabled()){engine.settleImmediately();invalidate();return}
        frameTime=android.os.SystemClock.uptimeMillis();postOnAnimation(frame)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(calibrating)return calibrationTouch(e)
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN -> {
                val p=point(e)
                val openOnDown=engine.isOpen
                allowHold=isNear(p,center(),FingerprintAnchor.HIT_RADIUS_DP)
                val track=if(openOnDown){
                    val base=ringTrack();val yShift=entryFrame(android.os.SystemClock.uptimeMillis()).offset*base.iconSize
                    base.copy(origin=Point(base.origin.x,base.origin.y+yShift))
                }else null
                // Only a contact on an interactive region owns this gesture.
                // An incidental touch on the background must not freeze an
                // ongoing snap/fling, nor cancel it on a later pointer event.
                val direct=track?.contains(p)==true&&!allowHold
                val freeThumb=!allowHold&&!direct&&track?.lowerInputContains(p)==true
                if(!allowHold&&!direct&&!freeThumb){
                    activePointer=-1;primarySuspended=false;gate.cancel();return true
                }
                activePointer=e.getPointerId(0);primarySuspended=false
                primaryFromArc=direct;primaryFreeThumb=freeThumb
                downPoint=p;lastPoint=p;beginTrace(p);traceStatus="跟踪中"
                parent?.requestDisallowInterceptTouchEvent(true)
                if(allowHold) {
                    gate.down(p,e.eventTime)
                    if(!openOnDown)handler.postAtTime(hold,
                        max(android.os.SystemClock.uptimeMillis(),e.eventTime+260L))
                }else gate.cancel()
                if(openOnDown){
                    removeCallbacks(frame)
                    interruptEntry()
                    if(primaryFreeThumb)engine.beginFreeThumb(p,e.eventTime)
                    else engine.begin(p,e.eventTime,fromArc=primaryFromArc,track=track)
                }
                invalidate();return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if(activePointer!=-1){suspendGesture(keepTrace=true,reason="系统取消");if(engine.isOpen)animateSettle()}
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if(activePointer!=-1){
                    // Do not transfer ownership or abandon the original finger.
                    // While more than one contact is present, block all commands.
                    handler.removeCallbacks(hold);removeCallbacks(frame);gate.cancel();engine.cancel()
                    allowHold=false;primarySuspended=true;traceStatus="多触点暂缓"
                    val i=e.findPointerIndex(activePointer)
                    if(i>=0){lastPoint=point(e,i);appendTrace(lastPoint)}
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if(activePointer!=-1){
                    if(e.getPointerId(e.actionIndex)==activePointer){
                        // The original finger is gone; another finger may not inherit its gesture.
                        suspendGesture(keepTrace=true,reason="主触点离开")
                        if(engine.isOpen)animateSettle()
                    }else if(primarySuspended&&e.pointerCount==2){
                        val i=e.findPointerIndex(activePointer)
                        if(i>=0){
                            val p=point(e,i);lastPoint=p;appendTrace(p)
                            primarySuspended=false;traceStatus="跟踪中"
                            if(engine.isOpen){
                                if(primaryFreeThumb)engine.beginFreeThumb(p,e.eventTime)
                                else engine.begin(p,e.eventTime,primaryFromArc,if(primaryFromArc)ringTrack() else null)
                            }
                            invalidate()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(activePointer==-1)return true
                val index=e.findPointerIndex(activePointer)
                if(index<0){suspendGesture(keepTrace=true,reason="主触点缺失");if(engine.isOpen)animateSettle();return true}
                if(primarySuspended){
                    // Record the original finger for diagnosis, without moving
                    // or launching while an ambiguous secondary contact exists.
                    for(h in 0 until e.historySize)appendTrace(Point(e.getHistoricalX(index,h)/d.toDouble(),e.getHistoricalY(index,h)/d.toDouble()))
                    lastPoint=point(e,index);appendTrace(lastPoint);invalidate();return true
                }
                // Historical high-rate positions preserve accumulated angle across samples.
                for(h in 0 until e.historySize){
                    val p=Point(e.getHistoricalX(index,h)/d.toDouble(),e.getHistoricalY(index,h)/d.toDouble())
                    if(consumeMove(p,e.getHistoricalEventTime(h)))return true
                }
                consumeMove(point(e,index),e.eventTime);return true
            }
            MotionEvent.ACTION_UP -> {
                if(activePointer==-1)return true
                handler.removeCallbacks(hold)
                // The terminal position participates in tap qualification, not
                // in launch recognition: lifting alone is never confirmation.
                val i=e.findPointerIndex(activePointer)
                if(i>=0)appendTrace(point(e,i))
                if(allowHold&&i>=0)gate.move(point(e,i))
                val search=!primarySuspended&&allowHold&&i>=0&&gate.up(e.eventTime)
                val ambiguous=primarySuspended
                activePointer=-1;primarySuspended=false;allowHold=false
                parent?.requestDisallowInterceptTouchEvent(false);traceStatus="已松手"
                if(ambiguous){gate.cancel();engine.cancel();if(engine.isOpen)animateSettle();invalidate();return true}
                if(search){engine.cancel();removeCallbacks(frame);openSearch();invalidate();return true}
                if(engine.isOpen){
                    if(i>=0&&primaryFromArc)engine.finishRailContact(point(e,i),e.eventTime)
                    engine.release(e.eventTime);animateSettle()
                }
                invalidate();return true
            }
        }
        return true
    }
    private fun consumeMove(p:Point,t:Long):Boolean{
        val moved=isNear(p,lastPoint,.30).not()
        lastPoint=p
        if(allowHold){gate.move(p);if(!engine.isOpen&&!isNear(p,downPoint,12.0)){allowHold=false;handler.removeCallbacks(hold)}}
        appendTrace(p)
        if(engine.isOpen){
            if(moved)interruptEntry()
            val old=engine.selected
            val result=engine.move(p,t)
            if(old!=engine.selected)clickHaptic()
            when(result){
                is Outcome.Launch -> {
                    val choice=snapshot.getOrNull(result.index)
                    if(choice!=null&&onLaunch(choice)){
                        if(engine.config.haptics && android.os.Build.VERSION.SDK_INT>=30)performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        closeWheel(true);return true
                    }
                    closeWheel(true);return true
                }
                Outcome.Close -> {closeWheel(true);return true}
                Outcome.None -> {}
            }
            invalidate()
        }
        return false
    }
    private fun Canvas.text(s:String,x:Float,y:Float,size:Float,color:Int,medium:Boolean=false){
        pen.style=Paint.Style.FILL;pen.color=color;pen.textSize=size;pen.textAlign=Paint.Align.CENTER
        pen.typeface=if(medium)mediumFace else normalFace
        drawText(s,x,y,pen)
    }
    private fun Canvas.circle(x:Float,y:Float,r:Float,color:Int,stroke:Float=0f){
        pen.color=color;pen.style=if(stroke>0)Paint.Style.STROKE else Paint.Style.FILL;pen.strokeWidth=stroke
        drawCircle(x,y,r,pen)
    }
    override fun onDraw(c:Canvas){
        super.onDraw(c)
        c.save();c.scale(d,d)
        val w=width/d;val h=height/d
        val center=center();val x=center.x.toFloat();val y=center.y.toFloat()
        val now=android.os.SystemClock.uptimeMillis()
        if(calibrating){
            pen.color=Color.rgb(195,195,191);pen.style=Paint.Style.STROKE;pen.strokeWidth=1f
            pen.pathEffect=DashPathEffect(floatArrayOf(4f,5f),0f)
            c.drawLine(16f,y,w-16f,y,pen);c.drawLine(x,16f,x,h-16f,pen)
            pen.pathEffect=null
            val hitRadius=FingerprintAnchor.HIT_RADIUS_DP.toFloat()
            c.circle(x,y,hitRadius,ink,1.4f);c.circle(x,y,3f,ink)
            val labelBelow=y-hitRadius<44f
            val titleY=if(labelBelow) min(y+hitRadius+22f,h-28f) else y-hitRadius-12f
            val metaY=if(labelBelow) min(y+hitRadius+40f,h-12f) else if(y+hitRadius+20f<h-8f) y+hitRadius+20f else titleY-18f
            c.text("拖动校准圆心",x.coerceIn(74f,w-74f),titleY,13f,ink,true)
            c.text("${"%.0f".format(cxFrac*100)}% · ${"%.0f".format(cyFrac*100)}%",x.coerceIn(62f,w-62f),metaY,11f,soft)
            c.restore();return
        }
        val closingFrame=RingMotion.exiting(now-closeStarted,motionEnabled(),closingInitialOffset,closingInitialVelocity,closingInitialAlpha,closingInitialAlphaVelocity,closingInitialAcceleration)
        val closing=!engine.isOpen&&closingItems.isNotEmpty()&&closingFrame.running
        if(!closing&&!engine.isOpen){
            if(closingItems.isNotEmpty()) closingItems=emptyList()
            // Almost invisible at rest: this is a simulated contact, not a knob.
            c.circle(x,y,3f,Color.rgb(221,221,219))
            if(activePointer!=-1&&allowHold){
                reflectedLight.shader=RadialGradient(x,y,FingerprintAnchor.HIT_RADIUS_DP.toFloat(),intArrayOf(0x0B1C1C1C,0x001C1C1C),null,Shader.TileMode.CLAMP)
                c.drawCircle(x,y,FingerprintAnchor.HIT_RADIUS_DP.toFloat(),reflectedLight)
                reflectedLight.shader=null
            }
        }else{
            val list=if(closing)closingItems else snapshot
            val position=if(closing)closingPosition else engine.visualPosition
            val selected=if(closing)closingSelected else engine.selected
            val track=ringTrack()
            val motion=if(closing)closingFrame else entryFrame(now)
            val apex=track.apex
            val trackX=apex.x.toFloat();val trackY=apex.y.toFloat()
            val sz=track.iconSize.toFloat()
            val layerTop=track.layerTop.toFloat().coerceAtLeast(0f)
            val layerBottom=track.layerBottom.toFloat().coerceAtMost(h)
            val visualPosition=position
            // One coherent pose: rise/fade the complete belt and its label,
            // independent of the index/velocity driven by the finger.
            val contentSave=c.save()
            c.translate(0f,(motion.offset*track.iconSize).toFloat())
            // A narrow compositing layer only for the belt, not a full-screen blur/overlay.
            if(layerBottom>layerTop){
                val layer=c.saveLayer(0f,layerTop,w,layerBottom,null)
                val range=track.visibleSlots
                val lo=max(0,ceil(visualPosition-range).toInt())
                val hi=min(list.lastIndex,floor(visualPosition+range).toInt())
                for(i in lo..hi){
                    val offset=i-visualPosition
                    val slot=track.slot(offset)
                    val px=slot.center.x.toFloat()
                    val intent=if(closing)closingIntentProgress else engine.intentProgress
                    // Keep the belt on its physical rail. Tentative recognition must not lift icons.
                    val py=slot.center.y.toFloat()
                    // No perspective shrink: icons are equally sized objects mounted on one real ring.
                    val focus=RingEdge.smooth((1-abs(offset)).coerceIn(0.0,1.0))
                    val weight=(.88+.12*focus)*(1-.17*RingEdge.smooth((intent-.45)/.55)*(1-focus))
                    // First merge the entire item into the underlying material as it
                    // approaches the rim, then apply the display-space mask to its pixels.
                    val opacity=(weight*RingEdge.itemAlpha(track,slot.center.x)*motion.alpha*255)
                        .roundToInt().coerceIn(0,255)
                    if(opacity==0)continue
                    val save=c.save()
                    c.rotate(slot.tiltDegrees.toFloat(),px,py)
                    val bm=list[i].app.icon
                    if(bm!=null){
                        pen.style=Paint.Style.FILL;pen.color=Color.WHITE;pen.alpha=opacity
                        pen.colorFilter=null
                        c.drawBitmap(bm,null,RectF(px-sz/2,py-sz/2,px+sz/2,py+sz/2),pen)
                        pen.alpha=255
                    }else c.text(list[i].app.name.take(1),px,py+sz*.12f,sz*.40f,
                        Color.argb(opacity,29,29,29),true)
                    c.restoreToCount(save)
                }
                applyEdgeMask(c,track,layerTop,layerBottom)
                c.restoreToCount(layer)
            }
            // A quiet stationary focal label. Its position does not rotate or follow the finger.
            list.getOrNull(selected)?.let { chosen ->
                val labelY=(trackY-sz/2-15f).coerceAtLeast(30f)
                val font=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,16f,resources.displayMetrics)/d
                val metaFont=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,12f,resources.displayMetrics)/d
                val maxLabelWidth=(w-48f).coerceAtLeast(32f)
                pen.typeface=mediumFace;pen.textSize=font
                var label=chosen.app.name
                if(pen.measureText(label)>maxLabelWidth){
                    while(label.length>1&&pen.measureText(label+"…")>maxLabelWidth)label=label.dropLast(1)
                    label+="…"
                }
                val labelAlpha=motion.alpha*(if(closing)closingLabelOpacity else RingMotion.labelOpacity(visualPosition,engine.intentProgress))
                c.text(label,trackX,labelY,font,Color.argb((labelAlpha*255).roundToInt(),29,29,29),true)
                if(engine.config.trace){
                    val type=when{chosen.source->"模拟消息来源";chosen.pinned->"固定应用";else->""}
                    val positionLabel=if(type.isEmpty())"${selected+1} / ${list.size}" else "$type · ${selected+1} / ${list.size}"
                    c.text(positionLabel,trackX,labelY-font-6f,metaFont,Color.argb((motion.alpha*255).roundToInt(),96,96,94))
                }
            }
            c.restoreToCount(contentSave)
            if(motion.running)postInvalidateOnAnimation()
        }
        if(engine.config.trace){
            pen.color=Color.rgb(130,130,130);pen.style=Paint.Style.STROKE;pen.strokeWidth=1.4f
            c.drawPath(tracePath,pen)
            c.text("${engine.mode}  ${"%.2f".format(engine.position)}  ${"%.2f".format(engine.intentProgress)}",w/2,28f,13f,soft)
            c.text(traceStatus,w/2,44f,11f,soft)
        }
        c.restore()
    }
}
