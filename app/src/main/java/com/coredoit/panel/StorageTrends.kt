package com.coredoit.panel

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import java.time.LocalDate

private fun changeLabel(n:Long)=when {
    n>0 -> "+"+storageSize(n)
    n<0 -> "−"+storageSize(-n)
    else -> "변화 없음"
}
private data class GrowingApp(val label:String,val entry:AppDelta)

@Suppress("DEPRECATION")
private fun resolveGrowth(ctx:Context,changes:List<AppDelta>):List<GrowingApp> {
    val pm=ctx.packageManager
    return changes.asSequence().mapNotNull { item->
        val id=item.install
        runCatching {
            val name=pm.getPackagesForUid(id.uid)?.singleOrNull() ?: return@runCatching null
            val info=pm.getPackageInfo(name,0)
            if(info.firstInstallTime!=id.since || info.applicationInfo?.uid!=id.uid) return@runCatching null
            val label=info.applicationInfo?.loadLabel(pm)?.toString()?.trim().orEmpty()
            GrowingApp(label.ifBlank { name },item)
        }.getOrNull()
    }.take(8).toList()
}

@Composable internal fun StorageTrends(s:BoardState) {
    val history by StorageDays.report.collectAsStateWithLifecycle()
    var days by rememberSaveable { mutableIntStateOf(7) }
    val scans by s.model.scans.report.collectAsStateWithLifecycle()
    val day=LocalDate.now().toEpochDay()
    val points=remember(history,days,day) {
        history.samples.filter { day-it.day in 0 until days.toLong() }
    }
    val latest=points.lastOrNull()
    val daily=remember(points) { points.associateBy { it.day }.values.toList() }
    val prediction=remember(points) { predictDisk(points) }
    val ref=if(points.size>1 && latest!=null) points.first().takeIf { it.capacity==latest.capacity } else null
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(7,30,90).forEach { n->Choice(n.toString()+"일",on=n==days){days=n} }
        if(scans.running) Txt("전체 분석 중…",14,p.accent)
        else Choice("지금 갱신",icon=Icons.Rounded.Refresh,click=s.model.scans::start)
        Txt("전체 분석 시 기록 · "+daily.size+"일 관측",13,p.muted)
    }
    if(!s.options.history) Txt("측정 이력이 꺼져 있습니다. 이전 기록만 표시하며 새로 저장하지 않습니다.",14,tint(orange),lines=3)
    if(history.failed) Txt("기록을 갱신하지 못했습니다. 저장공간과 기기 날짜를 확인하세요. 이전 기록은 유지됩니다.",14,tint(orange),lines=3)
    if(latest==null) {
        Section("저장공간 변화",Icons.Rounded.Storage) {
            Txt("설정에서 기기 내 측정 이력을 켠 뒤 전체 분석을 실행하면 첫 기준값이 기록됩니다.",15,p.ink,lines=4)
        }
        return
    }
    PairRow({ m->
        Section("일별 사용량",Icons.Rounded.Storage,m) {
            Info("사용 중",storageSize(latest.used)+" / "+storageSize(latest.capacity))
            Info("남은 공간",storageSize(latest.free))
            Info("마지막 집계",date(latest.at,"MM.dd HH:mm:ss"))
            if(ref!=null) Info(date(ref.at,"MM.dd HH:mm")+" 대비",changeLabel(latest.used-ref.used),
                color=if(latest.used>ref.used)tint(orange) else p.accent)
            else Txt("첫 기준값입니다. 다음 집계부터 변화를 표시합니다.",14,p.muted,lines=2)
            Spacer(Modifier.height(12.dp))
            Rule()
            Spacer(Modifier.height(12.dp))
            var more by rememberSaveable(days) { mutableStateOf(false) }
            daily.asReversed().take(if(more)90 else 7).forEach { point->
                val idx=daily.indexOf(point)
                val prev=daily.getOrNull(idx-1)?.takeIf { it.capacity==point.capacity }
                Row(Modifier.fillMaxWidth().heightIn(min=35.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Txt(date(point.at,"MM.dd"),13,p.muted)
                    Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(6.dp)).background(p.secondary)){
                        Box(Modifier.fillMaxHeight().fillMaxWidth((point.used.toDouble()/point.capacity).toFloat()).background(tint(purple)))
                    }
                    Txt(storageSize(point.used),13,p.ink)
                    Txt(prev?.let { changeLabel(point.used-it.used) } ?: "기준",13,p.accent)
                }
            }
            if(daily.size>7) Choice(if(more)"접기" else "전체 관측일 보기"){more=!more}
            Txt("각 날짜의 마지막 집계와 이전 관측일을 비교합니다. 분석하지 않은 날짜는 채우지 않습니다.",13,p.muted,lines=4)
        }
    },{ m->
        Column(m,verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Section("여유 공간 소진 예상",Icons.Rounded.Schedule) {
                if(prediction==null) {
                    Txt("예측 보류",20,p.accent,weight=FontWeight.Bold)
                    Txt("4일 이상 관측하고 첫 기록부터 72시간 이상 지나야 합니다. 용량이 일정하거나 증가 추세가 불분명하면 표시하지 않습니다.",14,p.muted,lines=5)
                } else {
                    Txt(if(prediction.days>365)"1년 이상" else "약 ${prediction.days}일",24,p.accent,weight=FontWeight.Bold)
                    Info("하루 증가량",storageSize(prediction.daily))
                    Txt("마지막 집계 시점부터 사용량이 같은 추세로 늘어난다고 가정한 추정입니다. 날짜별 증가 속도의 중앙값을 사용합니다.",13,p.muted,lines=5)
                }
            }
            AppGrowthPanel(points)
        }
    })
}

@Composable private fun AppGrowthPanel(points:List<DiskPoint>) {
    val ctx=LocalContext.current.applicationContext
    val owner=LocalLifecycleOwner.current
    val end=points.last()
    val base=points.firstOrNull { it.apps.isNotEmpty() && it.at<end.at && it.capacity==end.capacity }
    var names by remember(points) { mutableStateOf<List<GrowingApp>?>(null) }
    var allowed by remember(points) { mutableStateOf(false) }
    LaunchedEffect(points,owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                allowed=runCatching { canQueryApps(ctx) }.getOrDefault(false)
                if(allowed && base!=null) {
                    val result=withContext(Dispatchers.IO) { resolveGrowth(ctx,appGrowth(base,end)) }
                    allowed=runCatching { canQueryApps(ctx) }.getOrDefault(false)
                    if(allowed) names=result
                }
                awaitCancellation()
            } finally { names=null;allowed=false }
        }
    }
    Section("데이터 증가 앱",Icons.AutoMirrored.Rounded.TrendingUp) {
        val rows=names
        when {
            !allowed -> Txt("사용 정보 접근을 허용해야 앱별 변화를 볼 수 있습니다.",14,p.muted,lines=3)
            end.apps.isEmpty() -> Txt("비교 가능한 일반 앱이 없습니다. 권한과 집계 상태를 확인하세요.",14,p.muted,lines=3)
            base==null -> Txt("일반 앱 ${end.apps.size}개 기준값 기록 · 다음 분석부터 증가량을 비교합니다.",14,p.ink,lines=3)
            rows==null -> Txt("변화를 확인하는 중…",14,p.muted)
            else -> {
                Txt(date(base.at,"MM.dd HH:mm")+" → "+date(end.at,"MM.dd HH:mm"),14,p.accent)
                if(!base.complete || !end.complete) Txt("두 시점에 모두 조회된 일부 앱만 비교했습니다.",13,tint(orange),lines=2)
                if(rows.isEmpty()) Txt("비교한 앱 중 확인된 증가 항목이 없습니다.",14,p.muted,lines=2)
                rows.forEach {
                    Row(Modifier.fillMaxWidth().heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically) {
                        Txt(it.label,14,p.ink,Modifier.weight(1f),lines=2)
                        Txt(changeLabel(it.entry.delta),14,tint(orange))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Txt("캐시를 제외한 일반 앱 데이터 기준 · 최대 30일, 512개 앱 중 증가량 상위 8개입니다. 이름·파일 경로는 저장하지 않습니다.",13,p.muted,lines=5)
    }
}
