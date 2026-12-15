package com.coredoit.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

private val aiClock=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
@Composable internal fun aiColor(id:String)=when(id){
    "claude" -> tint(Color(0xFFFFA580))
    "codex" -> tint(mint)
    else -> tint(blue)
}
internal fun percent(v:Double)=String.format(Locale.US,"%.2f",v).trimEnd('0').trimEnd('.')+"%"

@Composable private fun ServiceCard(modifier:Modifier,row:AiReading,now:Long) {
    val accent=aiColor(row.service)
    Plate(modifier,accent){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.size(36.dp).background(accent.copy(.16f),CircleShape),contentAlignment=Alignment.Center){
                Txt(when(row.service){"codex"->">_";"claude"->"✳";else->"G"},18,accent,weight=FontWeight.Bold)
            }
            Column(Modifier.weight(1f)){
                Txt(aiServices.getValue(row.service),19,p.ink,weight=FontWeight.Bold)
                Txt(if(row.tokens!=null && row.service=="claude")"최근 컨텍스트" else if(row.tokens!=null)"최근 세션" else if(row.limits.isEmpty())"한도 미확인" else "계정 한도",13,p.muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        Rule()
        Spacer(Modifier.height(14.dp))
        if(row.note.isNotBlank()){
            Txt("—",30,p.muted)
            Txt(row.note,15,p.ink,lines=3)
            if(row.service=="claude") Txt("Claude Code 응답 후 갱신됩니다. 플랜에 따라 한도가 제공되지 않습니다.",13,p.muted,lines=3)
        }
        row.tokens?.let {
            Txt(String.format(Locale.US,"%,d",it),30,accent,weight=FontWeight.Bold)
            Txt("사용 토큰",15,p.ink)
            Spacer(Modifier.height(14.dp))
            Txt(if(row.service=="claude")"최근 입력·출력 토큰 합계입니다. 계정 한도 미제공" else "구독 잔여량은 Grok에서 /usage로 확인하세요.",14,p.muted,lines=3)
        }
        row.limits.forEach { w->
            val c=if(w.used>=90)tint(Color(0xFFFF8585)) else if(w.used>=70)p.accent else accent
            Row(verticalAlignment=Alignment.CenterVertically){
                Canvas(Modifier.size(30.dp).padding(3.dp)){
                    val stroke=Stroke(3.dp.toPx(),cap=StrokeCap.Round)
                    drawCircle(c.copy(.16f),style=stroke)
                    if(w.used>0) drawArc(c,-90f,w.used.toFloat()*3.6f,false,style=stroke)
                }
                Spacer(Modifier.width(8.dp))
                Txt(w.label+" 사용",14,p.muted,Modifier.weight(1f))
                Txt(percent(w.used),21,c,weight=FontWeight.Bold)
            }
            LinearProgressIndicator(progress={w.used.toFloat()/100f},color=c,trackColor=c.copy(.12f),
                modifier=Modifier.fillMaxWidth().padding(vertical=8.dp).height(7.dp))
            Txt("잔여 "+percent(100-w.used),14,p.ink)
            if(w.reset>0) Txt(untilReset(w.reset-now)+" 후 초기화",13,p.muted,lines=2)
            Spacer(Modifier.height(10.dp))
        }
        if(row.delayed) Txt("갱신 지연 · 직전 값",14,p.accent)
        if(row.at>0) Txt(aiClock.format(Instant.ofEpochSecond(row.at))+" 기준",13,p.muted)
    }
}
@Composable internal fun AiDashboard(link:MacSession,m:JSONObject) {
    val now=m.optLong("time")/1000
    if(link.stale){Txt("Mac 응답 지연 · 마지막 표본 기준",14,p.accent)}
    val rows=link.readings
    if(rows.isEmpty()){
        Plate(Modifier.fillMaxWidth()){
            Txt("AI 사용량 연결",21,p.ink,weight=FontWeight.Bold)
            Txt("Mac Agent 5.0에서 ‘이번 공유에서 허용’의 AI 사용량을 켜세요. 대화 내용과 인증 정보는 전송하지 않습니다.",16,p.muted,lines=5)
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()){
        if(maxWidth>=840.dp) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            rows.forEach{ServiceCard(Modifier.weight(1f).fillMaxHeight(),it,now)}
        } else Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
            rows.forEach{ServiceCard(Modifier.fillMaxWidth(),it,now)}
        }
    }
    val a=link.settings
    val span=a.number("aiSpan",3600).toLong()
    val lines=link.aiSeries.filterValues{points->points.any{now-it.at in 0..span}}
    if(lines.isNotEmpty()) Plate(Modifier.fillMaxWidth()){
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Txt("사용률 추이",17,p.ink,weight=FontWeight.Bold)
            listOf(3600 to "1시간",86400 to "24시간",604800 to "7일").forEach{(secs,label)->
                Choice(label,on=span==secs.toLong()){a.set("aiSpan",secs)}
            }
        }
        val traces=lines.map{(key,points)->
            val id=key.substringBefore("/")
            val color=if(key.endsWith("/10080")) aiColor(id).copy(alpha=.65f) else aiColor(id)
            val values=points.map{it.at*1000 to it.used}
            Trace(values,color)
        }
        Graph(traces,now*1000,span*1000,Modifier.fillMaxWidth().padding(vertical=10.dp).height(94.dp),gap=360000,limit=100.0)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            lines.keys.forEachIndexed{i,key->
                val minutes=key.substringAfter("/").toInt()
                Txt(aiServices[key.substringBefore("/")].orEmpty()+" "+AiLimit(minutes,0.0,0).label,14,traces[i].c)
            }
        }
        Txt("현재 연결 중 수집한 값만 표시합니다. 연결을 종료하면 기록이 지워집니다.",13,p.muted,lines=3)
    }
    Txt("Mac에서 2분마다 확인합니다. Codex 한도와 ChatGPT 일반 대화 한도는 플랜에 따라 다를 수 있습니다.",14,p.muted,lines=3)
}
