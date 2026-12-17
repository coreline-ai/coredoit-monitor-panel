package com.coredoit.panel

import androidx.core.net.toUri

import android.content.*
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.draw.clip
import android.media.ExifInterface

internal fun defaultInfo(style:Int,index:Int)=style!=0 && index < if(style==1) 4 else 8
private val labels=listOf("시계","날짜","배터리","충전 상태","온도","CPU","메모리","네트워크","파일명","촬영일","사진 번호")

@Composable internal fun GalleryDesign(a:Album,s:BoardState,photos:List<Photo>)=with(a) {
    val cr=LocalContext.current.contentResolver
    val first=photos.firstOrNull()
    val image by produceState<ImageBitmap?>(null,first){ value=first?.let{ readPhoto(cr,it,900) } }
    Plate {
        Choices("style","화면 스타일",listOf("액자","시계","모니터링","분할"),1)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(1.75f).clip(MaterialTheme.shapes.medium).background(Color.Black)){
            GalleryLayout(a,s.data,first,1,photos.size,true) {
                val bitmap=image
                if(bitmap!=null && first!=null) Picture(a,Frame(first,bitmap),1f,true)
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xff234158),Color(0xff497f80),Color(0xffc69370)))),contentAlignment=Alignment.Center){
                    Glyph(Icons.Rounded.Landscape,Color.White.copy(.55f),60)
                }
            }
        }
        if(number("style",1)!=0){
            Spacer(Modifier.height(8.dp))
            Toggle("details","정보 표시 설정")
            if(flag("details")){
                val style=number("style",1)
                labels.forEachIndexed { i,label->Toggle("info-$style-$i",label,defaultInfo(style,i)) }
                Choices("position","위치",listOf("좌상","우상","좌하","우하"))
                Choices("font","크기",listOf("작게","보통","크게"),1)
                Choices("color","글자색",listOf("흰색","검정","민트","금색"))
                Toggle("shadow","글자 그림자",true)
                Toggle("shift","5분마다 위치 이동")
                Txt("글자 불투명도",14,p.muted)
                Slider(number("opacity",100).toFloat(),{set("opacity",it.toInt())},valueRange=20f..100f)
                Txt("배경 불투명도",14,p.muted)
                Slider(number("back",35).toFloat(),{set("back",it.toInt())},valueRange=0f..100f)
            }
        }
    }
}

@Composable internal fun GalleryLayout(a:Album,r:Reading,photo:Photo?,index:Int,total:Int,preview:Boolean=false,
    content:@Composable ()->Unit) {
    val style=a.number("style",1)
    val split=style==3
    fun show(i:Int)=a.flag("info-$style-$i",defaultInfo(style,i))
    val cr=LocalContext.current.contentResolver
    val taken by produceState<String?>(null,photo,show(9)) {
        value=if(show(9) && photo!=null) withContext(Dispatchers.IO) {
            runCatching { cr.openInputStream(photo.uri.toUri())?.use {
                ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.take(10)?.replace(':','.')
            } }.getOrNull()
        } else null
    }
    val values=listOf(date(r.time,"HH:mm"),date(r.time,"M월 d일 EEEE"),"배터리 "+(r.level?.let{"$it%"}?:"—"),
        r.source,r.temp?.let{"$it°C"} ?: "온도 —","CPU "+(r.perf.cpuLoad?.let{"$it%"}?:"—"),
        "RAM "+(r.ramPercent?.let{"$it%"}?:"—"),"↓ "+speed(r.down)+"  ↑ "+speed(r.up),photo?.name,taken,"$index / $total")
    val pos=(a.number("position")+if(a.flag("shift")) (r.time/300000%4).toInt() else 0)%4
    val corner=listOf(Alignment.TopStart,Alignment.TopEnd,Alignment.BottomStart,Alignment.BottomEnd)[pos]
    val size=if(preview) 10 else listOf(14,19,25)[a.number("font",1)]
    val color=listOf(Color.White,Color.Black,Color(0xff9afde5),Color(0xffffd17e))[a.number("color")].copy(alpha=a.number("opacity",100)/100f)
    Box(Modifier.fillMaxSize().background(Color(0xff101720))){
        Box(if(split) Modifier.fillMaxHeight().fillMaxWidth(.65f) else Modifier.fillMaxSize()){content()}
        if(style!=0) Box(Modifier.align(Alignment.CenterEnd).fillMaxWidth(if(split) .35f else 1f).fillMaxHeight()
            .padding(if(preview) 6.dp else 20.dp),contentAlignment=corner){
            Column(Modifier.background(Color.Black.copy(alpha=a.number("back",35)/100f),MaterialTheme.shapes.medium)
                .padding(if(preview) 5.dp else 15.dp),horizontalAlignment=if(pos%2==1) Alignment.End else Alignment.Start){
                @Composable fun line(str:String,font:Int=size) {
                    Text(str,color=color,fontSize=font.sp,lineHeight=(font*1.25f).sp,maxLines=2,
                        style=TextStyle(shadow=if(a.flag("shadow",true)) Shadow(blurRadius=5f) else null))
                }
                if(show(0)) line(values[0]!!,size*2)
                if(show(1)) line(values[1]!!)
                val mac=LocalMac.current
                if(mac.settings.flag("overlay")) mac.summary()?.let { line(it);if(split)line("태블릿") }
                values.drop(2).mapIndexedNotNull { i,v -> v?.takeIf { show(i+2) } }
                    .chunked(if(split)1 else 3).forEach { line(it.joinToString("  ·  ")) }
            }
        }
    }
}
