package com.coredoit.panel

import androidx.core.net.toUri

import android.content.*
import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun Album.Choices(key:String,label:String,values:List<String>,default:Int=0) {
    Txt(label,14,p.muted)
    FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
        values.forEachIndexed { i,v -> Choice(v,on=number(key,default)==i){ set(key,i) } }
    }
}
@Composable internal fun Album.Toggle(key:String,label:String,default:Boolean=false) {
    val checked=flag(key,default)
    Row(Modifier.fillMaxWidth().clickable { set(key,!checked) },verticalAlignment=Alignment.CenterVertically) {
        Txt(label,15,p.ink,Modifier.weight(1f),lines=2)
        Switch(checked,{ set(key,it) })
    }
}
internal fun visiblePhotos(all:List<Photo>,excluded:List<String>):List<Photo> {
    val skip=excluded.toHashSet()
    return all.distinctBy { it.uri }.filterNot { it.uri in skip }
}
@Composable internal fun Gallery(s:BoardState,a:Album,book:Albums,editing:Boolean,edit:(Boolean)->Unit,switch:(String)->Unit) {
    val ctx=LocalContext.current
    val cr=ctx.contentResolver
    val scope=rememberCoroutineScope()
    val source=a.source
    val sel=a.selection()
    var refresh by remember { mutableIntStateOf(0) }
    val playing=!editing && sel.items.isNotEmpty()
    var note by remember { mutableStateOf("") }
    var library by remember(sel,refresh) { mutableStateOf<Library?>(null) }
    val owner=LocalLifecycleOwner.current
    LaunchedEffect(sel,owner,refresh) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                library=scanGallery(cr,sel)
                if(!sel.folders) break
                delay(60000)
            } while(isActive)
        }
    }
    val excluded=a.list(a.excluded)
    val all=library?.photos.orEmpty()
    val visible=remember(all,excluded){ visiblePhotos(all,excluded) }
    fun add(key:String,uris:List<Uri>) {
        scope.launch {
            val ok=withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { cr.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); uri.toString() }.getOrNull()
                }
            }
            note=if(ok.size<uris.size)"일부 접근 권한을 저장하지 못했습니다. 다시 선택하세요." else ""
            a.save(key,a.list(key)+ok)
            if(key=="trees") a.save("disabled",a.list("disabled")-ok.toSet())
            a.save(key+"Excluded",a.list(key+"Excluded")-ok.toSet())
            refresh++
        }
    }
    val images=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){ if(it.isNotEmpty()) add("photos",it) }
    val tree=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){ it?.let { add("trees",listOf(it)) } }
    if(playing && library==null) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
        return
    }
    if(playing && visible.isNotEmpty()) {
        GalleryPlayer(s,a,visible){ failed ->
            if(failed) {
                note="사진을 읽을 수 없습니다. 파일 형식과 접근 권한을 확인하세요."
                if(a.flag("emptyClock")) s.goto(Page.Desk)
            }
            edit(true)
        }
        return
    }
    LaunchedEffect(library,visible.isEmpty()){ if(library!=null && visible.isEmpty()){
        if(playing && a.flag("emptyClock")) s.goto(Page.Desk)
        edit(true)
    } }
    val wide=LocalConfiguration.current.screenWidthDp>=800
    Column(Modifier.fillMaxSize().background(p.bg).safeDrawingPadding().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically) {
            Key(Icons.AutoMirrored.Rounded.ArrowBack,"나가기"){ s.goto(Page.Dash) }
            Txt("갤러리",22,p.ink,Modifier.weight(1f))
            Txt("재생 ${visible.size}장  ",14,p.muted)
            Button(enabled=visible.isNotEmpty(),onClick={edit(false)}) { Text("▶ 재생") }
        }
        var tab by rememberSaveable { mutableIntStateOf(0) }
        if(!wide) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Choice("사진 선택",on=tab==0){ tab=0 }
            Choice("재생 설정",on=tab==1){ tab=1 }
        }
        Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            if(wide || tab==0) LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                item { Profiles(book,a,switch) }
                item {
                    Plate {
                        a.Choices("foldersIndex","사진 불러오기",listOf("선택 이미지만","선택 폴더만"))
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            Choice(if(sel.folders)"＋ 폴더 추가" else "＋ 이미지 추가",on=true){
                                if(sel.folders) tree.launch(null) else images.launch(arrayOf("image/*"))
                            }
                            Key(Icons.Rounded.Refresh,"새로고침"){refresh++}
                            if(sel.items.isNotEmpty()) Choice("전체 해제"){ a.save(source,emptyList());a.save(a.excluded,emptyList())
                                a.set(source+"Last","")
                                if(sel.folders) a.save("disabled",emptyList())
                                book.releaseUnused(cr,sel.items) }
                        }
                        if (!sel.folders) SampleStrip(a, sel.items)
                        a.Toggle("dedup","내용이 같은 사진 한 번만 표시")
                        if(a.flag("dedup")) Txt("파일 크기가 같은 사진의 내용을 비교합니다. 대용량 폴더에서는 시간이 걸립니다.",13,p.muted,lines=3)
                        if(note.isNotEmpty()) Txt(note,14,p.accent,lines=3)
                        if(library==null) LinearProgressIndicator()
                        if((library?.failures ?: 0)>0) Txt("열 수 없는 항목이 있습니다. 다시 추가해 권한을 연결하세요.",14,p.accent,lines=3)
                        if(sel.items.isEmpty()) Txt("선택한 사진만 표시하며 원본은 변경하지 않습니다.",14,p.muted,lines=2)
                    }
                }
                if(sel.folders) {
                    items(sel.items){ raw ->
                        val disabled=a.list("disabled")
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(raw !in disabled,{ a.save("disabled",if(it) disabled-raw else disabled+raw) })
                            Txt(raw.toUri().lastPathSegment.orEmpty(),14,p.ink,Modifier.weight(1f),lines=2)
                            Key(Icons.Rounded.Close,"폴더 해제"){a.save(source,sel.items-raw);book.releaseUnused(cr,listOf(raw))}
                        }
                    }
                    item { Plate {
                        a.Toggle("deep","하위 폴더 포함")
                        a.Toggle("hidden","숨김 항목 제외",true)
                        a.Toggle("screens","스크린샷 제외")
                        a.Choices("shape","방향",listOf("전체","가로","세로"))
                        a.Choices("minimum","짧은 변 최소 해상도",listOf("제한 없음","720","1080","1440"))
                    } }
                }
                itemsIndexed(all,key={_,photo->photo.uri}){ _,photo ->
                    val bitmap by produceState<ImageBitmap?>(null,photo){ value=readPhoto(cr,photo,180) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        bitmap?.let { Image(it,null,Modifier.size(60.dp),contentScale=ContentScale.Crop) }
                        Txt(photo.name,14,p.ink,Modifier.weight(1f).padding(6.dp),lines=2)
                        if(!sel.folders) {
                            val i=sel.items.indexOf(photo.uri)
                            fun move(j:Int){ a.save(source,sel.items.toMutableList().apply {add(j,removeAt(i))}) }
                            Key(Icons.Rounded.KeyboardArrowUp,"위로",i>0){move(i-1)}
                            Key(Icons.Rounded.KeyboardArrowDown,"아래로",i in 0 until sel.items.lastIndex){move(i+1)}
                            Key(Icons.Rounded.Close,"선택 해제"){a.save(source,sel.items-photo.uri);book.releaseUnused(cr,listOf(photo.uri))}
                        }
                        Checkbox(photo.uri !in excluded,{a.save(a.excluded,if(it) excluded-photo.uri else excluded+photo.uri)})
                    }
                }
            }
            if(wide || tab==1) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                GalleryDesign(a,s,visible)
                GalleryMusicOptions(a,book,s.options.rules)
                PlaybackOptions(a)
            }
        }
    }
}


@Composable private fun SampleStrip(album:Album, selected:List<String>) {
    val cr = LocalContext.current.contentResolver
    fun add(uris:List<String>) {
        album.save("photos", selected + uris)
        album.save(album.excluded, album.list(album.excluded) - uris.toSet())
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Txt("기본 사진", 15, p.ink, Modifier.weight(1f))
        val missing = samplePhotos.keys.filterNot { it in selected }
        if (missing.isNotEmpty()) Choice("모두 추가") { add(missing) }
    }
    LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        items(samplePhotos.values.toList(), key={ it.uri }) { photo ->
            val bitmap by produceState<ImageBitmap?>(null,photo) { value=readPhoto(cr,photo,224) }
            val added = photo.uri in selected
            Box(Modifier.size(96.dp,60.dp).clickable(enabled=!added) { add(listOf(photo.uri)) }) {
                bitmap?.let { Image(it,photo.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                if (added) Text("✓",Modifier.align(Alignment.TopEnd).background(Color.Black.copy(.65f)).padding(horizontal=6.dp),color=Color.White)
            }
        }
    }
}
