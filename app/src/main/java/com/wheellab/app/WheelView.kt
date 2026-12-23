package com.wheellab.app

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
    private val monochrome=ColorMatrixColorFilter(ColorMatrix().apply{
        setSaturation(0f)
        postConcat(ColorMatrix().apply{setScale(.84f,.84f,.84f,1f)})
    })
    private val handler=Handler(Looper.getMainLooper())
    private var snapshot:List<WheelItem> = emptyList()
    private var activePointer=-1
    private var downPoint=Point(0.0,0.0)
    private var lastPoint=downPoint
    private var openOnDown=false
    private var allowHold=false
    private var trace=mutableListOf<Point>()
    private var frameTime=0L
    private var openStarted=0L
    private var closeStarted=0L
    private var closingPosition=0.0
    private var closingSelected=0
    private var closingItems:List<WheelItem> = emptyList()
    private var lastHaptic=0L
    private val reflectedLight=Paint(Paint.ANTI_ALIAS_FLAG)
    private val normalFace=Typeface.create("sans-serif",Typeface.NORMAL)
    private val mediumFace=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private var lastLightX=Float.NaN;private var lastLightY=Float.NaN
    private var lightShader:Shader?=null
    private fun softLight(x:Float,y:Float):Shader{
        if(lastLightX!=x||lastLightY!=y||lightShader==null){
            lastLightX=x;lastLightY=y
            lightShader=RadialGradient(x,y,88f,intArrayOf(0x0E000000,0x04000000,0x00000000),floatArrayOf(0f,.45f,1f),Shader.TileMode.CLAMP)
        }
        return lightShader!!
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
            val again=engine.tick((now-frameTime).coerceAtLeast(1)/1000.0)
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
            engine.begin(lastPoint,android.os.SystemClock.uptimeMillis())
            openStarted=android.os.SystemClock.uptimeMillis()
            clickHaptic()
            onStatus("波轮 · ${snapshot.size} 项")
            invalidate()
        }
    }

    init { isClickable=true; isFocusable=true; contentDescription="单手应用波轮。长按圆心展开，双击搜索。" }
    private fun center()=Point(width/d*cxFrac.toDouble(),height/d*cyFrac.toDouble())
    private fun point(e:MotionEvent,index:Int=0)=Point(e.getX(index)/d.toDouble(),e.getY(index)/d.toDouble())
    private fun isNear(p:Point,q:Point,limit:Double)=hypot(p.x-q.x,p.y-q.y)<=limit
    fun configure(config:WheelConfig,x:Float,y:Float){closeWheel();engine.config=config;cxFrac=x;cyFrac=y;invalidate()}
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
        if(animate && engine.isOpen){
            closeStarted=android.os.SystemClock.uptimeMillis()
            closingPosition=engine.position;closingSelected=engine.selected;closingItems=snapshot
        }else{closingItems=emptyList();closeStarted=0L}
        handler.removeCallbacks(hold);removeCallbacks(frame);engine.close();gate.cancel()
        activePointer=-1;allowHold=false;snapshot=emptyList();trace.clear();invalidate()
        onStatus("01 · 单手应用波轮")
    }
    fun suspendGesture(){
        handler.removeCallbacks(hold);removeCallbacks(frame);gate.cancel();engine.cancel()
        activePointer=-1;allowHold=false;trace.clear();invalidate()
    }
    fun resumeSettling(){if(engine.isOpen&&!calibrating)animateSettle()}
    private fun clickHaptic(){
        val now=android.os.SystemClock.uptimeMillis()
        if(!engine.config.haptics || now-lastHaptic<17L)return
        lastHaptic=now
        performHapticFeedback(
            if(android.os.Build.VERSION.SDK_INT>=34)HapticFeedbackConstants.SEGMENT_TICK
            else HapticFeedbackConstants.CLOCK_TICK)
    }
    private fun animateSettle(){removeCallbacks(frame);frameTime=android.os.SystemClock.uptimeMillis();postOnAnimation(frame)}
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(calibrating)return calibrationTouch(e)
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(frame)
                val p=point(e);activePointer=e.getPointerId(0);downPoint=p;lastPoint=p;trace.clear();trace.add(p)
                openOnDown=engine.isOpen;allowHold=isNear(p,center(),29.0)
                if(allowHold) {gate.down(p,e.eventTime);if(!openOnDown)handler.postDelayed(hold,260)}
                else gate.cancel()
                if(openOnDown)engine.begin(p,e.eventTime,fromArc=!allowHold)
                invalidate();return true
            }
            MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_CANCEL -> {
                suspendGesture();if(engine.isOpen)animateSettle();return true
            }
            MotionEvent.ACTION_MOVE -> {
                val index=e.findPointerIndex(activePointer)
                if(index<0)return true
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
                val search=allowHold && gate.up(e.eventTime)
                activePointer=-1;allowHold=false
                if(search){engine.cancel();removeCallbacks(frame);openSearch();invalidate();return true}
                if(engine.isOpen){engine.release(e.eventTime);animateSettle()}
                invalidate();return true
            }
        }
        return true
    }
    private fun consumeMove(p:Point,t:Long):Boolean{
        lastPoint=p
        if(allowHold){gate.move(p);if(!engine.isOpen&&!isNear(p,downPoint,12.0)){allowHold=false;handler.removeCallbacks(hold)}}
        if(engine.config.trace){trace.add(p);if(trace.size>240)trace.removeAt(0)}
        if(engine.isOpen){
            val old=engine.selected
            val result=engine.move(p,t)
            if(old!=engine.selected)clickHaptic()
            when(result){
                is Outcome.Launch -> {
                    val choice=snapshot.getOrNull(result.index)
                    if(choice!=null&&onLaunch(choice)){closeWheel();return true}
                    closeWheel();return true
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
            c.circle(x,y,27f,ink,1.4f);c.circle(x,y,3f,ink)
            c.text("拖动校准圆心",x.coerceIn(74f,w-74f),(y-42f).coerceAtLeast(24f),13f,ink,true)
            c.text("${"%.0f".format(cxFrac*100)}% · ${"%.0f".format(cyFrac*100)}%",x.coerceIn(62f,w-62f),min(y+48f,h-12f),11f,soft)
            c.restore();return
        }
        val closing=!engine.isOpen&&closingItems.isNotEmpty()&&now-closeStarted<170L
        if(!closing&&!engine.isOpen){
            if(closingItems.isNotEmpty()) closingItems=emptyList()
            // Almost invisible at rest: this is a simulated contact, not a knob.
            c.circle(x,y,3f,Color.rgb(221,221,219))
            if(activePointer!=-1&&allowHold){
                reflectedLight.shader=RadialGradient(x,y,43f,intArrayOf(0x0B1C1C1C,0x001C1C1C),null,Shader.TileMode.CLAMP)
                c.drawCircle(x,y,43f,reflectedLight)
                reflectedLight.shader=null
            }
        }else{
            val list=if(closing)closingItems else snapshot
            val position=if(closing)closingPosition else engine.position
            val selected=if(closing)closingSelected else engine.selected
            val raw=if(closing) (1f-(now-closeStarted)/170f).coerceIn(0f,1f)
                else ((now-openStarted)/170f).coerceIn(0f,1f)
            val ease=if(closing)raw*raw else 1f-(1f-raw).pow(3)
            val r=engine.config.radius.toFloat()*(.96f+.04f*ease)
            val angle=engine.config.arcDegrees.toFloat()
            // A single localized material highlight, no dial plate, rings or ticks.
            reflectedLight.shader=softLight(x,y-r)
            reflectedLight.alpha=(ease*255).roundToInt().coerceIn(0,255)
            c.drawCircle(x,y-r,88f,reflectedLight)
            reflectedLight.shader=null;reflectedLight.alpha=255
            pen.color=Color.rgb(218,218,216);pen.alpha=(ease*165).toInt()
            pen.style=Paint.Style.STROKE;pen.strokeWidth=.9f;pen.strokeCap=Paint.Cap.ROUND
            val gap=angle/4f
            val arcStart=max(-2f,-position.toFloat())
            val arcEnd=min(2f,(list.lastIndex-position).toFloat())
            if(arcEnd>arcStart)c.drawArc(RectF(x-r,y-r,x+r,y+r),-90f+arcStart*gap,(arcEnd-arcStart)*gap,false,pen)
            pen.alpha=255
            val lo=max(0,floor(position-2.25).toInt());val hi=min(list.lastIndex,ceil(position+2.25).toInt())
            val visible=(lo..hi).filter{abs(it-position)<=2.22}.sortedByDescending{abs(it-position)}
            for(i in visible){
                val offset=(i-position).toFloat();val distance=abs(offset)
                val a=Math.toRadians((-90f+offset*gap).toDouble())
                val px=x+r*cos(a).toFloat();val py=y+r*sin(a).toFloat()
                val scale=(1f-.12f*distance).coerceIn(.73f,1f)
                val edge=(1f-((distance-1.78f)/.60f).coerceIn(0f,1f))
                val clarity=if(i==selected)1f else (.83f-.065f*distance).coerceAtLeast(.45f)
                val opacity=(clarity*edge*ease*255).toInt().coerceIn(0,255)
                val bm=list[i].app.icon
                val sz=48f*scale
                if(bm!=null){
                    pen.style=Paint.Style.FILL;pen.alpha=opacity;pen.colorFilter=monochrome
                    c.drawBitmap(bm,null,RectF(px-sz/2,py-sz/2,px+sz/2,py+sz/2),pen)
                    pen.colorFilter=null;pen.alpha=255
                }else c.text(list[i].app.name.take(1),px,py+5,17f,
                    Color.argb(opacity,29,29,29),true)
            }
            // A fixed focal position, indicated only with a tiny marker and aligned text.
            c.circle(x,y-r-32f,1.75f,Color.argb((ease*235).toInt(),29,29,29))
            list.getOrNull(selected)?.let { chosen ->
                val labelX=x.coerceIn(min(105f,w/2),max(w-105f,w/2))
                val labelY=(y-r-44f).coerceAtLeast(35f)
                val maxLabelWidth=(min(labelX,w-labelX)*2f-16f).coerceAtLeast(32f)
                pen.typeface=mediumFace;pen.textSize=17f
                var label=chosen.app.name
                if(pen.measureText(label)>maxLabelWidth){
                    while(label.length>1&&pen.measureText(label+"…")>maxLabelWidth)label=label.dropLast(1)
                    label+="…"
                }
                c.text(label,labelX,labelY,17f,Color.argb((ease*255).toInt(),29,29,29),true)
                val type=when{chosen.source->"模拟消息来源";chosen.pinned->"固定应用";else->""}
                val positionLabel=if(type.isEmpty())"${selected+1} / ${list.size}" else "$type · ${selected+1} / ${list.size}"
                c.text(positionLabel,labelX,labelY-24f,11f,Color.argb((ease*200).toInt(),105,105,103))
            }
            if(raw<1f && !closing || closing)postInvalidateOnAnimation()
        }
        if(engine.config.trace){
            pen.color=Color.rgb(130,130,130);pen.style=Paint.Style.STROKE;pen.strokeWidth=1.4f
            for(i in 1 until trace.size){val a=trace[i-1];val b=trace[i];c.drawLine(a.x.toFloat(),a.y.toFloat(),b.x.toFloat(),b.y.toFloat(),pen)}
            c.text("${engine.mode}  ${"%.2f".format(engine.position)}",w/2,28f,13f,soft)
        }
        c.restore()
    }
}
