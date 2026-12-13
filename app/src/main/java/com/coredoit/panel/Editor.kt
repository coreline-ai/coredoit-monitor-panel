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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import kotlinx.coroutines.*
import org.json.JSONObject
import androidx.compose.runtime.saveable.Saver

@Composable fun Toggle(label:String,active:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=54.dp).clickable { change(!active) },verticalAlignment=Alignment.CenterVertically){
        Txt(label,15,p.ink,modifier=Modifier.weight(1f),lines=2)
        Switch(active,change)
    }
}

@Composable fun Preferences(s:BoardState) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val o=s.options
    val l=o.layout
    var erase by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Layout?>(null) }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri->
        if(uri!=null)scope.launch {
            val ok=withContext(Dispatchers.IO){ runCatching {
                requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(l.export().toString(2)) }
            }.isSuccess }
            ctx.toast(if(ok)"레이아웃을 저장했습니다." else "파일을 저장할 수 없습니다.")
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri->
        if(uri!=null)scope.launch {
            pending=withContext(Dispatchers.IO){ runCatching {
                val text= requireNotNull(ctx.contentResolver.openInputStream(uri)).bufferedReader().use { r->
                    val buf=CharArray(65537)
                    var size=0
                    while(size<buf.size) {val n=r.read(buf,size,buf.size-size); if(n<=0)break; size+=n}
                    require(size in 1..65536)
                    String(buf,0,size)
                }
                Layout.parse(JSONObject(text))
            }.getOrNull() }
            if(pending==null)ctx.toast("불러올 수 없는 레이아웃입니다.")
        }
    }
    if(erase || pending!=null) AlertDialog(onDismissRequest={erase=false;pending=null},
        title={Txt(if(erase)"측정 이력을 지울까요?" else "레이아웃을 교체할까요?",19,p.ink)},
        text={Txt(if(erase)"배터리·상시 전원·저장공간 변화 등 측정 이력은 복원할 수 없습니다. 사용자 파일은 그대로 유지됩니다." else "현재 페이지와 테마가 가져온 레이아웃으로 바뀝니다.",15,p.muted,lines=5)},
        confirmButton={TextButton(onClick={ if(erase)s.model.clearLog() else pending?.let{s.layout(it)};erase=false;pending=null }){Text("확인")}},
        dismissButton={TextButton(onClick={erase=false;pending=null}){Text("취소")}})
    ScrollBody {
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Choice("초기 설정 · 권한",icon=Page.Setup.icon){s.goto(Page.Setup)}
            Choice("개발자 진단",icon=Page.Diagnostics.icon){s.goto(Page.Diagnostics)}
            Choice("자동화 · 배터리 알림",icon=Page.Auto.icon){s.goto(Page.Auto)}
            Choice("런처 설정",icon=Page.Launcher.icon){s.goto(Page.Launcher)}
            Choice("저장공간 · 앱 분석",icon=Page.Insights.icon){s.goto(Page.Insights)}
        }
        Section("테마",Icons.Rounded.Palette){
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                themes.indices.sortedBy { it!=CORE_THEME }.forEach { i->
                    val t=themes[i]
                    Column(Modifier.width(124.dp).clip(RoundedCornerShape(14.dp)).background(t.bg)
                        .border(if(i==l.theme)2.dp else 1.dp,if(i==l.theme)p.accent else p.line,RoundedCornerShape(14.dp))
                        .clickable {s.layout(l.copy(theme=i))}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                            listOf(t.accent,t.ink,t.surface).forEach { Box(Modifier.size(16.dp).background(it,CircleShape)) }
                        }
                        Txt(t.name,14,t.ink,weight=FontWeight.Medium)
                    }
                }
            }
        }
        PairRow({m->
            Section("표시 및 측정",Icons.Rounded.Speed,m){
                Txt("측정 주기",14,p.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(1,2,5,10).forEach { i->Choice(i.toString()+"초",on=o.interval==i){s.change(o.copy(interval=i))} }
                }
                Txt("글자 크기",14,p.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(90,100,110,120).forEach { i->Choice("$i%",on=l.textScale==i){s.layout(l.copy(textScale=i))} }
                }
                Toggle("막대그래프 사용",l.bars){s.layout(l.copy(bars=it))}
                Toggle("앱을 보는 동안 화면 켜 두기",o.keep){s.change(o.copy(keep=it))}
                Toggle("충전 "+o.rules.chargeLimit+"% · 온도 "+o.rules.warm+"°C 안내 배너",o.alerts){s.change(o.copy(alerts=it))}
                Txt("기본 측정은 앱이 보일 때만 동작합니다. 지속 측정과 플로팅은 별도로 시작합니다.",13,p.muted,lines=4)
            }
        },{m->
            Section("화면 구성 및 저장",Icons.Rounded.DashboardCustomize,m){
                val lock=(ctx as MainActivity).screenLock
                Toggle("상단 두 번 탭으로 화면 잠금",lock.active,lock::setEnabled)
                Txt("제목이나 시계를 두 번 탭하면 화면이 꺼지고 잠깁니다. 해제 시 PIN·패턴·비밀번호가 필요할 수 있습니다. 이 스위치를 끄면 기기 관리자 권한도 해제됩니다.",13,p.muted,lines=5)
                Spacer(Modifier.height(12.dp))
                Rule()
                Toggle("편집 잠금",o.locked){s.change(o.copy(locked=it))}
                if(!o.locked)Choice("대시보드 편집",icon=Icons.Rounded.Edit){s.edit()}
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Choice("내보내기",icon=Icons.Rounded.FileDownload){exporter.launch("Coredoit-Panel.json")}
                    if(!o.locked)Choice("가져오기",icon=Icons.Rounded.FileUpload){importer.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
                }
                Spacer(Modifier.height(14.dp))
                Rule()
                Toggle("기기 내 측정 이력 저장",o.history){s.change(o.copy(history=it))}
                Txt("일반 기록은 24시간, 저장공간·배터리 일별 통계는 최대 90일, 앱별 데이터 크기는 30일간 이 기기에서만 보관합니다. 내보내기는 디자인과 배치만 포함합니다.",14,p.muted,lines=6)
                Spacer(Modifier.height(10.dp))
                Choice("기록 삭제",icon=Icons.Rounded.DeleteOutline){erase=true}
                Spacer(Modifier.height(14.dp))
                Txt(ctx.getString(R.string.app_name)+"  ·  "+ctx.getString(R.string.brand_site),14,p.accent,weight=FontWeight.SemiBold,lines=2)
                Txt("속도 검사 시에만 인터넷 사용",13,p.muted)
            }
        })
        OverlayControls()
    }
}

private val layoutSaver=Saver<Layout,String>(save={it.export().toString()},restore={Layout.parse(JSONObject(it))})
@Composable fun EditScreen(s:BoardState,initial:Int,close:(Int)->Unit){
    var draft by rememberSaveable(stateSaver=layoutSaver){mutableStateOf(s.options.layout)}
    var idx by rememberSaveable { mutableIntStateOf(initial) }
    val board=draft.boards[idx]
    fun update(b:Board){ draft=draft.copy(boards=draft.boards.mapIndexed { i,v-> if(i==idx)b else v }) }
    fun move(from:Int,to:Int){
        if(from !in board.tiles.indices || to !in board.tiles.indices || from==to)return
        update(board.copy(tiles=board.tiles.toMutableList().apply { add(to,removeAt(from)) }))
    }
    val compact=LocalCompact.current
    Column(Modifier.fillMaxSize().padding(if(compact)10.dp else 24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Txt("대시보드 편집",if(compact)17 else 24,p.ink,Modifier.weight(1f),FontWeight.Bold)
            Choice("취소"){close(initial)}
            Choice("저장",on=true,icon=Icons.Rounded.Check){s.layout(draft);close(idx)}
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            draft.boards.forEachIndexed { n,b->Choice(b.title,on=n==idx){ idx=n } }
            Choice(if(board.free)"자동 정렬로" else "자유 배치",on=board.free,icon=Icons.Rounded.DashboardCustomize){
                update(if(board.free)board.flowLayout() else board.withPositions())
            }
            if(draft.boards.size<6)Choice("페이지 추가",icon=Icons.Rounded.Add){
                val n=draft.boards.size+1
                draft=draft.copy(boards=draft.boards+Board("페이지 $n",listOf(Slot(Tile.Time),Slot(Tile.Heat))))
                idx=n-1
            }
        }
        if(board.free) key(idx) { FreeEditor(board,Modifier.weight(1f),::update) }
        else key(idx,draft.boards.size){
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    var title by remember { mutableStateOf(board.title) }
                    OutlinedTextField(title,{v->title=v.take(18); if(title.isNotBlank())update(board.copy(title=title.trim()))},Modifier.weight(1f),
                        singleLine=true,label={Text("페이지 이름")},shape=RoundedCornerShape(14.dp))
                    Key(Icons.Rounded.RestartAlt,"위젯 기본값 복원"){update(Board(board.title))}
                    Key(Icons.Rounded.DeleteOutline,"페이지 삭제",draft.boards.size>1){
                        val new=draft.boards.filterIndexed { i,_->i!=idx }
                        draft=draft.copy(boards=new)
                        idx=idx.coerceAtMost(new.lastIndex)
                    }
                }
                Txt("왼쪽 손잡이를 길게 눌러 끌거나 화살표로 이동하세요. 너비는 12칸 기준입니다.",14,p.muted,lines=3)
                val latestMove by rememberUpdatedState<(Int,Int)->Unit>({from,to->move(from,to)})
                board.tiles.forEachIndexed { i,slot->
                    key(slot.type){
                        var y by remember {mutableFloatStateOf(0f)}
                        val gap=with(LocalDensity.current){82.dp.toPx()}
                        Row(Modifier.fillMaxWidth().height(72.dp).zIndex(if(y==0f)0f else 1f).graphicsLayer { translationY=y }
                            .background(if(y==0f)p.surface else lerp(p.surface,p.accent,.22f),RoundedCornerShape(16.dp)),
                            verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.width(45.dp).fillMaxHeight().pointerInput(i,board.tiles.size){
                                detectDragGesturesAfterLongPress(onDragEnd={
                                    latestMove(i,(i+(y/gap).roundToInt()).coerceIn(board.tiles.indices)); y=0f
                                },onDragCancel={ y=0f }){ change,delta->change.consume();y+=delta.y }
                            },contentAlignment=Alignment.Center){Glyph(Icons.Rounded.DragIndicator)}
                            Txt(slot.type.title,if(compact)13 else 16,p.ink,Modifier.weight(1f),FontWeight.Medium,lines=2)
                            Row(Modifier.widthIn(max=if(compact)180.dp else 330.dp).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                                fun replace(new:Slot){update(board.copy(tiles=board.tiles.mapIndexed { j,old->if(i==j)new else old }))}
                                val color=tint(tones.getOrNull(slot.color-1) ?: slot.type.defaultColor())
                                Key(Icons.Rounded.Palette,"위젯 색상 변경",c=color){replace(slot.copy(color=(slot.color+1)%6))}
                                Choice(slot.width.toString()+"칸"){
                                    val widths=listOf(4,5,6,7,8,12)
                                    replace(slot.copy(width=widths.firstOrNull {it>slot.width} ?: 4))
                                }
                                Key(Icons.Rounded.ArrowUpward,"위로",i>0){move(i,i-1)}
                                Key(Icons.Rounded.ArrowDownward,"아래로",i<board.tiles.lastIndex){move(i,i+1)}
                                Key(Icons.Rounded.RemoveCircleOutline,"위젯 제거",board.tiles.size>1,c=tint(rose)){update(board.copy(tiles=board.tiles-slot))}
                            }
                        }
                    }
                }
                val available=Tile.entries.filter { t->board.tiles.none {it.type==t} }
                if(available.isNotEmpty()){
                    Txt("위젯 추가",16,p.ink,weight=FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        available.forEach { t->Choice(t.title,icon=t.glyph()){update(board.copy(tiles=board.tiles+Slot(t)))} }
                    }
                }
            }
        }
    }
}
