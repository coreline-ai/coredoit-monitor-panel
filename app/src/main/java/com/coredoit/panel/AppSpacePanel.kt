package com.coredoit.panel

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

@Composable
internal fun AppSpacePanel() {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var revision by remember { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableStateOf(AppSpaceOrder.Total) }
    val view by produceState<AppSpaceView>(AppSpaceView.Pending,owner,revision) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                value = withContext(Dispatchers.IO) { queryAppSpace(context,refresh=revision>0) }
                awaitCancellation()
            } finally {
                // Recheck permissions on resume instead of keeping stale usage details.
                value = AppSpaceView.Pending
            }
        }
    }
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.Apps,"앱별 저장공간") {
            (view as? AppSpaceView.Result)?.let {
                Txt(date(it.at,"HH:mm:ss"),13,p.muted)
            }
            Key(Icons.Rounded.Refresh,"앱 용량 다시 확인",enabled=view!=AppSpaceView.Pending) { revision++ }
        }
        when (val result = view) {
            AppSpaceView.Pending -> {
                Txt("Android에서 앱 용량을 확인하고 있습니다.",14,p.muted,lines=2)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=12.dp),color=p.accent)
            }
            AppSpaceView.NoAccess -> Txt(
                "앱별 용량을 보려면 Android 설정에서 Coredoit Panel의 ‘사용 정보 접근’을 허용하세요. 이 설정은 선택 사항입니다.",
                14,p.muted,lines=5)
            AppSpaceView.Failed -> Txt(
                "앱별 용량을 읽지 못했습니다. 잠금 해제 후 새로고침해 주세요. 기기에 따라 통계가 제한됩니다.",
                14,p.muted,lines=4)
            is AppSpaceView.Result -> AppSpaceTable(result,order){ order=it }
        }
    }
}

private const val PAGE_ROWS = 8

// The denominator is only visible metadata, never all device files.
@Composable
internal fun CoverageLine(label:String,known:Int,excluded:Int,limited:Boolean) {
    val seen=known.toLong()+excluded
    val accent=if(limited || excluded>0) tint(orange) else tint(mint)
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Txt(label,13,p.muted,Modifier.weight(1f),lines=2)
        Txt(if(seen==0L) "집계 항목 없음" else "$known / $seen",14,accent)
        if(seen>0 && !LocalCompact.current) {
            Box(Modifier.weight(.4f).height(7.dp).clip(CircleShape).background(p.secondary)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(known.toFloat()/seen).background(accent))
            }
        }
    }
}

@Composable
internal fun AppSettingsKey(packageName:String,label:String) {
    val ctx=LocalContext.current
    Key(Icons.AutoMirrored.Rounded.OpenInNew,"$label 앱 정보 열기") {
        ctx.openAction(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package",packageName,null)))
    }
}

@Composable
private fun AppSpaceTable(result: AppSpaceView.Result,order: AppSpaceOrder,sortBy: (AppSpaceOrder) -> Unit) {
    var page by rememberSaveable(order) { mutableIntStateOf(0) }
    val ordered = remember(result,order) { orderAppSpace(result.rows,order,result.at) }
    val pageCount = (ordered.size + PAGE_ROWS - 1) / PAGE_ROWS
    val current = page.coerceIn(0,(pageCount-1).coerceAtLeast(0))
    val start = current * PAGE_ROWS
    val range = ordered.subList(start,minOf(start+PAGE_ROWS,ordered.size))
    val scope = when(order) {
        AppSpaceOrder.Heavy -> "캐시가 100 MB 이상인 일반 앱입니다. 캐시는 다시 생길 수 있습니다."
        AppSpaceOrder.Idle -> "마지막 사용 기록이 30일 이상 지난 일반 앱입니다. 기록이 없으면 제외합니다."
        AppSpaceOrder.Recent -> "최근 180일의 Android 사용 통계 기준입니다. 기록이 없으면 미상으로 표시합니다."
        else -> "사용자 데이터에서 캐시를 분리했습니다. 같은 UID를 쓰는 앱은 하나로 합쳤습니다."
    }
    val subtotal = remember(ordered,order) {
        ordered.sumOf { if (order==AppSpaceOrder.Cache || order==AppSpaceOrder.Heavy) it.bytes.cache
            else if (order==AppSpaceOrder.Data) it.bytes.userData else it.bytes.total }
    }
    val metric = when (order) {
        AppSpaceOrder.Cache,AppSpaceOrder.Heavy -> "캐시"
        AppSpaceOrder.Data -> "사용자 데이터"
        else -> "전체"
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=6.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        AppSpaceOrder.entries.forEach { sort ->
            Choice(sort.title,on=sort==order) { sortBy(sort) }
        }
    }
    Txt(scope,13,p.muted,Modifier.padding(vertical=5.dp),lines=4)
    CoverageLine("Android에 표시된 앱 그룹 중 용량 확인",result.rows.size,result.skipped,result.skipped>0)
    Txt("오른쪽 화살표로 Android 앱 정보를 엽니다. 공유 UID는 앱별 용량을 분리할 수 없어 바로가기가 없습니다.",
        13,p.muted,lines=3)
    if (ordered.isEmpty()) {
        Txt(if (!result.historyAvailable && order==AppSpaceOrder.Idle) "확인 가능한 앱 사용 기록이 없습니다."
            else "해당 조건의 앱이 없습니다.",15,p.ink,Modifier.padding(vertical=12.dp),lines=2)
    } else {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Txt("${ordered.size}개 그룹  ·  $metric ${storageSize(subtotal)}",15,p.accent,
                Modifier.weight(1f),FontWeight.SemiBold,lines=2)
            if (pageCount>1) {
                Key(Icons.Rounded.ChevronLeft,"이전 앱 목록",enabled=current>0){page=current-1}
                Txt("${current+1} / $pageCount",13,p.ink)
                Key(Icons.Rounded.ChevronRight,"다음 앱 목록",enabled=current+1<pageCount){page=current+1}
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth.value >= 820 * LocalDensity.current.fontScale
            Column {
                if (wide) AppSpaceColumns(null,order)
                Rule()
                range.forEach { line ->
                    if (wide) AppSpaceColumns(line,order) else AppSpaceCompact(line)
                    Rule()
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    val skipped = if (result.skipped>0) " · 조회 불가 ${result.skipped}개 그룹 제외" else ""
    Txt("Android 기본 저장소 · 이 기기에서 확인 가능한 앱 기준$skipped",13,p.muted,lines=3)
    Txt("전체 용량은 확보 가능한 공간이 아닙니다. 공유 저장소와 겹칠 수 있습니다. 정리 후보에서는 시스템·공유 UID를 제외합니다.",
        13,p.muted,Modifier.padding(top=4.dp),lines=4)
}

private fun AppSpaceOwner.caption(): String = when {
    shared -> "공유 UID · ${packages.size}개 앱"
    system -> "시스템 · " + packages.first().id
    else -> packages.first().id
}

private fun AppSpaceOwner.recentLabel() = lastUsed?.let { date(it,"yy.MM.dd HH:mm") } ?: "미상"

@Composable
private fun AppSpaceColumns(line: AppSpaceRow?,order: AppSpaceOrder) {
    val size = line?.bytes
    val cache = order==AppSpaceOrder.Cache || order==AppSpaceOrder.Heavy
    val recent = order==AppSpaceOrder.Recent || order==AppSpaceOrder.Idle
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp).semantics(mergeDescendants=true){},
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(2.1f)) {
            Txt(line?.owner?.name ?: "앱 이름",14,if (line==null)p.muted else p.ink,weight=FontWeight.SemiBold)
            line?.let { Txt(it.owner.caption(),12,p.muted) }
        }
        Txt(size?.total?.let(::storageSize) ?: "전체",14,if (order==AppSpaceOrder.Total)p.accent else p.ink,
            Modifier.weight(1f),FontWeight.SemiBold)
        Txt(size?.code?.let(::storageSize) ?: "앱 본체",14,p.muted,Modifier.weight(1f))
        Txt(size?.userData?.let(::storageSize) ?: "사용자 데이터",14,
            if (order==AppSpaceOrder.Data)p.accent else p.ink,Modifier.weight(1.15f))
        Txt(size?.cache?.let(::storageSize) ?: "캐시",14,if (cache)p.accent else p.ink,Modifier.weight(1f))
        Txt(line?.owner?.recentLabel() ?: "마지막 사용",13,if (recent)p.accent else p.muted,Modifier.weight(1.25f))
        val pkg=line?.owner?.packages?.singleOrNull()
        if(pkg!=null) AppSettingsKey(pkg.id,pkg.label)
        else Txt(if(line==null)"앱 정보" else "공유",12,p.muted,Modifier.width(48.dp))
    }
}

@Composable
private fun AppSpaceCompact(line: AppSpaceRow) {
    Column(Modifier.fillMaxWidth().padding(vertical=10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Txt(line.owner.name,15,p.ink,Modifier.weight(1f),FontWeight.SemiBold,lines=2)
            Txt(storageSize(line.bytes.total),15,p.accent,weight=FontWeight.Bold)
            line.owner.packages.singleOrNull()?.let { AppSettingsKey(it.id,it.label) }
        }
        Txt(line.owner.caption(),12,p.muted)
        val amounts = line.bytes
        Txt("앱 본체 ${storageSize(amounts.code)}   ·   데이터 ${storageSize(amounts.userData)}   ·   캐시 ${storageSize(amounts.cache)}",
            13,p.ink,Modifier.padding(vertical=4.dp),lines=3)
        Txt("마지막 사용  " + line.owner.recentLabel(),13,p.muted)
    }
}
