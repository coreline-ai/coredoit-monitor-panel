package com.coredoit.panel

import androidx.activity.compose.BackHandler
import android.net.wifi.WifiManager
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.*
import kotlinx.coroutines.*
import kotlin.math.*

private val remoteStyles=listOf(themes[CORE_THEME],themes[2],themes[1].copy(accent=themes[CORE_THEME].accent))

@Composable internal fun RemotePad(link:MacSession,exportRemoteDiagnostics:(String)->Unit){
    val style=remoteStyles.getOrElse(link.settings.number("remoteStyle")){remoteStyles.first()}
    val base=if(style==themes[2])lightColorScheme() else darkColorScheme()
    val colors=base.copy(
        primary=style.accent,onPrimary=style.bg,background=style.bg,onBackground=style.ink,
        surface=style.surface,onSurface=style.ink,onSurfaceVariant=style.muted,
        secondaryContainer=lerp(style.surface,style.ink,.11f),onSecondaryContainer=style.ink,
        outline=style.muted, surfaceTint=Color.Transparent
    )
    CompositionLocalProvider(LocalStyle provides style){
        MaterialTheme(colorScheme=colors){PadScreen(link,exportRemoteDiagnostics)}
    }
}

@Composable private fun PadScreen(link:MacSession,exportRemoteDiagnostics:(String)->Unit){
    val input=link.remote
    val activity=LocalContext.current as MainActivity
    val prefs=link.settings
    var mode by remember{mutableIntStateOf(prefs.number("remoteMode").coerceIn(0,3))}
    var diagnostic by remember{mutableStateOf(false)}
    var settings by remember{mutableStateOf(false)}
    fun leave(){input.release();link.remoteOpen=false}
    BackHandler {leave()}
    DisposableEffect(link){
        link.padMode(true)
        onDispose{link.padMode(false)}
    }
    DisposableEffect(link.host,link.live){
        val wifi=if(link.live && link.host!="127.0.0.1")runCatching{
            activity.applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY,"Coredoit:RemotePad")
                ?.apply{acquire()}
        }.getOrNull() else null
        onDispose{if(wifi?.isHeld==true)wifi.release()}
    }
    DisposableEffect(activity){
        val bars=WindowCompat.getInsetsController(activity.window,activity.window.decorView)
        val old=bars.systemBarsBehavior
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            input.release()
            bars.systemBarsBehavior=old
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(input.epoch,link.live){
        if(!link.live){input.release();input.cancelMeasure();return@LaunchedEffect}
        try {while(isActive){delay(16);input.tick()}} finally {input.cancelMeasure()}
    }
    val status=when{
        !link.active -> "미리보기 · 입력 전송 안 함"
        !link.live -> "수신 지연 · 입력 중지"
        !input.supported -> "Mac Agent 6.0 이상 필요"
        input.issue.isNotEmpty() -> input.issue
        !input.trusted -> "Mac 손쉬운 사용 승인 필요"
        !input.pointer && !input.keyboard -> "Mac에서 마우스·키보드를 허용하세요"
        else -> listOfNotNull(if(input.pointer)"마우스" else null,if(input.keyboard)"키보드" else null).joinToString(" + ")+" 연결됨"
    }
    val granted=input.pointer || input.keyboard
    val accent=if(granted && link.live && input.issue.isBlank())tint(mint) else p.accent
    val usb=link.host=="127.0.0.1"
    val latency=input.latency ?: link.latency
    val focus=LocalFocusManager.current
    if(diagnostic) RemoteDiagnosticsView(link,exportRemoteDiagnostics){
        diagnostic=false
        input.cancelMeasure()
    }
    if(settings) RemoteSettings(link){settings=false}
    val tabs:@Composable ()->Unit={
        Row(Modifier.clip(RoundedCornerShape(16.dp)).background(p.surface)
            .horizontalScroll(rememberScrollState()).padding(4.dp).selectableGroup(),
            horizontalArrangement=Arrangement.spacedBy(3.dp)){
            val icons=listOf(Icons.Rounded.TouchApp,Icons.Rounded.Keyboard,Icons.Rounded.Dashboard,Icons.Rounded.Calculate)
            listOf("트랙패드","키보드","하이브리드","숫자").forEachIndexed { i,label ->
                val active=i==mode
                val ink=if(active)p.bg else p.muted
                Row(Modifier.clip(RoundedCornerShape(12.dp))
                    .background(if(active)p.accent else Color.Transparent)
                    .selectable(active,role=Role.Tab){
                        if(!active){
                            focus.clearFocus()
                            input.release()
                            mode=i
                            prefs.set("remoteMode",i)
                        }
                    }.heightIn(min=46.dp).padding(horizontal=10.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    Glyph(icons[i],ink,20)
                    Txt(label,15,ink,weight=FontWeight.SemiBold)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg).safeDrawingPadding()){
        val wide=maxWidth>=1010.dp && LocalDensity.current.fontScale<=1.15f
        val narrow=maxWidth<520.dp
        Column(Modifier.fillMaxSize().padding(horizontal=if(narrow)10.dp else 18.dp,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    if(!narrow)Box(Modifier.size(44.dp).background(accent.copy(.11f),RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){
                        Glyph(if(usb)Icons.Rounded.Usb else Icons.Rounded.Wifi,accent,24)
                    }
                    Column(Modifier.weight(1f)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                            Txt(if(!link.active)"오프라인" else if(usb)"USB" else "Wi-Fi",17,p.ink,weight=FontWeight.Bold)
                            if(link.live)latency?.let {
                                val label=when{it<=50->"쾌적";it<=100->"보통";else->"지연"}
                                Txt("$label $it ms",13,when{it<=50->tint(mint);it<=100->tint(orange);else->tint(rose)},mono=true)
                            }
                        }
                        Txt(status,13,accent,lines=2)
                    }
                }
                if(wide)tabs()
                Row(if(wide)Modifier.weight(1f) else Modifier,
                    horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={focus.clearFocus();input.release();diagnostic=true}){
                        Glyph(Icons.Rounded.Speed,if(input.measuring)p.accent else p.muted,23,"연결 진단 및 왕복 측정")
                    }
                    IconButton(onClick={focus.clearFocus();input.release();settings=true}){
                        Glyph(Icons.Rounded.Tune,p.ink,24,"원격 입력 설정")
                    }
                    if(granted){
                        val danger=tint(rose)
                        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(danger.copy(.1f))
                            .clickable{input.stop()}.heightIn(min=46.dp).padding(horizontal=10.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            Glyph(Icons.Rounded.StopCircle,danger,21,"원격 입력 중지")
                            if(!narrow)Txt(" 입력 중지",14,danger,weight=FontWeight.SemiBold)
                        }
                    }
                    IconButton(onClick={leave()}){Glyph(Icons.Rounded.Close,p.ink,24,"원격 입력 닫기")}
                }
            }
            if(!wide)Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){tabs()}
            if(input.report.isNotBlank()){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    if(input.measuring) CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
                    Txt(input.report,14,p.ink,Modifier.weight(1f),lines=2,mono=true)
                    if(!input.measuring)TextButton(onClick={input.dismissReport()}){Text("닫기")}
                }
            }
            key(input.epoch,link.live){
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
                    when(mode){
                        1 -> RemoteKeyboard(link)
                        3 -> RemoteNumberPad(link)
                        0 -> TouchArea(link,Modifier.fillMaxSize())
                        else -> Hybrid(link,maxWidth>=650.dp)
                    }
                }
            }
        }
    }
}

@Composable private fun RemoteSettings(link:MacSession,close:()->Unit){
    val pref=link.settings
    val flags=linkedMapOf("accelerate" to "커서 가속","precise" to "정밀 이동","tapClick" to "탭으로 클릭","natural" to "자연스러운 스크롤",
        "buzz" to "터치 진동","leftHand" to "좌우 버튼 반전","swapPad" to "패드 오른쪽 배치","extraGestures" to "핀치 확대 · 세 손가락 공간 이동")
    val defaults=setOf("accelerate","tapClick","natural","buzz")
    AlertDialog(onDismissRequest=close,containerColor=p.surface,title={
        Title(Icons.Rounded.Tune,"원격 입력 설정",p.ink)
    },text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Txt("화면 테마",15,p.muted)
            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("다크","라이트","OLED").forEachIndexed{i,label->
                    val theme=remoteStyles[i]
                    val selected=pref.number("remoteStyle")==i
                    val shape=RoundedCornerShape(12.dp)
                    Row(Modifier.weight(1f).clip(shape).background(theme.bg)
                        .border(if(selected)2.dp else 1.dp,if(selected)p.accent else p.line,shape)
                        .selectable(selected,role=Role.RadioButton){pref.set("remoteStyle",i)}
                        .height(50.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        if(selected)Glyph(Icons.Rounded.Check,theme.accent,16)
                        Txt(label,14,theme.ink)
                    }
                }
            }
            for((key,name) in listOf("cursorSpeed" to "커서 속도","scrollSpeed" to "스크롤 속도")){
                val v=pref.number(key,50).coerceIn(1,100)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Txt(name,16,p.ink,Modifier.weight(1f))
                    Txt("$v",16,p.accent,mono=true)
                }
                Slider(value=v.toFloat(),onValueChange={pref.set(key,it.roundToInt())},valueRange=1f..100f)
            }
            HorizontalDivider(color=p.line)
            for((id,label,range) in listOf(Triple("keyHeight","키 높이 (%)",80..130),
                Triple("keyGap","키 간격 (dp, 0 자동)",0..12),Triple("strength","진동 강도",1..5))){
                val value=pref.number(id,when(id){"keyHeight"->100;"strength"->3;else->0}).coerceIn(range)
                Txt("$label   $value",15,p.ink)
                Slider(value.toFloat(),{pref.set(id,it.roundToInt())},valueRange=range.first.toFloat()..range.last.toFloat(),
                    steps=range.last-range.first-1)
            }
            flags.forEach{(id,name)->
                val on=pref.flag(id,id in defaults)
                Row(Modifier.fillMaxWidth().heightIn(min=50.dp).toggleable(on,role=Role.Switch){pref.set(id,it)},
                    verticalAlignment=Alignment.CenterVertically){
                    Txt(name,15,p.ink,Modifier.weight(1f),lines=2)
                    Switch(on,onCheckedChange=null)
                }
            }
            HorizontalDivider(color=p.line)
            Txt("터치 가이드",17,p.ink)
            for((symbol,help) in listOf("●" to "한 손가락 · 이동과 탭","● ●" to "두 손가락 · 스크롤과 보조 클릭",
                "↔" to "두 손가락 펼치기 · 확대", "↑ ↓" to "세 손가락 · 공간 이동")){
                Row(Modifier.padding(vertical=5.dp)){
                    Txt(symbol,16,p.accent,Modifier.width(50.dp))
                    Txt(help,14,p.ink,lines=2)
                }
            }
            Txt("추가 제스처에는 Mac 키보드 권한이 필요합니다. 세 손가락을 위아래로 움직여 Mission Control 또는 앱 윈도우를 엽니다.",13,p.muted,lines=5)
        }
    },confirmButton={Button(onClick=close){Text("완료")}},dismissButton={
        TextButton(onClick={
            flags.keys.forEach{pref.set(it,it in defaults)}
            pref.set("cursorSpeed",50);pref.set("scrollSpeed",50)
            pref.set("keyHeight",100);pref.set("keyGap",0);pref.set("strength",3)
            pref.set("remoteStyle",0);pref.set("padShare",60)
        }){Text("기본값")}
    })
}
