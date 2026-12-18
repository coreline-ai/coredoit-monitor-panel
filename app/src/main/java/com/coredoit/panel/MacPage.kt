package com.coredoit.panel

import android.net.nsd.NsdManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable internal fun MacPage(s:BoardState) {
    val link=LocalMac.current
    val sample=link.sample
    var tab by rememberSaveable { mutableIntStateOf(if(link.openMusic) 2 else if(link.padFocus) 1 else if(link.aiFocus) 4 else 0) }
    LaunchedEffect(Unit){ if(link.openMusic){tab=2;link.padFocus=false;link.aiFocus=false};link.openMusic=false }
    LaunchedEffect(link.aiNotice){
        if(link.aiNotice.isNotEmpty() && link.settings.flag("aiAuto") && tab==0){
            tab=4
            link.aiFocus=true
        }
    }
    val status=when {
        link.stale -> "수신 지연 · 제어 중지"
        link.live -> if(link.host=="127.0.0.1") "USB 연결" else "로컬 네트워크"
        else -> link.message
    }
    val scroll=rememberScrollState()
    LaunchedEffect(tab,sample==null){scroll.scrollTo(0)}
    Column(Modifier.fillMaxSize().verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Glyph(if(!link.live)Icons.Rounded.Computer else if(link.host=="127.0.0.1") Icons.Rounded.Usb else Icons.Rounded.Wifi,if(link.live)tint(mint) else p.accent,32)
            Column(Modifier.weight(1f)){
                Txt(sample?.optString("chip","Mac") ?: "Mac Companion",22,p.ink,weight=FontWeight.Bold)
                Txt(listOfNotNull(status,link.latency?.let{"$it ms"},sample?.optString("os"),sample?.optString("model"),
                    sample?.let{if(link.seconds==0)"방금 수신" else link.seconds.toString()+"초 전"}).joinToString("  ·  "),
                    14,if(link.live)tint(mint) else p.muted,lines=2)
            }
            if(!link.active && sample==null)Choice("입력 미리보기"){link.remoteOpen=true}
            if(link.active) Choice(if(sample==null)"연결 취소" else "연결 해제"){link.detach();tab=0}
        }
        if(sample==null) {
            MacConnect(link)
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf("대시보드","컨트롤 패드","음악","설정","AI 사용량").forEachIndexed { i,label->
                    Choice(label,on=tab==i){tab=i;link.padFocus=i==1;link.aiFocus=i==4}
                }
                Choice("원격 입력",icon=Icons.Rounded.Mouse){link.remoteOpen=true}
                Choice("전체 화면",icon=Icons.Rounded.Fullscreen){link.padFocus=tab==1;link.aiFocus=tab==4;link.focus=true}
            }
            when(tab) {
                0->MacMetrics(sample,link,s.data){tab=2}
                1->MacControls(link,sample,false)
                2->MacNowPlaying(link,sample,s)
                4->AiDashboard(link,sample)
                else->MacOptions(link)
            }
        }
    }
}

@Composable private fun TransportOptions(link:MacSession) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        MacTransport.values().forEach { mode ->
            Choice(mode.label,on=link.transport==mode){link.selectTransport(mode)}
        }
    }
    if(link.transport==MacTransport.AUTO){
        Txt("Mac에서 로컬 네트워크 공유와 USB 자동 복구를 켜면 케이블 분리 시 Wi-Fi로 전환하고 다시 꽂으면 USB로 돌아옵니다.",14,p.muted,lines=5)
        link.settings.Toggle("routeNotice","연결 전환 알림",true)
    }
}

@Composable private fun MacConnect(link:MacSession){
    val ctx=LocalContext.current
    var manual by remember{mutableStateOf(false)}
    var searching by remember {mutableStateOf(false)}
    val hosts=remember{mutableStateListOf<String>()}
    val scan=rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()){ image->
        val invitation=image?.let(::readMacQR)
        if(invitation!=null) link.connect(invitation)
        else link.message="QR을 가까이에서 다시 찍거나 직접 연결하세요"
    }
    LaunchedEffect(link.active) {if(link.active) searching=false}
    if(searching && !link.active) {
        DisposableEffect(Unit) {
            val search=MacDiscovery(ctx.getSystemService(NsdManager::class.java)!!){ ip->
                if (ip.isEmpty()) {
                    searching=false
                    link.message="검색 권한과 Wi-Fi 연결을 확인하세요"
                } else if(ip !in hosts) hosts.add(ip)
            }
            val multicast=runCatching {
                val wifi=ctx.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                wifi?.createMulticastLock("coredoit-mac-search")?.apply {acquire()}
            }.getOrNull()
            search.start()
            onDispose{
                search.stop()
                if(multicast?.isHeld==true) multicast.release()
            }
        }
        LaunchedEffect(Unit){
            delay(12000)
            searching=false
            if(hosts.isEmpty()) link.message="검색 결과 없음 · Mac 주소를 직접 입력하세요"
        }
    }
    PairRow({ m->
        Section(if(link.active)"연결 확인" else "Mac 연결",Icons.Rounded.Link,m){
            if(link.paired && link.lastIssue.isNotBlank()){
                Txt(link.lastIssue,15,p.accent,lines=4)
                Txt("Mac에서 공유 중인지 확인하세요. 자동 전환은 Agent가 실행 중일 때 동작합니다.",14,p.muted,lines=4)
            }
            if(link.paired)TransportOptions(link)
            if(link.active){
                if(link.code.isNotEmpty()) {
                    Txt(link.code.chunked(4).joinToString("  "),29,p.accent,mono=true)
                    Txt("양쪽 코드가 모두 일치할 때만 승인하세요. 다르면 연결을 해제하세요.",15,p.ink,lines=3)
                    if(!link.approved) Button(onClick={link.confirm()}){Text("코드가 일치합니다")}
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(link.paired && link.transport==MacTransport.WIFI){
                        Txt("등록된 Mac의 로컬 네트워크 공유를 확인하세요.",15,p.muted,lines=3)
                    }else if(link.paired && link.host==USB_HOST){
                        Txt("USB 케이블과 Mac의 공유 상태를 확인하세요.",15,p.muted,lines=2)
                        TextButton(onClick={link.connectUsb()}){Text("지금 다시 시도")}
                    }else if(link.paired){
                        Button(onClick={link.connectUsb()}){Text("USB로 전환")}
                    }
                }
            } else {
                if(!link.paired || link.transport!=MacTransport.WIFI)Button(onClick={searching=false;hosts.clear();manual=false;link.connectUsb()},
                    modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)){
                    Icon(Icons.Rounded.Usb,null)
                    Text(" USB 연결")
                }
                if(!link.paired || link.transport!=MacTransport.USB){
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Choice(if(searching)"검색 중…" else "Wi-Fi 검색",on=searching){
                            hosts.clear();searching=!searching
                        }
                        Choice("직접 입력",on=manual){manual=!manual}
                        Choice("QR 촬영"){
                            runCatching{scan.launch(null)}.onFailure{link.message="카메라 앱을 사용할 수 없습니다"}
                        }
                    }
                    hosts.forEach{ip->Choice("Mac · "+ip,on=link.host==ip){
                        link.host=ip;searching=false;link.connect()
                    }}
                    if(manual)OutlinedTextField(link.host,{link.host=it.trim().take(15)},Modifier.fillMaxWidth(),
                        label={Text("Mac 주소 · 로컬 IPv4")},singleLine=true)
                    Spacer(Modifier.height(12.dp))
                    if(manual || link.host!=USB_HOST || link.transport==MacTransport.WIFI)Button(onClick={searching=false;link.connect()},enabled=macAddress(link.host),
                        modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){Text(if(manual)"입력한 주소로 연결" else "Wi-Fi 다시 연결")}
                }
                if(link.paired) {
                    var remove by remember {mutableStateOf(false)}
                    TextButton(onClick={remove=true}){Text("이 태블릿의 등록 정보 삭제")}
                    if(remove) AlertDialog(onDismissRequest={remove=false},
                        title={Text("Mac 등록을 해제할까요?")},
                        text={Text("다시 연결하려면 Mac에서도 등록 해제 후 새 초대가 필요합니다.")},
                        confirmButton={TextButton(onClick={link.forget();remove=false}){Text("등록 해제")}},
                        dismissButton={TextButton(onClick={remove=false}){Text("취소")}})
                }
            }
        }
    },{ m->
        Section(if(link.paired)"등록된 Mac에 연결" else "처음 연결하기",Icons.Rounded.VerifiedUser,m){
            val steps=if(link.paired)listOf("Mac에서 공유를 시작하세요. USB 자동 복구에서 처음 한 번만 태블릿을 선택하세요.",
                "태블릿에서 연결 방식을 선택하세요. Wi-Fi를 쓰려면 Mac과 같은 네트워크에 연결하세요.",
                "새 초대는 필요 없습니다. 마우스와 키보드는 연결 후 Mac에서 다시 허용하세요.")
            else listOf("Mac Agent에서 공유 시작 → 태블릿 초대를 누르세요.",
                "USB는 Mac의 기기 찾기에서 태블릿을 고른 뒤 USB 연결을 누르세요. Wi-Fi는 QR 촬영을 이용하세요.",
                "양쪽 코드가 일치하면 승인하세요. 조작 권한은 Mac에서 따로 켭니다.")
            steps.forEachIndexed{i,line->
                Row(Modifier.padding(vertical=6.dp)){
                    Txt("0"+(i+1),15,p.accent,Modifier.width(40.dp),FontWeight.Bold)
                    Txt(line,15,p.ink,lines=5)
                }
            }
        }
    })
    if(link.paired) MacOptions(link)
}

internal fun JSONObject.stat(key:String,suffix:String="")=if(has(key) && !isNull(key)) optString(key)+suffix else "—"
internal fun MacSession.summary():String? {
    val m=sample ?: return null
    if(!live) return null
    val parts=buildList {
        if(settings.flag("aiOverlay")){
            aiReadings(m.optJSONObject("ai"),m.optLong("time")/1000).forEach{row->
                row.limits.maxByOrNull{it.used}?.let{add(aiServices[row.service]+" "+it.label+" "+percent(it.used))}
            }
        }
        if(settings.flag("showCPU",true)) add("CPU "+m.stat("cpu","%"))
        if(settings.flag("showRAM",true)) add("RAM "+m.stat("ram","%"))
        if(settings.flag("showNet")) add("↓ "+speed(m.optLong("down",-1)))
    }
    return if(parts.isEmpty()) null else "Mac  ·  "+parts.joinToString("  ")
}

@Composable internal fun MacOptions(link:MacSession){
    Section("연결 진단",Icons.Rounded.VerifiedUser) {
        if(link.sample!=null)TransportOptions(link)
        val usb=link.host=="127.0.0.1"
        Txt((if(usb)"USB" else "로컬 네트워크")+"   ·   "+link.host+"   ·   "+link.message,15,p.ink,lines=3)
        if(link.live){
            val latency=link.latency?.let{"왕복 $it ms"} ?: if(link.adaptive)"지연 측정 중" else "기본 수신 모드"
            Txt(latency+"   ·   "+(if(link.adaptive)link.interval else 1)+"초 간격",14,p.muted)
            val allowed=link.sample?.optJSONArray("actions")?.length() ?: 0
            Txt(if(allowed==0)"읽기 전용 · 제어가 필요하면 Mac에서 해당 기능을 허용하세요." else "사용 가능한 조작 "+allowed+"개",14,p.muted,lines=3)
        }
        if(link.lastIssue.isNotBlank()) Txt("최근 오류   "+link.lastIssue,14,p.accent,lines=3)
        if(!link.live) Txt(if(usb)"Mac에서 USB 준비됨 표시와 태블릿의 USB 디버깅 승인을 확인하세요." else "같은 네트워크에서 Mac 공유와 로컬 네트워크 권한을 확인하세요.",14,p.muted,lines=3)
    }
    CardEditor(link.settings)
    Section("AI 사용량",Icons.Rounded.Tune){
        val a=link.settings
        a.Toggle("aiAlerts","한도 70% · 90% · 100% 도달 및 초기화 알림")
        if(a.flag("aiAlerts")) a.Toggle("aiAuto","알림이 오면 Mac 대시보드에서 AI 탭 열기")
        a.Toggle("aiOverlay","시계·갤러리의 Mac 요약에 사용률 추가")
        Txt("시계와 갤러리에는 아래 Mac 상태 표시도 함께 켜세요.",13,p.muted,lines=2)
    }
    Section("전체 화면",Icons.Rounded.Fullscreen) {
        val a=link.settings
        a.Toggle("photo","사진 배경 사용")
        if(a.flag("photo")){
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                samplePhotos.values.forEachIndexed{i,photo-> Choice(photo.name,on=a.number("scene",2)==i){a.set("scene",i)}}
            }
            Txt("흐림  "+a.number("blur",12),14,p.ink)
            Slider(a.number("blur",12).toFloat(),{a.set("blur",it.toInt())},valueRange=0f..36f)
            Txt("배경 농도  "+a.number("opacity",50)+"%",14,p.ink)
            Slider(a.number("opacity",50).toFloat(),{a.set("opacity",it.toInt())},valueRange=10f..85f)
        }
    }
    Section("Mac 자동화",Icons.Rounded.AutoAwesome) {
        val a=link.settings
        listOf("eco" to "절전 · 2분 유휴 시 3초, 야간 5초 간격 요청 및 전체 화면 어둡게",
            "reconnect" to "앱을 열 때 등록된 Mac에 다시 연결",
            "auto" to "연결 시 Mac 모드로 전환","restore" to "연결 해제 10초 후 이전 화면으로 복귀",
            "sleep" to "Mac 잠자기 시 야간 시계로 전환하고 깨면 복귀",
            "musicView" to "Mac 음악 재생 시 갤러리로 전환","idle" to "Mac 화면에서 5분 동안 입력이 없으면 액자로 전환",
            "alerts" to "CPU·메모리 압력·외장 디스크 경고",
            "overlay" to "탁상시계와 갤러리 정보 영역에 Mac 상태 표시").forEach{(key,label)->
            a.Toggle(key,label)
        }
        if(a.flag("overlay")){
            a.Toggle("showCPU","CPU 표시",true)
            a.Toggle("showRAM","메모리 표시",true)
            a.Toggle("showNet","수신 속도 표시")
        }
        Txt("화면 복귀·잠자기·액자 전환은 자동으로 Mac 모드에 들어온 경우에 적용됩니다.",13,p.muted,lines=3)
    }
}

@Composable private fun MacNowPlaying(link:MacSession,m:JSONObject,s:BoardState) {
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(p.surface)){
        link.art?.let{Image(it.asImageBitmap(),null,Modifier.matchParentSize().blur(32.dp),contentScale=ContentScale.Crop,alpha=.32f)}
        Row(Modifier.padding(22.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)){
            link.art?.let {Image(it.asImageBitmap(),"Mac 앨범 표지",Modifier.fillMaxWidth(.32f).aspectRatio(1f).clip(MaterialTheme.shapes.large))}
            Column(Modifier.weight(1f)){
                Txt("MAC  /  MUSIC",14,p.accent)
                Txt(m.optString("title","재생 정보 없음"),24,p.ink,weight=FontWeight.Bold,lines=3)
                if(m.has("artist")) Txt(m.optString("artist"),17,p.ink)
                val length=m.optInt("duration")
                if(length>0){
                    val pos=m.optInt("position").coerceIn(0,length)
                    LinearProgressIndicator(progress={pos.toFloat()/length},modifier=Modifier.fillMaxWidth().padding(vertical=12.dp))
                    fun stamp(v:Int)=(v/60).toString()+":"+(v%60).toString().padStart(2,'0')
                    Txt(stamp(pos)+"   /   "+stamp(length),14,p.ink)
                }
                Choice("태블릿 플레이어 열기"){s.goto(Page.Music)}
            }
        }
    }
    MacControls(link,m,true)
}

private data class Action(val id:String,val label:String,val group:String)

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun MacControls(link:MacSession,m:JSONObject,musicOnly:Boolean){
    val raw=m.optJSONArray("actions")
    val options=link.settings
    val profile=if(musicOnly) "" else options.get("pad","")
    val order=options.list(profile+"order")
    val hidden=if(musicOnly) emptyList() else options.list(profile+"hidden")
    val actions=buildList {
        if(raw!=null) for(i in 0 until minOf(64,raw.length())){
            val item=raw.optJSONObject(i) ?: continue
            val group=item.optString("group")
            if(!musicOnly || group in listOf("Music","오디오"))
                add(Action(item.optString("id"),item.optString("label"),group))
        }
    }.sortedBy {order.indexOf(it.id).takeIf {n->n>=0} ?: Int.MAX_VALUE}
    var confirm by remember{mutableStateOf<Action?>(null)}
    var edit by remember{mutableStateOf(false)}
    val hints=if(musicOnly) null else m.optJSONArray("controlHints")
    @Composable fun Conditions(){
        if(hints!=null && hints.length()>0) Plate(Modifier.fillMaxWidth()){
            Txt("사용 조건",16,p.ink)
            repeat(minOf(10,hints.length())) { Txt("• "+hints.optString(it).take(120),14,p.muted,lines=3) }
        }
    }
    if(actions.isEmpty()){
        if(hints!=null && hints.length()>0){Conditions();return}
        Txt("읽기 전용입니다. Mac에서 필요한 기능을 허용하고 대상 앱을 실행하세요.",16,p.muted,lines=3)
        return
    }
    if(!musicOnly) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        listOf("" to "기본","desk" to "작업","stage" to "발표").forEach{(id,name)->
            Choice(name,on=profile==id){options.set("pad",id);edit=false}
        }
        Choice("배치 편집",on=edit){edit=!edit}
        Choice("큰 버튼",on=options.flag(profile+"big")){options.set(profile+"big",!options.flag(profile+"big"))}
        Choice("그룹",on=options.flag(profile+"group",true)){options.set(profile+"group",!options.flag(profile+"group",true))}
    }
    // Keep the controls stationary when a command result or mute state changes.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
        val muted=m.optBoolean("muted")
        Txt(if(muted) "Mac 음소거 중" else "Mac 연결됨",15,if(muted)p.accent else p.muted)
        Txt(link.feedback,15,p.accent)
        if(m.has("output")) Txt("출력  ·  "+m.optString("output"),15,p.ink)
    }
    for((title,row) in actions.filter{edit || it.id !in hidden}.groupBy{if(options.flag(profile+"group",true)) it.group else "Mac"}){
        Section(title,Icons.Rounded.Tune){
            FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                row.forEach { action->
                    key(action.id) {
                        val enabled=link.live && !link.busy
                        val id=action.id
                        if(edit){
                            Column {
                                Choice("맨 앞으로 · "+action.label){options.save(profile+"order",listOf(id)+order.filterNot{it==id})}
                                Choice(if(id in hidden)"다시 표시" else "숨기기"){
                                    options.save(profile+"hidden",if(id in hidden) hidden-id else hidden+id)
                                }
                            }
                        } else if(id=="volume" || id=="light") {
                            var drag by remember{mutableStateOf<Float?>(null)}
                            val actual=m.optInt(id,-1)
                            Column(Modifier.fillMaxWidth()){
                                Txt(action.label+"   "+(drag?.toInt()?.toString() ?: m.stat(id," %")),16,p.ink)
                                Slider(value=drag ?: actual.toFloat(),onValueChange={drag=it},enabled=enabled && actual>=0,
                                    valueRange=if(id=="light")5f..100f else 0f..100f,
                                    onValueChangeFinished={drag?.let{link.send(id,it.toInt())};drag=null})
                            }
                        } else Button(enabled=enabled,onClick={if(id=="sleep" || id=="lock") confirm=action else link.send(id)},
                            modifier=Modifier.heightIn(min=if(options.flag(profile+"big"))88.dp else 56.dp),shape=MaterialTheme.shapes.large){
                            link.buttons[id]?.let{Image(it.asImageBitmap(),null,Modifier.size(32.dp));Spacer(Modifier.width(8.dp))}
                            Text(action.label)
                        }
                    }
                }
            }
        }
    }
    Conditions()
    confirm?.let { item->
        AlertDialog(onDismissRequest={confirm=null},title={Text("실행할까요?  ·  "+item.label)},
            confirmButton={TextButton(enabled=link.live && item in actions,onClick={confirm=null;link.send(item.id,confirmed=true)}){Text("실행")}},
            dismissButton={TextButton(onClick={confirm=null}){Text("취소")}})
    }
}
