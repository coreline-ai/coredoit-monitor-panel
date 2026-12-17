package com.coredoit.panel

import androidx.core.net.toUri

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun GalleryMusicOptions(a:Album,book:Albums,rules:Rules)=with(a) {
    val cr=LocalContext.current.contentResolver
    val scope=rememberCoroutineScope()
    var message by remember {mutableStateOf("")}
    var preview by remember {mutableStateOf(false)}
    val source=musicSource()
    val folders=source.type==2
    val key=if(folders) "musicTrees" else "songs"
    val selected=list(key)
    var refresh by remember {mutableIntStateOf(0)}
    fun add(target:String,uris:List<Uri>) {
        if(uris.isEmpty()) return
        scope.launch {
            val accepted=withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        cr.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        uri.toString()
                    }.getOrNull()
                }
            }
            message=if(accepted.size<uris.size) "일부 권한을 저장하지 못했습니다. 다시 선택하세요." else ""
            save(target,list(target)+accepted)
            refresh++
        }
    }
    val files=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){add("songs",it)}
    val tree=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){it?.let{add("musicTrees",listOf(it))}}
    val enabled=flag("music")
    LaunchedEffect(enabled,source){ preview=false }
    Plate {
        Toggle("music","배경 음악")
        if(!enabled) Txt("앨범마다 음악과 음량을 따로 저장합니다.",13,p.muted,lines=2)
        else Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Choices("musicType","음악 선택",listOf("내장 사운드","음악 파일","음악 폴더"))
            if(source.type==0) Choices("mood","분위기",moods,1)
            else {
                val playlist by produceState<Playlist?>(null,source,refresh) {
                    value=null
                    value=musicTracks(cr,source)
                }
                Choice(if(folders)"＋ 음악 폴더 추가" else "＋ 음악 파일 추가",on=true){
                    preview=false
                    if(folders) tree.launch(null) else files.launch(arrayOf("audio/*"))
                }
                if(folders) Txt("선택 폴더 바로 아래의 음악을 이름순으로 반복합니다.",13,p.muted,lines=2)
                if(message.isNotEmpty()) Txt(message,14,p.accent,lines=3)
                val names=remember(playlist){ playlist?.tracks?.associate { it.uri to it.title }.orEmpty() }
                selected.forEach { raw ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Txt(names[raw] ?: raw.toUri().lastPathSegment.orEmpty().substringAfterLast('/'),14,p.ink,Modifier.weight(1f),lines=2)
                        Key(Icons.Rounded.Close,"음악 선택 해제"){
                            preview=false
                            save(key,selected-raw)
                            book.releaseUnused(cr,listOf(raw))
                        }
                    }
                }
                playlist?.let {
                    Txt("재생 목록 ${it.tracks.size}곡"+if(it.unavailable>0)" · 빈 폴더 또는 접근 불가 ${it.unavailable}개" else "",14,p.muted,lines=2)
                }
            }
            val volume=number("musicVolume",30)
            Txt("음악 음량 $volume% · 기기 음량은 유지",14,p.ink)
            Slider(volume.toFloat(),{ set("musicVolume",it.toInt()) },valueRange=0f..100f)
            if(source.type==0 || selected.isNotEmpty()) {
                Choice(if(preview)"미리 듣기 정지" else "▶ 15초 미리 듣기",on=preview){ preview=!preview }
                if(preview) {
                    LaunchedEffect(Unit) { delay(15000);preview=false }
                    Txt(gallerySound(a,rules,false,false,true),14,p.accent,lines=2)
                }
            }
            Toggle("musicFade","시작·종료 페이드",true)
            Toggle("musicNight","야간 ${rules.from}~${rules.until}시 · 설정 음량의 35%로 줄이기",true)
            Choices("musicTimer","취침 타이머 · 음악만 종료",sleepMinutes.map { if(it==0) "끔" else "${it}분" })
        }
    }
}
