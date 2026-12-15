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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

internal val fullStyles=listOf("Premium","Immersive","Vinyl","Spectrum","Minimal")
internal fun centeredPlayer(style:Int,wide:Boolean)=!wide || style==1 || style==4
internal fun barGain(value:Float,sensitivity:Int)=(value*sensitivity/100f).coerceIn(0f,1f)

@Composable private fun Spectrum(d:MusicDeck,accent:Color,art:ImageBitmap?,active:Boolean) {
    val type=d.settings.number("specType")
    val sensitivity=d.settings.number("specSensitivity",110)
    val tint=listOf(accent,Color.White,Color(0xff7bf1d5),Color(0xffffb684))[d.settings.number("specColor")]
    val bins=remember {FloatArray(32)}
    var tick by remember {mutableIntStateOf(0)}
    DisposableEffect(active){ d.dsp.watching=active;onDispose {d.dsp.watching=false} }
    LaunchedEffect(active,d.playing,sensitivity){
        while(active) {
            if(!d.playing){bins.fill(0f);tick++;break}
            val raw=d.dsp.signal.bins
            for(i in bins.indices) {
                val v=barGain(raw[i],sensitivity)
                bins[i]+=(v-bins[i])*if(v>bins[i]) .54f else .21f
            }
            tick++
            delay(34)
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        if(art!=null) Image(art,null,Modifier.fillMaxSize(if(type==2).53f else .92f).clip(if(type==2) CircleShape else RoundedCornerShape(22.dp))
            .alpha(if(type==2)1f else .46f),contentScale=ContentScale.Crop)
        Canvas(Modifier.fillMaxSize()){
            tick
            val step=size.width/bins.size
            for(i in bins.indices){
                val v=bins[i]
                val x=step*(i+.5f)
                val amp=size.height*(.012f+v*.31f)
                if(type==2) rotate(i*360f/bins.size) {
                    val start=Offset(center.x,size.height*.18f)
                    drawLine(tint,start,start-Offset(0f,size.height*(.018f+v*.14f)),step*.45f,StrokeCap.Round)
                } else {
                    val base=if(type==0) size.height*.82f else center.y
                    drawLine(tint,Offset(x,base-amp),Offset(x,if(type==0) base else base+amp),step*.52f,StrokeCap.Round)
                }
            }
        }
    }
}

@Composable private fun RecordArt(art:ImageBitmap?,playing:Boolean,accent:Color){
    val speed by animateFloatAsState(if(playing) 1f else 0f,tween(1050),label="회전 가속")
    var angle by remember {mutableFloatStateOf(0f)}
    LaunchedEffect(playing) {
        var previous=withFrameNanos{it}
        while(playing || speed>0f){
            withFrameNanos { t ->
                angle=(angle+(t-previous).coerceAtMost(100000000L)*.000000036f*speed)%360f
                previous=t
            }
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        Box(Modifier.fillMaxSize(.945f).shadow(22.dp,CircleShape).clip(CircleShape).background(Color(0xff09090b)),contentAlignment=Alignment.Center){
            Canvas(Modifier.fillMaxSize()) {
                val dark=Color(0xff111114)
                drawCircle(Brush.sweepGradient(listOf(dark,Color(0xff47454c),dark,dark,Color(0xff414248),dark,dark)))
                repeat(110){i->drawCircle(Color.White.copy(if(i%11==0).17f else .067f),size.width*(.217f+i*.0025f),style=Stroke(1f))}
            }
            if(art!=null) Image(art,null,Modifier.fillMaxSize(.42f).graphicsLayer{rotationZ=angle}.clip(CircleShape),contentScale=ContentScale.Crop)
            Box(Modifier.size(10.dp).background(Color.Black,CircleShape))
        }
        Canvas(Modifier.fillMaxSize()){
            val pivot=Offset(size.width*.927f,size.height*.068f)
            drawCircle(Color(0xff202128),size.width*.055f,pivot)
            rotate(17f*speed,pivot){
                val tip=pivot+Offset(0f,size.height*.47f)
                drawLine(Color.Black.copy(.4f),pivot,tip+Offset(3f,12f),10.dp.toPx(),StrokeCap.Round)
                drawLine(Brush.horizontalGradient(listOf(Color.DarkGray,Color.White,Color.Gray),pivot.x-4.dp.toPx(),pivot.x+4.dp.toPx()),pivot,tip,8.dp.toPx(),StrokeCap.Round)
                drawLine(accent,tip,tip+Offset(-8.dp.toPx(),16.dp.toPx()),11.dp.toPx(),StrokeCap.Round)
            }
            drawCircle(Color.LightGray,size.width*.032f,pivot)
            drawCircle(Color.Gray,size.width*.018f,pivot)
        }
    }
}

@Composable internal fun PlayerStage(d:MusicDeck,song:Song?,art:Art?,style:Int,wide:Boolean,visible:Boolean,
    time:Long,coverModifier:Modifier) {
    val accent=art?.accent ?: Color.White
    val center=centeredPlayer(style,wide)
    val active=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    val scale by animateFloatAsState(if(d.playing)1f else .954f,tween(480),label="표지 크기")
    val shift=if(style==4) ((time/300000L)%5-2).toInt()*4 else 0
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=if(wide) 44.dp else 20.dp,vertical=if(visible)66.dp else 20.dp)) {
        val side=when {
            style==4->minOf(maxWidth*.4f,maxHeight*.24f)
            !center->minOf(maxWidth*.427f,maxHeight*.92f)
            else->minOf(maxWidth*.79f,maxHeight*(if(visible) .50f else .77f))
        }
        val cover:@Composable ()->Unit={
            Box(Modifier.size(side).then(coverModifier),contentAlignment=Alignment.Center){
                when(style){
                    2->RecordArt(art?.cover,d.playing && active,accent)
                    3->Spectrum(d,accent,art?.cover,active)
                    else->Crossfade(art?.cover,animationSpec=tween(720),label="커버 교체"){ bitmap ->
                        if(bitmap!=null) Image(bitmap,null,Modifier.fillMaxSize().graphicsLayer{scaleX=scale;scaleY=scale}
                            .shadow(24.dp,RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)),contentScale=ContentScale.Crop)
                    }
                }
            }
        }
        if(!center) {
            Row(Modifier.fillMaxSize().padding(horizontal=maxWidth*.037f),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.weight(.45f),contentAlignment=Alignment.CenterStart){cover()}
                Column(Modifier.weight(.55f).padding(start=this@BoxWithConstraints.maxWidth*.071f).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.Center){
                    SongCaption(song,accent)
                    AnimatedVisibility(visible){Column{Spacer(Modifier.height(15.dp));FullControls(d,accent)}}
                }
            }
        } else {
            Column(Modifier.fillMaxSize().offset(y=shift.dp).verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(10.dp,Alignment.CenterVertically)){
                if(style==4) Text(date(time,"HH:mm"),color=Color.White,fontSize=40.sp,fontWeight=FontWeight.Light)
                cover()
                Box(Modifier.widthIn(max=540.dp)){SongCaption(song,accent,true,true)}
                AnimatedVisibility(visible){
                    if(wide && (style==1 || style==4)) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(24.dp)){
                        DiscButton(Icons.Rounded.SkipPrevious,"이전 곡",34){d.previous()}
                        DiscButton(if(d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,"재생 전환",32,Color.Black,Color.White,60){d.playPause()}
                        DiscButton(Icons.Rounded.SkipNext,"다음 곡",34){d.next()}
                    } else Box(Modifier.widthIn(max=460.dp)){FullControls(d,accent,true)}
                }
            }
        }
    }
}
