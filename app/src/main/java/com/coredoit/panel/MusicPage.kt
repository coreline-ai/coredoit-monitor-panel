package com.coredoit.panel

import androidx.core.net.toUri

import android.content.*
import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

@Composable internal fun MusicPage(s:BoardState,expand:()->Unit) {
    val ctx=LocalContext.current
    val deck=remember { MusicHub.get(ctx) }
    val a=deck.settings
    val permission=if(android.os.Build.VERSION.SDK_INT>=33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        if(it){a.set("all",true);deck.refresh()} else ctx.toast("파일 또는 폴더 선택도 가능합니다.")
    }
    deck.revision
    LaunchedEffect(deck){ if(!deck.indexed && !deck.loading) deck.refresh() }
    fun add(key:String,values:List<Uri>) {
        deck.scope.launch {
            val paths=withContext(Dispatchers.IO) {
                values.mapNotNull { uri -> runCatching {
                    ctx.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    uri.toString()
                }.getOrNull() }
            }
            if(paths.size<values.size) ctx.toast("일부 파일의 읽기 권한을 저장하지 못했습니다.")
            a.save(key,a.list(key)+paths)
            deck.refresh()
        }
    }
    val files=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){add("songs",it)}
    val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){it?.let { add("musicTrees",listOf(it)) }}
    var tab by rememberSaveable {mutableIntStateOf(if(deck.song==null) 1 else 0)}
    AutoExpand(ctx as MainActivity,deck,tab==0,expand)
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Choice("재생 중",on=tab==0){tab=0}
            Choice("라이브러리",on=tab==1){tab=1}
            Choice("전체 화면",icon=Icons.Rounded.Fullscreen,click=expand)
            Choice("음향 설정",on=tab==2){tab=2}
            Choice("통계",on=tab==3){tab=3}
            val companion=LocalMac.current
            if(companion.live) Choice("Mac 제어"){companion.openMusic=true;s.goto(Page.Mac)}
            if(tab==0) {
                listOf("Hi-Fi","LP","스펙트럼","미니멀","갤러리").forEachIndexed { i,name->
                    Choice(name,on=a.number("art")==i){a.set("art",i)}
                }
            } else if(tab==1) {
            Choice("기기 음악",on=a.flag("all")){
                if(a.flag("all")) {a.set("all",false); deck.refresh()} else request.launch(permission)
            }
            Choice("＋ 음악"){files.launch(arrayOf("audio/*"))}
            Choice("＋ 폴더"){folder.launch(null)}
            Choice("갤러리 연동"){a.set("showGallery",!a.flag("showGallery"))}
            Choice(if(deck.loading)"읽는 중…" else "새로고침"){deck.refresh()}
            }
        }
        if(tab==1 && a.flag("showGallery")) a.Choices("gallery","갤러리 진입 시",listOf("플레이어 유지","앨범 음악","무음","항상 선택"))
        if(tab==3) MusicStats(deck,s,Modifier.weight(1f)) else if(tab==2) MusicSettings(deck,Modifier.weight(1f)) else if(tab==0) MusicArt(deck,s,Modifier.weight(1f)) else LibraryView(deck,Modifier.weight(1f)){tab=0;if(a.flag("autoFull",true)) expand()}
        if(tab==0) Transport(deck) else if(deck.song!=null) MiniMusic(s,onOpen={tab=0})
    }
}

@Composable internal fun Transport(deck:MusicDeck) {
    deck.revision
    val player=deck.player
    val duration=player.duration.coerceAtLeast(1)
    var drag by remember(deck.song) {mutableStateOf<Float?>(null)}
    var position by remember {mutableLongStateOf(0)}
    val resumed=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    LaunchedEffect(deck,deck.playing,deck.song,deck.revision,resumed){
        do {position=player.currentPosition;delay(400)} while(deck.playing && resumed)
    }
    Plate(Modifier.fillMaxWidth()) {
        Row(verticalAlignment=Alignment.CenterVertically){
            Txt(if(deck.queue.isEmpty()) "곡을 선택하세요" else "대기열  ${player.currentMediaItemIndex+1} / ${deck.queue.size}",14,p.muted,Modifier.weight(1f))
            Txt("음량  ${deck.settings.number("level",65)}%",14,p.muted)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Txt(musicTime(position),13,p.muted)
            Slider(drag ?: (position.toFloat()/duration).coerceIn(0f,1f),{drag=it},Modifier.weight(1f).padding(horizontal=12.dp),
                onValueChangeFinished={drag?.let{player.seekTo((duration*it).toLong())};drag=null})
            Txt(musicTime(player.duration),13,p.muted)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            Key(Icons.Rounded.Stop,"재생 종료"){deck.stop()}
            Key(Icons.Rounded.Shuffle,"셔플",c=if(player.shuffleModeEnabled)p.accent else p.muted){player.shuffleModeEnabled=!player.shuffleModeEnabled}
            Key(Icons.Rounded.SkipPrevious,"이전 곡"){deck.previous()}
            Key(if(deck.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,"재생 전환",c=p.accent){
                if(deck.queue.isEmpty()) deck.play(deck.songs,0) else deck.toggle()
            }
            Key(Icons.Rounded.SkipNext,"다음 곡"){deck.next()}
            Key(if(player.repeatMode==1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,"반복",c=if(player.repeatMode>0)p.accent else p.muted){
                player.repeatMode=(player.repeatMode+1)%3
            }
            Slider(deck.settings.number("level",65).toFloat(),{deck.level(it.toInt())},Modifier.width(130.dp),valueRange=0f..100f)
        }
    }
}

@Composable internal fun Cover(song:Song?,modifier:Modifier,size:Int=180) {
    val ctx=LocalContext.current
    val image by produceState<ImageBitmap?>(null,song?.uri,size){
        value=null
        val resource = song?.let { coverResource(it.uri) }
        if (resource != null) value = withContext(Dispatchers.IO) {
            decodeCover(ctx,resource,size)?.asImageBitmap()
        } else if(song!=null && song.uri.startsWith("content:")) value=withContext(Dispatchers.IO) {
            runCatching {
                android.media.MediaMetadataRetriever().use { m ->
                    m.setDataSource(ctx,song.uri.toUri())
                    m.embeddedPicture?.let { bytes ->
                        val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                        opts.inJustDecodeBounds=false
                        opts.inSampleSize=(maxOf(opts.outWidth,opts.outHeight)/size).coerceAtLeast(1)
                        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)?.asImageBitmap()
                    }
                }
            }.getOrNull()
        }
    }
    Box(modifier.background(Brush.linearGradient(listOf(p.accent.copy(.65f),p.secondary))),contentAlignment=Alignment.Center){
        val bmp=image
        if(bmp==null) Sleeve(song)
        else Image(bmp,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    }
}

@Composable private fun LibraryView(d:MusicDeck,modifier:Modifier,open:()->Unit) {
    val ctx=LocalContext.current
    val a=d.settings
    var search by rememberSaveable {mutableStateOf("")}
    var mode by rememberSaveable {mutableIntStateOf(0)}
    var group by rememberSaveable {mutableStateOf("")}
    var adding by remember {mutableStateOf<Song?>(null)}
    var name by remember {mutableStateOf("")}
    val playlists=a.list("lists")
    val stars=a.list("stars")
    val base=when(mode){
        5->orderedSongs(d.songs,stars)
        6->orderedSongs(d.songs,a.list("recent"))
        7->d.songs.filter{a.number("plays/"+it.uri)>0}.sortedByDescending{a.number("plays/"+it.uri)}
        8->orderedSongs(d.songs,a.list("list/"+group))
        9->d.queue
        else->d.songs
    }
    val filtered=base.filter{(search.isBlank() || it.matches(search)) && (mode !in 1..4 || group.isEmpty() || it.group(mode)==group)}
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            listOf("전체","앨범","아티스트","장르","폴더","즐겨찾기","최근","자주 재생","플레이리스트","대기열","소스 관리").forEachIndexed{i,v->
                Choice(v,on=mode==i){mode=i;group="";search=""}
            }
        }
        if(mode==10) {
            LazyColumn {
                listOf("songs","musicTrees").forEach { k ->
                    item {Txt(if(k=="songs")"개별 파일" else "폴더",15,p.accent)}
                    items(a.list(k)){ uri->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Txt(uri.toUri().lastPathSegment.orEmpty(),15,p.ink,Modifier.weight(1f))
                            Key(Icons.Rounded.Close,"목록에서 해제"){
                                a.save(k,a.list(k)-uri)
                                Albums(ctx.getSharedPreferences("gallery",0),ctx.getSharedPreferences("player",0)).releaseUnused(ctx.contentResolver,listOf(uri))
                                d.refresh()
                            }
                        }
                    }
                }
            }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically){
                OutlinedTextField(search,{search=it},Modifier.weight(1f),singleLine=true,placeholder={Text("곡 · 가수 · 앨범 · 파일 검색")})
                if(group.isNotEmpty()) Key(Icons.Rounded.Close,"분류 닫기"){group=""}
                if(mode==8 && group.isNotEmpty()) Choice("목록 삭제"){
                    a.save("lists",playlists-group);a.save("list/"+group,emptyList());group=""
                }
                Txt("  ${filtered.size}곡",14,p.muted)
            }
            if((mode in 1..4 || mode==8) && group.isEmpty()){
                val groups=if(mode==8) playlists else filtered.map{it.group(mode)}.distinct().sorted()
                if(mode==1) {
                    val byAlbum=remember(filtered){filtered.groupBy {it.group(1)}}
                    LazyVerticalGrid(GridCells.Adaptive(138.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        items(groups.size){ index->
                            val label=groups[index]
                            val songs=byAlbum[label].orEmpty()
                            Column(Modifier.clickable{group=label;search=""}){
                                Cover(songs.firstOrNull(),Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium),420)
                                Txt(label,16,p.ink,Modifier.padding(top=6.dp))
                                Txt("${songs.size}곡",13,p.muted)
                            }
                        }
                    }
                } else LazyColumn {
                    if(groups.isEmpty()) item {Txt("곡 옆의 ＋ 버튼으로 목록을 만드세요.",15,p.muted)}
                    items(groups){g->
                        Row(Modifier.fillMaxWidth().clickable{group=g;search=""}.padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                            Cover(filtered.firstOrNull{it.group(mode)==g},Modifier.size(54.dp))
                            Txt(g,16,p.ink,Modifier.padding(12.dp))
                        }
                    }
                }
            } else LazyColumn {
                itemsIndexed(filtered){i,x ->
                    Row(Modifier.fillMaxWidth().clickable{d.play(filtered,i);open()}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Cover(x,Modifier.size(50.dp))
                        Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                            Txt(x.title,16,if(d.song==x)p.accent else p.ink)
                            Txt(listOf(x.artist,x.album,x.format).filter{it.isNotBlank()}.joinToString(" · "),13,p.muted)
                        }
                        Key(if(x.uri in stars) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,"즐겨찾기"){a.star(x)}
                        if(mode==8) Key(Icons.Rounded.Close,"목록에서 빼기"){a.save("list/"+group,a.list("list/"+group)-x.uri)}
                        else Key(Icons.Rounded.Add,"플레이리스트에 추가"){adding=x}
                    }
                }
            }
        }
    }
    adding?.let { x ->
        fun insert(label:String){
            a.save("lists",playlists+label)
            a.save("list/"+label,a.list("list/"+label)+x.uri)
            adding=null;name=""
        }
        AlertDialog(onDismissRequest={adding=null},title={Text("플레이리스트에 추가")},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                playlists.forEach{ label->TextButton(onClick={insert(label)}){Text(label)} }
                OutlinedTextField(name,{name=it.take(32)},singleLine=true,label={Text("목록 이름")})
            }},confirmButton={TextButton(enabled=name.isNotBlank(),onClick={insert(name.trim())}){Text("추가")}},
            dismissButton={TextButton(onClick={adding=null}){Text("취소")}})
    }
}
