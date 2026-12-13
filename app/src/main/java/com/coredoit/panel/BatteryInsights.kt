package com.coredoit.panel

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.max

private fun batteryWatts(d: Reading): Double? {
    val voltage=d.voltage ?: return null
    val current=d.current ?: return null
    return voltage * abs(current.toDouble()) / 1e6
}
private fun elapsed(ms: Long) = if (ms<MINUTE) (ms/1_000).toString()+"초" else duration(ms)
private fun capacityLabel(value: Int?) = value?.let { "$it mAh" } ?: "미제공"

@Composable
fun BatteryInsights(s: BoardState) {
    val report by BatteryJournal.reports.collectAsStateWithLifecycle()
    val logging=s.options.history
    val book=if (logging) report.book else BatteryBook()
    val size=(290 * max(1f, LocalDensity.current.fontScale)).dp
    PairRow({ m -> EnergyNow(s,book.active,m.heightIn(min=size)) },
        { m -> CapacityNow(report.facts,book.fits,logging,m.heightIn(min=size)) })
    if (report.writeFailed) Txt("배터리 이력을 읽거나 저장할 수 없습니다. 저장 공간을 확인하세요.",14,tint(rose),lines=3)
    if (logging) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        Plate(Modifier.fillMaxWidth()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                listOf("충전·방전 기록","전원 비교","화면별 소모","용량 추이","측정 상태").forEachIndexed { i,title ->
                    Choice(title,on=i==tab) { tab=i }
                }
            }
            Spacer(Modifier.height(12.dp))
            Rule()
            Spacer(Modifier.height(10.dp))
            val runs=listOfNotNull(book.active)+book.runs
            when(tab) {
                0 -> BatterySessions(runs)
                1 -> SourceComparison(runs)
                2 -> DisplayDrain(runs)
                3 -> CapacityTrend(book.fits,book.active,s.data.time)
                4 -> {
                    WatchSummary(logging)
                    Txt("현재 앱 실행 중 직접 시작한 세션의 실제 표본입니다. 총 횟수에는 앱 화면에서 측정한 표본도 포함됩니다. 화면 꺼짐과 백그라운드 횟수는 겹칠 수 있습니다.",13,p.muted,lines=5)
                }
            }
        }
    }
}

@Composable private fun EnergyNow(s: BoardState,run: BatteryRun?,modifier: Modifier) {
    val d=s.data
    val watt=batteryWatts(d)
    val color=tint(if(d.plugged) mint else orange)
    val volt=d.voltage?.let { decimal(it / 1000.0)+" V" } ?: "—"
    val current=d.current?.let { "$it mA" } ?: "—"
    Plate(modifier,color) {
        Title(Icons.Rounded.Bolt,"배터리 전력",color) { Txt(d.source,14,color) }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Txt(watt?.let { decimal(it)+" W" } ?: "—",30,p.ink,weight=FontWeight.Bold)
            Txt("$volt  ·  $current",15,p.muted,modifier=Modifier.weight(1f),lines=2)
        }
        if(watt!=null) {
            val points=s.live.series.filter { d.uptime-it.uptime in 0..MINUTE }
                .map { it.uptime to batteryWatts(it) }
            Graph(listOf(Trace(points,color)),d.uptime,MINUTE,Modifier.fillMaxWidth().height(52.dp))
            Txt("최근 1분 · 배터리 측 추정치이며 충전기 출력과 다릅니다.",12,p.muted,lines=2)
        } else Txt("전압이나 전류가 제공되면 전력을 표시합니다.",13,p.muted,lines=2)
        Spacer(Modifier.height(8.dp))
        val eta=if (d.plugged) d.untilFull ?: run?.remaining else run?.remaining
        Info(if (d.plugged) "완충 예상" else "남은 사용 시간",
            eta?.let { "약 "+elapsed(it) } ?: "—")
        Info(if(d.plugged)"잔량 증가 속도" else "잔량 소모 속도",
            run?.rate?.let { decimal(it)+"%p/시간" } ?: if(s.options.history)"측정 대기" else "기록 꺼짐")
        Txt("속도는 현재 구간이 5분 이상이고 잔량이 2%p 이상 변했을 때 계산합니다.",12,p.muted,lines=2)
    }
}

@Composable private fun CapacityNow(facts: BatteryFacts,fits: List<BatteryFit>,logging: Boolean,modifier: Modifier) {
    val consensus=batteryConsensus(fits)
    val context=LocalContext.current
    var reference by remember { mutableStateOf(BatteryReference.read(context)) }
    var editing by rememberSaveable { mutableStateOf(false) }
    if(editing) BatteryReferenceDialog(reference,{editing=false}){
        it.save(context)
        reference=it
        editing=false
    }
    val health=batteryHealth(consensus,facts.design ?: reference.design)
    val color=tint(blue)
    Plate(modifier,color) {
        Title(Icons.Rounded.BatteryChargingFull,"배터리 성능",color) {
            facts.health?.let { Txt("시스템 상태  $it",13,p.muted) }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            val headline=when {
                health!=null -> "약 $health%"
                consensus!=null -> capacityLabel(consensus)
                !logging -> "기록 꺼짐"
                fits.size<3 -> "측정 중"
                else -> "편차 큼"
            }
            Txt(headline,25,color,weight=FontWeight.Bold)
            Txt(if(health!=null) "실효 용량 추정 "+capacityLabel(consensus)
                else if(consensus!=null) "실효 용량 추정 · 비율 미제공"
                else if(logging) "유효 충전  "+fits.size.coerceAtMost(3)+" / 3회"
                else "설정에서 이력 저장을 켜세요.",13,p.muted, modifier=Modifier.weight(1f),lines=2)
        }
        Spacer(Modifier.height(8.dp))
        Rule()
        fun suffix(live:Int?,manual:Int?)=if(live==null && manual!=null)" · 입력" else ""
        Info("설계 용량"+suffix(facts.design,reference.design),capacityLabel(facts.design ?: reference.design))
        Info("기기 보고 완충량"+suffix(facts.reported,reference.reported),capacityLabel(facts.reported ?: reference.reported))
        Info("충전 사이클"+suffix(facts.cycles,reference.cycles),(facts.cycles ?: reference.cycles)?.let { it.toString()+"회" } ?: "미제공")
        Spacer(Modifier.height(7.dp))
        Txt("건강도는 잔량이 25%p 이상 오른 유효 충전 기록으로 추정합니다.",13,p.muted,lines=3)
        if(facts.design==null || facts.reported==null || facts.cycles==null || reference.recordedAt>0){
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Choice("기준값 입력"){editing=true}
                Txt(if(reference.recordedAt>0)"직접 입력 · "+date(reference.recordedAt,"yyyy.MM.dd") else "앱에 미제공된 값만 보완",12,p.muted,modifier=Modifier.weight(1f),lines=2)
            }
        }
    }
}

@Composable private fun BatterySessions(runs:List<BatteryRun>) {
    var more by rememberSaveable { mutableStateOf(false) }
    Txt("현재와 최근 24시간에 종료된 구간입니다. 45초를 넘는 측정 공백은 분리합니다.",13,p.muted,lines=3)
    if(runs.isEmpty()) Txt("첫 측정값을 기다리는 중입니다.",15,p.muted)
    runs.take(if(more) runs.size else 3).forEachIndexed { i,r ->
        val heading=if (r.state=="방전") "방전" else r.source+" "+r.state
        val summary=buildList {
            add(elapsed(r.ms))
            if(r.validMs>0) add((if(r.validMs<r.ms*.95)"부분 측정 " else "순전하량 약 ")+decimal(abs(r.maHours))+" mAh")
            r.watts?.let { add("평균 "+decimal(it)+" W") }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Txt(date(r.start,"MM.dd HH:mm")+"   "+heading+if(i==0)"  ·  현재" else "",15,
                    if(i==0)p.accent else p.ink,weight=FontWeight.Medium,lines=2)
                Txt(summary.joinToString("  ·  "),13,p.muted,lines=2)
            }
            Txt(r.initial.toString()+" → "+r.level+"%",16,p.ink,weight=FontWeight.Medium)
        }
        if(i<runs.lastIndex) Rule()
    }
    if(runs.size>3) Choice(if(more)"접기" else "전체 "+runs.size+"개 보기") { more=!more }
}

@Composable private fun SourceComparison(runs:List<BatteryRun>) {
    val groups=runs.filter { it.state=="충전" && it.ms>=MINUTE }.groupBy { it.source }
    Txt("최근 24시간 · 1분 이상 충전한 구간을 전원 종류별로 비교합니다. 같은 종류의 충전기는 구별하지 못합니다.",13,p.muted,lines=3)
    if(groups.isEmpty()) Info("충전 기록","1분 이상 측정 필요")
    groups.forEach { (source,list) ->
        val ms=list.sumOf { it.ms }
        val powerMs=list.sumOf { it.powerMs }
        val speed=batteryRate(ms,list.sumOf { it.delta })
        val watts=if(powerMs>0) decimal(list.sumOf { it.wh } * 3_600_000 / powerMs)+" W" else "—"
        Info(source+" · "+list.size+"회",elapsed(ms)+"  ·  평균 "+watts)
        Info("잔량 증가 속도",speed?.let { decimal(it)+"%p/시간" } ?: "측정 대기")
    }
}

@Composable private fun DisplayDrain(runs:List<BatteryRun>) {
    Txt("최근 24시간 · 충전하지 않은 구간에서 화면 상태가 동일한 연속 표본만 집계합니다. 각 상태에서 5분 이상, 2%p 이상 소모돼야 속도가 표시됩니다.",13,p.muted,lines=4)
    val on=runs.fold(BatteryDrain()) { total,r -> total+r.on }
    val off=runs.fold(BatteryDrain()) { total,r -> total+r.off }
    listOf("화면 켜짐" to on,"화면 꺼짐" to off).forEach { (label,d) ->
        val rate=d.rate?.let { decimal(it)+"%p/시간" } ?: "측정 대기"
        Info(label,if (d.ms==0L)"표본 없음" else elapsed(d.ms)+"  ·  "+rate)
    }
    Txt("화면이 꺼진 동안에는 백그라운드 측정이 동작한 시간만 반영됩니다.",13,p.muted,lines=3)
}

@Composable private fun CapacityTrend(fits:List<BatteryFit>,active:BatteryRun?,now:Long) {
    Txt("종료된 충전 중 15분·25%p 이상, 전류 측정률 95% 이상, 잔여 전하량이 3회 이상 증가하고 전류 적산값과 차이가 12% 이내인 기록만 남깁니다.",14,p.muted,lines=5)
    if(active?.state=="충전") {
        Info("현재 충전",elapsed(active.ms)+"  ·  "+active.delta+"%p 증가")
        Info("판정",if(active.fit()!=null)"기준 충족 · 종료 후 반영" else "아직 기준 미충족")
    }
    if(fits.size<3) Info("추정까지",(3-fits.size).toString()+"회 이상 추가 측정")
    Txt("최근 30일의 유효 충전 중 최신 3회가 10% 이내로 일치하면 중앙값을 표시합니다. 센서가 부족하거나 편차가 크면 표시하지 않습니다.",13,p.muted,lines=4)
    if (fits.size>=2) {
        Spacer(Modifier.height(10.dp))
        Graph(listOf(Trace(fits.asReversed().map { it.at to it.mah.toDouble() },tint(blue))),
            now,30*BATTERY_DAY,Modifier.fillMaxWidth().height(90.dp),gap=2*BATTERY_DAY)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Txt("30일 전",12,p.muted)
            Txt("추정 용량 · mAh",12,p.muted)
            Txt("오늘",12,p.muted)
        }
    }
    fits.take(10).forEach { f -> Info(date(f.at,"MM.dd HH:mm"),capacityLabel(f.mah)) }
}
