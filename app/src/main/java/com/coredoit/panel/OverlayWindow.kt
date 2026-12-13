package com.coredoit.panel

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

internal class OverlayWindow(private val context: Context, private val command: (String)->Unit) {
    private val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = context.overlayPrefs()
    private var position = OverlayPosition(prefs.getFloat("px",.95f),prefs.getFloat("py",.16f))
    private val controls = LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
    private val metrics = mutableMapOf<OverlayField, TextView>()
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply {
        // Drag coordinates are physical (rawX/rawY), even in RTL locales.
        @Suppress("RtlHardcoded")
        gravity=Gravity.TOP or Gravity.LEFT
        title=context.getString(R.string.overlay_name,context.getString(R.string.app_name))
    }
    private var attached=false
    private var roomX=0
    private var roomY=0
    private var small=false
    private var current: Reading?=null

    private fun dp(n: Int)=(n * context.resources.displayMetrics.density).roundToInt()
    private fun box(color: String, radius: Int) = GradientDrawable().apply {
        setColor(color.toColorInt())
        cornerRadius=dp(radius).toFloat()
    }
    private fun label(text: String, font: Int, color: String): TextView = TextView(context).also {
        it.text=text
        it.setTextColor(color.toColorInt())
        it.setTextSize(TypedValue.COMPLEX_UNIT_SP,font.toFloat())
        it.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        it.setSingleLine(true)
        it.ellipsize=TextUtils.TruncateAt.END
        it.gravity=Gravity.CENTER
    }

    @Suppress("DEPRECATION")
    private fun bounds(): Point {
        if (Build.VERSION.SDK_INT>=30) {
            val info=manager.currentWindowMetrics
            val bars=info.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return Point(info.bounds.width()-bars.left-bars.right,info.bounds.height()-bars.top-bars.bottom)
        }
        return Point().also { manager.defaultDisplay.getSize(it); it.y-=dp(28) }
    }

    fun render(config: OverlayConfig, status: OverlayStatus) {
        controls.removeAllViews()
        metrics.clear()
        small=status.minimized
        val safe=bounds()
        val font=config.font
        val locked=status.locked
        val through = if (locked && Build.VERSION.SDK_INT>=31) {
            context.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: .78f
        } else .78f
        params.alpha=config.alpha(locked,through)
        params.flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            (if(locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)
        controls.background=box("#101D30",14).apply { setStroke(dp(1),"#455970".toColorInt()) }
        val chosen=OverlayField.entries.filter { it in config.fields }
        if (small) {
            val f=chosen.first()
            val pill=label(f.label,font,"#FFD400")
            pill.contentDescription="플로팅 모니터 펼치기"
            pill.setOnClickListener { command(OverlayService.MINIMIZE) }
            draggable(pill)
            controls.addView(pill,LinearLayout.LayoutParams(-1,dp(44)))
            metrics[f]=pill
        } else {
            val bar=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
            val heading=label(if(locked)"터치 통과" else "⠿ 이동",12,"#93ACCB")
            heading.contentDescription="플로팅 모니터 이동"
            draggable(heading)
            bar.addView(heading,LinearLayout.LayoutParams(0,dp(40),1f))
            if (!locked) {
                fun button(title: String, action: String) {
                    val v=label(title,12,if(action==OverlayService.STOP)"#FF9FA8" else "#E2EAF9")
                    v.setOnClickListener { command(action) }
                    bar.addView(v,LinearLayout.LayoutParams(dp(52),dp(40)))
                }
                button("잠금",OverlayService.LOCK)
                button("접기",OverlayService.MINIMIZE)
                button("종료",OverlayService.STOP)
            }
            controls.addView(bar,LinearLayout.LayoutParams(-1,-2))
            chosen.chunked(2).forEach { fields ->
                val row=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
                for(field in fields) {
                    val color=when(field) {
                        OverlayField.Cpu -> "#FFBA78"
                        OverlayField.Gpu -> "#FF93A7"
                        OverlayField.Ram -> "#80BDFF"
                        else -> "#7BEBCE"
                    }
                    val v=label(field.label,font,color)
                    v.background=box("#1B2B41",8)
                    v.setPadding(dp(2),dp(5),dp(2),dp(5))
                    metrics[field]=v
                    row.addView(v,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(2),0,dp(2),dp(5)) })
                }
                controls.addView(row,LinearLayout.LayoutParams(-1,-2))
            }
        }
        controls.setPadding(dp(5),0,dp(5),if(small)0 else dp(1))
        val desired = if (small) 12*font else 23*font
        val scale=context.resources.configuration.fontScale.coerceIn(1f,1.4f)
        params.width=(dp(desired)*scale).roundToInt().coerceAtMost(safe.x.coerceAtLeast(1))
        controls.measure(View.MeasureSpec.makeMeasureSpec(params.width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        roomX=(safe.x-params.width).coerceAtLeast(0)
        roomY=(safe.y-controls.measuredHeight).coerceAtLeast(0)
        params.x=position.x(roomX)
        params.y=position.y(roomY)
        if (!attached) {
            manager.addView(controls,params)
            attached=true
        } else manager.updateViewLayout(controls,params)
        current?.let(::show)
    }

    fun show(reading: Reading) {
        current=reading
        metrics.forEach { (field,view) ->
            val name=when(field) {
                OverlayField.Down -> "↓"
                OverlayField.Up -> "↑"
                OverlayField.Temp -> "온도"
                else -> field.label
            }
            val text=name+" "+overlayValue(field,reading)
            if (view.text.toString()!=text) view.text=text
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun draggable(handle: View) {
        val threshold=ViewConfiguration.get(context).scaledTouchSlop
        var startX=0f
        var startY=0f
        var oldX=0
        var oldY=0
        var dragging=false
        handle.setOnTouchListener { v,e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX=e.rawX
                    startY=e.rawY
                    oldX=params.x
                    oldY=params.y
                    dragging=false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx=e.rawX-startX
                    val dy=e.rawY-startY
                    if (abs(dx)>threshold || abs(dy)>threshold) dragging=true
                    if (dragging && attached) {
                        position=OverlayPosition.from(oldX+dx.roundToInt(),oldY+dy.roundToInt(),roomX,roomY)
                        params.x=position.x(roomX)
                        params.y=position.y(roomY)
                        runCatching { manager.updateViewLayout(controls,params) }
                            .onFailure { command(OverlayService.STOP) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) v.performClick()
                    else prefs.edit { putFloat("px",position.horizontal); putFloat("py",position.vertical) }
                }
            }
            true
        }
    }

    fun detach() {
        if (attached) runCatching { manager.removeViewImmediate(controls) }
        attached=false
    }
}
