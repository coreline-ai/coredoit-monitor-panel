package com.coredoit.panel

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*

private enum class SpaceTab(val label:String) {
    Large("대용량"), Age("수정일 기준"), Folders("폴더별"), Review("정리 후보"), Matches("중복 검사")
}

private val publicFolders=setOf("DCIM","Movies","Pictures","Download","Podcasts","Music",
    "Recordings","Documents","Audiobooks","Alarms","Ringtones","Notifications","Android")

private fun folderTitle(name:String, reveal:Boolean, number:Int?=null):String = when {
    name.isEmpty() -> "최상위"
    reveal || name in publicFolders -> name
    number!=null -> "개인 폴더 $number"
    else -> "개인 폴더"
}

@Composable private fun SpaceActions(body:@Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically,content=body)
}

@Composable internal fun FileSpacePanel() {
    val ctx=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var tree by remember { mutableStateOf<Uri?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf(SpaceTab.Large) }
    var reveal by remember { mutableStateOf(false) }
    val folderPicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK) result.data?.data?.let {
            tree=it
            revision++
        }
    }
    val report by produceState<SpaceRead?>(null,owner,tree,revision) {
        value=null
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                value=cachedSpace(ctx.applicationContext,tree,refresh=revision>0)
                awaitCancellation()
            } finally {
                // Never continue a content comparison or leave names visible in the background.
                value=null
                reveal=false
            }
        }
    }
    val index=report?.index
    val grants=remember(report,tree) { ctx.mediaAccess() }
    Section("파일 분석  ·  읽기 전용",Icons.Rounded.Folder) {
        SpaceActions {
            Choice("기본 저장소",on=tree==null) { tree=null }
            Choice(if(tree==null) "폴더 지정" else "폴더 변경",on=tree!=null) {
                try {
                    folderPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch(_:Exception) { ctx.toast("폴더 선택기를 열 수 없습니다.") }
            }
            Key(Icons.Rounded.Refresh,"파일 목록 새로고침"){ revision++ }
            Choice(if(reveal) "이름 숨기기" else "이름 표시",on=reveal) { reveal=!reveal }
        }
        Spacer(Modifier.height(8.dp))
        Txt(if(tree==null) "기본 저장소에서 Android가 허용한 색인 파일만 집계합니다. 누락된 문서나 설치 파일은 로컬 폴더를 지정하세요."
            else "선택한 폴더와 하위 폴더만 집계합니다. 기본 저장소 결과에 더하지 않으며 접근 권한을 저장하지 않습니다.",
            13,p.muted,lines=4)
        if(index==null) {
            Txt(report?.note ?: "파일 목록 확인 중…",14,p.accent,Modifier.padding(top=10.dp),lines=3)
        } else {
            Info(if(tree==null) "색인 파일" else "선택한 폴더",
                "${index.count}개   ·   ${storageSize(index.bytes)}",color=p.accent)
            val mediaLimited=tree==null && (!grants.fullVisual || !grants.audio)
            CoverageLine("조회한 항목 중 크기 확인",index.count,index.ignored,index.partial || mediaLimited)
            val scope=buildList {
                if(mediaLimited)add("미디어 일부 허용")
                if(index.ignored>0)add("크기 미상 ${index.ignored}개 제외")
                if(index.memoryLimited)add("메타데이터 한도 도달")
                else if(index.partial)add("접근 제한 또는 조회 한도 도달")
            }
            if(scope.isNotEmpty()) Txt(scope.joinToString("  ·  ")+" · 일부만 집계했습니다.",
                13,tint(orange),lines=4)
            Txt("기기 전체 비율이 아닙니다. 한 번에 최대 30초 · 5만 항목 · 메타데이터 추정 12 MiB"+
                if(tree!=null)" · 1,200폴더" else "",13,p.muted,Modifier.padding(bottom=8.dp),lines=3)
            Rule()
            Spacer(Modifier.height(10.dp))
            SpaceActions {
                SpaceTab.entries.forEach { section ->
                    Choice(section.label,on=tab==section) { tab=section }
                }
            }
            Spacer(Modifier.height(10.dp))
            key(index,tab) {
                when(tab) {
                    SpaceTab.Large -> LargeFiles(index,reveal)
                    SpaceTab.Age -> OlderFiles(index,reveal)
                    SpaceTab.Folders -> {
                        val folders by produceState<List<SpaceFolder>?>(null,index) {
                            value=withContext(Dispatchers.Default) { index.folders }
                        }
                        folders?.let { SpaceFolders(it,reveal) } ?: Txt("폴더별 집계 중…",14,p.muted)
                    }
                    SpaceTab.Review -> SpaceEntries(index.review,reveal,"설치·압축·임시 파일",true)
                    SpaceTab.Matches -> {
                        val plan by produceState<MatchPlan?>(null,index) {
                            value=withContext(Dispatchers.Default) { index.plan }
                        }
                        plan?.let { DuplicatePanel(it,reveal) } ?: Txt("크기별 후보 확인 중…",14,p.muted)
                    }
                }
            }
        }
    }
}

// Keep the composition bounded even for a folder with tens of thousands of files.
@Composable private fun SpacePage(count:Int, row:@Composable (Int)->Unit) {
    if(count==0) {
        Txt("이 범위에 해당 항목이 없습니다.",14,p.muted,Modifier.padding(top=10.dp))
        return
    }
    val size=6
    var start by remember(count) { mutableIntStateOf(0) }
    val end=minOf(start+size,count)
    for(i in start until end) {
        Rule()
        row(i)
    }
    if(count>size) {
        Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Txt("${start+1}–$end / $count",13,p.muted,Modifier.weight(1f))
            if(start>0) Choice("이전") { start-=size }
            if(end<count) Choice("다음") { start+=size }
        }
    }
}

@Composable private fun SpaceLine(title:String, detail:String, bytes:Long) {
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Txt(title,15,p.ink,weight=FontWeight.Medium,lines=2)
            Txt(detail,13,p.muted,lines=3)
        }
        Txt(storageSize(bytes),16,p.accent,weight=FontWeight.SemiBold)
    }
}

@Composable private fun LargeFiles(index:FileIndex,reveal:Boolean) {
    var threshold by remember { mutableStateOf(FileThreshold.Medium) }
    SpaceActions {
        FileThreshold.entries.forEach { item ->
            Choice(item.label+" 이상",on=threshold==item){threshold=item}
        }
    }
    val entries=remember(index,threshold){ index.atLeast(threshold) }
    Spacer(Modifier.height(8.dp))
    key(threshold) { SpaceEntries(entries,reveal,threshold.label+" 이상") }
}

@Composable private fun OlderFiles(index:FileIndex,reveal:Boolean) {
    var days by remember { mutableIntStateOf(90) }
    val now=remember(index) { System.currentTimeMillis() }
    SpaceActions {
        listOf(30,90,180,365).forEach { span ->
            Choice("${span}일 이상",on=days==span) { days=span }
        }
    }
    val unknown=remember(index) { index.unknownDates(now) }
    Txt("수정일이 오래된 파일입니다. 실제 사용·열람 여부는 알 수 없습니다. 날짜 미상 ${unknown}개 제외.",
        13,p.muted,Modifier.padding(vertical=8.dp),lines=4)
    val entries=remember(index,days){ index.unchanged(days,now) }
    key(days) { SpaceEntries(entries,reveal,"${days}일 이상 변경 없음") }
}

private fun SpaceEntry.stamp()=modifiedAt?.let { date(it,"yyyy.MM.dd") } ?: "미상"

@Composable private fun SpaceEntries(entries:List<SpaceEntry>, reveal:Boolean, kind:String,review:Boolean=false) {
    val size=remember(entries){ storageSize(entries.sumOf { it.bytes }) }
    Txt("$kind   ·   ${entries.size}개   ·   $size",15,p.ink,weight=FontWeight.SemiBold,lines=2)
    Txt(if(review) "확장자를 기준으로 검토할 파일입니다. 확보 가능 용량이 아니며 대용량 목록과 겹칠 수 있습니다."
        else "큰 파일부터 표시합니다. 이름은 기본적으로 숨겨져 있습니다.",13,p.muted,Modifier.padding(vertical=7.dp),lines=3)
    SpacePage(entries.size) { i ->
        val item=entries[i]
        val folder=folderTitle(if(reveal) item.folder else item.topFolder,reveal)
        val name=if(reveal && item.name.isNotBlank()) item.name else "파일 ${i+1}"
        val title=if(review) "${item.review?.label}  ·  $name" else name
        val detail="$folder  ·  수정 ${item.stamp()}" + if(review)"  ·  ${item.review?.note}" else ""
        SpaceLine(title,detail,item.bytes)
    }
}

@Composable private fun SpaceFolders(folders:List<SpaceFolder>,reveal:Boolean) {
    Txt("바로 아래 폴더별로 하위 파일까지 한 번씩 합산합니다.",13,p.muted,Modifier.padding(bottom=8.dp),lines=3)
    SpacePage(folders.size) { i ->
        val item=folders[i]
        SpaceLine(folderTitle(item.name,reveal,i+1),"${item.count}개",item.bytes)
    }
}

@Composable private fun DuplicatePanel(plan:MatchPlan, reveal:Boolean) {
    val ctx=LocalContext.current.applicationContext
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf(0 to 0L) }
    var result by remember { mutableStateOf<MatchResult?>(null) }
    var message by remember { mutableStateOf("") }
    val count=plan.entries.size
    DisposableEffect(owner) {
        val stop=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE) job?.cancel()
        }
        owner.lifecycle.addObserver(stop)
        onDispose {
            owner.lifecycle.removeObserver(stop)
            job?.cancel()
        }
    }
    Txt("크기가 같은 후보 ${plan.candidates}개  ·  비교 대상 ${count}개",15,p.ink,weight=FontWeight.SemiBold,lines=2)
    Txt("‘비교 시작’을 누를 때만 파일 내용을 기기에서 읽고 SHA-256으로 비교합니다. 저장·전송·삭제하지 않습니다. 화면을 벗어나면 취소됩니다.",
        13,p.muted,Modifier.padding(vertical=7.dp),lines=5)
    val limited=count<plan.candidates
    Txt("한 번에 최대 1 GB · 1,500개 · 90초" + if(limited) "  /  ${plan.candidates-count}개 제외 · 작은 폴더를 선택해 보세요." else "",
        13,if(limited)tint(orange) else p.muted,lines=3)
    if(count==0) return
    Spacer(Modifier.height(10.dp))
    if(job!=null) {
        val (done,bytes)=progress
        LinearProgressIndicator(progress={ (bytes.toDouble()/plan.bytes).toFloat() },
            modifier=Modifier.fillMaxWidth(),color=p.accent)
        SpaceActions {
            Choice("검사 취소") { job?.cancel() }
            Txt("$done / $count  ·  ${storageSize(bytes)}",13,p.muted)
        }
    } else {
        Choice("비교 시작  ·  ${storageSize(plan.bytes)}",on=true) {
            if(job!=null || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@Choice
            message=""
            progress=0 to 0L
            result=null
            job=scope.launch {
                try {
                    result=withTimeoutOrNull(90_000L) {
                        withContext(Dispatchers.IO) {
                            var last=0L
                            matchFiles(plan,{ item -> ctx.contentResolver.openInputStream(item.uri.toUri()) }) { i,bytes ->
                                val now=SystemClock.elapsedRealtime()
                                if(now-last>=160L) {
                                    progress=i to bytes
                                    last=now
                                }
                            }
                        }
                    }
                    if(result==null) message="시간 제한에 도달했습니다. 작은 폴더에서 다시 시도하세요."
                } catch(e:CancellationException) {
                    message="검사를 취소했습니다."
                    throw e
                } catch(_:Exception) {
                    message="비교할 수 없습니다. 파일 접근 상태를 확인하세요."
                } finally { job=null }
            }
        }
    }
    if(message.isNotBlank()) Txt(message,13,p.muted,Modifier.padding(top=8.dp),lines=3)
    result?.let { done ->
        val checked=count-done.failed
        Txt("비교 완료 ${checked}개  ·  읽기 실패 ${done.failed}개",14,p.muted,Modifier.padding(top=8.dp),lines=2)
        if(checked<2) {
            Txt("비교 가능한 파일이 부족합니다.",14,tint(orange))
            return@let
        }
        Txt("동일 내용 ${done.groups.size}그룹  ·  중복분 ${storageSize(done.redundant)}",15,p.ink,
            Modifier.padding(vertical=8.dp),weight=FontWeight.Medium,lines=2)
        if(done.groups.isNotEmpty()) Txt("중복분은 각 그룹에서 한 파일을 뺀 크기입니다. 수정일만으로 원본을 확정할 수 없으며 필요한 복사본일 수 있습니다.",
            13,p.muted,Modifier.padding(bottom=8.dp),lines=4)
        val now=remember(done){ System.currentTimeMillis() }
        var selected by remember(done) { mutableIntStateOf(-1) }
        SpacePage(done.groups.size) { i ->
            val group=done.groups[i]
            val hint=remember(group){ group.earliestCandidate(now) }
            val oldest=if(hint==null)"수정일 동률 또는 미상 · 원본 후보 보류"
                else "원본 후보: ${group.members.indexOf(hint)+1}번 · 수정일이 가장 이른 항목"
            val title="그룹 ${i+1}  ·  ${group.members.size}개 × ${storageSize(group.members.first().bytes)}"
            SpaceLine(title,oldest,group.extraBytes)
            val open=selected==i
            Choice(if(open)"상세 접기" else "파일별 비교",on=open) { selected=if(open)-1 else i }
            if(open) key(i) {
                SpacePage(group.members.size) { j ->
                    val file=group.members[j]
                    val name=if(reveal)file.name else "파일"
                    val folder=folderTitle(if(reveal)file.folder else file.topFolder,reveal)
                    val mark=if(file==hint)"  ·  원본 후보" else ""
                    SpaceLine("${j+1}번  $name$mark","$folder  ·  수정 ${file.stamp()}",file.bytes)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
