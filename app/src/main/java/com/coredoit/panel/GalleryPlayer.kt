package com.coredoit.panel

import android.content.*
import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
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
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.pm.ActivityInfo

private val intervals=listOf(5,10,30,60,300,600,1800)
internal fun Album.seconds()=intervals.getOrNull(number("interval",2)) ?: number("custom",30).coerceIn(1,86400)
internal fun photoOrder(items:List<Photo>,order:Int)=when(order) {
    1->items.sortedBy { it.name.lowercase() }
    2->items.sortedByDescending { it.date }
    3->items.sortedBy { it.date }
    4->items.shuffled()
    else->items
}
internal fun nextSlide(i:Int,step:Int,size:Int,repeat:Boolean):Int? {
    if(size==0) return null
    val next=i+step
    return if(repeat) Math.floorMod(next,size) else next.takeIf { it in 0 until size }
}

@Composable internal fun PlaybackOptions(a:Album)=with(a) {
    Plate {
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)){
            Txt("재생 설정 · 자동 저장",18,p.ink)
            choices("interval","사진 전환",listOf("5초","10초","30초","1분","5분","10분","30분","직접 입력"),2)
            if(number("interval",2)==7) OutlinedTextField(get("custom","30"),{
                if(it.length<=5 && it.all(Char::isDigit)) set("custom",it)
            },label={ Text("초 · 1~86400 (적용 "+seconds()+"초)") })
            choices("order","순서",listOf("선택순","이름순","최신 수정순","오래된순","랜덤"),4)
            if(number("order",4)==4 && flag("repeat",true)) toggle("uniqueRound","한 바퀴 안에서 중복 방지",true)
            toggle("repeat","반복 재생",true)
            toggle("resume","마지막 사진부터 이어보기",true)
            choices("effect","전환 효과",listOf("없음","페이드","슬라이드","확대","축소","랜덤"),1)
            choices("speed","전환 속도",listOf("느리게","보통","빠르게"),1)
            toggle("motion","천천히 확대")
        }
    }
    Plate {
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)){
            choices("fit","사진 크기",listOf("전체 보기","채우기","원본"))
            choices("matte","여백",listOf("검정","흰색","테마색","블러","직접 지정"),3)
            if(number("matte",3)==4) OutlinedTextField(get("hex","20252D"),{ text ->
                if(text.length<=6 && text.all { it.digitToIntOrNull(16)!=null }) set("hex",text)
            },label={Text("배경색 RGB · 6자리")},singleLine=true)
            choices("portrait","세로 사진",listOf("중앙","두 장 나란히"))
            choices("rotation","사진 회전",listOf("자동","90°","180°","270°"))
            choices("orientation","화면 방향",listOf("자동","가로","세로"))
            Txt("밝기 "+number("brightness",70)+"%",14,p.muted)
            Slider(number("brightness",70).toFloat(),{set("brightness",it.toInt())},valueRange=1f..100f)
            toggle("awake","재생 중 화면 유지",true)
            toggle("cool","온도 경고 기준 이상이면 밝기 25%로 제한",true)
            toggle("emptyClock","재생할 사진이 사라지면 탁상시계")
            Txt("시작·무입력·충전·야간 전환은 모드 → 자동화에서 설정합니다.",14,p.muted,lines=3)
            Txt("좌우로 넘기기 · 위아래 밝기 · 두 번 탭 재생/정지 · 길게 눌러 정보 · 두 손가락 확대",14,p.muted,lines=4)
        }
    }
}

internal data class Frame(val photo:Photo,val image:ImageBitmap,val second:ImageBitmap?=null)
@Composable internal fun Picture(a:Album,f:Frame,zoom:Float,paused:Boolean) {
    val matte=a.number("matte",3)
    val scale=when(a.number("fit")){1->ContentScale.Crop;2->ContentScale.None;else->ContentScale.Fit}
    val motion=remember(f){Animatable(1f)}
    LaunchedEffect(f,paused) {
        if(a.flag("motion") && !paused) motion.animateTo(1.13f,tween(a.seconds()*1000))
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(when(matte){1->Color.White;2->p.surface;4->Color(0xff000000.toInt() or (a.get("hex","20252D").takeIf{it.length==6}?.toIntOrNull(16) ?: 0));else->Color.Black})){
        if(matte==3 && android.os.Build.VERSION.SDK_INT>=31)
            Image(f.image,null,Modifier.fillMaxSize().blur(32.dp).alpha(.55f),contentScale=ContentScale.Crop)
        Row(Modifier.fillMaxSize().scale(zoom*motion.value)){
            listOfNotNull(f.image,f.second).forEach { bitmap ->
                val rotation=a.number("rotation")
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clipToBounds(),contentAlignment=Alignment.Center) {
                    val box=if(rotation%2==1) Modifier.requiredSize(maxHeight,maxWidth) else Modifier.fillMaxSize()
                    Image(bitmap,f.photo.name,box.rotate(rotation*90f),contentScale=scale)
                }
            }
        }
    }
}
@Composable internal fun GalleryPlayer(s:BoardState,a:Album,photos:List<Photo>,settings:(Boolean)->Unit) {
    val ctx=LocalContext.current as MainActivity
    val owner=LocalLifecycleOwner.current
    val resumed=owner.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    val config=LocalConfiguration.current
    val landscape=config.screenWidthDp>config.screenHeightDp
    val resumeKey=a.source+"Last"
    val order=a.number("order",4)
    val unique=a.flag("uniqueRound",true)
    val playlist=remember(photos,order){photoOrder(photos,order)}
    var tick by remember {mutableIntStateOf(0)}
    var i by remember(playlist){mutableIntStateOf(if(a.flag("resume",true)) playlist.indexOfFirst { it.uri==a.get(resumeKey) }.coerceAtLeast(0) else 0)}
    val photo=playlist[i]
    var paused by rememberSaveable { mutableStateOf(false) }
    var muted by rememberSaveable {mutableStateOf(false)}
    var controls by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    var zoom by remember(photo){ mutableFloatStateOf(1f) }
    var brightness by remember { mutableFloatStateOf(a.number("brightness",70)/100f) }
    val repeat=a.flag("repeat",true)
    val cache=remember { android.util.LruCache<String,ImageBitmap>(3) }
    val limit=maxOf(ctx.resources.displayMetrics.widthPixels,ctx.resources.displayMetrics.heightPixels).coerceIn(1024,2560)
    suspend fun decode(item:Photo)=cache.get(item.uri) ?: readPhoto(ctx.contentResolver,item,limit)?.also { cache.put(item.uri,it) }
    var frame by remember(playlist){mutableStateOf<Frame?>(null)}
    var failures by remember(playlist){mutableIntStateOf(0)}
    fun move(step:Int) {
        val next=nextSlide(i,step,playlist.size,repeat)
        if(next==null) { paused=true;controls=true } else i=next
    }
    LaunchedEffect(photo,landscape,resumed) {
        if(!resumed) return@LaunchedEffect
        val image=decode(photo)
        if(image==null) {
            failures++
            if(failures>=playlist.size || (!repeat && i==playlist.lastIndex)) settings(true) else move(1)
            return@LaunchedEffect
        }
        failures=0
        val pair=landscape && a.number("portrait")==1 && image.height>image.width && i<playlist.lastIndex
        val second=if(pair) decode(playlist[i+1])?.takeIf{it.height>it.width} else null
        frame=Frame(photo,image,second)
        a.set(resumeKey,photo.uri)
        playlist.getOrNull(i+if(second==null) 1 else 2)?.let { decode(it) }
    }
    val step=if(frame?.second==null) 1 else 2
    val active=resumed && !paused && !info && zoom==1f && frame?.photo==photo
    LaunchedEffect(active,photo,step,tick) {
        if(active && playlist.size>1) {
            delay(a.seconds()*1000L)
            if(order==4 && !unique && repeat) { i=playlist.indices.random(); tick++ } else move(step)
        }
    }
    LaunchedEffect(controls){ if(controls){delay(5000);controls=false} }
    DisposableEffect(ctx) {
        val bars=WindowCompat.getInsetsController(ctx.window,ctx.window.decorView)
        val old=bars.systemBarsBehavior
        val orientation=ctx.requestedOrientation
        val light=ctx.window.attributes.screenBrightness
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        when(a.number("orientation")){
            1->ctx.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2->ctx.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        onDispose {
            bars.systemBarsBehavior=old
            bars.show(WindowInsetsCompat.Type.systemBars())
            ctx.brightness(light)
            ctx.requestedOrientation=orientation
        }
    }
    DisposableEffect(a){ a.running=true; onDispose {a.running=false} }
    val hot=a.flag("cool",true) && (s.data.temp ?: 0.0)>=s.options.rules.warm
    SideEffect { ctx.brightness(if(hot) minOf(.25f,brightness) else brightness) }
    val duration=listOf(1500,750,300)[a.number("speed",1)]
    val effect=remember(photo){a.number("effect",1).let { if(it==5) (1..4).random() else it }}
    Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
        val current=frame
        if(current==null) CircularProgressIndicator() else {
            GalleryLayout(a,s.data,current.photo,i+1,playlist.size) {
            AnimatedContent(current,transitionSpec={
                when(effect) {
                    0->EnterTransition.None togetherWith ExitTransition.None
                    2->slideInHorizontally(tween(duration)){it} togetherWith slideOutHorizontally(tween(duration)){-it}
                    3,4->(scaleIn(tween(duration),initialScale=if(effect==3) .8f else 1.2f)+fadeIn(tween(duration))) togetherWith fadeOut(tween(duration))
                    else->fadeIn(tween(duration)) togetherWith fadeOut(tween(duration))
                }
            },label="사진 전환"){ Picture(a,it,zoom,!active) }
            }
        }
        Box(Modifier.fillMaxSize().padding(horizontal=26.dp,vertical=24.dp)
            .pointerInput(photo){ detectTapGestures(onTap={controls=!controls},onDoubleTap={paused=!paused;controls=true},onLongPress={info=true}) }
            .pointerInput(photo,step){
                var dx=0f
                var dy=0f
                var last=0L
                detectTransformGestures { _,pan,factor,_ ->
                    val now=android.os.SystemClock.uptimeMillis()
                    if(now-last>200) { dx=0f;dy=0f }
                    last=now
                    if(factor!=1f) {zoom=(zoom*factor).coerceIn(1f,4f);dx=0f;dy=0f}
                    else if(zoom==1f){
                        dx+=pan.x;dy+=pan.y
                        if(kotlin.math.abs(dx)>65.dp.toPx() && kotlin.math.abs(dx)>kotlin.math.abs(dy)) {
                            move(if(dx<0) step else -1);dx=0f
                        } else if(kotlin.math.abs(dy)>kotlin.math.abs(dx)) brightness=(brightness-pan.y/size.height).coerceIn(.01f,1f)
                    }
                }
            })
        val music=if(current!=null) GalleryAudio(s,a,paused,muted,controls) else null
        if(controls && music!=null) Row(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(12.dp)
            .widthIn(max=340.dp).background(p.surface,MaterialTheme.shapes.large).padding(horizontal=10.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Key(if(muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,"배경 음악 전환"){muted=!muted}
            Txt(music,14,p.ink,Modifier.weight(1f),lines=2)
        }
        if(controls) Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp)
            .background(p.surface,MaterialTheme.shapes.large).padding(6.dp),verticalAlignment=Alignment.CenterVertically){
            Key(Icons.Rounded.SkipPrevious,"이전"){ move(-1) }
            Key(if(paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,"재생 전환"){paused=!paused;zoom=1f}
            Key(Icons.Rounded.SkipNext,"다음"){move(step)}
            Txt(" ${i+1} / ${playlist.size} ",14,p.ink)
            Key(Icons.Rounded.Settings,"갤러리 설정"){settings(false)}
            Key(Icons.Rounded.Close,"종료"){s.goto(Page.Dash)}
        }
    }
    if(info) AlertDialog(onDismissRequest={info=false},title={Text(photo.name)},
        text={Text("사진 ${i+1} / ${playlist.size} · 원본은 유지됩니다.")},
        confirmButton={TextButton(onClick={a.save(a.excluded,a.list(a.excluded)+photo.uri);info=false}){Text("재생에서 제외")}},
        dismissButton={TextButton(onClick={info=false}){Text("닫기")}})
}
