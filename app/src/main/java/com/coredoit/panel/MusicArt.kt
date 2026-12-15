package com.coredoit.panel

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable internal fun MusicArt(d:MusicDeck,s:BoardState,modifier:Modifier) {
    val a=d.settings
    val song=d.song ?: d.songs.firstOrNull()
    val mode=a.number("art")
    val activity=LocalContext.current as MainActivity
    val owner=LocalLifecycleOwner.current
    val active=owner.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    var details by remember { mutableStateOf(false) }
    val original=remember{activity.window.attributes.screenBrightness}
    var brightness by remember {mutableFloatStateOf(if(original<0) .55f else original)}
    val signal=remember { mutableStateOf(Signal()) }
    DisposableEffect(active,mode) {
        d.dsp.watching=active && (mode==0 || mode==2)
        onDispose {d.dsp.watching=false}
    }
    DisposableEffect(activity){ onDispose {activity.brightness(original)} }
    LaunchedEffect(d.playing,active,mode){
        signal.value=Signal()
        while(active && d.playing && d.dsp.watching){signal.value=d.dsp.signal;delay(50)}
    }
    val angle=remember { Animatable(0f) }
    LaunchedEffect(active,mode,d.playing) {
        if(mode==1 && active && d.playing) while(true){
            angle.animateTo(360f,tween(((360-angle.value)*24).toInt(),easing=LinearEasing))
            angle.snapTo(0f)
        }
    }
    val accent=p.accent
    val ink=if(mode==3) Color.White else p.ink
    val background=if(mode==3) Color.Black else p.surface
    val play={if(d.queue.isEmpty()) d.play(d.songs,0) else d.toggle()}
    BoxWithConstraints(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(background)
        .pointerInput(song){
            detectTapGestures(onDoubleTap={song?.let{a.star(it)}},onLongPress={details=true})
        }.pointerInput(song) {
            var dx=0f;var dy=0f;var volume=0f;var left=false;var start=0f
            detectDragGestures(onDragStart={ dx=0f;dy=0f;left=it.x<size.width/2;volume=a.number("level",65).toFloat();start=brightness },
                onDragEnd={if(abs(dx)>55.dp.toPx() && abs(dx)>abs(dy)) {if(dx<0)d.next() else d.previous()}}){change,pan->
                change.consume();dx+=pan.x;dy+=pan.y
                if(abs(dy)>abs(dx) && abs(dy)>10.dp.toPx()){
                    if(left){brightness=(start-dy/size.height).coerceIn(.02f,1f);activity.brightness(brightness)}
                    else d.level((volume-100*dy/size.height).toInt())
                }
            }
        }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false)
                var two=false
                var moved=false
                do {
                    val event=awaitPointerEvent()
                    two=two || event.changes.count{it.pressed}==2
                    if(event.changes.any {it.positionChangeIgnoreConsumed().getDistance()>6.dp.toPx()}) moved=true
                } while(event.changes.any{it.pressed})
                if(two && !moved) play()
            }
        }) {
        val side=minOf(maxWidth*.4f,maxHeight*.86f)
        Row(Modifier.fillMaxSize().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
            if(mode!=2) Box(Modifier.size(side),contentAlignment=Alignment.Center) {
                if(mode==1){
                    Box(Modifier.fillMaxSize().graphicsLayer{rotationZ=angle.value}.clip(CircleShape).background(Color(0xff131315)),contentAlignment=Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()){
                            drawCircle(Brush.sweepGradient(listOf(Color(0xff101014),Color(0xff535159),Color(0xff131317),Color(0xff101014),Color(0xff47454c),Color(0xff101014))))
                            repeat(40){drawCircle(Color.White.copy(.1f),size.width*(.23f+it*.0065f),style=androidx.compose.ui.graphics.drawscope.Stroke(1f))}
                        }
                        Cover(song,Modifier.fillMaxSize(.44f).clip(CircleShape),512)
                        Box(Modifier.size(8.dp).background(Color.Black,CircleShape))
                    }
                    Canvas(Modifier.fillMaxSize().graphicsLayer{rotationZ=if(d.playing) 0f else -14f;transformOrigin=TransformOrigin(.94f,.04f)}){
                        val pivot=Offset(size.width*.94f,size.height*.05f)
                        val stylus=Offset(size.width*.82f,size.height*.55f)
                        drawLine(Color.LightGray,pivot,stylus,4.dp.toPx(),StrokeCap.Round)
                        drawCircle(Color.Gray,12.dp.toPx(),pivot)
                        drawCircle(Color.LightGray,7.dp.toPx(),pivot)
                        drawLine(accent,stylus,stylus+Offset(-7.dp.toPx(),9.dp.toPx()),9.dp.toPx(),StrokeCap.Round)
                    }
                } else Cover(song,Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium),768)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Txt(song?.title ?: "선택한 곡 없음",28,ink,Modifier.weight(1f),lines=2)
                    if(song!=null) Key(if(song.uri in a.list("stars")) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,"즐겨찾기",c=ink){a.star(song)}
                }
                Txt(listOfNotNull(song?.artist,song?.album).filter{it.isNotEmpty()}.joinToString(" · "),15,ink)
                if(mode!=3) Txt(song?.format.orEmpty(),13,accent)
                if(mode==0 || mode==2) Canvas(Modifier.fillMaxWidth().height(if(mode==2) 100.dp else 38.dp)) {
                    val data=signal.value
                    if(mode==2) {
                        val w=size.width/32
                        data.bins.forEachIndexed { i,v->
                            val h=max(2f,size.height*v)
                            drawRoundRect(accent,Offset(i*w,size.height-h),Size(w*.74f,h),CornerRadius(3f))
                        }
                    } else listOf(data.left,data.right).forEachIndexed { row,v ->
                        repeat(30){i->
                            val color=if(i>=26) Color(0xffec735f) else accent
                            drawRect(if(i<sqrt(v)*30) color else color.copy(.16f),Offset(i*size.width/30,row*size.height/2),Size(size.width/34,size.height*.36f))
                        }
                    }
                }
                if(mode==4) Choice("사진과 함께 보기"){a.set("gallery",0);if(!d.playing)play();s.goto(Page.Gallery)}
            }
        }
    }
    if(details && song!=null) AlertDialog(onDismissRequest={details=false},title={Text(song.title)},
        text={Text(listOf(song.artist,song.album,song.genre,song.format,song.folder).filter{it.isNotBlank()}.joinToString("\n"))},
        confirmButton={TextButton(onClick={details=false}){Text("닫기")}})
}

internal val builtInCovers = linkedMapOf(
    R.raw.gallery_jazz to R.raw.sleeve_jazz,
    R.raw.gallery_piano to R.raw.sleeve_piano,
    R.raw.gallery_nature to R.raw.sleeve_nature,
    R.raw.gallery_rain to R.raw.sleeve_rain
)

internal fun coverResource(uri:String):Int? {
    val prefix = "android.resource://com.coredoit.panel/"
    if (!uri.startsWith(prefix)) return null
    return builtInCovers[uri.removePrefix(prefix).toIntOrNull() ?: return null]
}

internal fun decodeCover(ctx:android.content.Context, id:Int, size:Int):android.graphics.Bitmap? {
    val options = android.graphics.BitmapFactory.Options().apply {
        inScaled = false
        inSampleSize = 1
        while (960 / (inSampleSize * 2) >= size.coerceAtLeast(1)) {
            inSampleSize *= 2
        }
    }
    return android.graphics.BitmapFactory.decodeResource(ctx.resources,id,options)
}

// Small, deterministic sleeve illustrations for tracks without embedded artwork.
@Composable internal fun Sleeve(song:Song?) {
    Canvas(Modifier.fillMaxSize()){drawSleeve(song)}
}
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSleeve(song:Song?){
    val theme=if(song?.artist=="Coredoit") moods.indexOf(song.title) else Math.floorMod(song?.uri.hashCode(),4)
        val w=size.width
        val h=size.height
        val random=kotlin.random.Random(song?.title.hashCode())
        val colors=when(theme) {
            0->listOf(Color(0xff371b49),Color(0xffcb5460),Color(0xffffb064))
            1->listOf(Color(0xff253458),Color(0xff8586bb),Color(0xfff6c9bc))
            2->listOf(Color(0xff297982),Color(0xffb9cbad),Color(0xffffcc81))
            else->listOf(Color(0xff0d203e),Color(0xff375784),Color(0xff86bac2))
        }
        drawRect(Brush.verticalGradient(colors,endY=h*.83f))
        val sun=Offset(w*(if(theme==0).68f else .36f),h*.35f)
        drawCircle(Color(0xffffefc6),w*.165f,sun)
        repeat(70){
            drawCircle(Color.White.copy(.5f),w*.002f,Offset(random.nextFloat()*w,random.nextFloat()*h*.44f))
        }
        repeat(4){i->
            val path=Path()
            path.moveTo(0f,h)
            for(j in 0..80){
                val y=.51+i*.105+.08*sin(j*.085+i*2)+.04*sin(j*.16+i*5)+random.nextFloat()*.022
                path.lineTo(w*j/80,h*y.toFloat())
            }
            path.lineTo(w,h);path.close()
            drawPath(path,lerp(colors.first(),Color(0xff090e1b),i*.22f).copy(.55f+i*.15f))
        }
        if(theme==0) repeat(12){ i->
            val x=w*i/12
            val y=h*(.55f+random.nextFloat()*.32f)
            drawRect(Color(0xff19162a),Offset(x,y),Size(w/12+1,h-y))
            repeat(7){r->if(random.nextBoolean())drawRect(Color(0xfff5ac61),Offset(x+.02f*w,y+r*h*.04f+.03f*h),Size(w*.018f,h*.012f))}
        }
        if(theme==3) repeat(110) {
            val top=Offset(w*random.nextFloat(),h*random.nextFloat())
            drawLine(Color.White.copy(.27f),top,top+Offset(-w*.018f,h*.065f),w*.0025f)
        }
}
