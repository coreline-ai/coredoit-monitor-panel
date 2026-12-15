package com.coredoit.panel

import android.content.Context
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*

internal fun musicTime(ms:Long):String {
    val s=ms.coerceAtLeast(0)/1000
    return "${s/60}:"+ (s%60).toString().padStart(2,'0')
}
@androidx.room.Entity
internal data class Song(@androidx.room.PrimaryKey val uri:String,val title:String,val artist:String="",val album:String="",val genre:String="",val folder:String="",val format:String="")

internal object MusicHub {
    var current by mutableStateOf<MusicDeck?>(null)
    fun get(ctx:Context)=current ?: MusicDeck(ctx.applicationContext).also { current=it }
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MusicDeck(val ctx:Context):Player.Listener {
    var session:androidx.media3.session.MediaSession?=null
    val settings=Album(ctx.getSharedPreferences("player",0),"music")
    val database=androidx.room.Room.databaseBuilder(ctx,MusicDatabase::class.java,"music.db").build()
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val dsp=MusicAudio()
    val player=ExoPlayer.Builder(ctx,MusicRender(ctx,dsp)).build().apply {
        setAudioAttributes(AudioAttributes.DEFAULT,true)
        setHandleAudioBecomingNoisy(true)
        volume=settings.number("level",65)/100f
        addListener(this@MusicDeck)
    }
    val listening=Listening(this)
    val transitions=MusicTransitions(this)
    fun applySound(){
        dsp.tone=settings.tone()
        player.setPlaybackSpeed(listOf(.5f,.75f,1f,1.25f,1.5f,2f)[settings.number("speed",2)])
        player.skipSilenceEnabled=settings.flag("skip")
        transitions.update()
    }
    var queue by mutableStateOf<List<Song>>(emptyList())
    var song by mutableStateOf<Song?>(null)
    var playing by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
    private var failures=0
    private var counted=false
    override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){counted=false;transitions.changed(reason)}
    override fun onEvents(player:Player,events:Player.Events) {
        revision++
        transitions.update()
        playing=player.isPlaying
        listening.update(playing)
        song=queue.getOrNull(player.currentMediaItemIndex)
        if(playing) {
            failures=0
            if(!counted) song?.let {
                counted=true
                val key="plays/"+it.uri
                settings.set(key,settings.number(key)+1)
                settings.save("recent",(listOf(it.uri)+settings.list("recent")).distinct().take(100))
            }
        }
    }
    override fun onPlayerError(error:PlaybackException) {
        if(failures++==0) ctx.toast("재생할 수 없는 파일입니다. 코덱과 접근 권한을 확인하세요.")
        if(failures<queue.size && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
        } else player.pause()
    }
    fun play(items:List<Song>,start:Int,autoPlay:Boolean=true) {
        if(start !in items.indices) return
        queue=items.toList()
        failures=0
        player.setMediaItems(items.map {
            MediaItem.Builder().setUri(it.uri).setMediaId(it.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(it.title).setArtist(it.artist).setAlbumTitle(it.album).build()
            ).build()
        },start,0)
        if(autoPlay) resume()
    }
    fun resume(){
        if(queue.isEmpty()) return
        if(player.playbackState==Player.STATE_ENDED) player.seekTo(0,0)
        if(session==null) try { ctx.startService(android.content.Intent(ctx,MusicService::class.java)) }
        catch(e:IllegalStateException){ctx.toast("앱으로 돌아와 재생을 시작하세요.");return}
        applySound()
        player.prepare()
        player.play()
    }
    fun stop(){
        transitions.sleep(0)
        player.pause()
        player.stop()
        player.clearMediaItems()
        queue=emptyList();song=null
        ctx.stopService(android.content.Intent(ctx,MusicService::class.java))
    }
    fun toggle(){ if(player.playWhenReady && player.playbackState!=Player.STATE_ENDED) player.pause() else resume() }
    fun next(){ if(player.hasNextMediaItem()) player.seekToNextMediaItem() else if(queue.isNotEmpty()) player.seekTo(0,0) }
    fun previous(){ if(player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekTo(0L) }
    fun level(n:Int){
        val level=n.coerceIn(0,100)
        if(settings.number("level",65)!=level) settings.set("level",level)
        player.volume=level/100f
    }
    val builtins=builtInCovers.keys.toList().mapIndexed { i,r ->
        Song("android.resource://${ctx.packageName}/$r",moods[i],"Coredoit","Soundscapes","Ambient","내장","AAC · 32 kHz")
    }
    var songs by mutableStateOf(builtins)
    var indexed=false
    var loading by mutableStateOf(false)
    private var indexing:Job?=null
    fun refresh(){
        indexing?.cancel()
        indexing=scope.launch {
            loading=true
            try {
                if(songs==builtins) songs=database.songs().all()+builtins
                val files=musicTracks(ctx.contentResolver,MusicSource(1,0,settings.list("songs"),emptyList()))
                val dirs=musicTracks(ctx.contentResolver,MusicSource(2,0,emptyList(),settings.list("musicTrees")))
                val result=indexSongs(ctx,(files.tracks+dirs.tracks).distinctBy { it.uri },settings.flag("all"))
                database.songs().replace(result)
                songs=result+builtins
                indexed=true
                if(files.unavailable+dirs.unavailable>0) ctx.toast("빈 폴더 또는 접근할 수 없는 파일이 있습니다.")
            } catch(e:Exception){
                ensureActive()
                ctx.toast("라이브러리를 읽지 못했습니다. 파일 권한을 확인하세요.")
            } finally {if(isActive) loading=false}
        }
    }
}
