package com.coredoit.panel

import androidx.core.net.toUri

import android.content.Context
import android.media.*
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.time.LocalTime

private val musicAttributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

private class SoundSession(val ctx:Context,val album:Album,val rules:Rules,val report:(String)->Unit) {
    private val audio=ctx.getSystemService(AudioManager::class.java)
    private var focus=AudioManager.AUDIOFOCUS_GAIN
    private val request=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(musicAttributes)
        .setOnAudioFocusChangeListener { focus=it }
        .setWillPauseWhenDucked(true).build()

    suspend fun play(tracks:List<Track>,paused:()->Boolean) {
        if(tracks.isEmpty()) { report("재생 가능한 음악이 없습니다");return }
        if(audio.requestAudioFocus(request)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            report("오디오 사용 중 · 음악을 다시 켜세요")
            return
        }
        try {
            var failed=0
            var index=0
            while(currentCoroutineContext().isActive && focus!=AudioManager.AUDIOFOCUS_LOSS) {
                val track=tracks[index]
                val success=try {
                    playOne(track,tracks.size==1,paused)
                } catch(e:Exception) {
                    currentCoroutineContext().ensureActive()
                    false
                }
                failed=if(success) 0 else failed+1
                if(failed>=tracks.size) { report("음악을 열 수 없습니다 · 파일과 접근 권한을 확인하세요");return }
                index=(index+1)%tracks.size
            }
            report("다른 앱에서 오디오 사용 중")
        } finally {
            audio.abandonAudioFocusRequest(request)
        }
    }

    private suspend fun playOne(track:Track,loop:Boolean,paused:()->Boolean):Boolean {
        val player=MediaPlayer()
        var gain=0f
        val fade=album.flag("musicFade",true)
        val end=CompletableDeferred<Boolean>()
        var started=false
        try {
            player.setAudioAttributes(musicAttributes)
            player.setOnErrorListener { _,_,_ -> end.complete(false);true }
            player.setOnCompletionListener { end.complete(true) }
            withContext(Dispatchers.IO) {
                if(track.resource!=0) ctx.resources.openRawResourceFd(track.resource).use { player.setDataSource(it) }
                else player.setDataSource(ctx,track.uri.toUri())
                player.prepare()
            }
            if(end.isCompleted) return false
            player.isLooping=loop
            player.setVolume(0f,0f)
            var lastStatus=""
            while(!end.isCompleted) {
                val canPlay=focus==AudioManager.AUDIOFOCUS_GAIN && !paused()
                if(focus==AudioManager.AUDIOFOCUS_LOSS) return true
                val target=if(canPlay) musicGain(album.number("musicVolume",30),album.flag("musicNight",true),
                    LocalTime.now().hour,rules.from,rules.until) else 0f
                gain=if(!fade || focus!=AudioManager.AUDIOFOCUS_GAIN) target else
                    gain+(target-gain).coerceIn(-.06f,.024f)
                player.setVolume(gain,gain)
                if(canPlay && !started) { player.start();started=true }
                if(!canPlay && started && gain<=0f) { player.pause();started=false }
                val status=if(canPlay) "♫ "+track.title else "음악 일시정지"
                if(status!=lastStatus) { report(status);lastStatus=status }
                delay(if(gain==target) 150 else 40)
            }
            return end.await()
        } finally {
            try {
                if(fade && started && !end.isCompleted && gain>0 && focus==AudioManager.AUDIOFOCUS_GAIN) {
                    withContext(NonCancellable) {
                        for(i in 9 downTo 0) {
                            if(end.isCompleted || focus!=AudioManager.AUDIOFOCUS_GAIN) break
                            player.setVolume(gain*i/10,gain*i/10)
                            delay(35)
                        }
                    }
                }
            } finally { player.release() }
        }
    }
}

@Composable internal fun gallerySound(album:Album,rules:Rules,paused:Boolean,muted:Boolean,preview:Boolean=false):String {
    val context=LocalContext.current.applicationContext
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val resumed=lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    val source=album.musicSource()
    val minutes=if(preview) 0 else sleepMinutes[album.number("musicTimer")]
    val start=rememberSaveable(album.id){SystemClock.elapsedRealtime()}
    val deadline=sleepDeadline(start,minutes)
    var expired by remember(deadline){mutableStateOf(false)}
    var status by remember(source){mutableStateOf("")}
    val pauseNow by rememberUpdatedState(paused)
    LaunchedEffect(deadline) {
        if(deadline!=null) {
            delay((deadline-SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            expired=true
        }
    }
    LaunchedEffect(source,resumed,muted,expired) {
        if(!resumed || muted || expired) return@LaunchedEffect
        status="음악 준비 중"
        val playlist=musicTracks(context.contentResolver,source)
        SoundSession(context,album,rules){status=it}.play(playlist.tracks){pauseNow}
    }
    return when {
        expired->"취침 타이머 종료"
        muted->"음악 꺼짐"
        else->status
    }
}
