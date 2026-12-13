package com.coredoit.panel

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Use observations from this foreground session, never the model name or a
 * vendor allowlist. Keep a gap in a known load series instead of splicing a
 * frequency reading into it. A readable idle counter alone isn't a sample. */
internal enum class ProbeState { Waiting, Load, Clock, Gap, Limited }

internal fun Reading.probe(cpu: Boolean): ProbeState {
    val load = if (cpu) perf.cpuLoad else perf.gpuLoad
    val clock = if (cpu) perf.cpuMHz else perf.gpuMHz
    val hasLoad = if (cpu) perf.cpuLoadSupported else perf.gpuLoadSupported
    return when {
        uptime == 0L || (cpu && perf.cpuBaseline) -> ProbeState.Waiting
        load != null -> ProbeState.Load
        hasLoad -> ProbeState.Gap
        clock != null -> ProbeState.Clock
        else -> ProbeState.Limited
    }
}

internal fun Reading.signalSummary(cpu: Boolean): String {
    val clock = if (cpu) perf.cpuMHz else perf.gpuMHz
    return when (probe(cpu)) {
        ProbeState.Waiting -> "표본 수집 중"
        ProbeState.Load -> if (cpu) "약 ${perf.cpuLoad}% · ${perf.measured.size}/${perf.cores.size}코어"
            else "사용률 ${perf.gpuLoad}%"
        ProbeState.Clock -> (if (cpu) "최고 클럭만" else "클럭만") + " $clock MHz"
        ProbeState.Gap -> if (clock == null) "표본 누락" else "사용률 누락 · $clock MHz"
        ProbeState.Limited -> "측정값 접근 제한"
    }
}

internal fun Reading.thermalSummary(zones: List<Pair<String, Double>>?): String {
    val values = buildList {
        temp?.let { add("배터리 ${decimal(it)}°C") }
        chipTemp(zones.orEmpty(), true)?.let { add("CPU ${decimal(it)}°C") }
        chipTemp(zones.orEmpty(), false)?.let { add("GPU ${decimal(it)}°C") }
    }
    return when {
        uptime == 0L || zones == null -> "센서 확인 중"
        values.isNotEmpty() -> values.joinToString(" · ")
        zones.isNotEmpty() -> "기타 온도 센서 ${zones.size}개"
        else -> "온도 센서 접근 제한"
    }
}

@Composable
internal fun DeviceProfileCard(s: BoardState) {
    val d = s.data
    val sensors = s.model.sensors
    val zones = LocalZones.current ?: readZones()
    val collecting = zones == null || d.probe(true) == ProbeState.Waiting
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.TabletAndroid, "기기 자동 진단") {
            Txt(if (collecting) "확인 중" else "실시간", 13, p.accent)
        }
        Spacer(Modifier.height(8.dp))
        Txt("$deviceModel  ·  Android ${Build.VERSION.RELEASE}  ·  ${sensors.soc}", 15, p.ink, lines = 2)
        val capacity = buildList {
            if (d.total > 0) add("RAM ${ramGB(d.total)} GB")
            if (d.storage > 0) add("저장공간 ${bytesGB(d.storage)} GB")
        }
        if (capacity.isNotEmpty()) Txt(capacity.joinToString("  ·  "), 14, p.muted, lines = 2)
        Spacer(Modifier.height(10.dp))
        Rule()
        Info("CPU", d.signalSummary(true))
        Info("GPU", d.signalSummary(false) + " · " + sensors.graphics.replace(" (TM)", "").replace("(TM)", ""))
        Info("센서 온도", d.thermalSummary(zones))
        if (d.uptime > 0L && d.thermal != "정보 없음" && d.thermal != "—") {
            Info("발열 상태", d.thermal)
        }
    }
}
