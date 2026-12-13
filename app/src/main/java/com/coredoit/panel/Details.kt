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

import android.provider.Settings
import android.media.AudioManager
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import android.view.KeyEvent

@Composable fun PairRow(a:@Composable (Modifier)->Unit,b:@Composable (Modifier)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(maxWidth>=780.dp) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
            a(Modifier.weight(1f));b(Modifier.weight(1f))
        } else Column(verticalArrangement=Arrangement.spacedBy(14.dp)){a(Modifier.fillMaxWidth());b(Modifier.fillMaxWidth())}
    }
}
@Composable fun ScrollBody(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp),content=content)
}
@Composable fun Section(title:String,icon:ImageVector,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit){
    Plate(modifier.fillMaxWidth()) {
        Title(icon,title)
        Spacer(Modifier.height(14.dp))
        Rule()
        Spacer(Modifier.height(9.dp))
        content()
    }
}
@Composable fun BatteryGraph(s:BoardState,modifier:Modifier,color:Color,heat:Boolean,link:Boolean){
    var span by rememberSaveable { mutableIntStateOf(1) }
    val d=s.data
    val value=if(heat) temp(d.temp) else (d.level?.toString()?.plus("%") ?: "—")
    val metric=if(heat)Tile.Heat else Tile.Levels
    val series=if(span==1) s.live.series.map { it.time to (if(heat)it.temp else it.level?.toDouble()) }
        else s.records.map { it.minute*MINUTE to (if(heat)it.temp else it.level?.toDouble()) }
    val minValue=if(heat) min(20.0,series.mapNotNull{ it.second }.minOrNull()?.minus(1) ?: 20.0) else 0.0
    val maxValue=if(heat)max(45.0,series.mapNotNull{ it.second }.maxOrNull()?.plus(1) ?: 45.0) else 100.0
    Plate(modifier,color,if(link)({s.goto(Page.Power)}) else null) {
        Title(metric.glyph(),metric.title,color,link)
        Spacer(Modifier.height(8.dp))
        Txt(value,29,color,weight=FontWeight.Bold)
        if(!link && s.options.history){
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf(1 to "실시간",60 to "1시간",1440 to "24시간").forEach { (n,label)->Choice(label,on=n==span){span=n} }
            }
        }
        if (series.none { it.second != null }) {
            Spacer(Modifier.weight(1f))
            Txt(when {
                d.uptime == 0L -> "표본을 수집하고 있습니다."
                span != 1 -> "이 기간에 기록된 값이 없습니다."
                heat -> "배터리 온도 값을 읽을 수 없습니다."
                else -> "배터리 잔량을 읽을 수 없습니다."
            },14,p.muted,lines=2)
            Spacer(Modifier.weight(1f))
            return@Plate
        }
        Graph(listOf(Trace(series,color)),d.time,span*MINUTE,Modifier.fillMaxWidth().weight(1f).padding(vertical=8.dp),if(span==1)15_000 else 90_000,minValue,maxValue)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Txt(when(span){60->"1시간 전";1440->"24시간 전";else->"1분 전"},12,p.muted)
            Txt("지금",12,p.muted)
        }
    }
}
@Composable fun Details(s:BoardState,page:Page){
    val ctx=LocalContext.current
    val a=s.data
    val sensors=s.model.sensors
    @Suppress("DEPRECATION")
    val mode=ctx.getSystemService(android.view.WindowManager::class.java).defaultDisplay.mode
    val landscape=LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val width=if(landscape)max(mode.physicalWidth,mode.physicalHeight) else min(mode.physicalWidth,mode.physicalHeight)
    val height=if(landscape)min(mode.physicalWidth,mode.physicalHeight) else max(mode.physicalWidth,mode.physicalHeight)
    ScrollBody {
        when(page){
            Page.Device->{
                PerformanceSection(s)
                PairRow({m->
                    Section("기기 사양",Icons.Rounded.TabletAndroid,m){
                        Info("모델",deviceModel)
                        Info("운영체제","Android "+Build.VERSION.RELEASE+"  ·  API "+Build.VERSION.SDK_INT)
                        Info("하드웨어",sensors.soc)
                        Info("CPU 아키텍처",Build.SUPPORTED_ABIS.firstOrNull() ?: "—")
                        Info("GPU",sensors.graphics)
                        Info("화면",width.toString()+" × "+height+" px")
                        Choice("저장공간 · 앱 분석",icon=Icons.Rounded.Insights){s.goto(Page.Insights)}
                        Info("주사율",mode.refreshRate.roundToInt().toString()+" Hz")
                        Info("가동 시간",duration(a.uptime))
                    }
                },{m->
                    Section("메모리 및 저장공간",Icons.Rounded.Storage,m){
                        Info("사용 중인 RAM",ramGB(a.total-a.available)+" / "+ramGB(a.total)+" GB")
                        Usage(a.ramPercent,tint(blue))
                        Info("사용 가능",ramGB(a.available)+" GB")
                        Spacer(Modifier.height(16.dp))
                        Info("데이터 영역",bytesGB(a.storage-a.free)+" / "+bytesGB(a.storage)+" GB")
                        Usage(a.storagePercent,tint(purple))
                        Info("남은 공간",bytesGB(a.free)+" GB",color=if((a.storagePercent ?: 0)>=90)tint(orange) else p.ink)
                        Spacer(Modifier.height(16.dp))
                        Choice("저장공간 설정 열기",icon=Icons.AutoMirrored.Rounded.OpenInNew){ctx.openAction(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))}
                    }
                })
            }
            Page.Power->{
                BatteryInsights(s)
                PairRow({m-> BatteryGraph(s,m.height(294.dp),tint(mint),false,false) },
                    {m->BatteryGraph(s,m.height(294.dp),tint(orange),true,false)})
                PairRow({m->
                    Section("전원 상태",Icons.Rounded.BatteryChargingFull,m){
                        Info("상태",a.source)
                        a.temp?.let { Info("배터리 온도",temp(it)) }
                        a.voltage?.let { Info("전압","$it mV") }
                        a.current?.let { Info("전류","$it mA") }
                        if(a.current!=null&&a.voltage!=null) Info("전력 · 추정",decimal(abs(a.current.toDouble())*a.voltage/1e6)+" W")
                        a.untilFull?.let {Info("충전 완료까지",duration(it))}
                    }
                },{m->
                    Section("기기 내 이력",Icons.Rounded.History,m){
                        val entries=s.records
                        Info("기록 수",entries.size.toString()+"개")
                        if(entries.isNotEmpty()){
                            val values=entries.mapNotNull { it.level }
                            if(values.isNotEmpty())Info("잔량 범위",values.min().toString()+" ~ "+values.max()+"%")
                            entries.mapNotNull {it.temp}.maxOrNull()?.let {Info("최고 온도",temp(it))}
                            Info("최근 기록",date(entries.last().minute*MINUTE,"MM.dd  HH:mm"))
                        }
                        Txt(if(s.options.history)"앱을 보는 동안 분당 한 번 기록합니다. 비어 있는 시간은 추정하지 않습니다." else "측정 이력 저장이 꺼져 있습니다.",14,p.muted,lines=3)
                    }
                })
            }
            Page.Net->{
                NetworkInsights(s)
                Traffic(s,Modifier.fillMaxWidth().height(310.dp),tint(mint),false)
                PairRow({m->
                    Section("현재 연결",Icons.Rounded.Wifi,m){
                        Info("연결 방식",a.network)
                        Info("로컬 IPv4",a.ip)
                        a.wifi?.let {Info("신호 세기",it)}
                        a.link?.let {Info("링크 속도","$it Mbps")}
                        Spacer(Modifier.height(8.dp))
                        Choice("Wi-Fi 설정",icon=Icons.Rounded.Wifi){ctx.openAction(Intent(Settings.ACTION_WIFI_SETTINGS))}
                    }
                },{m->
                    Section("기기 전체 전송량",Icons.Rounded.SwapVert,m){
                        Info("부팅 후 수신",if(a.rx<0)"—" else bytesGB(a.rx)+" GB")
                        Info("부팅 후 송신",if(a.tx<0)"—" else bytesGB(a.tx)+" GB")
                        val first=s.records.firstOrNull { it.minute*MINUTE >= max(a.time-a.uptime,LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) && it.rx!=null && it.tx!=null }
                        if(first!=null && a.rx>=first.rx!! && a.tx>=first.tx!!){
                            Info("오늘 "+date(first.minute*MINUTE,"HH:mm")+" 이후",decimal((a.rx-first.rx+a.tx-first.tx)/1e6)+" MB")
                        }
                        Txt("모든 네트워크의 송수신 합계입니다. 별도 속도 검사는 버튼을 누를 때만 실행됩니다.",14,p.muted,lines=4)
                    }
                })
            }
            else->Unit
        }
    }
}

@Composable fun Usage(n:Int?,c:Color){
    Box(Modifier.fillMaxWidth().padding(vertical=12.dp).height(9.dp).clip(CircleShape).background(p.line)){
        Box(Modifier.fillMaxHeight().fillMaxWidth((n?:0)/100f).background(c,CircleShape))
    }
}
@Composable fun Controls(s:BoardState){
    val a=LocalContext.current as MainActivity
    val audio=remember { a.getSystemService(AudioManager::class.java) }
    var bright by remember { mutableFloatStateOf(a.window.attributes.screenBrightness) }
    val sys=Settings.System.getInt(a.contentResolver,Settings.System.SCREEN_BRIGHTNESS,128)/255f
    var changing by remember{mutableStateOf<Float?>(null)}
    val maxVol=s.data.maxVolume.coerceAtLeast(1)
    val current=changing ?: s.data.volume.toFloat()
    ScrollBody {
        PairRow({m->
            Section(a.getString(R.string.panel_brightness,a.getString(R.string.app_name)),Icons.Rounded.LightMode,m){
                Info("현재 설정",if(bright<0)"시스템 기본값" else (bright*100).roundToInt().toString()+"%")
                Slider(if(bright<0)sys else bright,{ bright=it;a.brightness(it) },valueRange=.03f..1f)
                Choice("시스템 밝기 따르기",on=bright<0){ bright=-1f;a.brightness(-1f) }
                Toggle("화면 켜 두기",s.options.keep){s.change(s.options.copy(keep=it))}
                Txt("이 앱이 보이는 동안만 적용됩니다.",14,p.muted)
            }
        },{m->
            Section("미디어",Icons.AutoMirrored.Rounded.VolumeUp,m) {
                Info("기기 미디어 음량",current.roundToInt().toString()+" / "+maxVol)
                Slider(current.coerceIn(0f,maxVol.toFloat()),{ v->
                    changing=v
                    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC,v.roundToInt(),0) }
                        .onFailure { a.toast("음량을 변경할 수 없습니다.") }
                },valueRange=0f..maxVol.toFloat(),enabled=!audio.isVolumeFixed,onValueChangeFinished={changing=null})
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    listOf(Triple(Icons.Rounded.SkipPrevious,"이전 곡",KeyEvent.KEYCODE_MEDIA_PREVIOUS),
                        Triple(Icons.Rounded.PlayArrow,"재생 또는 일시정지",KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
                        Triple(Icons.Rounded.SkipNext,"다음 곡",KeyEvent.KEYCODE_MEDIA_NEXT)).forEach { (icon,label,key)->
                        Key(icon,label,c=p.accent){
                            runCatching { listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP).forEach { audio.dispatchMediaKeyEvent(KeyEvent(it,key)) } }
                                .onFailure { a.toast("재생 앱을 확인하세요.") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Txt("현재 재생 중인 앱이 지원하는 경우에만 작동합니다.",14,p.muted,lines=2)
            }
        })
        Section("시스템 설정 바로가기",Icons.Rounded.Settings){
            val items=listOf(Triple("Wi-Fi",Icons.Rounded.Wifi,Settings.ACTION_WIFI_SETTINGS),
                Triple("블루투스",Icons.Rounded.Bluetooth,Settings.ACTION_BLUETOOTH_SETTINGS),
                Triple("디스플레이",Icons.Rounded.LightMode,Settings.ACTION_DISPLAY_SETTINGS),
                Triple("소리",Icons.AutoMirrored.Rounded.VolumeUp,Settings.ACTION_SOUND_SETTINGS),
                Triple("배터리",Icons.Rounded.BatteryChargingFull,Settings.ACTION_BATTERY_SAVER_SETTINGS),
                Triple("앱 관리",Icons.Rounded.Apps,Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
            items.chunked(if(LocalCompact.current)2 else 3).forEach { group->
                Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    group.forEach { (name,icon,intent)->Choice(name,icon=icon,modifier=Modifier.weight(1f)){a.openAction(Intent(intent))} }
                }
            }
        }
    }
}
