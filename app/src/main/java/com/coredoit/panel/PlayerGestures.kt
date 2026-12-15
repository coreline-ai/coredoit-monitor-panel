package com.coredoit.panel

import android.os.SystemClock
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class Swipe { Ignore,Previous,Next,Exit,Queue,Brightness,Volume }
internal fun swipeKind(x:Float,y:Float,dx:Float,dy:Float):Swipe = when {
    x<.035f || x>.965f || y<.035f || y>.965f->Swipe.Ignore
    abs(dx)>abs(dy)->if(dx<0) Swipe.Next else Swipe.Previous
    dy>0 && (y<.24f || x in .43f.. .57f)->Swipe.Exit
    dy<0 && (y>.76f || x in .43f.. .57f)->Swipe.Queue
    x<.5f->Swipe.Brightness
    else->Swipe.Volume
}
internal val autoIntervals=listOf(0,5,10,30)
internal fun idleReady(idle:Long,seconds:Int)=seconds>0 && idle>=seconds*1000L

@Composable internal fun AutoExpand(activity:MainActivity,d:MusicDeck,nowPlaying:Boolean,expand:()->Unit){
    val active=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    val timeout=autoIntervals[d.settings.number("enterDelay")]
    val auto=d.settings.flag("autoFull",true)
    var last by remember {mutableStateOf(d.playing)}
    LaunchedEffect(d.playing,active,nowPlaying,timeout){
        val justStarted=!last && d.playing
        last=d.playing
        if(active && nowPlaying && d.playing) {
            if(justStarted && auto){expand();return@LaunchedEffect}
            if(timeout==0) return@LaunchedEffect
            val shown=SystemClock.elapsedRealtime()
            while(!idleReady(SystemClock.elapsedRealtime()-maxOf(shown,activity.lastTouch),timeout)) delay(250)
            expand()
        }
    }
}

internal fun Modifier.playerTouch(d:MusicDeck,tap:()->Unit,options:()->Unit,exit:()->Unit,
    queue:()->Unit,brightness:()->Float,light:(Float)->Unit):Modifier =
    pointerInput(d){detectTapGestures(onTap={tap()},onDoubleTap={d.playPause()},onLongPress={options()})}
    .pointerInput(d){
        var x=0f;var y=0f;var dx=0f;var dy=0f;var volume=0;var start=0f
        var kind=Swipe.Ignore
        detectDragGestures(onDragStart={
            x=it.x/size.width;y=it.y/size.height
            if(it.x<24.dp.toPx() || it.x>size.width-24.dp.toPx() || it.y>size.height-24.dp.toPx()) x=0f
            dx=0f;dy=0f;volume=d.settings.number("level",65);start=brightness();kind=Swipe.Ignore
        },onDragEnd={
            if(maxOf(abs(dx),abs(dy))>=48.dp.toPx()) when(kind){
                Swipe.Previous->d.previous()
                Swipe.Next->d.next()
                Swipe.Queue->queue()
                Swipe.Exit->exit()
                else->Unit
            }
        }) { _,pan->
            dx+=pan.x;dy+=pan.y
            if(kind==Swipe.Ignore && maxOf(abs(dx),abs(dy))>8.dp.toPx()) kind=swipeKind(x,y,dx,dy)
            when(kind){
                Swipe.Volume->d.level((volume-dy*120/size.height).toInt())
                Swipe.Brightness->light((start-dy/size.height).coerceIn(.02f,1f))
                else->Unit
            }
        }
    }
