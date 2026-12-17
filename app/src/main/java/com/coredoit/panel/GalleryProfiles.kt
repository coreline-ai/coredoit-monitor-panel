package com.coredoit.panel

import androidx.core.content.edit

import androidx.core.net.toUri

import android.content.*
import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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

internal data class GallerySlot(val id:String,val from:Int,val to:Int) {
    fun contains(hour:Int)=if(from<to) hour in from until to else from!=to && (hour>=from || hour<to)
}
internal fun scheduled(slots:List<GallerySlot>,hour:Int,base:String)=slots.firstOrNull{it.contains(hour)}?.id ?: base
internal fun profileKey(id:String,key:String)="album/$id/$key"

internal class Albums(val prefs:SharedPreferences,val playerPrefs:SharedPreferences) {
    private val index=Album(prefs,"index")
    val ids get()=index.list("ids").ifEmpty { listOf("default") }
    val base get()=index.get("base","default").takeIf{it in ids} ?: ids.first()
    private val loaded=mutableMapOf<String,Album>()
    fun album(id:String)=loaded.getOrPut(id){Album(prefs,id)}
    fun active(hour:Int):String=scheduled(ids.mapNotNull{ id ->
        val a=album(id)
        if(a.flag("schedule") && a.list(a.source).isNotEmpty()) GallerySlot(id,a.number("from",8),a.number("until",18)) else null
    },hour,base)
    fun select(id:String)=index.set("base",id)
    fun create(name:String):String {
        val id=java.util.UUID.randomUUID().toString()
        album(id).set("name",name)
        index.save("ids",ids+id)
        return id
    }
    fun remove(id:String) {
        if(id=="default") return
        val rest=ids-id
        if(base==id) select("default")
        index.save("ids",rest)
        prefs.edit {
            prefs.all.keys.filter{it.startsWith(profileKey(id,""))}.forEach {remove(it)}
        }
        loaded.remove(id)
    }
    fun releaseUnused(cr:ContentResolver,removed:List<String>) {
        val player=Album(playerPrefs,"music")
        val used=(ids.flatMap { album(it).grants() }+player.grants()+readBackdrop(player.get("backdrop")).uri).toSet()
        removed.filter { it.startsWith("content:") && it !in used }.forEach { runCatching {
            cr.releasePersistableUriPermission(it.toUri(),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } }
    }
}

@Composable internal fun Profiles(book:Albums,a:Album,switch:(String)->Unit) {
    var name by rememberSaveable {mutableStateOf("")}
    var expanded by rememberSaveable {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    val cr=LocalContext.current.contentResolver
    Plate {
        Row(verticalAlignment=Alignment.CenterVertically){
            Txt("앨범 · "+a.get("name","기본"),17,p.ink,Modifier.weight(1f))
            Choice(if(expanded)"접기" else "프로필 관리"){expanded=!expanded}
        }
        if(expanded){
            book.ids.forEach { id ->
                val other=book.album(id)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(id==a.id,{switch(id)})
                    Txt(other.get("name","기본")+(if(other.flag("schedule")) "   ${other.number("from",8)}~${other.number("until",18)}시" else ""),
                        14,p.ink,Modifier.weight(1f).clickable{switch(id)},lines=2)
                    if(id==book.base) Txt("기본 재생",13,p.accent)
                }
            }
            OutlinedTextField(name,{name=it.take(24)},singleLine=true,label={ Text("새 프로필 이름") })
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(enabled=name.isNotBlank() && book.ids.none {book.album(it).get("name","기본")==name.trim()},
                    onClick={switch(book.create(name.trim()))}) {Text("추가")}
                if(a.id!="default") TextButton(onClick={confirm=true}){ Text("현재 프로필 삭제") }
            }
            a.Toggle("schedule","매일 정해진 시간에 재생")
            if(a.flag("schedule")) {
                for((key,label,default) in listOf(Triple("from","시작",8),Triple("until","종료",18))){
                    Txt(label+" "+a.number(key,default)+"시",15,p.ink)
                    Slider(a.number(key,default).toFloat(),{a.set(key,kotlin.math.round(it).toInt())},valueRange=0f..23f,steps=22)
                }
                Txt("겹치면 위쪽 앨범이 우선입니다. 시작과 종료가 같으면 예약하지 않습니다. 그 외 시간은 기본 재생 앨범을 사용합니다.",13,p.muted,lines=5)
            }
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("이 프로필을 삭제할까요?")},
        text={Text("선택 목록과 설정만 삭제됩니다. 사진은 유지됩니다.")},
        confirmButton={TextButton(onClick={
            val removed=a.grants()
            book.remove(a.id)
            book.releaseUnused(cr,removed)
            switch(book.base)
        }){Text("삭제")}},dismissButton={TextButton(onClick={confirm=false}){Text("취소")}})
}
