package com.coredoit.panel

import android.os.Process
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal fun validLevel(level:Int?,scale:Int?) =
    if (level!=null && scale!=null && scale>0 && level in 0..scale) percent(level.toLong(),scale.toLong()) else null
internal fun validMilliamps(raw:Int?) = raw?.takeIf { it in -30_000_000..30_000_000 }
    ?.let { Math.round(it/1000.0).toInt() }?.takeUnless { it==0 }
internal fun processShare(tick:Long, previousTick:Long, cpu:Long, previousCpu:Long):Double? {
    val ms=tick-previousTick
    if(ms !in 500L..30_000L || cpu<previousCpu || previousCpu<0L) return null
    return (cpu-previousCpu)*100.0/ms
}

internal data class Audit(
    val count:Long=0, val cost:Long=0, val peak:Long=0, val last:Long=0,
    val gaps:Long=0, val rejects:Long=0, val missing:Long=0, val errors:Long=0,
    val readFailures:Int=0, val windowStart:Long=0, val heapPeak:Long=0
) {
    fun accept(record:Reading,elapsed:Long,continuous:Boolean,heap:Long):Audit {
        val gap=continuous && last>0 && record.uptime-last>BATTERY_MAX_GAP
        val missingSensor=record.probe(true)==ProbeState.Gap || record.probe(false)==ProbeState.Gap
        return copy(count=count+1,cost=cost+elapsed,peak=maxOf(peak,elapsed),
            windowStart=if(count==0L)record.uptime else windowStart,last=record.uptime,
            gaps=gaps+if(gap)1 else 0,rejects=rejects+record.rejected,
            missing=missing+if(missingSensor)1 else 0,readFailures=0,heapPeak=maxOf(heapPeak,heap))
    }
    fun failure()=copy(errors=errors+1,readFailures=readFailures+1)
}

internal fun heapUse():Long = Runtime.getRuntime().let { it.totalMemory()-it.freeMemory() }
internal object Sampling {
    @Volatile var stats=Audit()
    val failures=kotlinx.coroutines.flow.MutableStateFlow(0)
    fun diagnostic():String {
        val a=stats
        val cache=scanCacheStats()
        val w=Metering.health.value
        return "CoredoitRuntime samples=${a.count} gaps=${a.gaps} invalid=${a.rejects} faults=${a.errors} " +
            "maxReadMs=${a.peak} heapMiB=${heapUse()/1048576} cacheHits=${cache.hits} joins=${cache.joined} " +
            "reads=${cache.reads} cached=${cache.cached} peakActive=${cache.peakActive} " +
            "watch=${Metering.watching.value} ticks=${w.samples} watchGaps=${w.gaps} " +
            "watchSec=${Metering.intervalSeconds} diskPoints=${StorageDays.report.value.samples.size} " +
            "diskError=${StorageDays.report.value.failed}"
    }
}

@Composable internal fun RuntimeDiagnostics(s:BoardState,report:ScanReport) {
    val owner=LocalLifecycleOwner.current
    val load by produceState<Double?>(null,owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value=null
            var lastTick=SystemClock.elapsedRealtime()
            var lastCpu=Process.getElapsedCpuTime()
            while(isActive) {
                delay(3000L)
                val now=SystemClock.elapsedRealtime()
                val cpu=Process.getElapsedCpuTime()
                value=processShare(now,lastTick,cpu,lastCpu)
                lastCpu=cpu
                lastTick=now
            }
        }
    }
    val stats=Sampling.stats
    val cache=scanCacheStats()
    val rt=Runtime.getRuntime()
    PairRow({ m->
        Section("앱 자체 부하",Icons.Rounded.Memory,m) {
            Info("프로세스 CPU",load?.let { decimal(it)+"% · 한 코어 기준" } ?: "3초 측정 중")
            Info("앱 JVM 힙",storageSize(heapUse())+" / "+storageSize(rt.maxMemory()))
            Info("힙 관측 최고",storageSize(stats.heapPeak))
            Info("화면 표본","${stats.count}회 · ${s.sampleInterval}초 간격")
            Info("수집 평균 / 최고", if(stats.count>0) decimal(stats.cost.toDouble()/stats.count)+" / ${stats.peak} ms" else "—")
            Info("지연 / 읽기 실패","${stats.gaps} / ${stats.errors}회")
            Info("이상값 / 누락","${stats.rejects}건 / ${stats.missing}회")
            Txt("화면 측정 시간은 센서 읽기와 기록 처리까지의 경과 시간입니다. CPU는 앱 전체의 CPU 시간 비율로 100%를 넘을 수 있습니다.",13,p.muted,lines=5)
        }
    },{ m->
        Section("분석 작업 기록",Icons.Rounded.Speed,m) {
            Info("조회 / 재사용","${cache.reads} / ${cache.hits}회")
            Info("중복 요청 합류","${cache.joined}회 · 최대 동시 ${cache.peakActive}개")
            Info("세션 캐시","${cache.cached}개 · 최대 30초")
            Info("최근 분석",if(report.recent.isNotEmpty())"${report.durationMs} ms" else "—")
            Info("누적 오류","${report.lifetimeErrors}건")
            Rule()
            report.recent.take(5).forEach { event->
                Info(date(event.at,"HH:mm:ss"),event.cause.label+" · ${event.durationMs} ms",
                    color=if(event.errors>0)tint(orange) else p.ink)
            }
            Txt("앱 실행 중 최근 24회 중 최신 5회만 보여줍니다. 기기를 떠나지 않는 집계값이며 파일명은 포함하지 않습니다.",13,p.muted,lines=4)
        }
    })
}
