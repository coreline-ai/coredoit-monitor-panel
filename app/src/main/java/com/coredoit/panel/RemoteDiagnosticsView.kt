package com.coredoit.panel

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.util.Locale

// Keep the launcher above the session UI: opening Documents can pause the connection.
@Composable internal fun rememberRemoteExport():(String)->Unit {
    val ctx=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri->
        val payload=pending
        pending=null
        if(uri!=null && payload!=null)scope.launch {
            val ok=withContext(Dispatchers.IO){
                runCatching {
                    requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(payload) }
                }.isSuccess
            }
            ctx.toast(if(ok)"진단 결과를 저장했습니다." else "진단 결과를 저장하지 못했습니다.")
        }
    }
    return { payload->
        if(pending==null){
            pending=payload
            runCatching { launcher.launch("coredoit-diagnostics-${System.currentTimeMillis()}.json") }
                .onFailure { pending=null; ctx.toast("저장 위치를 열 수 없습니다.") }
        }
    }
}

@Composable internal fun RemoteDiagnosticsView(link:MacSession,exportRemoteDiagnostics:(String)->Unit,close:()->Unit){
    val remote=link.remote
    val stats by produceState(remember(remote){remote.diagnostics.snapshot()},remote){
        while(isActive){
            value=remote.diagnostics.snapshot()
            delay(500)
        }
    }
    val running=link.stability.running
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(12.dp).widthIn(max=990.dp)
            .fillMaxWidth().heightIn(max=730.dp).background(p.bg,RoundedCornerShape(24.dp))
            .border(1.dp,p.line,RoundedCornerShape(24.dp)).padding(16.dp)){
            val wide=maxWidth>=740.dp && LocalDensity.current.fontScale<=1.2f
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Glyph(Icons.Rounded.Speed,p.accent,26)
                    Spacer(Modifier.width(10.dp))
                    Txt("연결 진단",20,p.ink,Modifier.weight(1f),FontWeight.Bold)
                    Txt((if(stats.usb)"USB" else "Wi-Fi")+if(link.live)" 연결됨" else " 대기 중",
                        14,if(link.live)tint(mint) else tint(orange))
                    if(link.transport!=MacTransport.WIFI && link.live && !stats.usb && !running && !remote.measuring)
                        TextButton(onClick={close();link.connectUsb()}){
                            Icon(Icons.Rounded.Usb,null)
                            Text("USB로 전환")
                        }
                    if(remote.pointer || remote.keyboard)IconButton(onClick={remote.stop()}){
                        Glyph(Icons.Rounded.StopCircle,tint(rose),24,"원격 입력 중지")
                    }
                    IconButton(onClick=close){Glyph(Icons.Rounded.Close,p.ink,24,"연결 진단 닫기")}
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(12.dp)){
                    StabilityControls(link)
                    if(wide){
                        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            DiagnosticsLatency(stats,remote,link.live,running,Modifier.weight(1.2f))
                            DiagnosticsInputs(stats,remote,Modifier.weight(1f))
                        }
                    }else{
                        DiagnosticsLatency(stats,remote,link.live,running,Modifier.fillMaxWidth())
                        DiagnosticsInputs(stats,remote,Modifier.fillMaxWidth())
                    }
                    Txt("입력 검사 시 임시 문서에서 키와 클릭을 시험한 뒤 다시 열어 수치를 비교하세요. 수락은 Mac이 요청을 처리했다는 뜻이며 문서 반영은 직접 확인하세요.",14,p.muted,lines=8)
                    Txt("JSON에는 USB와 Wi-Fi 통계가 담깁니다. 입력 원문과 좌표는 저장하지 않습니다. 저장 화면으로 이동하면 연결이 끊겨 Mac에서 다시 허용해야 할 수 있습니다.",13,p.muted,lines=8)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.horizontalScroll(rememberScrollState())){
                        Choice("입력 검사",enabled=!running,on=true,icon=Icons.Rounded.Keyboard,click=close)
                        Choice("JSON 저장",icon=Icons.Rounded.FileDownload,enabled=!remote.measuring && !running){
                            exportRemoteDiagnostics(link.stability.json())
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun DiagnosticsLatency(stats:RemoteStats,remote:RemoteStream,live:Boolean,running:Boolean,modifier:Modifier){
    Plate(modifier){
        Title(Icons.Rounded.Timeline,"왕복 시간"){
            val seconds=stats.uptimeMs/1000
            Txt(String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60),14,p.muted,mono=true)
        }
        Spacer(Modifier.height(12.dp))
        val samples=stats.samples
        val color=tint(mint)
        val line=p.line
        val peak=maxOf(1,samples.maxOrNull()?:0)
        Row(verticalAlignment=Alignment.CenterVertically){
            Txt(samples.lastOrNull()?.let{"$it ms"}?:"측정 대기",26,p.ink,Modifier.weight(1f),FontWeight.Bold)
            Txt("최근 응답 ${samples.size}개",13,p.muted)
        }
        Canvas(Modifier.fillMaxWidth().height(98.dp).padding(vertical=10.dp,horizontal=4.dp)){
            repeat(4){
                val y=size.height*it/3
                drawLine(line,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
            }
            if(samples.isEmpty()) return@Canvas
            val points=samples.mapIndexed { index,ms ->
                Offset(size.width*index/maxOf(1,samples.lastIndex),size.height*(1f-ms.toFloat()/peak))
            }
            val path=Path()
            path.moveTo(points.first().x,points.first().y)
            for(point in points.drop(1))path.lineTo(point.x,point.y)
            drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(width=2.dp.toPx(),join=StrokeJoin.Round))
            path.lineTo(points.last().x,size.height)
            path.lineTo(0f,size.height)
            path.close()
            drawPath(path,Brush.verticalGradient(listOf(color.copy(.28f),Color.Transparent)))
            drawCircle(color,4.dp.toPx(),points.last())
        }
        val measures=listOf("평균" to stats.average,"중앙값" to stats.median,"p95" to stats.p95,"최대" to stats.maximum)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            for((name,value) in measures)Column{
                Txt(name,13,p.muted)
                Txt(value?.toString()?:"—",17,p.ink,weight=FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        Txt("단위 ms · 진단 및 실제 입력 응답",13,p.muted,lines=2)
        DiagnosticsLine("Mac 처리 평균",stats.processingUs?.let{"$it μs"}?:"정보 없음")
        DiagnosticsLine("진단 응답 / 전송","${stats.probeReplies} / ${stats.probes}")
        Spacer(Modifier.height(8.dp))
        Button(onClick={remote.measure()},enabled=live && !running && remote.canMeasure,modifier=Modifier.fillMaxWidth()){
            Text(if(remote.measuring)"측정 중  ${remote.progress} / 100" else "왕복 100회 측정")
        }
        val caption=when{
            !live->"연결 상태를 확인하세요."
            remote.measuring->"측정 중에는 원격 입력이 일시 중단됩니다."
            remote.report.isNotBlank()->remote.report
            !remote.canMeasure->remote.reason(false,live)
            else->"Mac에 입력을 보내지 않고 측정합니다."
        }
        Txt(caption,13,p.muted,lines=4)
    }
}

@Composable private fun DiagnosticsLine(name:String,value:String){
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Txt(name,14,p.muted,Modifier.weight(1f),lines=2)
        Txt(value,14,p.ink,weight=FontWeight.Medium)
    }
}

@Composable private fun DiagnosticsInputs(stats:RemoteStats,remote:RemoteStream,modifier:Modifier){
    Plate(modifier){
        Title(Icons.Rounded.Mouse,"입력 응답"){
            val rate=if(stats.sent==0)"—" else String.format(Locale.ROOT,"%.1f%%",stats.accepted*100.0/stats.sent)
            Txt("수락률 $rate",14,p.ink,weight=FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        val permission=when {
            !remote.supported->"Agent 업데이트 필요"
            !remote.trusted->"손쉬운 사용 승인 필요"
            remote.pointer && remote.keyboard->"마우스 · 키보드 허용"
            remote.pointer->"마우스만 허용"
            remote.keyboard->"키보드만 허용"
            else->"Mac에서 입력 승인 필요"
        }
        Txt(permission,14,if(remote.pointer || remote.keyboard)tint(mint) else tint(orange),lines=2)
        DiagnosticsLine("수락 / 전송","${stats.accepted} / ${stats.sent}")
        DiagnosticsLine("거절 / 전송 실패","${stats.rejected} / ${stats.failed}")
        DiagnosticsLine("응답 대기 / 미응답","${stats.pending} / ${stats.unanswered}")
        HorizontalDivider(Modifier.padding(vertical=8.dp),color=p.line)
        DiagnosticsLine("이동 / 클릭","${stats.moves} / ${stats.clicks}")
        DiagnosticsLine("스크롤 / 드래그","${stats.scrolls} / ${stats.drags}")
        DiagnosticsLine("키 / 텍스트","${stats.keys} / ${stats.texts}")
        HorizontalDivider(Modifier.padding(vertical=8.dp),color=p.line)
        DiagnosticsLine("전체 연결 종료 / 재연결","${stats.disconnects} / ${stats.reconnects}")
        Txt("입력 건수는 현재 연결 방식에서 앱 실행 후 누적한 요청 기준입니다.",13,p.muted,lines=4)
    }
}
