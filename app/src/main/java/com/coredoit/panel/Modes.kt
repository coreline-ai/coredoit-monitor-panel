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

import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

val extraModes=listOf(Page.Mac,Page.Desk,Page.Gallery,Page.Music,Page.Night,Page.Car,Page.Launcher,Page.Auto)
val startModes=listOf(Page.Dash,Page.Device,Page.Power,Page.Net,Page.Desk,Page.Gallery,Page.Music,Page.Night,Page.Car,Page.Launcher)
fun startPage(r:Rules)=startModes.find { it.name==r.start } ?: Page.Dash
val nightPalette=Palette("야간",Color.Black,Color(0xff140f10),Color(0xffed9876),Color(0xffffcfaf),Color(0xffac8776))

@Composable fun ModeChooser(page:Page, close:()->Unit, choose:(Page)->Unit){
    val modes=listOf(
        Triple(Page.Dash,"대시보드","내 위젯과 빠른 제어"),
        Triple(Page.Device,"성능","CPU · GPU · 온도"),
        Triple(Page.Power,"배터리","충전 기록과 건강도"),
        Triple(Page.Net,"네트워크","연결 품질과 속도 검사"),
        Triple(Page.Desk,"탁상시계","시간과 기기 상태"),
        Triple(Page.Music,"뮤직 플레이어","내 음악과 플레이리스트"),
        Triple(Page.Gallery,"갤러리","사진과 폴더 · 디지털 액자"),
        Triple(Page.Mac,"Mac Companion","Mac 상태 · 컨트롤 패드"),
        Triple(Page.Night,"야간 시계","눈부심을 줄인 화면"),
        Triple(Page.Car,"차량 모드","큰 버튼과 미디어"),
        Triple(Page.Launcher,"런처","즐겨찾기와 기본 홈"),
        Triple(Page.Insights,"분석","저장공간과 앱 사용"),
        Triple(Page.Auto,"자동화","조건별 동작과 플로팅"))
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp),contentAlignment=Alignment.Center) {
            val columns=if(maxWidth>=610.dp)2 else 1
            Plate(Modifier.widthIn(max=776.dp).fillMaxWidth().heightIn(max=maxHeight)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Txt("화면 모드",23,p.ink,Modifier.weight(1f),FontWeight.Bold)
                    Key(Icons.Rounded.Close,"닫기",click=close)
                }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                    modes.chunked(columns).forEachIndexed { i, group ->
                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            group.forEachIndexed { j,(target,title,info)->
                                val active=target==page
                                val color=tint(tones[(i*columns+j)%tones.size])
                                val shape=RoundedCornerShape(15.dp)
                                Row(Modifier.weight(1f).heightIn(min=76.dp).clip(shape)
                                    .background(if(active)p.accent.copy(.12f) else p.secondary)
                                    .border(1.dp,if(active)p.accent else Color.Transparent,shape)
                                    .clickable {choose(target)}.padding(horizontal=16.dp,vertical=10.dp),
                                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                                    Glyph(target.icon,color,26)
                                    Column(Modifier.weight(1f)){
                                        Txt(title,16,p.ink,weight=FontWeight.SemiBold)
                                        Txt(info,13,p.muted)
                                    }
                                    if(active) Glyph(Icons.Rounded.Check,p.accent,18)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun secondClock(): Long {
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val time by produceState(System.currentTimeMillis(),owner){
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(true) {value=System.currentTimeMillis();delay(1000L-value%1000)}
        }
    }
    return time
}

@Composable fun DeskClock(s:BoardState,night:Boolean){
    val activity=LocalContext.current as MainActivity
    DisposableEffect(night,activity) {
        val old=activity.window.attributes.screenBrightness
        if(night) activity.brightness(.07f)
        onDispose { if(night) activity.brightness(old) }
    }
    val now=secondClock()
    val sec=(now/1000%60).toInt()
    val data=s.data
    val accent=p.accent
    val track=p.line
    val base=p.bg
    val time=date(now,"HH:mm")
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(p.radius.dp))
        .background(if(night)Brush.verticalGradient(listOf(base,base)) else Brush.linearGradient(listOf(lerp(base,accent,.10f),p.surface,base))),
        contentAlignment=Alignment.Center) {
        val scale=LocalDensity.current.fontScale
        val digits=(min(maxWidth.value/4.6f,maxHeight.value/2.75f)/scale).toInt().coerceIn(30,212)
        val roomy=maxHeight>=380.dp
        val clockWidth=maxWidth
        Column(Modifier.fillMaxWidth().offset(y=(((now/MINUTE)%5-2)*3).toInt().dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Txt(date(now,"yyyy년  M월 d일   EEEE"),if(roomy)23 else 15,accent,weight=FontWeight.Medium)
            Row(verticalAlignment=Alignment.CenterVertically){
                Txt(time,digits,p.ink,weight=FontWeight.Medium,mono=true)
                if (!night && clockWidth>480.dp) {
                    Spacer(Modifier.width(20.dp))
                    Txt(date(now,"ss"),(digits*.32f).toInt(),accent,weight=FontWeight.Normal,mono=true)
                }
            }
            if(!night) Canvas(Modifier.fillMaxWidth(.72f).height(12.dp)){
                for(i in 0..59){
                    val h=if(i%5==0)size.height else size.height*.42f
                    val x=size.width*i/59
                    drawLine(if(i<=sec)accent else track,Offset(x,0f),Offset(x,h),2.dp.toPx(),StrokeCap.Round)
                }
            }
            if(roomy)Spacer(Modifier.height(36.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(if(clockWidth>=720.dp)28.dp else 12.dp),verticalAlignment=Alignment.CenterVertically) {
                val size=if(clockWidth>=720.dp)20 else 14
                Txt((data.level?.let { "$it%" } ?: "—")+"  "+data.source,size,p.ink,weight=FontWeight.Medium)
                Txt(temp(data.temp),size,p.muted)
                if(!night && clockWidth>=720.dp){
                    Txt("CPU  "+(data.perf.cpuLoad?.let{"약 $it%"} ?: "—"),size,p.muted)
                    Txt("RAM  "+(data.ramPercent?.let{"$it%"} ?: "—"),size,p.muted)
                }
            }
            val mac=LocalMac.current
            if(mac.settings.flag("overlay")) mac.summary()?.let {Txt(it,16,accent)}
            if(roomy && !night) {
                Spacer(Modifier.height(30.dp))
                Choice("화면 유지",on=s.options.keep,icon=Icons.Rounded.LightMode) { s.change(s.options.copy(keep=!s.options.keep)) }
            }
        }
    }
}

@Composable fun CarView(s:BoardState){
    val ctx=LocalContext.current
    val audio=remember {ctx.getSystemService(AudioManager::class.java)}
    val time=secondClock()
    ScrollBody{
        Plate(Modifier.fillMaxWidth(),p.accent){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(20.dp)){
                Txt(date(time,"HH:mm"),if(LocalCompact.current)42 else 74,p.ink,weight=FontWeight.Bold,mono=true)
                Column(Modifier.weight(1f)){
                    Txt(date(time,"M월 d일 E요일"),20,p.ink,weight=FontWeight.Medium)
                    Txt((s.data.level?.let { "$it%  ·  " } ?: "")+s.data.source,16,p.accent)
                }
                if(!LocalCompact.current) Txt("조작은 정차한 상태에서만 하세요.",14,p.muted)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
            listOf(Triple(Icons.Rounded.SkipPrevious,"이전 곡",KeyEvent.KEYCODE_MEDIA_PREVIOUS),
                Triple(Icons.Rounded.PlayArrow,"재생 / 일시 정지",KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
                Triple(Icons.Rounded.SkipNext,"다음 곡",KeyEvent.KEYCODE_MEDIA_NEXT)).forEach { (icon,label,key)->
                Box(Modifier.weight(1f).height(118.dp).clip(RoundedCornerShape(20.dp)).background(p.surface)
                    .clickable {
                        runCatching { listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP).forEach { audio.dispatchMediaKeyEvent(KeyEvent(it,key)) } }
                            .onFailure { ctx.toast("미디어 앱을 확인하세요.") }
                    },contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally){
                        Glyph(icon,p.accent,48,label)
                        Txt(label,if(LocalCompact.current)13 else 18,p.ink)
                    }
                }
            }
        }
        FavoriteGrid(s)
    }
}
