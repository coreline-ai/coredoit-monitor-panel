package com.coredoit.panel

import android.os.SystemClock
import androidx.compose.runtime.*
import org.json.JSONObject
import kotlin.math.roundToInt

internal fun suggestWired(usb:Boolean,median:Long?,p95:Long?)=
    !usb && ((median ?: 0L)>50L || (p95 ?: 0L)>100L)

internal class RemoteStream(
    private val clock:()->Long={SystemClock.elapsedRealtime()},
    private val deliver:(JSONObject)->Boolean
) {
    var extendedKeys by mutableStateOf(false)
    var supported by mutableStateOf(false)
    var epoch by mutableStateOf("")
        private set
    var pointer by mutableStateOf(false)
        private set
    var keyboard by mutableStateOf(false)
        private set
    var trusted by mutableStateOf(false)
        private set
    var dragging by mutableStateOf(false)
        private set
    var issue by mutableStateOf("")
        private set
    var language by mutableStateOf("")
        private set
    var capsLock by mutableStateOf<Boolean?>(null)
        private set
    private var latencyAt=0L
    var latency by mutableStateOf<Long?>(null)
        private set
    val diagnostics=RemoteDiagnostics(clock)
    var progress by mutableIntStateOf(0)
        private set
    private data class Pending(val start:Long,val operation:String)
    private val pending=linkedMapOf<Long,Pending>()
    private val probes=mutableSetOf<Long>()
    private val results=mutableListOf<Long>()
    var report by mutableStateOf("")
        private set
    var measuring by mutableStateOf(false)
        private set
    val canType get()=keyboard && !dragging && !measuring
    val canPoint get()=pointer && !measuring
    val canMeasure get()=supported && epoch.isNotEmpty() && !halted && !dragging && !measuring
    fun reason(keys:Boolean,live:Boolean)=when{
        !live -> "Mac 응답 대기 중"
        !supported -> "Mac Agent 6.0 이상이 필요합니다."
        measuring -> "왕복 측정 중에는 입력이 일시 중지됩니다."
        halted -> "Mac Agent에서 원격 입력을 다시 허용하세요."
        !trusted -> "Mac 시스템 설정 → 개인정보 보호 및 보안 → 손쉬운 사용에서 Coredoit Mac Agent를 허용하세요."
        keys && dragging -> "드래그를 놓은 뒤 입력하세요."
        else -> "Mac Agent → 원격 입력에서 "+(if(keys)"키보드" else "마우스")+"를 켜세요."
    }
    // Keep diagnostics separate from user input. Slow probes cannot revoke a grant.
    private var probeLimit=12
    private var lastAckMs=0L
    private var sent=0
    fun dismissReport(){if(!measuring)report=""}
    fun measure(){
        if(!canMeasure || pending.isNotEmpty())return
        discard()
        probes.clear()
        results.clear()
        sent=0
        progress=0
        probeLimit=if(diagnostics.wirelessActive) 4 else 12
        report="왕복 측정 중"
        measuring=true
    }
    fun cancelMeasure(){
        if(measuring && report=="왕복 측정 중")report="왕복 ${results.size}/100 · 측정 중단"
        measuring=false
        probes.forEach{pending.remove(it)}
        probes.clear()
    }
    private var n=0L
    private var x=0f
    private var y=0f
    private var kind=""
    private var keepAt=0L
    private var halted=false
    private fun discard(){x=0f;y=0f;kind=""}
    fun update(info:JSONObject?){
        val token=info?.optString("epoch").orEmpty()
        if(token!=epoch || info==null){
            diagnostics.abandon()
            pending.clear()
            cancelMeasure()
            report=""
            n=0L
            halted=false
            dragging=false
            latency=null
            lastAckMs=0L
            issue=""
            discard()
            epoch=token
        }
        trusted=token.isNotBlank() && info?.optBoolean("trusted")==true
        pointer=supported && trusted && !halted && info?.optBoolean("pointer")==true
        keyboard=supported && trusted && !halted && info?.optBoolean("keyboard")==true
        language=if(keyboard)info?.optString("language").orEmpty().takeIf{it.matches(Regex("[A-Z]{2,3}"))}.orEmpty() else ""
        capsLock=if(keyboard)info?.opt("capsLock") as? Boolean else null
    }
    fun ack(packet:JSONObject){
        if(packet.optString("epoch")!=epoch) return
        val frame=pending.remove(packet.optLong("n")) ?: return
        val elapsed=clock()-frame.start
        if(frame.operation!="keep" && frame.operation!="release"){
            diagnostics.reply(frame.operation,packet.optBoolean("ok"),elapsed,packet.optLong("processingUs",-1L))
        }
        if(probes.remove(packet.optLong("n"))){
            progress=sent-probes.size
            if(packet.optBoolean("ok")){
                results.add(elapsed)
                // Keep the Wi-Fi queue small during bursts. Increase by one
                // per fast reply instead of reopening the entire window at once.
                probeLimit=if(diagnostics.wirelessActive) when {
                    elapsed>100 -> 2
                    elapsed>50 -> minOf(4,probeLimit)
                    else -> minOf(8,probeLimit+1)
                } else when {
                    elapsed>250 -> 8
                    elapsed>80 -> 10
                    else -> 16
                }
            }
            if(sent==100 && probes.isEmpty()){
                val times=results.sorted()
                val median=times.getOrNull((times.size-1)/2)
                val p95=times.getOrNull((times.size*95+99)/100-1)
                report="왕복 ${times.size}/100 · 중앙 ${median ?: "-"} ms · p95 ${p95 ?: "-"} ms"
                lastAckMs=median ?: 0L
                if(suggestWired(diagnostics.snapshot().usb,median,p95))report+=" · USB 권장"
                measuring=false
            }
            return
        }
        // A burst of acknowledgements after a stall should not immediately
        // reopen the full motion window. Recover as subsequent RTTs improve.
        lastAckMs=if(clock()-latencyAt>5000)elapsed else maxOf(elapsed,lastAckMs*3/4)
        latencyAt=clock()
        latency=elapsed
        if(packet.optBoolean("ok"))issue=""
        if(!packet.optBoolean("ok")) {
            dragging=false
            issue="Mac 입력 거절 · 권한 확인"
        }
    }
    private fun halt(reason:String){
        if(!halted && epoch.isNotBlank()) deliver(frame("stop"))
        if(measuring) report="왕복 ${results.size}/100 · 측정 중단"
        cancelMeasure()
        halted=true
        capsLock=null
        language=""
        pointer=false
        keyboard=false
        dragging=false
        discard()
        diagnostics.abandon()
        pending.clear()
        issue=reason
    }
    fun stop()=halt("입력 중지 · Mac에서 다시 허용하세요")
    private fun frame(op:String)=JSONObject().put("op",op).put("epoch",epoch).put("n",++n)
    private fun timedOut():Boolean {
        val oldest=pending.entries.firstOrNull() ?: return false
        if(oldest.key !in probes)return clock()-oldest.value.start>1500
        if(clock()-oldest.value.start>3500){
            report="왕복 ${results.size}/100 · 측정 지연 · 다시 측정하세요"
            cancelMeasure()
        }
        return false
    }
    private fun emit(op:String,fill:(JSONObject)->Unit={}):Boolean{
        if(halted || epoch.isBlank() || !supported) return false
        if(pending.size>=64 || timedOut()){
            halt("응답 지연 · 입력 중지")
            return false
        }
        val message=frame(op)
        fill(message)
        val delivered=deliver(message)
        if(op!="keep" && op!="release")diagnostics.recordSend(op=="measure",delivered)
        if(!delivered){halt("연결 확인 필요");return false}
        pending[n]=Pending(clock(),op)
        return true
    }
    fun delta(type:String,dx:Float,dy:Float) {
        if(!canPoint || (type!="move" && type!="scroll")) return
        if(kind!=type){flush();discard();kind=type}
        x+=dx;y+=dy
    }
    private fun flush(){
        val dx=x.roundToInt()
        val dy=y.roundToInt()
        if(kind.isEmpty() || (dx==0 && dy==0)) return
        x-=dx;y-=dy
        if(dx !in -4096..4096 || dy !in -4096..4096){halt("이동량 초과");return}
        emit(kind){it.put("x",dx).put("y",dy)}
    }
    fun tick(){
        if(latency!=null && clock()-latencyAt>5000)latency=null
        if(timedOut()){halt("응답 지연 · 입력 중지");return}
        // Coalesce motion more aggressively on links with long round trips.
        val limit=when {
            diagnostics.wirelessActive && (lastAckMs>100 ||
                pending.values.firstOrNull()?.let{clock()-it.start>100}==true) -> 1
            diagnostics.wirelessActive && lastAckMs>50 -> 2
            lastAckMs>160 -> 1
            lastAckMs>80 -> 2
            else -> 4
        }
        if(pending.size-probes.size<limit)flush()
        if(measuring && sent<100 && pending.size<probeLimit && emit("measure")){
            sent++
            probes.add(n)
        }
        if(dragging && clock()-keepAt>=400){keepAt=clock();emit("keep")}
    }
    fun release(){
        discard()
        if(dragging) emit("release")
        dragging=false
    }
    fun drag(down:Boolean){
        if(!canPoint || dragging==down)return
        flush()
        discard()
        keepAt=clock()
        dragging=emit("drag"){it.put("down",down)} && down
    }
    fun click(button:Int,count:Int=1){
        if(!canPoint)return
        if(dragging){drag(false);return}
        flush()
        discard()
        emit("click"){it.put("button",button).put("count",count)}
    }
    fun key(code:String,mods:Int=0):Boolean{
        if(!canType)return false
        flush()
        return emit("key"){it.put("code",code).put("mods",mods)}
    }
    fun text(value:String):Boolean{
        if(!canType || value.isEmpty())return false
        if(value.any{it<' ' && it!='\n' && it!='\t'}){
            issue="지원하지 않는 제어 문자입니다"
            return false
        }
        if(value.toByteArray().size>768){issue="한 번에 768바이트까지 입력하세요";return false}
        flush()
        return emit("text"){it.put("text",value)}
    }
}
