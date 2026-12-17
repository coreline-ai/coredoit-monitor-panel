package com.coredoit.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable internal fun MiniMusic(s:BoardState,modifier:Modifier=Modifier,tile:Boolean=false,onOpen:(()->Unit)?=null){
    val d=MusicHub.current
    if(!tile && d?.song==null) return
    var folded by rememberSaveable {mutableStateOf(false)}
    val open=onOpen ?: {s.goto(Page.Music)}
    val m=modifier.background(p.surface,MaterialTheme.shapes.medium).clickable{open()}.pointerInput(Unit){
        var distance=0f
        detectVerticalDragGestures(onDragStart={distance=0f},onDragEnd={
            if(distance< -30.dp.toPx()) open()
            if(distance>30.dp.toPx()) folded=true
        }){_,dy->distance+=dy}
    }
    Column(m,verticalArrangement=Arrangement.Center){
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
            Glyph(Icons.Rounded.MusicNote,p.accent,20)
            Txt(d?.song?.title ?: "뮤직 플레이어",15,p.ink,Modifier.weight(1f).padding(horizontal=8.dp))
            if(d?.song!=null){
                if(!folded) Key(Icons.Rounded.SkipPrevious,"이전 곡"){d.previous()}
                Key(if(d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,"재생 전환"){d.toggle()}
                if(!folded) Key(Icons.Rounded.SkipNext,"다음 곡"){d.next()}
                if(folded) Key(Icons.Rounded.ExpandLess,"펼치기"){folded=false}
                Key(Icons.Rounded.Close,"재생 종료"){d.stop()}
            }
        }
    }
}

internal fun galleryPolicy(active:Boolean,choice:Int)=if(active) choice else if(choice==2) 2 else 1

@Composable internal fun galleryAudio(s:BoardState,a:Album,paused:Boolean,muted:Boolean,controls:Boolean):String? {
    val d=MusicHub.current
    val ctx=LocalContext.current
    val prefs=remember{Album(ctx.getSharedPreferences("player",0),"music")}
    var policy by rememberSaveable { mutableIntStateOf(galleryPolicy(d?.player?.playWhenReady==true,prefs.number("gallery"))) }
    if(policy==3) AlertDialog(onDismissRequest={policy=0},title={Text("갤러리 음악 선택")},
        text={Column{listOf("플레이어 유지","앨범 음악","무음").forEachIndexed { i,label ->
            TextButton(onClick={policy=i}){Text(label)}
        }}},confirmButton={})
    DisposableEffect(policy,d){
        val resume=policy==1 && d?.player?.playWhenReady==true
        if(policy==1 || policy==2) d?.player?.pause()
        onDispose { if(resume && d.song!=null && !d.player.playWhenReady) d.resume() }
    }
    if(policy==0 && d!=null && controls) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        MiniMusic(s,Modifier.safeDrawingPadding().padding(12.dp).widthIn(max=480.dp))
    }
    return if(policy==1 && a.flag("music") && d?.playing!=true) gallerySound(a,s.options.rules,paused,muted) else null
}
