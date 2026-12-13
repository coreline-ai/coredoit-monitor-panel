package com.coredoit.panel

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal val LocalZones=compositionLocalOf<List<Pair<String,Double>>?> { null }

@Composable internal fun readZones(): List<Pair<String,Double>>? {
    val owner = LocalLifecycleOwner.current
    val zones by produceState<List<Pair<String,Double>>?>(null, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var reader:ThermalReader?=null
            var misses=0
            while (isActive) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val source=reader ?: ThermalReader().also { reader=it }
                        source.sample()
                    } catch(_:SecurityException) { emptyList() }
                }
                misses=if(value.isNullOrEmpty()) misses+1 else 0
                if(misses>=3) reader=null
                delay(if(misses>=3) 30_000L else 5_000L)
            }
        }
    }
    return zones
}

@Composable
internal fun ThermalSection(data: Reading) {
    val zones=LocalZones.current
    var all by rememberSaveable { mutableStateOf(false) }
    val rows = zones.orEmpty()
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.Thermostat, "온도 센서", tint(rose)) {
            Txt("발열 상태  "+data.thermal,13,p.muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(18.dp)) {
            Txt("배터리  "+temp(data.temp),15,p.ink)
            if(!LocalCompact.current) {
                chipTemp(rows,true)?.let { Txt("CPU 센서 최고  "+temp(it),15,tint(orange)) }
                chipTemp(rows,false)?.let { Txt("GPU 센서 최고  "+temp(it),15,tint(rose)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            zones == null -> Txt("센서를 확인하고 있습니다.",13,p.muted)
            rows.isEmpty() -> Txt("앱에서 읽을 수 있는 추가 온도 센서가 없습니다.",13,p.muted,lines=2)
            else -> {
                Rule()
                val displayed = if (all) rows else rows.take(6)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val across = if (maxWidth >= 680.dp) 2 else 1
                    Column {
                        displayed.chunked(across).forEach { group ->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(30.dp)) {
                                for ((name,c) in group) {
                                    Row(Modifier.weight(1f).heightIn(min=36.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Txt(name,14,p.muted,modifier=Modifier.weight(1f).alignByBaseline(),lines=2)
                                        Txt(temp(c),15,p.ink,modifier=Modifier.alignByBaseline())
                                    }
                                }
                                if (group.size < across) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Txt("기기가 공개한 센서 이름과 번호입니다. 5초마다 갱신하며 단위를 확인하기 어려운 값은 제외합니다.",13,p.muted,lines=3)
                if (rows.size > 6) {
                    Spacer(Modifier.height(6.dp))
                    Choice(if (all) "접기" else "센서 "+rows.size+"개 모두 보기") { all=!all }
                }
            }
        }
    }
}
