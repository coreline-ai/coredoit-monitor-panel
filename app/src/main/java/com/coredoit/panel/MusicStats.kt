package com.coredoit.panel

import androidx.core.content.edit

import android.content.Context
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.LocalDate

internal fun playEstimate(ms:Long,drop:Int,level:Int):Long? =
    if(ms>=15*MINUTE && drop>=3 && level in 1..100) ms*level/drop else null

internal class Listening(val deck:MusicDeck) {
    private val history=deck.ctx.getSharedPreferences("listening",0)
    private val battery=deck.ctx.getSystemService(BatteryManager::class.java)
    private var job:Job?=null
    private var last=0L
    private var start=0L
    private var baseline=-1
    var loss by mutableIntStateOf(0)
    var remaining by mutableStateOf<Long?>(null)
    var tick by mutableIntStateOf(0)
    private fun record(){
        val now=SystemClock.elapsedRealtime()
        val today=LocalDate.now().toString()
        history.edit { putLong(today,history.getLong(today,0)+(now-last)) }
        last=now
        val value=battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if(battery.isCharging || value !in 1..100 || baseline<value) {
            start=now
            baseline=if(battery.isCharging) -1 else value
        }
        loss=if(value in 1..100) (baseline-value).coerceAtLeast(0) else 0
        remaining=playEstimate(now-start,loss,value)
        if(deck.settings.flag("saveBattery") && !battery.isCharging && value in 1..15) deck.player.pause()
        tick++
    }
    fun update(playing:Boolean){
        if(playing && job==null){
            last=SystemClock.elapsedRealtime()
            baseline=-1
            loss=0;remaining=null
            job=deck.scope.launch {delay(1000);while(isActive){record();delay(15000)}}
        } else if(!playing && job!=null) {
            job?.cancel();job=null
            record()
        }
    }
    fun daily(daysAgo:Int):Long {
        tick
        return history.getLong(LocalDate.now().minusDays(daysAgo.toLong()).toString(),0)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable internal fun MusicStats(d:MusicDeck,s:BoardState,modifier:Modifier){
    val stats=d.listening
    val days=(0..6).map{stats.daily(it)}
    val data=s.data
    val manager=d.ctx.getSystemService(AudioManager::class.java)
    val routes=runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .map{it.productName.toString()}.filter{it.isNotBlank()}.distinct() }.getOrDefault(emptyList())
    Column(modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Plate {
            Txt("감상 통계 · 재생 시간 (분:초)",18,p.ink)
            Info("오늘",musicTime(days.first()))
            Info("최근 7일",musicTime(days.sum()))
            days.forEachIndexed { i,ms ->
                Row(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                    Txt(if(i==0)"오늘" else "${i}일 전",13,p.muted,Modifier.width(55.dp))
                    Box(Modifier.weight(1f).padding(top=6.dp).height(7.dp).background(p.secondary)){
                        Box(Modifier.fillMaxHeight().fillMaxWidth(ms.toFloat()/days.max().coerceAtLeast(1)).background(p.accent))
                    }
                    Txt("  "+musicTime(ms),13,p.ink)
                }
            }
        }
        Plate {
            Info("재생 중 기기 배터리 감소","${stats.loss}%p")
            Info("남은 재생 시간 추정",stats.remaining?.let(::duration) ?: "측정 대기")
            Txt("연속 재생 15분 이상, 잔량 3%p 이상 감소 시 기기 전체 사용량으로 추정합니다.",13,p.muted,lines=3)
            Info("CPU",data.perf.cpuLoad?.let{"$it%"} ?: "—")
            Info("메모리",data.ramPercent?.let{"$it%"} ?: "—")
            Txt("연결된 출력 장치 · "+routes.joinToString(" / ").ifBlank{"정보 없음"},14,p.ink,lines=4)
            val format=d.player.audioFormat
            if(format!=null) Txt(listOfNotNull(format.sampleMimeType,format.sampleRate.takeIf{it>0}?.let{"$it Hz"},
                format.channelCount.takeIf{it>0}?.let{"$it 채널"},format.bitrate.takeIf{it>0}?.let{"${it/1000} kbps"}).joinToString(" · "),14,p.muted,lines=2)
            d.settings.Toggle("saveBattery","충전 중이 아닐 때 잔량 15% 이하에서 일시정지")
        }
    }
}
