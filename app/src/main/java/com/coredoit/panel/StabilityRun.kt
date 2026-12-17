package com.coredoit.panel

import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

// A run only observes this connection. Never resume across an epoch change.
internal class StabilityRun(private val remote:RemoteStream, private val now:()->Long={SystemClock.elapsedRealtime()}){
    var running by mutableStateOf(false)
        private set
    var summary by mutableStateOf("")
        private set
    private var epoch=""
    private var start=0L
    private var duration=0L
    private var next=0L
    private var previous=0L
    private var baseline:RemoteStats?=null
    private var rounds=0
    private var finished=0
    private var lastReplies=0
    private var checkpoint:JSONObject?=null
    private var result:JSONObject?=null

    fun start(minutes:Int){
        if(running || !remote.canMeasure || minutes !in listOf(15,60))return
        baseline=remote.diagnostics.snapshot()
        lastReplies=baseline!!.probeReplies
        duration=minutes*60_000L
        start=now()
        previous=start
        next=start
        epoch=remote.epoch
        checkpoint=null
        result=null
        rounds=0
        finished=0
        running=true
        step(true)
    }
    fun step(live:Boolean){
        if(!running)return
        val time=now()
        when {
            !live || epoch!=remote.epoch -> return stop("연결 또는 권한 변경")
            time-previous>10_000L -> return stop("검사 지연")
            !remote.measuring && !remote.canMeasure -> return stop("측정 불가")
        }
        previous=time
        if(!remote.measuring && rounds>finished){
            val replies=remote.diagnostics.snapshot().probeReplies
            if(replies-lastReplies!=100)return stop("응답 부족")
            lastReplies=replies
            finished++
        }
        if(time-start>=900_000 && checkpoint==null)checkpoint=record("15분 경과")
        if(time-start>=duration){
            if(remote.measuring && time-start<duration+30_000)return
            return stop(if(finished==(duration/30_000L).toInt()) "완료" else "회차 부족")
        }
        if(time>=next && !remote.measuring){
            remote.measure()
            if(remote.measuring){rounds++;next=start+rounds*30_000L}
        }
        update("진행 중")
    }
    private fun record(state:String):JSONObject{
        val base=checkNotNull(baseline)
        val s=remote.diagnostics.snapshot()
        return JSONObject().put("state",state).put("usb",base.usb)
            .put("elapsedMs",now()-start).put("durationMs",duration)
            .put("rounds",rounds).put("completeRounds",finished)
            .put("requests",s.probes-base.probes).put("replies",s.probeReplies-base.probeReplies)
            .put("disconnects",s.disconnects-base.disconnects)
    }
    private fun update(state:String){
        val s=record(state)
        val elapsed=s.getLong("elapsedMs")/1000
        summary="$state · ${elapsed/60}분 ${elapsed%60}초 / ${duration/60000}분 · 응답 ${s.getInt("replies")}/${s.getInt("requests")} · ${finished}회 완료"
    }
    fun stop(reason:String){
        if(!running)return
        running=false
        remote.cancelMeasure()
        result=record(reason)
        update(reason)
    }
    fun json():String=JSONObject(remote.diagnostics.json())
        .put("stability",if(running)record("진행 중") else result)
        .put("first15Minutes",checkpoint).toString(2)
}

@Composable internal fun StabilityControls(link:MacSession){
    val run=link.stability
    val view=LocalView.current
    DisposableEffect(run){
        onDispose{run.stop("화면 종료")}
    }
    if(run.running){
        DisposableEffect(view){
            val initial=view.keepScreenOn
            view.keepScreenOn=true
            onDispose{view.keepScreenOn=initial}
        }
        LaunchedEffect(run){
            while(run.running){delay(500);run.step(link.live)}
        }
    }
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Txt("연속 검사",16,p.ink,weight=FontWeight.SemiBold)
            if(run.running)Choice("검사 중단",on=true){run.stop("직접 중단")}
            else for(minutes in listOf(15,60)){
                Choice("${minutes}분",enabled=link.live && link.remote.canMeasure){run.start(minutes)}
            }
        }
        if(run.summary.isNotEmpty())Txt(run.summary,14,p.accent,lines=3)
        Txt("30초마다 100회씩 입력 없이 왕복을 측정합니다. 창을 닫거나 연결·권한이 바뀌면 중단됩니다.",13,p.muted,lines=4)
    }
}
