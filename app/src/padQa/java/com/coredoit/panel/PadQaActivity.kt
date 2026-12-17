package com.coredoit.panel

import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject

// Test-only APK, no network permission. Dispatch exclusively to this activity's window.
class PadQaActivity:ComponentActivity(){
    private val frames=mutableListOf<JSONObject>()
    private val input=RemoteStream{frames.add(it)}
    private val manual by lazy { intent.getBooleanExtra("manual",false) }
    private var peak=0
    private var evidence by mutableStateOf(setOf<String>())

    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        if(manual && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) &&
            event.deviceId>0 && event.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER){
            if(event.actionMasked==MotionEvent.ACTION_DOWN)peak=0
            peak=maxOf(peak,event.pointerCount)
        }
        return super.dispatchTouchEvent(event)
    }

    private fun observe(){
        input.tick()
        for(frame in frames){
            val action=when(frame.optString("op")){
                "click"->if(peak==2 && frame.optInt("button")==1)"우클릭" else null
                "scroll"->if(peak==2)"스크롤" else null
                "key"->when{
                    peak==2 && frame.optInt("mods")==1->when(frame.optString("code")){
                        "="->"확대";"-"->"축소";else->null
                    }
                    peak==3 && frame.optInt("mods")==4->"세 손가락 이동"
                    else->null
                }
                else->null
            }
            if(action!=null && action !in evidence){
                evidence+=action
                android.util.Log.i("CoredoitPadQA","manual fingers=$peak $action")
            }
            input.ack(JSONObject().put("epoch","qa").put("n",frame.getLong("n")).put("ok",true))
        }
        frames.clear()
    }

    private var numeric by mutableStateOf(false)
    private var result by mutableStateOf("")
    private val root get()=window.decorView

    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs=Album(getSharedPreferences("qa",MODE_PRIVATE),"qa")
        prefs.set("extraGestures",true)
        input.supported=true
        input.extendedKeys=true
        input.update(JSONObject().put("epoch","qa").put("trusted",true).put("pointer",true).put("keyboard",true))
        setContent {
            MaterialTheme {
                Surface(modifier=Modifier.fillMaxSize()){
                    when {
                        manual->Column(Modifier.fillMaxSize().padding(16.dp)){
                            Text("두 손가락 탭 · 스크롤 · 확대 · 축소 / 세 손가락 쓸기",fontSize=20.sp)
                            Text("확인 ${evidence.size}/5   "+evidence.joinToString(" · "),fontSize=18.sp)
                            TouchSurface(input,prefs,true,{},Modifier.weight(1f).fillMaxWidth())
                        }
                        result.isNotEmpty()->Text(result,fontSize=22.sp)
                        numeric->NumberGrid(input,true){}
                        else->TouchSurface(input,prefs,true,{},Modifier.fillMaxSize())
                    }
                }
            }
            LaunchedEffect(Unit){
                if(manual){
                    while(true){delay(16);observe()}
                }
                delay(800)
                result=try{runChecks()}catch(e:Exception){"FAIL "+e.message}
                android.util.Log.i("CoredoitPadQA",result)
            }
        }
    }

    private suspend fun gesture(points:List<Offset>,delta:List<Offset>){
        check(hasWindowFocus()){"window lost focus"}
        val start=SystemClock.uptimeMillis()
        suspend fun send(action:Int,count:Int,progress:Float){
            val properties=Array(count){i->MotionEvent.PointerProperties().apply{
                id=i;toolType=MotionEvent.TOOL_TYPE_FINGER
            }}
            val coords=Array(count){i->MotionEvent.PointerCoords().apply{
                x=points[i].x+delta[i].x*progress
                y=points[i].y+delta[i].y*progress
                pressure=1f;size=.1f
            }}
            val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,count,properties,coords,
                0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
            try{root.dispatchTouchEvent(event)}finally{event.recycle()}
            delay(14)
        }
        send(MotionEvent.ACTION_DOWN,1,0f)
        for(i in 1 until points.size)send(MotionEvent.ACTION_POINTER_DOWN or (i shl 8),i+1,0f)
        if(delta.any{it!=Offset.Zero})for(i in 1..4)send(MotionEvent.ACTION_MOVE,points.size,i/4f)
        for(i in points.lastIndex downTo 1)send(MotionEvent.ACTION_POINTER_UP or (i shl 8),i+1,1f)
        send(MotionEvent.ACTION_UP,1,1f)
        input.tick()
    }

    private fun verify(op:String,code:String="",mods:Int=0){
        val frame=frames.singleOrNull()
        check(frame!=null && frame.optString("op")==op &&
            (code.isEmpty() || (frame.optString("code")==code && frame.optInt("mods")==mods))) {
            "expected $op $code, received $frames"
        }
        input.ack(JSONObject().put("epoch","qa").put("n",frame.getLong("n")).put("ok",true))
        frames.clear()
    }

    private suspend fun runChecks():String {
        val center=Offset(root.width*.5f,root.height*.4f)
        val pair=listOf(center-Offset(180f,0f),center+Offset(180f,0f))
        gesture(pair,List(2){Offset.Zero})
        check(frames.singleOrNull()?.optInt("button")==1){"right click $frames"}
        verify("click")
        gesture(pair,List(2){Offset(0f,120f)})
        verify("scroll")
        for(direction in listOf(1,-1)){
            val d=Offset(direction*70f,0f)
            gesture(pair,listOf(-d,d))
            verify("key",if(direction==1)"=" else "-",1)
        }
        // Keep one finger anchored. The moving centroid must not generate a scroll.
        val travel=android.view.ViewConfiguration.get(this).scaledTouchSlop*8f
        for(direction in listOf(1,-1)){
            gesture(pair,listOf(Offset.Zero,Offset(direction*travel,0f)))
            verify("key",if(direction==1)"=" else "-",1)
        }
        for((vector,key) in listOf(Offset(150f,0f) to "Left", Offset(-150f,0f) to "Right",
            Offset(0f,-150f) to "Up",Offset(0f,150f) to "Down")){
            gesture(pair+center,List(3){vector})
            verify("key",key,4)
        }
        android.util.Log.i("CoredoitPadQA","PASS 10 gestures")
        numeric=true
        delay(500)
        val width=minOf(root.width.toFloat(),580f*resources.displayMetrics.density)
        val digit=Offset(root.width*.5f-width/8f,root.height*.62f)
        val start=SystemClock.elapsedRealtime()
        repeat(600){i->
            gesture(listOf(digit),listOf(Offset.Zero))
            check(frames.singleOrNull()?.optString("text")=="2"){"digit $i $frames"}
            verify("text")
            delay(100)
        }
        return "PASS 10 gestures, 600 digits in "+(SystemClock.elapsedRealtime()-start)+" ms"
    }
}
