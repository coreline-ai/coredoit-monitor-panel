package com.coredoit.panel

import android.content.*
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Palette(val name:String, val bg:Color, val surface:Color,val accent:Color,val ink:Color=Color(0xFFF1F6FF),
    val muted: Color=Color(0xFFA4B3CA),val radius:Int=22) {
    val line get() = ink.copy(alpha=.095f)
    val secondary get() = ink.copy(alpha=.06f)
}
val themes = listOf(
    Palette("미드나이트",Color(0xFF0A101D),Color(0xFF141F30),Color(0xFF6BE4D1)),
    Palette("블랙",Color.Black,Color(0xFF101112),Color(0xFF00E6BC)),
    Palette("라이트",Color(0xFFE6ECF3),Color.White,Color(0xFF00695D),Color(0xFF13223A),Color(0xFF52667D)),
    Palette("글라스",Color(0xFF18233F),Color(0xFF283958),Color(0xFFA7D8FF),radius=32),
    Palette("계기판",Color(0xFF151719),Color(0xFF22262A),Color(0xFFFFBB60),radius=6),
    Palette("미니멀",Color(0xFF171819),Color(0xFF212224),Color(0xFFE5E9ED),radius=14),
    Palette("레트로 LCD",Color(0xFFB5C599),Color(0xFFD0DCB2),Color(0xFF254A2F),Color(0xFF122E22),Color(0xFF425635),10),
    Palette("Coredoit",Color(0xFF0D0F12),Color(0xFF191C22),Color(0xFFFFD400),Color(0xFFF7F7F4),Color(0xFFACB3C2))
)
val LocalStyle = staticCompositionLocalOf { themes[CORE_THEME] }
val p: Palette @Composable get()= LocalStyle.current
val LocalBars = compositionLocalOf { false }
val LocalCompact = compositionLocalOf { false }
val mint=Color(0xFF61E6BF)
val blue=Color(0xFF6AB8FF)
val purple=Color(0xFFB89AFD)
val orange=Color(0xFFFFB472)
val rose=Color(0xFFFF899E)
val tones=listOf(mint,blue,purple,orange,rose)
@Composable fun tint(c: Color) = when (p) {
    themes[6],themes[5] -> p.accent
    themes[2] -> lerp(c,Color.Black,.42f)
    else -> c
}
fun Tile.glyph()=when(this){
    Tile.Battery->Icons.Rounded.BatteryChargingFull
    Tile.Memory->Icons.Rounded.Memory
    Tile.Disk->Icons.Rounded.Storage
    Tile.Traffic->Icons.Rounded.SwapVert
    Tile.Device->Icons.Rounded.TabletAndroid
    Tile.Shortcuts->Icons.Rounded.Tune
    Tile.Heat->Icons.Rounded.Thermostat
    Tile.Levels->Icons.AutoMirrored.Rounded.ShowChart
    Tile.Favorites->Icons.Rounded.Star
    Tile.Music->Icons.Rounded.LibraryMusic
    Tile.Time->Icons.Rounded.Schedule
    Tile.Cpu->Icons.Rounded.DeveloperBoard
    Tile.Gpu->Icons.Rounded.ViewInAr
}
fun Tile.defaultColor()=when(this){
    Tile.Battery,Tile.Levels,Tile.Traffic->mint
    Tile.Memory,Tile.Device->blue
    Tile.Heat,Tile.Cpu->orange
    Tile.Disk->purple
    Tile.Favorites,Tile.Gpu->rose
    else->mint
}
@Composable fun Txt(s:String,size:Int,color:Color,modifier:Modifier=Modifier,
                   weight:FontWeight=FontWeight.Normal,lines:Int=1,mono:Boolean=false) {
    Text(s,modifier=modifier,color=color,fontSize=size.sp,fontWeight=weight,
        lineHeight=(size*1.32f).sp,maxLines=lines,overflow=TextOverflow.Ellipsis,
        fontFamily=if(mono) FontFamily.Monospace else FontFamily.SansSerif)
}
@Composable fun Glyph(i:ImageVector,c:Color=p.muted,size:Int=22,desc:String?=null){
    Icon(i,desc,Modifier.size(size.dp),tint=c)
}
@Composable fun Plate(modifier:Modifier=Modifier, accent:Color=Color.Transparent, onClick:(()->Unit)?=null, body:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(p.radius.dp)
    val start=if(accent.alpha==0f) p.surface else lerp(p.surface,accent,.06f)
    Column(modifier.clip(shape).background(Brush.linearGradient(listOf(start,p.surface,p.surface)))
        .border(1.dp,p.line,shape).then(if(onClick!=null) Modifier.clickable(onClick=onClick) else Modifier)
        .padding(if(LocalCompact.current) 14.dp else 20.dp),content=body)
}
@Composable fun Title(icon:ImageVector,label:String,color:Color=p.accent,arrow:Boolean=false,extra:@Composable RowScope.()->Unit={}){
    Row(Modifier.fillMaxWidth().heightIn(min=26.dp),verticalAlignment=Alignment.CenterVertically){
        Glyph(icon,color,22)
        Spacer(Modifier.width(8.dp))
        Txt(label,if(LocalCompact.current) 15 else 17,p.ink,Modifier.weight(1f),FontWeight.SemiBold)
        extra()
        if(arrow) Glyph(Icons.Rounded.ChevronRight,p.muted,20)
    }
}
@Composable fun Choice(text:String,modifier:Modifier=Modifier,on:Boolean=false,icon:ImageVector?=null,enabled:Boolean=true,click:()->Unit){
    Row(modifier.heightIn(min=44.dp).clip(RoundedCornerShape(14.dp))
        .background(if(on) p.accent.copy(alpha=.15f) else p.secondary)
        .clickable(enabled=enabled,onClick=click).padding(horizontal=14.dp,vertical=8.dp),
        horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically) {
        val c=if(!enabled) p.muted.copy(alpha=.46f) else if(on) p.accent else p.ink
        if(icon!=null) Glyph(icon,c,19)
        Txt(text,14,c,weight=FontWeight.Medium)
    }
}
@Composable fun Key(icon:ImageVector,desc:String,enabled:Boolean=true,c:Color=p.ink,click:()->Unit) {
    IconButton(click,enabled=enabled) { Glyph(icon,if(enabled)c else p.muted.copy(.3f),22,desc) }
}
@Composable fun Info(key:String,value:String,modifier:Modifier=Modifier,icon:ImageVector?=null,color:Color=p.ink){
    Row(modifier.fillMaxWidth().heightIn(min=34.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        if(icon!=null) Glyph(icon,p.muted,18)
        Txt(key,14,p.muted,modifier=Modifier.weight(.37f))
        Box(Modifier.weight(.63f),contentAlignment=Alignment.CenterEnd){ Txt(value,15,color,weight=FontWeight.Medium,lines=2) }
    }
}
@Composable fun Rule()=HorizontalDivider(thickness=1.dp,color=p.line)
fun date(ms:Long,format:String):String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(format,Locale.KOREAN))
fun temp(v:Double?)=v?.let { decimal(it)+"°C" } ?: "—"
val deviceModel=Build.MODEL.removePrefix("Lenovo ").let {
    if(it.startsWith(Build.MANUFACTURER,true)) it else
    Build.MANUFACTURER.lowercase(Locale.ROOT).replaceFirstChar { ch->ch.uppercase() }+" "+it
}
@Composable fun Logo() {
    Image(androidx.compose.ui.res.painterResource(R.drawable.ic_coredoit_logo),
        contentDescription=null, modifier=Modifier.size(if(LocalCompact.current)30.dp else 42.dp))
}

@Composable fun Meter(n:Int?,accent:Color,modifier:Modifier){
    val track=p.ink.copy(alpha=.105f)
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center) {
        val diameter=min(maxWidth.value,maxHeight.value*1.1f)
        Canvas(Modifier.size(diameter.dp)) {
            val d=size.minDimension
            val origin=Offset(size.width/2,size.height*.545f)
            val rad=d*.456f
            val stroke=d*.058f
            val start=140f
            val length=260f
            val top=origin-Offset(rad,rad)
            val bounds=Size(2*rad,2*rad)
            val fraction=(n?:0)/100f
            drawArc(track,start,length,false,top,bounds,style=Stroke(stroke,cap=StrokeCap.Round))
            if(fraction>0f) drawArc(Brush.linearGradient(listOf(accent.copy(alpha=.63f),accent)),start,length*fraction,false,top,bounds,style=Stroke(stroke,cap=StrokeCap.Round))
            for(i in 0..40){
                val t=Math.toRadians((start+length*i/40).toDouble())
                val u=Offset(cos(t).toFloat(),sin(t).toFloat())
                drawLine(if(n!=null && i<=n*.4f) accent.copy(alpha=.72f) else track,origin+u*(d*.386f),
                    origin+u*(d*(if(i%5==0).342f else .364f)),d*.008f)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.offset(y=(diameter*.035f).dp)){
            Txt(n?.toString() ?: "—",(diameter*(if(n==100).236 else .285)).toInt().coerceIn(19,68),p.ink,weight=FontWeight.SemiBold)
            if(n!=null) Txt("%",(diameter*.127f).toInt().coerceIn(12,29),accent,Modifier.offset(y=(diameter*.044f).dp),FontWeight.Medium)
        }
    }
}

data class Trace(val values:List<Pair<Long,Double?>>,val c:Color)
@Composable fun Graph(series:List<Trace>,now:Long,span:Long,modifier:Modifier,gap:Long=15_000L,base:Double=0.0,limit:Double?=null){
    val grid=p.line
    val bars=LocalBars.current
    val maxV=limit ?: max(base+1, (series.flatMap { it.values }.mapNotNull { it.second }.maxOrNull() ?: 0.0)*1.16)
    Canvas(modifier){
        val w=size.width; val h=size.height-6.dp.toPx()
        for(i in 0..4) drawLine(grid,Offset(0f,3.dp.toPx()+i*h/4),Offset(w,3.dp.toPx()+i*h/4),1.dp.toPx())
        for(i in 0..6) drawLine(grid.copy(alpha=.045f),Offset(i*w/6,0f),Offset(i*w/6,h),1.dp.toPx())
        clipRect {
            for((points,c) in series){
                val run=mutableListOf<Offset>()
                fun flush(){
                    if(run.isEmpty())return
                    val path=Path()
                    run.forEachIndexed { i,q ->
                        if(i==0) path.moveTo(q.x,q.y) else path.lineTo(q.x,q.y)
                        if(bars) drawLine(c.copy(.85f),q,Offset(q.x,h+3.dp.toPx()),3.dp.toPx())
                    }
                    if(!bars){
                        drawPath(path,c,style=Stroke(2.25.dp.toPx(),join=StrokeJoin.Round))
                        path.lineTo(run.last().x,size.height)
                        path.lineTo(run.first().x,size.height)
                        path.close()
                        drawPath(path,Brush.verticalGradient(listOf(c.copy(.25f),c.copy(.015f))))
                    }
                    drawCircle(c,3.1.dp.toPx(),run.last())
                    run.clear()
                }
                var prev=0L
                for((time,v) in points) {
                    if(time<now-span)continue
                    if(time-prev>gap || v==null)flush()
                    prev=time
                    if(v==null)continue
                    val x=(1-(now-time).toFloat()/span)*(w-3.dp.toPx())
                    val y=h*(1-((v-base)/(maxV-base)).coerceIn(0.0,1.0)).toFloat()+3.dp.toPx()
                    run.add(Offset(x,y))
                }
                flush()
            }
        }
    }
}
