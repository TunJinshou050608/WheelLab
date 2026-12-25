package com.wheellab.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.icu.text.Transliterator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import com.wheellab.calendar.*
import com.wheellab.gesture.*
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.math.*

data class AppEntry(val id: String, val name: String, val keys: SearchKeys,
                    val component: ComponentName, val icon: Bitmap?)
data class WheelItem(val app: AppEntry, val source: Boolean = false, val pinned: Boolean = false)

class MainActivity : Activity() {
    private val pref by lazy { getSharedPreferences("wheel",MODE_PRIVATE) }
    private val worker=Executors.newSingleThreadExecutor()
    private lateinit var canvas: WheelView
    private lateinit var calendarView: CalendarCardView
    private lateinit var calendarStore: CalendarStore
    private lateinit var headerView: LinearLayout
    private lateinit var calendarExitButton: TextView
    private lateinit var status: TextView
    private lateinit var calendarButton: TextView
    private lateinit var debugButton: TextView
    private var showingCalendar=false
    private var apps: List<AppEntry> = emptyList()
    private var pinned: List<String> = emptyList()
    private var source: String? = null
    private var centerX=FingerprintAnchor.SCREEN_X
    private var centerY=FingerprintAnchor.SCREEN_Y
    private var centerCustomized=false
    private var cfg=WheelConfig()
    private var destroyed=false
    private var loading=false
    private val density get()=resources.displayMetrics.density
    private fun dp(v:Float)=(v*density).roundToInt()
    private val paper=Color.rgb(250,250,249)
    private val ink=Color.rgb(29,29,29)


    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        loadPrefs()
        val today=LocalDate.now()
        calendarStore=pref.getString("calendar_events",null)?.let{CalendarStore.decode(it,today)}
            ?: CalendarStore(today)
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;setBackgroundColor(paper)
        }
        root.setOnApplyWindowInsetsListener { v,insets ->
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        headerView=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(24f),dp(16f),dp(18f),dp(10f))}
        val titles=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        titles.addView(TextView(this).apply{text="WheelLab";textSize=23f;letterSpacing=-0.036f;setTextColor(ink);typeface=Typeface.create("sans-serif-medium",0);includeFontPadding=false})
        status=TextView(this).apply{text="01 / 单手波轮";textSize=12f;setTextColor(Color.rgb(123,123,121));setPadding(0,dp(6f),0,0);includeFontPadding=false}
        titles.addView(status)
        headerView.addView(titles,LinearLayout.LayoutParams(0,-2,1f))
        calendarButton=TextView(this).apply {
            text="日历";textSize=13f;setTextColor(ink);gravity=Gravity.CENTER
            background=null
            setPadding(dp(12f),dp(12f),dp(10f),dp(12f))
            minHeight=dp(44f);isClickable=true;isFocusable=true
            contentDescription="调试切换日历视图"
            setOnClickListener { setCalendarVisible(!showingCalendar) }
        }
        headerView.addView(calendarButton,LinearLayout.LayoutParams(-2,-2))
        debugButton=TextView(this).apply {
            text="调试";textSize=13f;setTextColor(ink);gravity=Gravity.CENTER
            background=null
            setPadding(dp(12f),dp(12f),dp(8f),dp(12f))
            minHeight=dp(44f);isClickable=true;isFocusable=true
            contentDescription="打开独立调试面板"
            setOnClickListener {
                if(canvas.isCalibrating()){
                    canvas.stopCalibration();persist();text="调试";status.text="01 / 单手波轮"
                }else settings()
            }
        }
        headerView.addView(debugButton,LinearLayout.LayoutParams(-2,-2))
        root.addView(headerView)
        val stage=FrameLayout(this)
        canvas=WheelView(this,cfg,centerX,centerY,
            items={ordered()},
            openSearch={search()},
            onLaunch={launch(it)},
            onStatus={if(!showingCalendar)status.text=it},
            onCalibrate={x,y->centerX=x;centerY=y;centerCustomized=true;persist(false)})
        calendarView=CalendarCardView(this,calendarStore,centerX,centerY,
            onRequestCreate={date,startMin->openCreateEvent(date,startMin)},
            onStoreChanged={persistCalendar()},
            onStatus={}).apply { visibility=View.GONE }
        calendarExitButton=TextView(this).apply {
            text="← 波轮";textSize=12.5f;setTextColor(Color.rgb(123,123,121));gravity=Gravity.CENTER
            background=null;setPadding(dp(14f),dp(10f),dp(16f),dp(10f))
            minHeight=dp(40f);isClickable=true;isFocusable=true;visibility=View.GONE
            contentDescription="返回单手波轮"
            setOnClickListener { setCalendarVisible(false) }
        }
        stage.addView(canvas,FrameLayout.LayoutParams(-1,-1))
        stage.addView(calendarView,FrameLayout.LayoutParams(-1,-1))
        stage.addView(calendarExitButton,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.END).apply{topMargin=dp(6f);rightMargin=dp(4f)})
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        // Recalculate when the canvas or its screen offset changes (header, system bars, insets).
        stage.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> updateAutomaticCenter() }
        root.viewTreeObserver.addOnGlobalLayoutListener { updateAutomaticCenter() }
        refreshApps()
    }
    override fun onResume(){super.onResume();if(::canvas.isInitialized){refreshApps();canvas.resumeSettling()}}
    override fun onPause(){if(::canvas.isInitialized)canvas.suspendGesture();super.onPause()}
    override fun onDestroy(){destroyed=true;worker.shutdownNow();super.onDestroy()}
    @Deprecated("Back behavior from Activity; default returns to existing launcher/task.")
    override fun onBackPressed(){
        if(showingCalendar){
            if(calendarView.isMonthPickerOpen())calendarView.closeMonthPicker()
            else setCalendarVisible(false)
        }else if(canvas.isCalibrating()){canvas.stopCalibration();persist();debugButton.text="调试"}
        else if(canvas.isExpanded())canvas.closeWheel() else super.onBackPressed()
    }

    private fun setCalendarVisible(show:Boolean){
        if(showingCalendar==show) return
        showingCalendar=show
        if(show){
            if(canvas.isCalibrating()){canvas.stopCalibration();persist();debugButton.text="调试"}
            canvas.closeWheel()
            headerView.visibility=View.GONE
            canvas.visibility=View.GONE
            calendarView.visibility=View.VISIBLE
            calendarExitButton.visibility=View.VISIBLE
            calendarView.post { updateAutomaticCenter(); calendarView.configure(centerX,centerY,cfg.haptics); calendarView.refresh() }
            calendarView.configure(centerX,centerY,cfg.haptics)
            calendarView.refresh()
        }else{
            calendarView.closeMonthPicker()
            calendarView.visibility=View.GONE
            calendarExitButton.visibility=View.GONE
            headerView.visibility=View.VISIBLE
            canvas.visibility=View.VISIBLE
            canvas.post { updateAutomaticCenter() }
            status.text=if(apps.isEmpty())"01 / 单手波轮" else "01 / ${apps.size} 个应用"
        }
    }

    private fun persistCalendar(){
        pref.edit().putString("calendar_events",calendarStore.encode()).apply()
    }

    private fun openCreateEvent(date:LocalDate,defaultStartMin:Int){
        val wrap=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20f),dp(12f),dp(20f),dp(4f))}
        val titleInput=EditText(this).apply{hint="日程主题，例如：设计评审";isSingleLine=true}
        val locInput=EditText(this).apply{hint="地点（可选）";isSingleLine=true}
        val timeRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(8f),0,0)}
        val startInput=EditText(this).apply{setText(CalendarFormat.hhmm(defaultStartMin));isSingleLine=true;gravity=Gravity.CENTER}
        val dash=TextView(this).apply{text="–";setTextColor(ink);setPadding(dp(10f),0,dp(10f),0)}
        val endInput=EditText(this).apply{setText(CalendarFormat.hhmm((defaultStartMin+60).coerceAtMost(23*60+55)));isSingleLine=true;gravity=Gravity.CENTER}
        timeRow.addView(startInput,LinearLayout.LayoutParams(0,-2,1f))
        timeRow.addView(dash)
        timeRow.addView(endInput,LinearLayout.LayoutParams(0,-2,1f))
        wrap.addView(titleInput);wrap.addView(locInput);wrap.addView(timeRow)

        val d=AlertDialog.Builder(this)
            .setTitle("新建日程 · ${CalendarFormat.monthDayCn(date)}")
            .setView(wrap)
            .setPositiveButton("添加"){_,_->
                val title=titleInput.text.toString().trim().ifEmpty{"专注时段"}
                val loc=locInput.text.toString().trim()
                val sMin=CalendarFormat.parseHHMM(startInput.text.toString(),defaultStartMin)
                val eMin=CalendarFormat.parseHHMM(endInput.text.toString(),(sMin+60).coerceAtMost(23*60+59)).coerceAtLeast((sMin+15).coerceAtMost(23*60+59))
                calendarStore.add(CalendarEvent("u-${SystemClock.uptimeMillis()}",date,sMin,eMin,title,loc,""))
                persistCalendar()
                calendarView.refresh()
            }
            .setNegativeButton("取消",null)
            .create()
        d.setOnShowListener{
            titleInput.requestFocus()
            d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        d.show()
    }

    @Suppress("DEPRECATION")
    private fun defaultCenterInCanvas(): FingerprintAnchor.Fractions? {
        val targetView:View=if(showingCalendar) calendarView else canvas
        val metrics = if(android.os.Build.VERSION.SDK_INT>=30) windowManager.maximumWindowMetrics.bounds else null
        // Some display/window implementations report empty metrics before the window settles.
        val bounds = metrics?.takeIf { it.width()>0 && it.height()>0 } ?: Rect().apply {
            val size=android.graphics.Point()
            windowManager.defaultDisplay.getRealSize(size)
            set(0,0,size.x,size.y)
        }
        val location=IntArray(2)
        targetView.getLocationOnScreen(location)
        return FingerprintAnchor.inCanvas(bounds.left,bounds.top,bounds.width(),bounds.height(),
            location[0],location[1],targetView.width,targetView.height)
    }
    private fun updateAutomaticCenter(){
        if(centerCustomized || canvas.isCalibrating()) return
        val center=defaultCenterInCanvas() ?: return
        if(center.x==centerX && center.y==centerY) return
        centerX=center.x;centerY=center.y
        canvas.configure(cfg,centerX,centerY)
        calendarView.configure(centerX,centerY,cfg.haptics)
    }
    private fun loadPrefs(){
        val savedX=pref.getFloat("cx",.50f)
        val savedY=pref.getFloat("cy",.82f)
        centerCustomized=pref.getBoolean("center_custom",FingerprintAnchor.isLegacyManual(savedX,savedY))
        if(centerCustomized && savedX.isFinite() && savedY.isFinite()){
            centerX=savedX.coerceIn(.1f,.9f);centerY=savedY.coerceIn(.30f,.97f)
        }else centerCustomized=false
        pinned=pref.getString("pins","")!!.split("|").filter{it.isNotBlank()}.take(4)
        source=pref.getString("source",null)
        fun n(k:String,x:Double)=pref.getFloat(k,x.toFloat()).toDouble()
        cfg=WheelConfig(radius=n("radius",116.0),deadZone=n("dead",5.0),step=n("step",18.0),
            rotationGain=n("gain",1.0),acceleration=n("accel",.38),damping=if(pref.getInt("motion_revision",0)<2 && abs(n("damping",5.8)-5.8)<.001)4.6 else n("damping",4.6),
            snap=if(pref.getInt("motion_revision",0)==0 && n("snap",22.0)==17.0)22.0 else n("snap",22.0),swipeDistance=n("swipe",47.0),
            haptics=pref.getBoolean("haptic",true),reverse=pref.getBoolean("reverse",false),trace=pref.getBoolean("trace",false),
            ringRadiusRatio=n("ring_radius",.90).coerceIn(.75,1.30),
            ringLiftDp=RingTrack.migratedLift(n("ring_lift",RingTrack.DEFAULT_LIFT_DP),
                pref.getInt("ring_lift_revision",0)).coerceIn(92.0,190.0),
            ringIconDp=n("ring_icon",56.0).coerceIn(48.0,64.0),
            ringGapDp=n("ring_gap",16.0).coerceIn(10.0,28.0))
    }
    private fun persist(reconfigure:Boolean=true){
        val b=pref.edit().putBoolean("center_custom",centerCustomized).putInt("ring_lift_revision",1).putInt("motion_revision",2)
            .putString("pins",pinned.joinToString("|")).putString("source",source)
            .putBoolean("haptic",cfg.haptics).putBoolean("reverse",cfg.reverse).putBoolean("trace",cfg.trace)
        if(centerCustomized) b.putFloat("cx",centerX).putFloat("cy",centerY)
        else b.remove("cx").remove("cy")
        val ns=mapOf("radius" to cfg.radius,"ring_radius" to cfg.ringRadiusRatio,"ring_lift" to cfg.ringLiftDp,
            "ring_icon" to cfg.ringIconDp,"ring_gap" to cfg.ringGapDp,"dead" to cfg.deadZone,"step" to cfg.step,
            "gain" to cfg.rotationGain,"accel" to cfg.acceleration,"damping" to cfg.damping,
            "snap" to cfg.snap,"swipe" to cfg.swipeDistance)
        ns.forEach{(k,v)->b.putFloat(k,v.toFloat())};b.apply()
        if(reconfigure){
            canvas.configure(cfg,centerX,centerY)
            if(::calendarView.isInitialized) calendarView.configure(centerX,centerY,cfg.haptics)
        }
    }
    private fun iconBitmap(drawable:Drawable): Bitmap {
        // Rasterise native adaptive/legacy launcher assets near the actual display density.
        // Bound the bitmap size so a large installed application list cannot grow unbounded per icon.
        val px=(68f*density).roundToInt().coerceIn(96,192)
        val bmp=Bitmap.createBitmap(px,px,Bitmap.Config.ARGB_8888)
        drawable.setBounds(0,0,px,px);drawable.draw(Canvas(bmp))
        if(drawable !is android.graphics.drawable.AdaptiveIconDrawable){
            val side=24
            val samples=IntArray(side*side){i->
                bmp.getPixel((i%side*px/side).coerceAtMost(px-1),(i/side*px/side).coerceAtMost(px-1))
            }
            if(LegacyIconContrast.needsContrast(samples)){
                val corrected=Bitmap.createBitmap(px,px,Bitmap.Config.ARGB_8888)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{
                    val f=LegacyIconContrast.DARKEN_FACTOR
                    colorFilter=ColorMatrixColorFilter(ColorMatrix().apply{setScale(f,f,f,1f)})
                }
                Canvas(corrected).drawBitmap(bmp,0f,0f,paint)
                bmp.recycle();return corrected
            }
        }
        return bmp
    }
    @Suppress("DEPRECATION")
    private fun refreshApps(){
        if(loading || destroyed) return
        loading=true
        worker.execute {
            val translit=runCatching{Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC; Lower()")}.getOrNull()
            val entries=runCatching {
                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),PackageManager.MATCH_ALL)
                    .filter{it.activityInfo.packageName!=packageName && it.activityInfo.exported}
                    .groupBy{it.activityInfo.packageName}
                    .mapNotNull { (pkg, activities) ->
                        // Prefer the package's own launcher choice, not multiple aliases.
                        val preferred=runCatching{packageManager.getLaunchIntentForPackage(pkg)?.component}.getOrNull()
                        val r=activities.firstOrNull{ComponentName(it.activityInfo.packageName,it.activityInfo.name)==preferred}
                            ?:activities.sortedBy{it.activityInfo.name}.firstOrNull()?:return@mapNotNull null
                        val c=ComponentName(r.activityInfo.packageName,r.activityInfo.name)
                        val name=r.loadLabel(packageManager).toString()
                        val latin=runCatching{translit?.transliterate(name)?:name}.getOrDefault(name).lowercase()
                        AppEntry(pkg,name,searchKeys(name,latin),c,
                            runCatching{iconBitmap(r.loadIcon(packageManager))}.getOrNull())
                    }
                    .distinctBy{it.id}.sortedWith(compareBy<AppEntry>{if(it.keys.pinyin.isBlank())it.name else it.keys.pinyin}.thenBy{it.name})
            }.getOrDefault(emptyList())
            runOnUiThread {
                if(destroyed)return@runOnUiThread
                apps=entries;loading=false
                if(!showingCalendar&&!canvas.isExpanded()&&!canvas.isCalibrating()) {status.text=if(apps.isEmpty())"无可启动应用" else "01 / ${apps.size} 个应用";canvas.invalidate()}
            }
        }
    }
    private fun ordered():List<WheelItem>{
        val map=apps.associateBy{it.id}
        return orderedSlots(apps.map{it.id},source,pinned).mapNotNull { slot ->
            map[slot.id]?.let{WheelItem(it,source=slot.role==SlotRole.SOURCE,pinned=slot.role==SlotRole.PIN)}
        }
    }
    private fun launch(item:WheelItem):Boolean{
        return try{
            val i=Intent(Intent.ACTION_MAIN).apply{addCategory(Intent.CATEGORY_LAUNCHER);component=item.app.component
                flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED}
            // Actual explicit component; no query while the gesture is moving.
            startActivity(i); true
        }catch(e:Exception){
            Toast.makeText(this,"应用不可启动，已刷新列表",Toast.LENGTH_SHORT).show();refreshApps();false
        }
    }
    private fun search(){
        canvas.suspendGesture()
        val wrap=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16f),dp(8f),dp(16f),0)}
        val input=EditText(this).apply{hint="应用名称 / 拼音 / 首字母";isSingleLine=true}
        val list=ListView(this).apply{divider=null;dividerHeight=0;isVerticalScrollBarEnabled=false}
        wrap.addView(input);wrap.addView(list,LinearLayout.LayoutParams(-1,dp(350f)))
        val adapter=object:BaseAdapter(){
            var matches=apps
            override fun getCount()=matches.size
            override fun getItem(p:Int)=matches[p]
            override fun getItemId(p:Int)=p.toLong()
            override fun getView(p:Int,old:View?,parent:ViewGroup?):View{
                val a=matches[p]
                return LinearLayout(this@MainActivity).apply{
                    gravity=Gravity.CENTER_VERTICAL;setPadding(dp(8f),dp(7f),dp(8f),dp(7f))
                    addView(ImageView(this@MainActivity).apply{setImageBitmap(a.icon);colorFilter=android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply{setSaturation(0f);postConcat(android.graphics.ColorMatrix().apply{setScale(.84f,.84f,.84f,1f)})})},LinearLayout.LayoutParams(dp(36f),dp(36f)))
                    addView(TextView(this@MainActivity).apply{text=a.name;textSize=16f;setTextColor(ink);setPadding(dp(14f),0,0,0)})
                }
            }
            fun filter(q:String){matches=apps.filter{it.keys.matches(q)};notifyDataSetChanged()}
        }
        list.adapter=adapter
        val d=AlertDialog.Builder(this).setTitle("搜索应用").setView(wrap).setNegativeButton("返回",null).create()
        list.setOnItemClickListener{_,_,p,_->if(launch(WheelItem(adapter.getItem(p)))){canvas.closeWheel();d.dismiss()}}
        input.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){adapter.filter(s.toString())}
            override fun afterTextChanged(s:Editable?){}
        })
        d.setOnShowListener{
            input.requestFocus()
            d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            input.post { (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
        }
        d.setOnDismissListener{canvas.resumeSettling()}
        d.show()
    }
    private fun chooseSource(){
        val choices=listOf("不指定模拟来源")+apps.map{it.name}
        val ix=apps.indexOfFirst{it.id==source}+1
        AlertDialog.Builder(this).setTitle("模拟最新消息来源").setSingleChoiceItems(choices.toTypedArray(),ix){d,which->
            source=if(which==0)null else apps[which-1].id;persist();d.dismiss()
        }.setNegativeButton("取消",null).show()
    }
    private fun choosePins(){
        val temp=pinned.toMutableList()
        val names=apps.map{it.name}.toTypedArray()
        val flags=BooleanArray(apps.size){apps[it].id in temp}
        val dialog=AlertDialog.Builder(this).setTitle("固定应用 · 选择 2–4 项（点选顺序）")
            .setMultiChoiceItems(names,flags){d,i,checked->
                val id=apps[i].id
                if(checked && temp.size>=4){(d as AlertDialog).listView.setItemChecked(i,false);Toast.makeText(this,"最多 4 项",Toast.LENGTH_SHORT).show()}
                else if(checked)temp.add(id) else temp.remove(id)
            }.setPositiveButton("保存",null).setNegativeButton("取消",null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            if(temp.size in 2..4 || apps.size<2){pinned=temp.toList();persist();dialog.dismiss()}
            else Toast.makeText(this,"请选择 2–4 个应用",Toast.LENGTH_SHORT).show()
        }}
        dialog.show()
    }
    private fun settings(){
        canvas.closeWheel()
        var panel:AlertDialog?=null
        val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18f),dp(8f),dp(18f),dp(18f))}
        val scroll=ScrollView(this).apply{addView(content)}
        fun section(label:String){
            content.addView(TextView(this).apply{text=label;textSize=12f;letterSpacing=.03f
                setTextColor(Color.rgb(110,110,108));setPadding(0,dp(19f),0,dp(8f))})
        }
        fun action(label:String,cb:()->Unit){
            content.addView(TextView(this).apply{text="$label  ›";textSize=15f;setTextColor(ink);gravity=Gravity.CENTER_VERTICAL
                setPadding(0,dp(12f),0,dp(12f));background=null
                isClickable=true;isFocusable=true;setOnClickListener{cb()}
            },LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(7f)})
        }
        fun slider(label:String,min:Double,max:Double,value:Double,cb:(Double)->Unit){
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(8f),0,0)}
            val labelView=TextView(this).apply{text=label;textSize=14f;setTextColor(ink)}
            val txt=TextView(this).apply{text="${"%.2f".format(value)}";textSize=13f;setTextColor(Color.rgb(105,105,104));gravity=Gravity.END}
            row.addView(labelView,LinearLayout.LayoutParams(0,-2,1f));row.addView(txt)
            content.addView(row)
            content.addView(SeekBar(this).apply{this.max=1000;progress=((value-min)/(max-min)*1000).toInt().coerceIn(0,1000)
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                    override fun onProgressChanged(s:SeekBar?,p:Int,user:Boolean){if(user){val v=min+(max-min)*p/1000.0;txt.text="${"%.2f".format(v)}";cb(v);persist()}}
                    override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){}
                })})
        }
        fun check(label:String,value:Boolean,cb:(Boolean)->Unit){content.addView(CheckBox(this).apply{text=label;isChecked=value;setOnCheckedChangeListener{_,v->cb(v);persist()}})}
        section("应用顺序")
        action("设置模拟消息来源"){chooseSource()};action("设置固定应用"){choosePins()}
        section("指纹触点与独立环带")
        action("拖动校准圆心"){
            panel?.dismiss();setCalendarVisible(false);canvas.startCalibration();debugButton.text="完成";status.text="拖动圆心至指纹位置"
        }
        slider("圆心 X（操作区比例）",.1,.9,centerX.toDouble()){centerX=it.toFloat();centerCustomized=true}
        slider("圆心 Y（操作区比例）",.30,.97,centerY.toDouble()){centerY=it.toFloat();centerCustomized=true}
        slider("轨道半径 / 屏宽",.75,1.30,cfg.ringRadiusRatio){cfg=cfg.copy(ringRadiusRatio=it)}
        slider("轨道顶点与触点间距 dp",92.0,190.0,cfg.ringLiftDp){cfg=cfg.copy(ringLiftDp=it)}
        slider("图标大小 dp",48.0,64.0,cfg.ringIconDp){cfg=cfg.copy(ringIconDp=it)}
        slider("图标间距 dp",10.0,28.0,cfg.ringGapDp){cfg=cfg.copy(ringGapDp=it)}
        section("手势与运动")
        slider("指尖旋转等效半径 dp",70.0,160.0,cfg.radius){cfg=cfg.copy(radius=it)}
        slider("死区 dp",2.0,16.0,cfg.deadZone){cfg=cfg.copy(deadZone=it)}
        slider("微动步距 dp",10.0,40.0,cfg.step){cfg=cfg.copy(step=it)}
        slider("旋转增益",.3,2.5,cfg.rotationGain){cfg=cfg.copy(rotationGain=it)}
        slider("手势速度增益",0.0,1.2,cfg.acceleration){cfg=cfg.copy(acceleration=it)}
        slider("松手减速（越低滑得越远）",2.0,14.0,cfg.damping){cfg=cfg.copy(damping=it)}
        slider("停靠回弹响应",6.0,30.0,cfg.snap){cfg=cfg.copy(snap=it)}
        slider("确认位移 dp",30.0,100.0,cfg.swipeDistance){cfg=cfg.copy(swipeDistance=it)}
        section("反馈与调试")
        check("轻触觉反馈",cfg.haptics){cfg=cfg.copy(haptics=it)}
        check("反转：下扫确认 / 上扫关闭",cfg.reverse){cfg=cfg.copy(reverse=it)}
        check("显示轨迹与识别状态",cfg.trace){cfg=cfg.copy(trace=it)}
        val dialog=AlertDialog.Builder(this).setTitle("调试").setView(scroll).setPositiveButton("完成",null)
            .setNeutralButton("重置参数",null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
            cfg=WheelConfig();centerCustomized=false
            val center=defaultCenterInCanvas()
            centerX=center?.x ?: FingerprintAnchor.SCREEN_X
            centerY=center?.y ?: FingerprintAnchor.SCREEN_Y
            persist();dialog.dismiss();settings()
        }}
        panel=dialog
        dialog.show()
    }
}
