package com.coredoit.panel

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*

@Composable fun DeviceInsights(s: BoardState, storageFirst:Boolean=false) {
    var tab by rememberSaveable { mutableIntStateOf(if(storageFirst) 0 else -1) }
    val tabs=listOf("전체 분석","저장공간","앱별 용량","파일 분석","정리 제안","앱 사용 시간","용량 변화")
    val icons=listOf(Icons.Rounded.Insights,Icons.Rounded.Storage,Icons.Rounded.Apps,Icons.Rounded.Folder,
        Icons.Rounded.Checklist,Icons.Rounded.Schedule,Icons.Rounded.Timeline)
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { i,label -> Choice(label,on=tab==i-1,icon=icons[i]) { tab=i-1 } }
        }
        key(tab) {
            ScrollBody {
                when(tab) {
                    -1 -> FullAnalysis(s) { tab=it }
                    1 -> AppSpacePanel()
                    2 -> FileSpacePanel()
                    3 -> SpaceReview()
                    4 -> AppUsagePanel(Modifier.fillMaxWidth())
                    5 -> StorageTrends(s)
                    else -> PairRow({ m -> SpaceOverview(s.data,m) { tab=it } },{ m -> StoragePanel(s,m) })
                }
            }
        }
    }
}

internal data class PartitionResult(val at:Long,val slice:SpaceSlice?,val message:String="")

internal fun partition(ctx:Context):PartitionResult {
    val now=System.currentTimeMillis()
    return try {
        val manager=ctx.getSystemService(StorageStatsManager::class.java)
        val stat=manager.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
        val fs=StatFs(ctx.filesDir.absolutePath)
        val slice=partitionSpace(fs.totalBytes,fs.availableBytes,fs.freeBytes,stat.totalBytes,stat.appBytes)
        PartitionResult(now,slice,"저장소 통계가 아직 일치하지 않아 세부 구성을 표시하지 않습니다.")
    } catch (_:SecurityException) {
        PartitionResult(now,null,"세부 구성을 보려면 사용 정보 접근이 필요합니다. 앱 사용 시간 탭에서 확인하세요.")
    } catch (_:Exception) {
        PartitionResult(now,null,"이 기기에서 공유 저장소 세부 통계를 읽지 못했습니다.")
    }
}

private data class Legend(val label:String,val bytes:Long,val color:Color)

@Composable private fun VolumeMap(items:List<Legend>,capacity:Long) {
    var selected by remember(items.size) { mutableIntStateOf(items.indices.maxBy { items[it].bytes }) }
    val chosen=items[selected]
    val share=decimal(chosen.bytes.toDouble()/capacity*100)
    Txt("저장공간 트리맵  ·  ${chosen.label}  $share%",14,p.ink,weight=FontWeight.SemiBold,lines=2)
    Spacer(Modifier.height(8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(12.dp))) {
        val cells=remember(items,maxWidth,maxHeight) {
            volumeMap(items.map { it.bytes },maxWidth.value.toDouble()/maxHeight.value)
        }
        cells.forEach { cell ->
            val item=items[cell.index]
            val active=cell.index==selected
            val w=maxWidth*cell.width.toFloat()
            val h=maxHeight*cell.height.toFloat()
            val label=storageSize(item.bytes)
            val shape=RoundedCornerShape(9.dp)
            Box(Modifier.offset(x=maxWidth*cell.x.toFloat(),y=maxHeight*cell.y.toFloat())
                .size(w,h).padding(1.dp).clip(shape).background(item.color.copy(alpha=if(active).27f else .12f))
                .border(if(active)2.dp else 1.dp,item.color.copy(alpha=if(active)1f else .46f),shape)
                .semantics { contentDescription=item.label+" · "+label }
                .clickable { selected=cell.index },contentAlignment=Alignment.Center) {
                if(w>=68.dp && h>=30.dp) {
                    Column(Modifier.padding(horizontal=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        if(w>=108.dp && h>=64.dp) Txt(item.label,13,p.ink)
                        Txt(label,if(w>=105.dp)17 else 12,item.color,weight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    Txt("면적은 용량에 비례합니다. 작은 영역은 아래 목록에서 선택하세요.",13,p.muted,
        Modifier.padding(vertical=7.dp),lines=3)
    items.forEachIndexed { id,item ->
        Row(Modifier.fillMaxWidth().heightIn(min=35.dp).clip(RoundedCornerShape(8.dp))
            .background(if(id==selected)item.color.copy(alpha=.09f) else Color.Transparent)
            .clickable { selected=id }.padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(item.color,CircleShape))
            Spacer(Modifier.width(10.dp))
            Txt(item.label,14,p.ink,Modifier.weight(1f),lines=2)
            Txt(storageSize(item.bytes),15,p.ink,weight=FontWeight.SemiBold)
        }
    }
}

@Composable private fun SpaceOverview(d:Reading,modifier:Modifier,navigate:(Int)->Unit){
    val owner=LocalLifecycleOwner.current
    val app=LocalContext.current.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    val result by produceState<PartitionResult?>(null,owner,revision){
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            value=null
            value=withContext(Dispatchers.IO){ cachedPartition(app,refresh=revision>0) }
        }
    }
    val part=result?.slice
    val capacity=part?.total ?: d.storage
    val available=part?.free ?: d.free
    val usage=percent(capacity-available,capacity)
    Plate(modifier) {
        Title(Icons.Rounded.Storage,"저장공간 구성") {
            result?.let { Txt(date(it.at,"HH:mm:ss"),13,p.muted) }
            Key(Icons.Rounded.Refresh,"저장소 통계 새로고침",enabled=result!=null){ revision++ }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Txt("사용 중",13,p.muted)
                Txt(if(capacity>0) storageSize(capacity-available) else "—",30,p.ink,weight=FontWeight.Bold)
            }
            Column(horizontalAlignment=Alignment.End){
                Txt("전체  "+storageSize(capacity),13,p.muted)
                Txt(usage?.let { "$it%" } ?: "—",25,
                    if((usage ?: 0)>=90)tint(orange) else p.accent,weight=FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        if(part!=null) {
            val items=listOf(
                Legend("내부 앱·기타 사용분",part.privateAndOther,tint(blue)),
                Legend("공유 영역의 앱 파일",part.sharedApps,tint(purple)),
                Legend("공유 영역의 일반 파일",part.sharedFiles,tint(orange)),
                Legend("시스템 예약 여유분",part.reserved,p.muted),
                Legend("사용 가능",part.free,tint(mint)))
            VolumeMap(items,capacity)
            Txt("기본 데이터 영역 기준입니다. 앱별 용량에는 공유 영역의 앱 파일이 포함될 수 있어 따로 더하지 않습니다.",13,p.muted,Modifier.padding(top=8.dp),lines=4)
        } else if(result==null) {
            LinearProgressIndicator(Modifier.fillMaxWidth(),color=p.accent)
        } else {
            if(capacity>0 && available in 0..capacity) {
                VolumeMap(listOf(Legend("사용 중",capacity-available,tint(blue)),
                    Legend("사용 가능",available,tint(mint))),capacity)
            }
            Txt(result?.message.orEmpty(),14,p.muted,lines=4)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Choice("큰 앱 확인",icon=Icons.Rounded.Apps){navigate(1)}
            Choice("정리 제안 보기",on=true,icon=Icons.Rounded.Checklist){navigate(3)}
            Choice("용량 변화",icon=Icons.Rounded.Timeline){navigate(5)}
        }
    }
}

private data class Review(val lines:List<ReviewLine>,val note:String)

@Composable private fun SpaceReview(){
    val owner=LocalLifecycleOwner.current
    val app=LocalContext.current.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    val scan by produceState<Review?>(null,owner,revision){
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            value=null
            try {
                value=withContext(Dispatchers.IO){
                    val apps=async { queryAppSpace(app,refresh=revision>0) }
                    val files=cachedSpace(app,null,refresh=revision>0)
                    val rows=apps.await() as? AppSpaceView.Result
                    val notes=buildList {
                        if(rows==null)add("앱별 통계 없음")
                        else if(rows.skipped>0)add("앱 그룹 ${rows.skipped}개 제외")
                        if(files.index==null)add(files.note)
                        else if(files.index.partial || files.index.ignored>0)add("일부 파일만 집계")
                        else if(!app.mediaAccess().let { it.fullVisual && it.audio })add("일부 미디어만 허용")
                    }
                    Review(spaceSuggestions(rows?.rows.orEmpty(),files.index),notes.joinToString(" · "))
                }
                awaitCancellation()
            } finally { value=null }
        }
    }
    Plate(Modifier.fillMaxWidth()){
        Title(Icons.Rounded.Checklist,"정리 제안 · 용량순") {
            Txt("읽기 전용",13,p.accent)
            Key(Icons.Rounded.Refresh,"정리 제안 다시 확인",enabled=scan!=null){revision++}
        }
        Txt("점유량을 비교하는 목록입니다. 확보 가능한 용량이 아니며 앱과 파일은 겹칠 수 있습니다. 여기서는 아무것도 삭제하지 않습니다.",14,p.muted,Modifier.padding(vertical=10.dp),lines=4)
        val report=scan
        if(report==null){
            LinearProgressIndicator(Modifier.fillMaxWidth(),color=p.accent)
            return@Plate
        }
        if(report.note.isNotBlank())Txt(report.note,13,tint(orange),lines=4)
        var grade by remember { mutableStateOf<ReviewGrade?>(null) }
        val items=remember(report,grade){ report.lines.filter { grade==null || it.grade==grade } }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Choice("전체",on=grade==null){grade=null}
            ReviewGrade.entries.forEach { option ->
                Choice(option.title,on=grade==option){grade=option}
            }
        }
        if(items.isEmpty())Txt("확인된 범위에 해당 항목이 없습니다.",14,p.muted)
        var expanded by remember(report,grade){mutableIntStateOf(10)}
        val peak=items.firstOrNull()?.size ?: 1
        items.take(expanded).forEach { line ->
            Rule()
            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                val color=when(line.grade){
                    ReviewGrade.Cache->tint(mint)
                    ReviewGrade.Check->tint(blue)
                    ReviewGrade.Backup->tint(orange)
                    ReviewGrade.Keep->tint(rose)
                }
                Column(Modifier.weight(1f)) {
                    Txt(line.name,16,p.ink,weight=FontWeight.SemiBold,lines=2)
                    Txt(line.grade.title+"  ·  "+line.kind,13,color,lines=2)
                    Txt(line.help,13,p.muted,lines=3)
                }
                if(!LocalCompact.current) Box(Modifier.weight(.5f).height(8.dp).clip(CircleShape).background(p.secondary)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(line.size.toFloat()/peak).background(color))
                }
                Txt(storageSize(line.size),17,color,weight=FontWeight.SemiBold)
                line.packageName?.let { AppSettingsKey(it,line.name) }
            }
        }
        if(items.size>expanded)Choice("제안 더 보기"){expanded+=10}
        Txt("일반 앱의 데이터 1 GB 이상·캐시 100 MB 이상과 접근 가능한 대용량·설치·압축·임시 파일을 기준으로 표시합니다. 시스템 및 공유 UID 앱은 제외합니다.",13,p.muted,Modifier.padding(top=8.dp),lines=4)
    }
}
