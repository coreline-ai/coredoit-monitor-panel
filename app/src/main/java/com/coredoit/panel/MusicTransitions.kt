package com.coredoit.panel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*
import kotlin.math.*

// The main player owns audio focus and media controls throughout the overlap.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MusicTransitions(private val d:MusicDeck) {
    private val p get()=d.player
    private var overlap:Job?=null
    private var timer:Job?=null
    private var stopAfter=0
    private var lastAlbum=""
    var label by androidx.compose.runtime.mutableStateOf("꺼짐")
        private set

    fun sleep(mode:Int){
        timer?.cancel()
        stopAfter=mode
        lastAlbum=d.song?.album.orEmpty()
        label=when(mode){0->"꺼짐";1->"현재 곡 종료";2->"앨범 종료";else->"$mode 분"}
        if(mode>2) timer=d.scope.launch {delay(mode*60000L);p.pause();sleep(0)}
    }
    fun changed(reason:Int){
        if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && stopAfter==2) lastAlbum=d.queue.getOrNull(p.currentMediaItemIndex)?.album.orEmpty()
        if(reason!=Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason!=Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
        val next=d.queue.getOrNull(p.currentMediaItemIndex)
        if(stopAfter==1 || (stopAfter==2 && (next?.album!=lastAlbum || p.currentMediaItemIndex==0 || reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT))){
            p.pause();sleep(0)
        }
    }
    fun update() {
        if(!p.isPlaying || d.settings.number("fade")==0) {
            overlap?.cancel()
            if(p.playbackState==Player.STATE_ENDED && stopAfter in 1..2) sleep(0)
            return
        }
        if(overlap?.isActive==true || d.settings.number("fade")==0) return
        overlap=d.scope.launch {
            while(p.isPlaying && d.settings.number("fade")>0) {
                delay(180)
                val window=d.settings.number("fade")*1000L
                val left=p.duration-p.currentPosition
                val next=p.nextMediaItemIndex
                if(next<0 || next==p.currentMediaItemIndex || p.repeatMode==Player.REPEAT_MODE_ONE || p.duration<2*window || left !in 450..window ||
                    stopAfter in 1..2 || p.shuffleModeEnabled || p.playbackParameters.speed!=1f) continue
                blend(next,window)
            }
        }
    }
    private suspend fun blend(next:Int,window:Long){
        val start=p.currentMediaItemIndex
        val audio=MusicAudio().apply {tone=d.dsp.tone}
        val incoming=ExoPlayer.Builder(d.ctx,MusicRender(d.ctx,audio)).build()
        val item=p.getMediaItemAt(next)
        fun normal()=d.settings.number("level",65)/100f
        try {
            incoming.volume=0f
            incoming.setMediaItem(item)
            incoming.prepare()
            incoming.play()
            while(p.isPlaying && p.currentMediaItemIndex==start && p.nextMediaItemIndex==next &&
                p.duration-p.currentPosition in 0..window && incoming.playerError==null && stopAfter !in 1..2){
                if(incoming.isPlaying){
                    val fraction=fadeFraction(p.duration-p.currentPosition,window)
                    p.volume=normal()*cos(fraction*PI/2).toFloat()
                    incoming.volume=normal()*sin(fraction*PI/2).toFloat()
                    if(p.duration-p.currentPosition<=110L){
                        p.seekTo(next,incoming.currentPosition)
                        break
                    }
                }
                delay(35)
            }
        } finally {
            incoming.release()
            p.volume=normal()
        }
    }
}
