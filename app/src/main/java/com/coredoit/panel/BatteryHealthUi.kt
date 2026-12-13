package com.coredoit.panel

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable internal fun BatteryCues(s:BoardState,book:BatteryBook) {
    val rules=s.options.rules
    val flags=book.signals(s.data.time,s.data.temp,rules.warm)
    for(flag in flags) {
        val text=when(flag) {
            BatteryFlag.HEAT -> "고온 · 배터리 온도가 설정한 ${rules.warm}°C 이상입니다."
            BatteryFlag.RAPID_DRAIN -> "급방전 징후 · 최근 시간당 30%p 이상 소모됩니다. 화면 밝기와 실행 앱을 확인하세요."
            BatteryFlag.STALLED_CHARGE -> "충전 지연 징후 · 15분 이상 잔량이 늘지 않았습니다. 기기 사용량과 충전 제한 설정을 확인하세요."
        }
        Txt(text,14,tint(orange),Modifier.padding(bottom=8.dp),FontWeight.Medium,lines=4)
    }
}

private fun signedPoints(delta:Int)=(if(delta>0)"+" else "")+delta+"%p"
private fun speedLabel(rate:Double?)=rate?.let { decimal(it)+"%p/시간" } ?: "측정 대기"

@Composable internal fun BatteryFlow(s:BoardState,book:BatteryBook) {
    val run=book.active
    if (run==null || s.data.time-run.end !in 0..BATTERY_MAX_GAP) {
        Txt("현재 구간의 유효 측정값을 기다립니다.",14,p.muted)
        return
    }
    val draining=run.state=="방전"
    val forecast=book.forecast(s.data.time)
    val window=book.recent()
    PairRow({ m->
        Column(m) {
            Txt((if(draining) "방전 분석" else run.source+" · "+run.state)+"   "+batteryElapsed(run.ms),
                16,p.accent,weight=FontWeight.SemiBold)
            Info("잔량 변화",signedPoints(run.delta)+" · "+speedLabel(run.rate))
            val coverage=percent(run.powerMs,run.ms)
            Info("평균 전력",run.watts?.let { decimal(it)+" W · 측정률 "+coverage+"%" } ?: "전류·전압 표본 대기")
            Info("관측 에너지",if(run.powerMs>0L) decimal(run.wh)+" Wh" else "—")
            if(forecast!=null) {
                Info("사용 시간 추정",batteryElapsed(forecast.remainingMs))
                val basis=if(forecast.activeIncluded) "현재 구간" else ""
                val past=if(forecast.previousCount>0) "이전 방전 ${forecast.previousCount}회" else ""
                Txt(listOf(basis,past).filter { it.isNotEmpty() }.joinToString(" + ")+" · 총 "+
                    batteryElapsed(forecast.basisMs)+" · "+speedLabel(forecast.rate),13,p.muted,lines=3)
            } else if(draining) {
                Txt("10분·3%p 이상 방전한 현재 구간 또는 이전 2회 이상이 필요합니다.",13,p.muted,lines=3)
            } else {
                val current=if(run.powerMs>0 && run.powerMs>=run.ms*.95 && run.delta>=2 &&
                    run.ms>=5*MINUTE && run.state=="충전" && run.wh>0)
                    decimal(run.delta/run.wh)+"%p/Wh" else "측정 대기"
                Info("충전량 / 에너지",current)
                Txt("배터리에서 관측한 에너지당 잔량 변화입니다. 충전기 입력 전력이나 변환 효율이 아닙니다.",13,p.muted,lines=4)
            }
        }
    },{ m->
        Column(m) {
            Txt("이상 징후 기준",16,p.ink,weight=FontWeight.SemiBold)
            Info("고온",s.data.temp?.let { temp(it)+" / "+s.options.rules.warm+"°C" } ?: "센서 미제공")
            val drift=window?.let { batteryElapsed(it.ms)+" · "+signedPoints(it.delta) } ?: "대기"
            Info("최근 변화",drift)
            Txt("급방전은 10분 이상 시간당 30%p 이상 감소, 충전 지연은 80% 미만에서 15분 이상 증가가 없을 때 표시합니다. 최근 최대 30분의 관측 기준이며 고장 판정이 아닙니다.",
                13,p.muted,lines=6)
        }
    })
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(10.dp))
    Txt("현재 구간 · 5분 단위 흐름",15,p.ink,weight=FontWeight.SemiBold)
    Txt("연속 측정한 최근 12구간입니다. 충전 상태가 바뀌거나 45초를 초과해 중단되면 새로 시작합니다.",
        13,p.muted,lines=4)
    if(book.blocks.isEmpty()) Txt("연속 표본 대기 중",14,p.muted)
    book.blocks.asReversed().forEach { b->
        val watt=b.energy.watts?.let { decimal(it)+" W"+if (b.energy.ms<b.ms) " (일부)" else "" } ?: "—"
        val rate=batteryRate(b.ms,when(run.state) { "방전" -> -b.delta; "충전" -> b.delta; else -> 0 })
        Info(date(b.start,"HH:mm:ss")+" ~ "+date(b.end,"HH:mm:ss"),
            signedPoints(b.delta)+" · "+watt+if(rate!=null)" · "+speedLabel(rate) else "")
    }
}

@Composable internal fun ChargeCompare(runs:List<BatteryRun>) {
    val sessions=runs.filter { it.state=="충전" && it.ms>=MINUTE }
    val recent=sessions.firstOrNull()
    Txt("최근 충전 구간 비교",16,p.ink,weight=FontWeight.SemiBold)
    if(recent==null) {
        Txt("1분 이상 연속 충전한 구간이 필요합니다.",14,p.muted)
    } else {
        var chosen by rememberSaveable { mutableLongStateOf(-1L) }
        val older=sessions.drop(1)
        val previous=older.find { it.start==chosen } ?: older.firstOrNull()
        if(older.size>1) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=8.dp),
                horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                older.forEach { prior->
                    Choice(prior.source+" "+date(prior.start,"HH:mm"),on=previous==prior) { chosen=prior.start }
                }
            }
        }
        PairRow({ m->SessionDetail(m,"최신",recent) },
            { m->SessionDetail(m,"비교",previous) })
        if(previous!=null) {
            val latestSpeed=recent.rate
            val previousSpeed=previous.rate
            if(latestSpeed!=null && previousSpeed!=null) {
                val diff=latestSpeed-previousSpeed
                Info("속도 차이",(if(diff>0)"+" else "")+decimal(diff)+"%p/시간 · 최신 − 비교")
            }
            Txt("충전 시작 잔량, 화면 사용과 온도가 다르면 같은 전원에서도 결과가 달라집니다.",13,p.muted,lines=3)
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable private fun SessionDetail(modifier:Modifier,label:String,run:BatteryRun?) {
    Column(modifier.padding(vertical=10.dp)) {
        if(run==null) {
            Txt("다른 충전 구간이 기록되면 비교할 수 있습니다.",14,p.muted,lines=3)
        } else {
            Txt(label+"  ·  "+date(run.start,"MM.dd HH:mm")+"  ·  "+run.source,14,p.accent)
            Info("구간",batteryElapsed(run.ms)+" · "+run.initial+" → "+run.level+"%")
            Info("충전 속도",speedLabel(run.rate))
            Info("평균 전력",run.watts?.let { decimal(it)+" W · 측정률 "+percent(run.powerMs,run.ms)+"%" } ?: "—")
        }
    }
}

@Composable internal fun DockSummary(dock:DockExposure) {
    val ctx=LocalContext.current
    var enabled by remember(ctx) { mutableStateOf(BatteryJournal.dockEnabled(ctx)) }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Txt("상시 전원 기록",16,p.ink,Modifier.weight(1f),FontWeight.SemiBold,lines=2)
        Choice(if(enabled)"기록 중지" else "기록 시작",on=enabled) {
            BatteryJournal.setDockEnabled(ctx,!enabled)
            enabled=!enabled
        }
    }
    Spacer(Modifier.height(8.dp))
    Txt("켜 둔 동안 외부 전원에 연결된 연속 표본만 합산합니다. 충전을 제어하거나 별도 서비스를 실행하지 않습니다. 화면이 꺼져 있을 때는 자동화에서 배터리 측정을 따로 시작하세요.",
        13,p.muted,lines=6)
    if(dock.powered>0) {
        Info("첫 관측",date(dock.first,"yyyy.MM.dd HH:mm"))
        Info("외부 전원 누계",batteryElapsed(dock.powered))
        Info("완충 상태",batteryElapsed(dock.full))
        Info("온도 확인",if(dock.observed>0) batteryElapsed(dock.observed) else "표본 없음")
        Info("고온 노출",if(dock.observed>0) batteryElapsed(dock.hot)+" · "+percent(dock.hot,dock.observed)+"%" else "—")
    } else Txt(if(enabled)"연속 연결 표본 대기 중" else "기록 꺼짐 · 이전 기록 없음",14,p.muted)
    Txt("고온 노출은 연속 표본 양쪽 모두 ${DOCK_HOT_C}°C 이상인 시간입니다. 고정 관찰 기준이며 알림 기준과 다릅니다. 중지해도 누계는 보존됩니다.",
        13,p.muted,lines=5)
}
