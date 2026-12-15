package com.coredoit.panel

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlin.math.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.os.SystemClock
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal fun playerWide(w:Int,h:Int)=w>=620 && w>h
@Composable internal fun FullPlayer(s:BoardState,d:MusicDeck,exit:()->Unit) {
    val activity=LocalContext.current as MainActivity
    val a=d.settings
    LaunchedEffect(d){
        if(d.queue.isEmpty() && a.flag("restoreFull") && a.list("recent").isNotEmpty()){
            val songs=d.database.songs().all()+d.builtins
            val index=songs.indexOfFirst{it.uri==a.list("recent").firstOrNull()}
            if(d.queue.isEmpty() && index>=0) d.play(songs,index,false)
        }
    }
    val song=d.song ?: d.songs.firstOrNull()
    val saved=a.get("backdrop")
    val prefs=remember(saved){readBackdrop(saved)}
    val hour=java.time.LocalTime.now().hour
    val gallery by produceState<List<Photo>?>(null,prefs.type,hour){
        value=null
        if(prefs.type==4){
            val book=Albums(activity.getSharedPreferences("gallery",0),activity.getSharedPreferences("player",0))
            val album=book.album(book.active(hour))
            val library=scanGallery(activity.contentResolver,album.selection())
            value=visiblePhotos(library.photos,album.list(album.excluded))
        }
    }
    val uri=if(prefs.type==4) gallery?.takeIf{ it.isNotEmpty() }?.let{
        it[Math.floorMod(song?.uri.hashCode(),it.size)].uri
    }.orEmpty() else prefs.uri
    val cache=remember {ArtCache(activity.applicationContext)}
    val art by produceState<Art?>(null,song,prefs.type,prefs.blur,prefs.tint,uri,gallery==null){
        if(prefs.type!=4 || gallery!=null) value=cache.load(song,prefs.copy(uri=uri))
    }
    LaunchedEffect(art?.fallback){
        if(art?.fallback==true) activity.toast("배경 사진을 열 수 없어 앨범 표지를 표시합니다.")
    }
    var panel by rememberSaveable{mutableIntStateOf(0)}
    val accent=art?.accent ?: Color.White
    var visible by remember {mutableStateOf(true)}
    val style=a.number("fullStyle")
    val timeout=autoIntervals[a.number("hideDelay",if(style==1)1 else 2)]
    val active=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    var brightness by remember{mutableFloatStateOf(-1f)}
    val original=remember{activity.window.attributes.screenBrightness}
    val rules=s.options.rules
    val night=GallerySlot("",rules.from,rules.until).contains(java.time.LocalTime.now().hour)
    val nightDim=night && a.flag("nightDim",true)
    val light=when {
        brightness>=0f->brightness
        style==4->.12f
        nightDim->.3f
        else->original
    }
    LaunchedEffect(active,visible,timeout,panel,d.playing,style){
        if(active && visible && timeout>0 && panel==0 && d.playing){
            val start=SystemClock.elapsedRealtime()
            while(!idleReady(SystemClock.elapsedRealtime()-maxOf(start,activity.lastTouch),timeout)) delay(250)
            visible=false
        }
    }
    val keep=s.options.keep || a.flag("fullAwake",true) || (s.data.plugged && a.flag("chargeAwake"))
    LaunchedEffect(keep,light){activity.keepScreen(keep);activity.brightness(light)}
    BackHandler(onBack=exit)
    DisposableEffect(activity){
        val bars=WindowCompat.getInsetsController(activity.window,activity.window.decorView)
        val old=bars.systemBarsBehavior
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity.brightness(original)
            activity.keepScreen(s.options.keep)
            bars.systemBarsBehavior=old
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    val tap={visible=!visible}
    val options={panel=3}
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).playerTouch(d,tap,options,exit,{panel=1},
        { if(brightness>=0f) brightness else if(activity.window.attributes.screenBrightness>=0f) activity.window.attributes.screenBrightness else .55f },
        {brightness=it})){
        PlayerBackground(art,prefs)
        val wide=playerWide(maxWidth.value.toInt(),maxHeight.value.toInt())
        if(style==4) Box(Modifier.fillMaxSize().background(Color.Black.copy(.7f)))
        PlayerStage(d,song,art,style,wide,visible,s.data.time,Modifier.pointerInput(song){
            detectTapGestures(onTap={tap()},onDoubleTap={song?.let{a.star(it)}},onLongPress={options()})
        })
        if(visible){
        val star=song?.uri in d.settings.list("stars")
        val pop by animateFloatAsState(if(star)1.12f else 1f,spring(.32f),label="즐겨찾기")
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal=24.dp,vertical=14.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            DiscButton(Icons.Rounded.KeyboardArrowDown,"전체 화면 종료",32,background=Color.White.copy(.10f),click=exit)
            Text("NOW PLAYING",letterSpacing=3.sp,color=Color.White.copy(.82f),fontSize=12.sp,fontWeight=FontWeight.SemiBold)
            Box(Modifier.scale(pop)){DiscButton(if(star) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,"즐겨찾기",25,
                if(star)Color(0xffff8797) else Color.White,Color.White.copy(.10f)){song?.let{d.settings.star(it)}}}
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=24.dp,vertical=12.dp),
            verticalAlignment=Alignment.CenterVertically){
            DiscButton(Icons.Rounded.GraphicEq,"음향 설정"){panel=2}
            Txt("EQ",13,Color.White)
            Spacer(Modifier.weight(1f))
            DiscButton(Icons.AutoMirrored.Rounded.QueueMusic,"재생 대기열"){panel=1}
            DiscButton(Icons.Rounded.Tune,"화면 설정"){panel=3}
        }
        }
        FullSheet(d,panel,{panel=0;visible=true}){
            PlayerOptions(a,prefs){panel=0;visible=true}
        }
    }
}
