package local.airuize.receiver

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.Gravity
import android.widget.*

/** API18 version of upstream's home / settings / projection navigation. */
class ReceiverHomeUi(private val activity: Activity, private val text: (String,String,String)->String,
    private val wireless:()->Unit, private val usb:()->Unit, private val choose:()->Unit,
    private val disconnect:()->Unit, private val reconnect:()->Unit, private val projection:()->Unit,
    private val settings:()->Unit, private val diagnostics:()->Unit, private val headUnit:()->Unit,private val settingsPage:(LinearLayout)->Unit) {
    val view=ScrollView(activity).apply { setBackgroundColor(Color.rgb(12,17,27)); isFillViewport=true }
    val status=TextView(activity).apply { setTextColor(Color.rgb(168,182,202)); textSize=17f }
    val stage=TextView(activity).apply { setTextColor(Color.rgb(120,134,156)); textSize=14f; setPadding(0,dp(2),0,dp(6)) }
    val progress: View
    private val fill: View
    private var currentPct=0
    init {
        val track=GradientDrawable().apply { setColor(Color.rgb(35,48,66)); setCornerRadius(dp(6).toFloat()) }
        val f=GradientDrawable().apply { setColor(Color.rgb(90,170,255)); setCornerRadius(dp(6).toFloat()) }
        fill=View(activity).apply { background=f; setPadding(0,0,0,0) }
        val bar=FrameLayout(activity).apply {
            visibility=View.GONE; minimumHeight=dp(10); clipChildren=true; background=track
            addView(fill, FrameLayout.LayoutParams(0,-1))
        }
        bar.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> applyProgress() }
        progress=bar
    }
    private fun applyProgress() {
        if(progress.width>0) {
            val w=Math.round(progress.width*currentPct/100f)
            fill.layoutParams=FrameLayout.LayoutParams(Math.max(w,0),-1)
            fill.requestLayout()
        }
    }
    fun setProgress(pct:Int){ currentPct=pct; applyProgress() }
    val percent=TextView(activity).apply {
        setTextColor(Color.rgb(166,200,255)); textSize=14f; visibility=View.GONE
        setPadding(dp(10),0,0,0); minWidth=dp(48); gravity=Gravity.END
    }
    var page="home"; private set
    private fun dp(n:Int)=(n*activity.resources.displayMetrics.density+0.5f).toInt()
    private fun appVersion():String = try {
        activity.packageManager.getPackageInfo(activity.packageName,0).versionName
    } catch(_:Exception) { "?" }
    private fun moreMenu() {
        val items = arrayOf(
            text("选择 iPhone","Choose iPhone","اختيار iPhone"),
            text("手动重连","Reconnect","إعادة الاتصال"),
            text("断开连接","Disconnect","قطع الاتصال"),
            text("使用 USB 连接","Connect with USB","اتصال USB")
        )
        AlertDialog.Builder(activity).setItems(items) { _, i ->
            when(i) { 0->choose(); 1->reconnect(); 2->disconnect(); 3->usb() }
        }.show()
    }
    private fun label(s:String,size:Float)=TextView(activity).apply { setText(s); textSize=size; setTextColor(Color.WHITE); setPadding(0,dp(8),0,dp(12)) }
    private fun rounded(color:Int)=GradientDrawable().apply { setColor(color); setCornerRadius(dp(20).toFloat()); setStroke(dp(1),Color.rgb(42,56,75)) }
    private fun button(box:LinearLayout,s:String,primary:Boolean=false,action:()->Unit) {
        box.addView(Button(activity).apply {
            setText(s); textSize=18f; setAllCaps(false)
            setTextColor(if(primary) Color.rgb(12,17,27) else Color.rgb(241,245,252))
            typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            background=StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed),rounded(Color.rgb(65,85,110)))
                addState(intArrayOf(),rounded(if(primary) Color.rgb(166,200,255) else Color.rgb(21,30,44)))
            }
            setPadding(dp(16),0,dp(16),0); setOnClickListener { action() }
        },LinearLayout.LayoutParams(-1,dp(60)).apply { bottomMargin=dp(10) })
    }
    private fun column()=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
    private fun logo(size:Int)=ImageView(activity).apply {
        val id=activity.resources.getIdentifier("ic_carplay","drawable",activity.packageName)
        setImageResource(id); contentDescription="CarPlay"; scaleType=ImageView.ScaleType.FIT_CENTER
        layoutParams=LinearLayout.LayoutParams(dp(size),dp(size))
    }
    fun render(next:String="home") {
        page=next; view.removeAllViews()
        val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(32),dp(20),dp(32),dp(24)) }
        view.addView(box)
        val header=LinearLayout(activity).apply { setGravity(Gravity.CENTER_VERTICAL) }
        header.addView(logo(36))
        header.addView(label("CarPlay mini",28f),LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Button(activity).apply { setText(if(page=="home") text("返回车机","Head unit","السيارة") else text("返回","Back","رجوع")); setOnClickListener { if(page=="home") headUnit() else render() } })
        box.addView(header)
        if(page=="settings") {
            settingsPage(box)
        } else {
            val hero=column().apply {
                addView(label(text("你的手机，你的旅途","YOUR PHONE. YOUR DRIVE.","هاتفك ورحلتك"),12f).apply { setTextColor(Color.rgb(166,200,255)) })
                addView(label(text("熟悉的驾驶体验","A familiar drive.","تجربة قيادة مألوفة"),36f))
                addView(label(text("地图、音乐和通话，就在你的车机上。","Your maps, music and conversations. CarPlay, right here on your head unit.","الخرائط والموسيقى والمكالمات"),19f))
            }
            val branding=column().apply { setGravity(Gravity.CENTER); addView(logo(96)) }
            val card=column().apply { background=rounded(Color.rgb(21,30,44)); setPadding(dp(24),dp(24),dp(24),dp(24)) }
            card.addView(label(text("无线 CarPlay（优先）","WIRELESS CARPLAY (preferred)","CarPlay لاسلكي"),12f).apply { setTextColor(Color.rgb(166,200,255)) })
            (status.parent as? LinearLayout)?.removeView(status); card.addView(status)
            val row=LinearLayout(activity).apply { setOrientation(LinearLayout.HORIZONTAL); setGravity(Gravity.CENTER_VERTICAL) }
            (progress.parent as? LinearLayout)?.removeView(progress); row.addView(progress, LinearLayout.LayoutParams(0,dp(10),1f))
            (percent.parent as? LinearLayout)?.removeView(percent); row.addView(percent, LinearLayout.LayoutParams(-2,-2))
            card.addView(row)
            (stage.parent as? LinearLayout)?.removeView(stage); card.addView(stage)
            button(card,text("连接 iPhone／返回 CarPlay","Connect iPhone / return to CarPlay","اتصال iPhone"),true,wireless)
            card.addView(label(text("保持车机热点可用，点击连接手机开始无线连接。","Keep the head-unit hotspot available. Tap Connect iPhone to start wireless CarPlay.","الاتصال التلقائي للهاتف المحفوظ"),14f))
            button(card,text("更多操作（选择／重连／断开／USB）","More (choose / reconnect / disconnect / USB)","المزيد"),action=::moreMenu)
            val right=column()
            button(right,text("设置","Settings","الإعدادات")) { render("settings") }
            right.addView(label("CarPlay mini · ${appVersion()} · Android 4.3",12f))
            if(activity.resources.configuration.screenWidthDp>=850) {
                fun columns(left:View,rightView:View)=LinearLayout(activity).apply {
                    addView(left,LinearLayout.LayoutParams(0,-2,1.6f))
                    addView(View(activity),LinearLayout.LayoutParams(dp(40),1))
                    addView(rightView,LinearLayout.LayoutParams(0,-2,1f))
                }
                box.addView(columns(hero,branding))
                box.addView(View(activity),LinearLayout.LayoutParams(1,dp(26)))
                box.addView(columns(card,right))
            } else {
                box.addView(hero); box.addView(card); box.addView(branding); box.addView(right)
            }
        }
    }
}
