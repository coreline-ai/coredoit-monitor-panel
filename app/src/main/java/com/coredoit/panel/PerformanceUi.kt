package com.coredoit.panel

import android.content.*
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PerformanceTile(s: BoardState, modifier: Modifier, tile: Tile, c: Color, link: Boolean) {
    val cpu = tile == Tile.Cpu
    val current = s.data.perf
    var frequency by rememberSaveable { mutableStateOf(false) }
    val percent = if (cpu) current.idleSupported else current.gpuLoadSupported && !frequency
    val unit = if (percent) "%" else "MHz"
    fun value(perf: Performance) = when {
        cpu && percent -> perf.cpuLoad
        cpu -> perf.cpuMHz
        percent -> perf.gpuLoad
        else -> perf.gpuMHz
    }
    val title = when {
        cpu && percent -> "CPU 사용률"
        cpu -> "CPU 최고 클럭"
        percent -> "GPU 사용률"
        else -> "GPU 클럭"
    }
    val model = if (cpu) current.cores.size.toString()+"코어" else
        s.model.sensors.graphics.replace(" (TM)", "").replace("(TM)", "")
    val now = s.data.uptime
    val v = value(current)
    var span by rememberSaveable { mutableIntStateOf(1) }
    val window = MINUTE * span
    val readings = observations(s.live.series, now, window)
    val series = readings.map { it.uptime to value(it.perf)?.toDouble() }
    val stats = performanceStats(readings.map { value(it.perf) })
    val peak = stats?.max

    Plate(modifier,c,if(link) ({ s.goto(Page.Device) }) else null) {
        Title(tile.glyph(),title,c,link) {
            if (link) Txt(if (cpu && percent) "추정" else model,13,p.muted,modifier=Modifier.widthIn(max=112.dp))
            else {
                if (!cpu && current.gpuLoadSupported && current.gpuMHz != null) {
                    Choice(if (frequency) "%" else "MHz") { frequency=!frequency }
                }
                listOf(1,5).forEach { n -> Choice(n.toString()+"분",on=span==n){span=n} }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Txt(v?.toString() ?: "—",34,c,Modifier.alignByBaseline(),FontWeight.Bold)
            if (v!=null) Txt(unit,18,c,Modifier.alignByBaseline(),FontWeight.Medium)
            Spacer(Modifier.width(3.dp))
            val hint = when {
                cpu && percent && v == null -> "표본 수집 중"
                v == null -> "측정 불가"
                cpu && percent -> current.measured.size.toString()+" / "+current.cores.size+"코어 평균"
                frequency && !cpu && current.gpuLoadSupported -> current.gpuLoad?.let { "사용률 $it%" } ?: model
                !percent -> "사용률 미지원"
                else -> current.gpuMHz?.let { "$it MHz" } ?: model
            }
            val heat=chipTemp(LocalZones.current.orEmpty(),cpu)
            Txt(hint,13,p.muted,modifier=Modifier.weight(1f).alignByBaseline())
            if(heat!=null && (!link || LocalConfiguration.current.screenWidthDp>1050))
                Txt(temp(heat),14,c,Modifier.alignByBaseline(),FontWeight.Medium)
        }
        if (peak != null) {
            Graph(listOf(Trace(series,c)),now,window,
                Modifier.weight(1f).fillMaxWidth().padding(vertical=7.dp),
                gap=s.sampleInterval*1500L+500,limit=if(percent)100.0 else null)
        } else Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Txt(span.toString()+"분 전",12,p.muted)
            if (stats != null) {
                val summary = when {
                    link -> "최고 "+stats.max+if (percent) "%" else " MHz"
                    cpu -> "평균 "+stats.average+unit+"   최고 "+stats.max+unit
                    else -> "최저 "+stats.min+"   최고 "+stats.max+unit
                }
                Txt(summary,12,p.muted)
            }
            Txt("지금",12,p.muted)
        }
        if (!link) {
            Spacer(Modifier.height(8.dp))
            val detail = when {
                cpu && percent -> "코어별 유휴 시간으로 추정합니다. 측정할 수 없는 코어는 제외합니다."
                cpu -> "코어별 클럭 중 가장 높은 값입니다. 사용률이 아닙니다."
                percent -> "$model · 드라이버가 제공한 GPU 사용률입니다."
                v == null -> "$model · 이 기기는 앱에 GPU 측정값을 제공하지 않습니다."
                else -> "$model · 현재 동작 주파수이며 GPU 사용률이 아닙니다."
            }
            Txt(detail,13,p.muted,lines=3)
        }
    }
}

@Composable
fun PerformanceSection(s: BoardState) {
    val height = (266 * max(1f,LocalDensity.current.fontScale)).dp
    PairRow({ m -> PerformanceTile(s,m.height(height),Tile.Cpu,tint(orange),false) },
        { m -> PerformanceTile(s,m.height(height),Tile.Gpu,tint(rose),false) })
    val data = s.data
    val cores = data.perf.cores
    var span by rememberSaveable { mutableIntStateOf(1) }
    val recent = observations(s.live.series, data.uptime, span * MINUTE)
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.Memory,"코어별 상태",tint(orange)) {
            if (!LocalCompact.current) Txt("표본 평균 · 최고    ",13,p.muted)
            listOf(1,5).forEach { n -> Choice(n.toString()+"분",on=span==n) { span=n } }
        }
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fit = (maxWidth.value / (125 * max(1f,LocalDensity.current.fontScale))).toInt()
            val across = when { fit>=8 -> 8; fit>=4 -> 4; fit>=2 -> 2; else -> 1 }
            Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                cores.withIndex().chunked(across).forEach { group ->
                    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        group.forEach { (index,core) ->
                            Column(Modifier.weight(1f).background(p.secondary,RoundedCornerShape(13.dp)).padding(12.dp)) {
                                Txt("CPU $index",13,p.muted,weight=FontWeight.Medium)
                                Spacer(Modifier.height(4.dp))
                                Txt(when {
                                    core.parked -> "대기"
                                    core.active != null -> core.active.toString()+"%"
                                    else -> "—"
                                },21,if(core.parked)p.muted else tint(orange),weight=FontWeight.SemiBold)
                                Txt(core.mhz?.let { "$it MHz" } ?: "—",14,p.ink)
                                val load = data.perf.idleSupported
                                val points = recent.map { sample ->
                                    val cpu = sample.perf.cores.getOrNull(index)
                                    sample.uptime to if(load) cpu?.active else cpu?.mhz
                                }
                                val stats = performanceStats(points.map { it.second })
                                if (stats != null) {
                                    Graph(listOf(Trace(points.map { it.first to it.second?.toDouble() },tint(orange))),
                                        data.uptime,span*MINUTE,Modifier.fillMaxWidth().height(52.dp).padding(vertical=6.dp),
                                        gap=s.sampleInterval*1500L+500,limit=if(load)100.0 else null)
                                    val unit=if(load)"%" else " MHz"
                                    Txt("평균 "+stats.average+unit,12,p.muted)
                                    Txt("최고 "+stats.max+unit,12,p.muted)
                                } else Txt("표본 대기",12,p.muted,modifier=Modifier.padding(top=10.dp))
                            }
                        }
                        repeat(across-group.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Txt(s.sampleInterval.toString()+"초 간격",14,p.muted)
            Txt("가동 시간  "+duration(data.uptime),14,p.muted,modifier=Modifier.weight(1f))
            if (!LocalCompact.current) Txt("마지막 측정  "+date(data.time,"HH:mm:ss"),14,p.muted)
        }
    }
    ThermalSection(data)
}
