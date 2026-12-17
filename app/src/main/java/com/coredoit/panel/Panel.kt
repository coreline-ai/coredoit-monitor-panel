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

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import android.provider.Settings
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

enum class Page(val title:String,val icon:ImageVector) {
    Dash("대시보드",Icons.Rounded.SpaceDashboard),
    Device("시스템",Icons.Rounded.Memory),
    Power("배터리",Icons.Rounded.BatteryChargingFull),
    Net("네트워크",Icons.Rounded.Wifi),
    Control("제어",Icons.Rounded.Tune),
    Apps("앱",Icons.Rounded.Apps),
    Insights("분석",Icons.Rounded.Insights),
    Prefs("설정",Icons.Rounded.Settings),
    Desk("탁상시계",Icons.Rounded.Schedule),
    Mac("Mac",Icons.Rounded.Computer),
    Music("뮤직 플레이어",Icons.Rounded.LibraryMusic),
    Gallery("갤러리",Icons.Rounded.PhotoLibrary),
    Night("야간 시계",Icons.Rounded.DarkMode),
    Car("차량 모드",Icons.Rounded.DirectionsCar),
    Launcher("런처",Icons.Rounded.RocketLaunch),
    Auto("자동화",Icons.Rounded.AutoAwesome),
    Setup("초기 설정",Icons.Rounded.VerifiedUser),
    Diagnostics("개발자 진단",Icons.Rounded.BugReport)
}
class BoardState(val model:PanelModel,val live:Live,val options:Options,val records:List<Record>,
    val goto:(Page)->Unit, val edit:()->Unit, val openStorage:()->Unit) {
    val data get()=live.now
    val sampleInterval get()=intervalFor(options.interval,options.rules.saver,data.level,data.plugged)
    fun change(o:Options) = model.change(o)
    fun layout(l:Layout)=change(options.copy(layout=l))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Panel(model:PanelModel){
    val activity=LocalContext.current as MainActivity
    val exportRemoteDiagnostics=rememberRemoteExport()
    val mac=remember(activity){androidx.lifecycle.ViewModelProvider(activity)[MacSession::class.java]}
    DisposableEffect(activity) {
        val observer=object:androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner:androidx.lifecycle.LifecycleOwner){mac.resume()}
            override fun onStop(owner:androidx.lifecycle.LifecycleOwner){if(!activity.isChangingConfigurations) mac.pause()}
        }
        activity.lifecycle.addObserver(observer)
        onDispose{activity.lifecycle.removeObserver(observer)}
    }
    val options=model.options.collectAsStateWithLifecycle().value ?: return
    val live by model.live.collectAsStateWithLifecycle()
    val records by model.history.collectAsStateWithLifecycle()
    val sensorFailures by Sampling.failures.collectAsStateWithLifecycle()
    val rules=options.rules
    val book=remember { Albums(activity.getSharedPreferences("gallery",0),activity.getSharedPreferences("player",0)) }
    val restoreMusic=remember {
        val music=Album(activity.getSharedPreferences("player",0),"music")
        !model.firstSetup && activity.homeEvent.intValue==0 && music.flag("restoreFull") && music.flag("wasFull")
    }
    var page by rememberSaveable { mutableStateOf(
        if(restoreMusic) Page.Music else if(model.firstSetup && activity.homeEvent.intValue==0) Page.Setup else startPage(rules)) }
    var fullMusic by rememberSaveable { mutableStateOf(restoreMusic) }
    LaunchedEffect(page,fullMusic){
        if(page!=Page.Music) fullMusic=false
        val music=MusicHub.current?.settings ?: Album(activity.getSharedPreferences("player",0),"music")
        if(music.flag("wasFull")!=fullMusic) music.set("wasFull",fullMusic)
    }
    var storageFirst by rememberSaveable { mutableStateOf(false) }
    var setupOrigin by rememberSaveable { mutableStateOf(startPage(rules)) }
    var nightReturn by rememberSaveable { mutableStateOf(false) }
    var macState by remember { mutableStateOf(MacRoute()) }
    var macOnline by remember { mutableStateOf(mac.live) }
    fun navigate(target:Page) {
        mac.focus=false
        mac.remoteOpen=false
        macState=MacRoute()
        macOnline=mac.live
        nightReturn=false
        if(page==Page.Setup && target!=Page.Setup) model.finishSetup()
        if(target==Page.Setup && page!=Page.Setup) setupOrigin=page
        storageFirst=false
        page=target
    }
    val hour=Instant.ofEpochMilli(live.now.time).atZone(ZoneId.systemDefault()).hour
    var profile by rememberSaveable {mutableStateOf(book.active(hour))}
    val album=book.album(profile)
    var editingAlbum by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(page,hour,editingAlbum){
        if(page!=Page.Gallery) editingAlbum=false
        if(page!=Page.Gallery || !editingAlbum) profile=book.active(hour)
    }
    val style=when {
        page==Page.Night -> nightPalette
        rules.darkAt(hour) -> themes[1]
        else -> themes[options.layout.theme]
    }
    var showModes by rememberSaveable { mutableStateOf(false) }
    var previousPower by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var observedHome by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val current=index.coerceIn(options.layout.boards.indices)
    val state=BoardState(model,live,options,records,::navigate,{ if(!options.locked) editing=true },
        { navigate(Page.Insights);storageFirst=true })
    var observedMusic by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(activity.musicEvent.intValue) {
        if(activity.musicEvent.intValue>0 && activity.musicEvent.intValue!=observedMusic) {
            showModes=false;editing=false
            navigate(Page.Music)
        }
        observedMusic=activity.musicEvent.intValue
    }
    LaunchedEffect(activity.homeEvent.intValue){
        if(activity.homeEvent.intValue>0 && activity.homeEvent.intValue!=observedHome) {
            nightReturn=false
            navigate(Page.Launcher)
            showModes=false
            editing=false
        }
        observedHome=activity.homeEvent.intValue
    }
    LaunchedEffect(live.now.uptime,rules.chargeView,mac.live,mac.sleeping){
        if(live.now.uptime>0L){
            val power=live.now.plugged
            val idle=rules.idleMinutes>0 && live.now.uptime-activity.lastTouch>=rules.idleMinutes*MINUTE &&
                page in listOf(Page.Dash,Page.Device,Page.Net,Page.Power,Page.Launcher)
            val now=android.os.SystemClock.elapsedRealtime()
            mac.refreshRate(macInterval(mac.settings.flag("eco"),rules.copy(night=true).darkAt(hour),now-activity.lastTouch))
            val protected=rules.galleryLow && !power && (live.now.level ?: 100)<=15 ||
                rules.galleryNight && rules.copy(night=true).darkAt(hour)
            val enabled=mac.settings.flag("auto")
            val hasAlbum=album.list(album.source).isNotEmpty()
            val next=macRoute(macState,page,now,mac.live,mac.live && !macOnline,mac.sleeping,
                editing || showModes || editingAlbum && page==Page.Gallery || protected || !enabled,
                enabled,mac.settings.flag("sleep"),mac.settings.flag("restore"),
                hasAlbum && mac.settings.flag("idle") && now-activity.lastTouch>=300000,
                hasAlbum && mac.settings.flag("musicView") && mac.sample?.has("title")==true)
            macOnline=mac.live
            macState=if(next.origin==null) MacRoute() else next
            if(next.target!=null) page=next.target
            else if(!editing && !showModes) {
                val gallery=galleryDestination(rules,page,previousPower,power,live.now.level,hour,
                    idle,page==Page.Gallery && album.running,nightReturn)
                if(gallery!=null) {
                    nightReturn=gallery==Page.Night
                    page=gallery
                } else if(!nightReturn && rules.chargeView && !(power && rules.galleryCharge)) {
                    chargingDestination(previousPower,power,page)?.let { page=it }
                }
                if(idle && gallery==null && page!=Page.Gallery && !rules.galleryIdle)
                    page=if(rules.darkAt(hour)) Page.Night else Page.Desk
            }
            previousPower=power

        }
    }
    LaunchedEffect(options.keep,album,album.running,fullMusic) { if(!fullMusic) activity.keepScreen(options.keep || (album.running && album.flag("awake",true))) }
    BackHandler(editing || page!=Page.Dash) {
        if(editing) editing=false else navigate(when(page) {
            Page.Diagnostics -> Page.Prefs
            Page.Setup -> setupOrigin
            else -> Page.Dash
        })
    }
    val light=style.bg.luminance()>.45
    SideEffect {
        androidx.core.view.WindowCompat.getInsetsController(activity.window,activity.window.decorView).apply {
            isAppearanceLightStatusBars=light
            isAppearanceLightNavigationBars=light
        }
    }
    val scheme=if(light) lightColorScheme(primary=style.accent,surface=style.surface,onSurface=style.ink)
        else darkColorScheme(primary=style.accent,surface=style.surface,onSurface=style.ink)
    val density=LocalDensity.current
    val custom=Density(density.density,density.fontScale*options.layout.textScale/100f)
    val compact=LocalConfiguration.current.screenWidthDp < 740
    val chips=if(!editing && (page==Page.Dash || page==Page.Device)) readZones() else null
    MaterialTheme(colorScheme=scheme) {
        CompositionLocalProvider(LocalMac provides mac, LocalStyle provides style,LocalZones provides chips, LocalCompact provides compact,
            LocalBars provides options.layout.bars,LocalDensity provides custom) {
            if(showModes) ModeChooser(page,{ showModes=false }){ navigate(it);showModes=false }
            // Reserve the bars even during transient swipes. Union prevents counting the
            // same bottom area twice when both the IME and navigation bar are visible.
            val safe = WindowInsets.safeDrawing.union(WindowInsets.systemBarsIgnoringVisibility)
            val macSample=mac.sample
            if(page==Page.Mac && mac.remoteOpen && (macSample!=null || !mac.active)){
                RemotePad(mac,exportRemoteDiagnostics)
            } else if(page==Page.Mac && mac.focus && macSample!=null){
                MacFocus(state,mac,macSample)
            } else if(page==Page.Music && fullMusic) {
                FullPlayer(state,MusicHub.get(activity)){fullMusic=false}
            } else if(page==Page.Gallery) key(profile) {
                Gallery(state,album,book,editingAlbum,{editingAlbum=it}) { id ->
                    book.select(id)
                    editingAlbum=true
                    profile=id
                }
            } else BoxWithConstraints(Modifier.fillMaxSize().background(style.bg).windowInsetsPadding(safe)){
                val rail=maxWidth>=700.dp && maxHeight>=530.dp
                if(editing){
                    EditScreen(state,current) { n -> index=n;editing=false;page=Page.Dash }
                } else Row(Modifier.fillMaxSize()){
                    if(rail) Navigation(page,true,state.goto)
                    Column(Modifier.weight(1f).fillMaxHeight()){
                        Column(Modifier.weight(1f).padding(horizontal=if(compact)12.dp else 24.dp)){
                            Header(state,page,rail){showModes=true}
                            if(page!=Page.Music && page!=Page.Setup && page!=Page.Night &&
                                !(page==Page.Dash && options.layout.boards[current].tiles.any {it.type==Tile.Music})) MiniMusic(state)
                            if(page==Page.Dash || page==Page.Auto) ResumeHint(state,page)
                            val warning=when {
                                mac.alert.isNotEmpty()->mac.alert
                                sensorFailures>0 -> "센서 응답 지연 · 마지막 값을 유지하고 있습니다. 자동 재시도 중 (${sensorFailures}회)"
                                live.loggingFailed->"기기에 기록을 저장할 수 없습니다. 여유 공간을 확인하세요."
                                options.alerts -> rules.alertsFor(live.now.level,live.now.plugged,live.now.temp)
                                    .takeIf { it.isNotEmpty() }?.joinToString("   ·   ")
                                else->null
                            }
                            if(warning!=null) Txt(warning,14,tint(orange),modifier=Modifier.padding(bottom=8.dp),lines=2)
                            Box(Modifier.weight(1f).padding(bottom=if(rail)20.dp else 8.dp)) {
                                key(page) {
                                    when(page){
                                        Page.Dash->Dashboard(state,current){ index=it }
                                        Page.Device,Page.Power,Page.Net->Details(state,page)
                                        Page.Apps->Apps(state)
                                        Page.Control->Controls(state)
                                        Page.Prefs->Preferences(state)
                                        Page.Insights->DeviceInsights(state,storageFirst)
                                        Page.Setup->InitialSetup(state)
                                        Page.Diagnostics->DeveloperDiagnostics(state)
                                        Page.Desk,Page.Night->DeskClock(state,page==Page.Night)
                                        Page.Mac->MacPage(state)
                                        Page.Music->MusicPage(state){fullMusic=true}
                                        Page.Gallery->Unit
                                        Page.Car->CarView(state)
                                        Page.Launcher->LauncherView(state)
                                        Page.Auto->AutomationPanel(state)
                                    }
                                }
                            }
                        }
                        if(!rail) Navigation(page,false,state.goto)
                    }
                }
            }
        }
    }
}

@Composable private fun Navigation(page:Page,rail:Boolean,go:(Page)->Unit) {
    @Composable fun item(i:Page,m:Modifier) {
        val selected=i==page
        val c=if(selected)p.accent else p.muted
        Column(m.clip(RoundedCornerShape(17.dp)).background(if(selected)c.copy(.12f) else Color.Transparent)
            .clickable { go(i) },horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)){
            Glyph(i.icon,c,if(rail)25 else 20)
            Txt(if(!rail && i==Page.Dash)"홈" else i.title,if(rail)12 else 10,c,weight=FontWeight.Medium)
        }
    }
    val primary=Page.entries.takeWhile { it!=Page.Desk }
    if(rail){
        Column(Modifier.width(94.dp).fillMaxHeight().background(p.surface.copy(.46f)).padding(horizontal=11.dp,vertical=14.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.height(56.dp),contentAlignment=Alignment.Center){ Logo() }
            Spacer(Modifier.height(18.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                primary.dropLast(1).forEach { i->item(i,Modifier.fillMaxWidth().weight(1f,fill=false).height(72.dp)) }
            }
            item(Page.Prefs,Modifier.fillMaxWidth().height(62.dp))
        }
        VerticalDivider(color=p.line)
    } else Row(Modifier.fillMaxWidth().height(61.dp).background(p.surface).padding(3.dp)){
        primary.forEach { item(it,Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable private fun LiveClock(rail:Boolean){
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val time by produceState(System.currentTimeMillis(),owner,rail) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(true) {
                value=System.currentTimeMillis()
                val tick=if(rail)1000L else MINUTE
                delay(tick-value%tick)
            }
        }
    }
    Txt(date(time,if(rail)"HH:mm:ss" else "HH:mm"),if(rail)21 else 16,p.ink,weight=FontWeight.Medium,mono=true)
}

@Composable private fun Header(s:BoardState,page:Page,rail:Boolean,modes:()->Unit){
    val width=LocalConfiguration.current.screenWidthDp
    val wide=width>900
    val lock=(LocalContext.current as MainActivity).screenLock
    val gap=if(rail)14.dp else 8.dp
    Row(Modifier.fillMaxWidth().height(if(rail)72.dp else 62.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(gap)){
        // Only the non-interactive part of our header: never the Edit button,
        // Android system bars, navigation, widgets or any other app.
        val gesture=if(lock.active) Modifier.pointerInput(page,lock) {
            detectTapGestures(onDoubleTap={ lock.onHeaderDoubleTap() })
        } else Modifier
        Row(Modifier.weight(1f).fillMaxHeight().then(gesture),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(gap)){
            if(!rail && page==Page.Dash)Logo()
            Txt(if(page==Page.Dash)androidx.compose.ui.res.stringResource(R.string.app_name) else page.title,
                if(rail)26 else if(width<480)16 else 21,p.ink,weight=FontWeight.Bold)
            if(rail) {
                VerticalDivider(Modifier.height(18.dp),color=p.line)
                Txt(deviceModel,15,p.muted,Modifier.widthIn(max=230.dp),FontWeight.Medium)
            }
            if(wide){
                Box(Modifier.size(7.dp).background(p.accent,CircleShape))
                Txt(if(s.data.uptime==0L)"측정 중" else "실시간",13,p.accent,weight=FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            if(lock.active && width>=1150 && LocalDensity.current.fontScale<=1.1f){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Glyph(Icons.Rounded.Lock,p.muted,15)
                    Txt("두 번 탭해 잠금",13,p.muted)
                }
                VerticalDivider(Modifier.height(16.dp),color=p.line)
            }
            if(wide) Txt(date(s.data.time,"M월 d일 E요일"),15,p.muted)
            if(page!=Page.Night && page!=Page.Desk && width>=480) LiveClock(rail)
        }
        if(wide) Choice("모드",on=page in extraModes,icon=Icons.Rounded.Widgets,click=modes)
        else Key(Icons.Rounded.Widgets,"모드",click=modes)
        if(page==Page.Dash){
            val icon=if(s.options.locked) Icons.Rounded.Lock else Icons.Rounded.Edit
            if(wide) Choice(if(s.options.locked)"잠김" else "편집",icon=icon){
                if(s.options.locked)s.goto(Page.Prefs) else s.edit()
            } else Key(icon,"편집"){ if(s.options.locked)s.goto(Page.Prefs) else s.edit() }
        }
    }
}

internal fun grid(slots:List<Slot>,width:Int):List<List<Slot>> {
    val rows=mutableListOf<List<Slot>>()
    var row=mutableListOf<Slot>()
    for(s in slots){
        val span=when {
            width<580 -> 12
            width<870 && s.width>4 -> 12
            width<870 -> 6 // Two readable cards across a portrait tablet.
            else -> s.width
        }
        if(row.sumOf { it.width }+span>12) {rows.add(row);row=mutableListOf()}
        row.add(s.copy(width=span))
    }
    if(row.isNotEmpty())rows.add(row)
    return rows
}

@Composable private fun Dashboard(s:BoardState,index:Int,select:(Int)->Unit){
    val boards=s.options.layout.boards
    val tiles=boards[index].tiles
    Column {
        if(boards.size>1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            boards.forEachIndexed { i,b-> Choice(b.title,on=i==index){select(i)} }
        }
        BoxWithConstraints(Modifier.fillMaxSize()){
            val width=maxWidth.value.toInt()
            val rows=grid(if(boards[index].free)tiles.byPosition() else tiles,width)
            val gap=if(width<760)12 else 14
            val font=LocalDensity.current.fontScale
            val mins=rows.map { row->row.maxOf { item->when(item.type){
                Tile.Shortcuts->if(width in 580..959 && item.width==12)144 else 88
                Tile.Music->80
                Tile.Favorites->112
                Tile.Device,Tile.Cpu,Tile.Gpu->236
                Tile.Traffic,Tile.Heat,Tile.Levels->236
                else->if(width<760)225 else 223
            } } * max(1f,font) }
            val extra=(maxHeight.value-mins.sum()-gap*(rows.size-1)).coerceAtLeast(0f)
            val grow=mins.count { it>=200 }.coerceAtLeast(1)
            val swipe=if(boards.size>1)Modifier.pointerInput(index,boards.size){
                var d=0f
                detectHorizontalDragGestures(onDragStart={d=0f},onDragEnd={
                    if(abs(d)>72.dp.toPx())select((index+if(d<0)1 else -1).coerceIn(boards.indices))
                }){_,x-> d+=x }
            } else Modifier
            key(index) {
                if(boards[index].free && width>=870) {
                    FreeDashboard(s,boards[index],Modifier.fillMaxSize().then(swipe))
                } else Column(Modifier.fillMaxSize().then(swipe).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(gap.dp)){
                    rows.forEachIndexed { i,row->
                        val h=mins[i]+if(mins[i]>=200)extra/grow else 0f
                        Row(Modifier.height(h.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(gap.dp)){
                            row.forEach { slot->
                                val m=Modifier.weight(slot.width.toFloat()).fillMaxHeight()
                                DashboardTile(s,slot,m)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun DashboardTile(s:BoardState,slot:Slot,modifier:Modifier){
    val m=modifier
    val c=tint(tones.getOrNull(slot.color-1) ?: slot.type.defaultColor())
    val t=slot.type
    when(t){
        Tile.Music->MiniMusic(s,m,true)
        Tile.Device->DeviceTile(s,m,c)
        Tile.Cpu,Tile.Gpu->PerformanceTile(s,m,t,c,true)
        Tile.Traffic->Traffic(s,m,c,true)
        Tile.Shortcuts->Shortcuts(s,m)
        Tile.Heat,Tile.Levels->BatteryGraph(s,m,c,t==Tile.Heat,true)
        Tile.Favorites->FavoriteTile(s,m)
        Tile.Time->Plate(m,c){ Title(t.glyph(),t.title,c)
            Spacer(Modifier.weight(1f));Txt(date(s.data.time,"HH:mm"),44,p.ink,weight=FontWeight.Bold)
            Txt(date(s.data.time,"yyyy년 M월 d일 E요일"),16,p.muted);Spacer(Modifier.weight(1f)) }
        else->Dial(s,t,m,c)
    }
}

@Composable private fun Dial(s:BoardState,t:Tile,modifier:Modifier,c:Color){
    val a=s.data
    val (v,left,right)=when(t){
        Tile.Battery->Triple(a.level,a.source,temp(a.temp))
        Tile.Memory->Triple(a.ramPercent,"사용 중",ramGB(a.total-a.available)+" / "+ramGB(a.total)+" GB")
        else->Triple(a.storagePercent,if((a.storagePercent?:0)>=90)"공간 부족" else "사용 중",bytesGB(a.storage-a.free)+" / "+bytesGB(a.storage)+" GB")
    }
    Plate(modifier,c,{if(t==Tile.Disk)s.openStorage() else s.goto(if(t==Tile.Battery)Page.Power else Page.Device)}){
        Title(t.glyph(),t.title,c,true)
        Meter(v,c,Modifier.weight(1f).fillMaxWidth().padding(vertical=5.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            Txt(left,if(LocalCompact.current)12 else 14,if(t==Tile.Disk && (v?:0)>=90)tint(orange) else p.muted,modifier=Modifier.weight(1f))
            Txt(right,if(LocalCompact.current)13 else 15,p.ink,weight=FontWeight.Medium)
        }
    }
}

@Composable private fun DeviceTile(s:BoardState,modifier:Modifier,c:Color){
    Plate(modifier,c,{s.goto(Page.Device)}) {
        Title(Tile.Device.glyph(),"기기 정보",c,true)
        Spacer(Modifier.height(10.dp))
        val d=s.data
        Info("운영체제","Android "+Build.VERSION.RELEASE,Modifier.weight(1f),Icons.Rounded.Android)
        Info("프로세서",s.model.sensors.soc+"  ·  "+d.perf.cores.size+"코어",Modifier.weight(1f),Icons.Rounded.Memory)
        Info("발열 상태",d.thermal,Modifier.weight(1f),Icons.Rounded.Thermostat,if(d.thermal=="정상")tint(mint) else p.ink)
        Info("가동 시간",duration(d.uptime),Modifier.weight(1f),Icons.Rounded.Schedule)
        Info("남은 공간",bytesGB(d.free)+" GB",Modifier.weight(1f),Icons.Rounded.Storage)
    }
}

@Composable fun Traffic(s:BoardState,modifier:Modifier,c:Color,link:Boolean){
    val d=s.data
    var span by rememberSaveable { mutableIntStateOf(1) }
    val alt=tint(if(c==tint(orange)) blue else orange)
    Plate(modifier,c,if(link) ({s.goto(Page.Net)}) else null){
        Title(Tile.Traffic.glyph(),"네트워크",c) {
            if(link)Txt(d.network,14,p.muted)
            else listOf(1,5).forEach{ n->Choice(n.toString()+"분",on=n==span){span=n} }
            if(link)Glyph(Icons.Rounded.ChevronRight,p.muted,20)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            listOf(Triple(Icons.Rounded.SouthWest,c,d.down),Triple(Icons.Rounded.NorthEast,alt,d.up)).forEachIndexed { i,(icon,color,rate) ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        Glyph(icon,color,17)
                        Txt(if(i==0)"다운로드" else "업로드",13,p.muted)
                    }
                    Txt(speed(rate),if(LocalCompact.current || link)19 else 25,color,weight=FontWeight.SemiBold)
                }
            }
        }
        Graph(listOf(Trace(s.live.series.map { it.uptime to it.down?.toDouble() },c),
            Trace(s.live.series.map { it.uptime to it.up?.toDouble() },alt)),d.uptime,MINUTE*span,
            Modifier.weight(1f).fillMaxWidth().padding(vertical=7.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Txt(span.toString()+"분 전",12,p.muted)
            Txt("지금",12,p.muted)
        }
    }
}

@Composable fun Shortcuts(s:BoardState,modifier:Modifier){
    val ctx=LocalContext.current
    Plate(modifier){
        BoxWithConstraints(Modifier.fillMaxSize()){
            val expanded=maxWidth>=900.dp
            val split=!expanded && maxWidth>=500.dp && maxHeight>=96.dp
            @Composable fun connections(button:Modifier) {
                Choice("Wi-Fi",button,s.data.network=="Wi-Fi",Icons.Rounded.Wifi){ctx.openAction(Intent(Settings.ACTION_WIFI_SETTINGS))}
                Choice("블루투스",button,icon=Icons.Rounded.Bluetooth){ctx.openAction(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}
                Choice("밝기 · 볼륨",button,icon=Icons.Rounded.Tune){s.goto(Page.Control)}
            }
            @Composable fun tools(button:Modifier) {
                Choice("화면 유지",button,s.options.keep,Icons.Rounded.LightMode){s.change(s.options.copy(keep=!s.options.keep))}
                Choice("앱 서랍",button,icon=Icons.Rounded.Apps){s.goto(Page.Apps)}
                Choice("기기 설정",button,icon=Icons.Rounded.Settings){ctx.openAction(Intent(Settings.ACTION_SETTINGS))}
            }
            val gap=Arrangement.spacedBy(10.dp)
            if(split){
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterVertically)){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=gap){connections(Modifier.weight(1f))}
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=gap){tools(Modifier.weight(1f))}
                }
            }else{
                val row=if(expanded)Modifier.fillMaxSize() else Modifier.fillMaxSize().horizontalScroll(rememberScrollState())
                Row(row,horizontalArrangement=gap,verticalAlignment=Alignment.CenterVertically){
                    if(expanded) {
                        Txt("빠른 제어",16,p.ink,weight=FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                    }
                    val button=if(expanded)Modifier.weight(1f) else Modifier
                    connections(button)
                    tools(button)
                }
            }
        }
    }
}
