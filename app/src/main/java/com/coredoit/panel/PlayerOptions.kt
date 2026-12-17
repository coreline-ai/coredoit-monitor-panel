package com.coredoit.panel

import androidx.core.net.toUri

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
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject

internal val backgrounds=listOf("앨범 블러","앨범 원본","그라데이션","단색","갤러리 사진","이미지 선택")
internal fun Backdrop.encode()=JSONObject()
    .put("type",type).put("blur",blur).put("light",light).put("sat",saturation).put("shade",shade)
    .put("zoom",zoom).put("color",color).put("motion",motion).put("fade",fade).put("tint",tint).put("uri",uri).toString()
internal fun readBackdrop(raw:String):Backdrop {
    val b=Backdrop()
    return runCatching {
        val o=JSONObject(raw)
        Backdrop(o.optInt("type").coerceIn(backgrounds.indices),o.optInt("blur",b.blur).coerceIn(0,100),
            o.optInt("light",b.light).coerceIn(5,100),o.optInt("sat",b.saturation).coerceIn(0,200),
            o.optInt("shade",b.shade).coerceIn(0,90),o.optInt("zoom",b.zoom).coerceIn(100,160),
            o.optInt("color",b.color) and 0xffffff,o.optBoolean("motion",true),
            o.optBoolean("fade",true),o.optBoolean("tint",true),o.optString("uri",""))
    }.getOrDefault(b)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PlayerOptions(a:Album,initial:Backdrop,close:()->Unit){
    val ctx=LocalContext.current
    var raw by rememberSaveable{mutableStateOf(initial.encode())}
    val b=remember(raw){readBackdrop(raw)}
    val book=remember{Albums(ctx.getSharedPreferences("gallery",0),ctx.getSharedPreferences("player",0))}
    var message by remember{mutableStateOf("")}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) {
            raw=b.copy(uri=uri.toString(),type=5).encode()
            message=""
        }
    }
    fun apply(){
        if(b.type==5 && b.uri.isBlank()){message="이미지를 먼저 선택하세요.";return}
        if(b.uri.isNotBlank() && b.uri!=initial.uri){
            try {ctx.contentResolver.takePersistableUriPermission(b.uri.toUri(),Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            catch(e:SecurityException){message="이 파일의 권한을 저장할 수 없습니다. 다시 선택하세요.";return}
        }
        a.set("backdrop",raw)
        if(initial.uri.isNotEmpty() && b.uri!=initial.uri) book.releaseUnused(ctx.contentResolver,listOf(initial.uri))
        close()
    }
    @Composable fun adjust(label:String,value:Int,range:IntRange,update:(Int)->Backdrop){
        Row(verticalAlignment=Alignment.CenterVertically){
            Txt(label,14,p.ink,Modifier.width(68.dp))
            Slider(value.toFloat(),{raw=update(it.roundToInt()).encode()},Modifier.weight(1f),valueRange=range.first.toFloat()..range.last.toFloat())
            Txt("$value%",13,p.muted,Modifier.width(44.dp))
        }
    }
    @Composable fun option(name:String,value:Boolean,change:(Boolean)->Backdrop) {
        Row(verticalAlignment=Alignment.CenterVertically){
            Txt(name,14,p.ink,Modifier.weight(1f))
            Switch(value,{raw=change(it).encode()})
        }
    }
    Column(Modifier.fillMaxHeight()){
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)){
            a.Choices("fullStyle","스타일 · 바로 저장",fullStyles)
            if(a.number("fullStyle")==3){
                a.Choices("specType","스펙트럼",listOf("막대","대칭","원형"))
                a.Choices("specColor","색상",listOf("앨범","흰색","민트","주황"))
                Txt("감도",14,p.ink)
                Slider(a.number("specSensitivity",110).toFloat(),{a.set("specSensitivity",it.toInt())},valueRange=30f..240f)
            }
            HorizontalDivider()
            Txt("배경 · 적용 버튼으로 저장",16,p.ink)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                backgrounds.forEachIndexed{i,v->Choice(v,on=b.type==i){raw=b.copy(type=i).encode();message=""}}
            }
            if(b.type==5) Choice(if(b.uri.isBlank()) "이미지 불러오기" else "이미지 변경"){pick.launch(arrayOf("image/*"))}
            if(b.type==4) Txt("현재 갤러리 프로필의 재생 목록에서 곡마다 한 장씩 표시합니다.",14,p.muted,lines=3)
            if(b.type==3) FlowRow{
                listOf(0x273041,0x000000,0x643349,0x174441,0x563b20,0x24356c,0x533669).forEach { color->
                    Box(Modifier.size(42.dp).padding(4.dp).clip(CircleShape).background(Color(color or 0xff000000.toInt()))
                        .border(if(color==b.color)3.dp else 1.dp,if(color==b.color)p.accent else p.muted,CircleShape)
                        .clickable{raw=b.copy(color=color).encode()})
                }
            }
            if(b.type in listOf(0,4,5)) adjust("블러",b.blur,0..100){b.copy(blur=it)}
            if(b.type !in 2..3){
                adjust("확대",b.zoom,100..160){b.copy(zoom=it)}
                adjust("채도",b.saturation,0..200){b.copy(saturation=it)}
                option("느린 배경 이동",b.motion){b.copy(motion=it)}
            }
            adjust("밝기",b.light,5..100){b.copy(light=it)}
            adjust("어둡게",b.shade,0..90){b.copy(shade=it)}
            option("부드러운 곡 전환",b.fade){b.copy(fade=it)}
            option("앨범 강조색",b.tint){b.copy(tint=it)}
            HorizontalDivider()
            Txt("자동화 · 바로 저장",16,p.ink)
            a.Toggle("autoFull","곡 재생 시 전체 화면",true)
            val times=listOf("끔","5초","10초","30초")
            a.Choices("enterDelay","재생 화면에서 무입력 시 진입",times)
            a.Choices("hideDelay","재생 중 컨트롤 숨김",times,if(a.number("fullStyle")==1) 1 else 2)
            a.Toggle("fullAwake","전체 화면에서 화면 유지",true)
            a.Toggle("chargeAwake","충전 중 화면 유지")
            a.Toggle("nightDim","야간 밝기 감소",true)
            a.Toggle("restoreFull","앱 재실행 시 전체 화면 복원")
        }
        if(message.isNotEmpty()) Txt(message,14,p.accent,lines=3)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(onClick={raw=Backdrop().encode();message=""}) {Text("배경 기본값")}
            Button(onClick={apply()}){ Text("적용") }
        }
    }
}
