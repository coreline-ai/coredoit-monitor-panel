package com.coredoit.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private fun ScanReport.headline()=when {
    failed -> "분석 중단 · 다시 시도하세요"
    stopped -> "사용자가 중지함"
    running -> "분석 중  ·  ${steps.size} / $SCAN_STEP_COUNT"
    finishedAt==null -> "분석 준비 중"
    complete==SCAN_STEP_COUNT -> "허용 범위 집계 완료"
    else -> "점검 종료 · 제한 항목 확인"
}

@Composable private fun ScanButton(s:BoardState,report:ScanReport) {
    val scans=s.model.scans
    if(report.running) Choice("중지",icon=Icons.Rounded.Stop,click=scans::stop)
    else Choice("전체 분석",on=true,icon=Icons.Rounded.Refresh,click=scans::start)
}

// First visit and updates share one nonblocking page. No permission is a
// prerequisite to leaving it, and no OS dialog opens just from showing it.
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun InitialSetup(s:BoardState) {
    val report by s.model.scans.report.collectAsStateWithLifecycle()
    ScrollBody {
        Plate(Modifier.fillMaxWidth(),p.accent) {
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Column(Modifier.widthIn(min=200.dp).weight(1f)) {
                    Txt("이 기기에서 바로 시작",20,p.ink,weight=FontWeight.Bold,lines=2)
                    Txt(report.headline()+"  ·  점검 ${report.progress}%",14,p.accent,lines=2)
                }
                Choice("분석 결과",icon=Page.Insights.icon) { s.goto(Page.Insights) }
                Choice("대시보드로",on=true,icon=Page.Dash.icon) { s.goto(Page.Dash) }
            }
            Usage(report.progress,p.accent)
            Txt("허용된 통계와 파일 크기만 자동으로 확인합니다. 권한을 바꾸고 돌아오면 다시 분석합니다.",
                14,p.muted,lines=4)
        }
        PairRow({ m ->
            Column(m,verticalArrangement=Arrangement.spacedBy(14.dp)) {
                DeviceProfileCard(s)
                Plate(Modifier.fillMaxWidth()) {
                    Title(Icons.Rounded.PrivacyTip,"내 기기에서만 분석")
                    Spacer(Modifier.height(8.dp))
                    Txt("PC 연결은 필요 없습니다. 자동 분석은 파일 내용을 읽거나 삭제하지 않습니다. 중복 비교는 직접 시작할 때만 실행합니다.",
                        14,p.muted,lines=6)
                    Spacer(Modifier.height(8.dp))
                    Txt("다시 열기  ·  설정 → 초기 설정 · 권한",13,p.accent,lines=2)
                }
            }
        },{ m -> Column(m) { AccessWizard(s) } })
    }
}

@Composable private fun ReportRow(step:ScanStep,show:()->Unit) {
    val (tag,color)=when(step.status) {
        ScanStatus.COMPLETE -> "집계" to tint(mint)
        ScanStatus.PARTIAL -> "일부" to tint(orange)
        ScanStatus.BLOCKED -> "권한 필요" to tint(orange)
        ScanStatus.FAILED -> "확인 불가" to tint(rose)
    }
    Row(Modifier.fillMaxWidth().clickable(onClick=show).padding(vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Txt(step.title,15,p.ink,weight=FontWeight.SemiBold)
            Txt(step.summary,13,p.muted,lines=4)
        }
        Txt(tag,13,color,Modifier.clip(RoundedCornerShape(9.dp)).background(color.copy(alpha=.10f))
            .padding(horizontal=8.dp,vertical=4.dp),FontWeight.Medium)
        Glyph(Icons.AutoMirrored.Rounded.KeyboardArrowRight,p.muted,18)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ScheduleEditor(s:BoardState,report:ScanReport) {
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.Schedule,"자동 재분석") {
            Txt(scanPeriods.getValue(report.period),14,p.accent)
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            scanPeriods.forEach { (minutes,label)->
                Choice(label,on=minutes==report.period) { s.model.scanInterval(minutes) }
            }
        }
        Spacer(Modifier.height(9.dp))
        Txt("앱을 볼 때만 반복합니다. 주기가 지나면 복귀할 때 한 번 갱신합니다. 끄더라도 앱을 새로 시작하거나 권한이 바뀌면 분석합니다.",
            13,p.muted,lines=6)
    }
}

@Composable internal fun FullAnalysis(s:BoardState,detail:(Int)->Unit) {
    val report by s.model.scans.report.collectAsStateWithLifecycle()
    PairRow({ m ->
        Plate(m) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt("점검 진행률  ${report.progress}%",20,p.ink,weight=FontWeight.Bold,lines=2)
                    Txt(report.headline(),13,p.accent,lines=2)
                }
                ScanButton(s,report)
            }
            Usage(report.progress,p.accent)
            val stamp=report.finishedAt?.let { date(it,"MM.dd HH:mm:ss")+"  ·  " }.orEmpty()
            Txt(stamp+report.cause.label,13,p.muted,lines=2)
            Txt("집계 ${report.complete}   ·   일부 ${report.partial}   ·   권한 필요 ${report.blocked}   ·   확인 불가 ${report.errors}",
                14,p.ink,Modifier.padding(vertical=7.dp),FontWeight.Medium,lines=3)
            report.steps.forEachIndexed { index,step ->
                Rule()
                ReportRow(step) {
                    if (step.status==ScanStatus.BLOCKED) s.goto(Page.Setup)
                    else detail(listOf(0,1,4,2,0,3)[index])
                }
            }
            Rule()
            Txt("진행률은 6개 항목의 점검 비율입니다. 기기 전체 파일을 뜻하지 않습니다. 색인 밖 파일과 중복 내용 비교는 제외합니다.",
                13,p.muted,Modifier.padding(top=10.dp),lines=5)
        }
    },{ m ->
        Column(m,verticalArrangement=Arrangement.spacedBy(14.dp)) {
            DeviceProfileCard(s)
            ScheduleEditor(s,report)
            Choice("초기 설정 · 권한",Modifier.fillMaxWidth(),icon=Page.Setup.icon) { s.goto(Page.Setup) }
        }
    })
}

@Composable internal fun DeveloperDiagnostics(s:BoardState) {
    val report by s.model.scans.report.collectAsStateWithLifecycle()
    ScrollBody {
        RuntimeDiagnostics(s,report)
        UnpluggedDiagnostics(s)
        PairRow({ m ->
            Section("분석 실행 상태",Icons.Rounded.Insights,m) {
                Info("이번 세션","점검 종료 ${report.runs}회")
                Info("실행 방식",report.cause.label)
                Info("진행 상태",report.headline())
                Info("마지막 종료",report.finishedAt?.let { date(it,"MM.dd HH:mm:ss") } ?: "—")
                Info("재분석 주기",scanPeriods.getValue(report.period))
            }
        },{ m ->
            Section("전원·알림 규칙",Icons.AutoMirrored.Rounded.FactCheck,m) {
                Txt("현재 기준값으로 동작을 모의 점검합니다. USB 연결이나 실제 알림 설정은 바뀌지 않습니다.",
                    14,p.muted,lines=4)
                Spacer(Modifier.height(12.dp))
                WatchCheckButton(s.options.rules)
            }
        })
        Choice("설정으로",icon=Page.Prefs.icon) { s.goto(Page.Prefs) }
    }
}
