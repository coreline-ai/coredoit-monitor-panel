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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.ui.window.Dialog

internal fun positionAt(fraction:Float,duration:Long)=(fraction.coerceIn(0f,1f)*duration.coerceAtLeast(0)).roundToLong()
internal fun MusicDeck.playPause(){ if(queue.isEmpty()) play(songs,0) else toggle() }

@Composable internal fun DiscButton(icon:ImageVector,desc:String,size:Int=26,tint:Color=Color.White,
    background:Color=Color.Transparent,diameter:Int=48,click:()->Unit) {
    IconButton(onClick=click,modifier=Modifier.size(diameter.dp).background(background,CircleShape)){
        Icon(icon,desc,Modifier.size(size.dp),tint=tint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SlimSeek(value:Float,modifier:Modifier,accent:Color,change:(Float)->Unit,finish:()->Unit={}) {
    Slider(value.coerceIn(0f,1f),change,modifier.height(42.dp),onValueChangeFinished=finish,
        thumb={Box(Modifier.size(12.dp).background(Color.White,CircleShape))},
        track={Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(.24f))){
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f,1f)).background(accent))
        }})
}

@Composable internal fun SongCaption(song:Song?,accent:Color,center:Boolean=false,small:Boolean=false) {
    Column(Modifier.fillMaxWidth(),horizontalAlignment=if(center) Alignment.CenterHorizontally else Alignment.Start){
        Text(song?.title ?: "음악 선택",Modifier.basicMarquee(iterations=Int.MAX_VALUE),color=Color.White,
            fontWeight=FontWeight.Bold,fontSize=(if(small)26 else 38).sp,maxLines=1)
        Spacer(Modifier.height(5.dp))
        Text(listOfNotNull(song?.artist,song?.album).filter{it.isNotBlank()}.joinToString("  ·  ").ifBlank{"내 라이브러리"},
            Modifier.basicMarquee(),fontSize=(if(small)16 else 21).sp,color=Color.White.copy(.78f),maxLines=1)
        if(!small && !song?.format.isNullOrEmpty()) Text(song.format,Modifier.padding(top=12.dp),color=accent,
            fontSize=13.sp,fontWeight=FontWeight.SemiBold,letterSpacing=.8.sp,maxLines=1)
    }
}

@Composable internal fun FullControls(d:MusicDeck,accent:Color,compact:Boolean=false) {
    d.revision
    val player=d.player
    val duration=player.duration.coerceAtLeast(0)
    val resumed=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    var elapsed by remember(d.song){mutableLongStateOf(0L)}
    var seek by remember(d.song){mutableStateOf<Float?>(null)}
    LaunchedEffect(d.playing,d.revision,resumed){
        do { elapsed=player.currentPosition;delay(250) }while(d.playing && resumed)
    }
    val volume=d.settings.number("level",65)
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
        val position=seek ?: (elapsed.toFloat()/duration.coerceAtLeast(1))
        SlimSeek(position,Modifier.fillMaxWidth(),accent,{seek=it}){
            if(duration>0) seek?.let{player.seekTo(positionAt(it,duration))}
            seek=null
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Txt(musicTime(seek?.let{positionAt(it,duration)} ?: elapsed),13,if(seek!=null) accent else Color.White.copy(.76f))
            Txt(musicTime(duration),13,Color.White.copy(.76f))
        }
        Spacer(Modifier.height(if(compact) 5.dp else 18.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            val inactive=Color.White.copy(.62f)
            DiscButton(Icons.Rounded.Shuffle,"셔플",23,if(player.shuffleModeEnabled)accent else inactive){player.shuffleModeEnabled=!player.shuffleModeEnabled}
            DiscButton(Icons.Rounded.SkipPrevious,"이전 곡",40){d.previous()}
            DiscButton(if(d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(d.playing)"일시정지" else "재생",40,
                Color(0xff1d1b20),Color.White,if(compact)60 else 72){d.playPause()}
            DiscButton(Icons.Rounded.SkipNext,"다음 곡",40){d.next()}
            DiscButton(if(player.repeatMode==1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,"반복",23,
                if(player.repeatMode!=0)accent else inactive){player.repeatMode=(player.repeatMode+1)%3}
        }
        Spacer(Modifier.height(if(compact) 2.dp else 17.dp))
        Row(Modifier.fillMaxWidth(.92f),verticalAlignment=Alignment.CenterVertically){
            DiscButton(Icons.AutoMirrored.Rounded.VolumeDown,"음량 줄이기",20){d.level(volume-5)}
            SlimSeek(volume/100f,Modifier.weight(1f),Color.White.copy(.92f),{d.level((it*100).roundToInt())})
            DiscButton(Icons.AutoMirrored.Rounded.VolumeUp,"음량 올리기",20){d.level(volume+5)}
        }
    }
}

@Composable internal fun FullSheet(d:MusicDeck,panel:Int,close:()->Unit,options:@Composable ()->Unit) {
    if(panel==0) return
    Dialog(onDismissRequest=close){
        Column(Modifier.fillMaxWidth().fillMaxHeight(.86f).clip(RoundedCornerShape(28.dp)).background(p.surface.copy(.97f)).padding(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Txt(when(panel){1->"재생 대기열";2->"음향 설정";else->"화면 설정"},20,p.ink,Modifier.weight(1f))
                Key(Icons.Rounded.Close,"닫기",click=close)
            }
            when(panel) {
                1->{
                    val queue=d.queue.ifEmpty{d.songs}
                    LazyColumn {
                        itemsIndexed(queue){ i,song->
                            Row(Modifier.fillMaxWidth().clickable{
                                if(d.queue.isEmpty()) d.play(queue,i) else {d.player.seekTo(i,0);d.resume()}
                                close()
                            }.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
                                Cover(song,Modifier.size(46.dp).clip(RoundedCornerShape(7.dp)))
                                Column(Modifier.weight(1f).padding(start=12.dp)){
                                    Txt(song.title,16,if(song==d.song)p.accent else p.ink)
                                    Txt(song.artist,13,p.muted)
                                }
                                if(song==d.song) Glyph(Icons.Rounded.Equalizer,p.accent,22)
                            }
                        }
                    }
                }
                2->MusicSettings(d,Modifier.weight(1f))
                else->options()
            }
        }
    }
}
