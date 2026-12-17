package com.coredoit.panel

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.*
import kotlin.math.*

// During an anchored pinch the centroid and radius change by the same
// distance. Only parallel movement should win the initial scroll decision.
internal fun startScroll(pan:Float,spread:Float,slop:Float)=
    pan>slop && pan>abs(spread)*1.5f

internal fun pinchKey(spread:Float,slop:Float):String?=when {
    spread>slop*3 -> "="
    spread< -slop*3 -> "-"
    else -> null
}

internal fun spaceKey(fingers:Int,delta:Offset,slop:Float):String?=when {
    fingers!=3 || delta.getDistance()<=slop*5 -> null
    abs(delta.x)>abs(delta.y) -> if(delta.x>0)"Left" else "Right"
    else -> if(delta.y<0)"Up" else "Down"
}

@Composable internal fun TouchArea(link:MacSession,modifier:Modifier){
    TouchSurface(link.remote,link.settings,link.live,padPulse(link),modifier)
}

@Composable internal fun TouchSurface(input:RemoteStream,prefs:Album,live:Boolean,feedback:()->Unit,modifier:Modifier){
    val active=input.canPoint && live
    val shape=RoundedCornerShape(22.dp)
    val accent=if(active)tint(mint) else p.muted
    val edge=p.line
    val speed=prefs.number("cursorSpeed",50)
    val scroll=prefs.number("scrollSpeed",50)
    val precise=prefs.flag("precise")
    val accel=prefs.flag("accelerate",true)
    val natural=prefs.flag("natural",true)
    val tap=prefs.flag("tapClick",true)
    val gestures=prefs.flag("extraGestures")
    val left=prefs.flag("leftHand")
    val scope=rememberCoroutineScope()
    var pending by remember{mutableStateOf<Job?>(null)}
    var contacts by remember{mutableStateOf(emptyList<Offset>())}

    DisposableEffect(active){onDispose{pending?.cancel();input.release()}}
    Column(modifier,verticalArrangement=Arrangement.spacedBy(9.dp)){
        Box(Modifier.fillMaxWidth().weight(1f).clip(shape).background(Brush.verticalGradient(listOf(lerp(p.surface,p.ink,.045f),p.surface,lerp(p.surface,p.bg,.35f))))
            .border(1.dp,if(input.dragging)p.accent else edge,shape)
            .then(if(!active)Modifier else Modifier.pointerInput(input.epoch,speed,scroll,precise,accel,natural,tap,gestures,feedback){
                val scale=(speed+10)/60f/density
                val slop=viewConfiguration.touchSlop
                var previous=Offset.Zero
                try {
                    awaitEachGesture {
                        val first=awaitFirstDown()
                        first.consume()
                        contacts=listOf(first.position)
                        val second=pending?.isActive==true && (first.position-previous).getDistance()<slop*5
                        if(pending?.isActive==true){
                            pending?.cancel()
                            if(!second)input.click(0)
                        }
                        val held=input.dragging
                        var moved=false
                        var maxFingers=1
                        var delta=Offset.Zero
                        var pinch=0f
                        var zoomed=false
                        var scrolling=false
                        var canceled=false
                        do {
                            val event=awaitPointerEvent()
                            val changes=event.changes
                            if(changes.any{it.isConsumed}){canceled=true;break}
                            val fingers=changes.count{it.pressed}
                            // A one-finger lead-in must not count towards a three-finger swipe.
                            if(fingers>maxFingers)delta=Offset.Zero
                            maxFingers=max(maxFingers,fingers)
                            val d=event.calculatePan()
                            if(fingers==maxFingers && fingers>0){
                                contacts=changes.filter{it.pressed}.map{it.position}
                                delta+=d
                                if(fingers==2 && !scrolling && !input.dragging){
                                    if(gestures && input.keyboard){
                                        pinch+=event.calculateCentroidSize()-event.calculateCentroidSize(false)
                                        if(abs(pinch)>slop)moved=true
                                        if(!zoomed && startScroll(delta.getDistance(),pinch,slop)){
                                            scrolling=true
                                        }else pinchKey(pinch,slop)?.let{code->
                                            input.key(code,1)
                                            pinch=0f;zoomed=true;moved=true
                                        }
                                    }else scrolling=true
                                }
                                if(!moved && delta.getDistance()>slop){
                                    moved=true
                                    if(second && fingers==1 && !held)input.drag(true)
                                }
                                if(moved && !zoomed){
                                    if(fingers==1){
                                        val gain=if(precise).35f else if(accel)1f+min(1.8f,d.getDistance()/density/14f) else 1f
                                        input.delta("move",d.x*scale*gain,d.y*scale*gain)
                                    }else if(fingers==2 && scrolling && !input.dragging){
                                        val k=(scroll+10)/60f/density*(if(natural)1 else -1)
                                        input.delta("scroll",d.x*k,d.y*k)
                                    }
                                }
                            }
                            changes.forEach{it.consume()}
                        }while(changes.any{it.pressed})
                        contacts=emptyList()
                        when {
                            canceled -> input.release()
                            input.dragging && (!held || !moved) -> input.drag(false)
                            moved && !zoomed && !scrolling && gestures && input.keyboard ->
                                spaceKey(maxFingers,delta,slop)?.let{input.key(it,4)}
                            !moved && tap && maxFingers==2 -> {feedback();input.click(1)}
                            !moved && tap && maxFingers==1 -> {
                                feedback()
                                previous=first.position
                                if(second)input.click(0,2)
                                else pending=scope.launch{delay(220);input.click(0)}
                            }
                        }
                    }
                }finally{contacts=emptyList();pending?.cancel();input.release()}
            }), contentAlignment=Alignment.Center){
            val plate=p.surface
            val dot=p.ink.copy(alpha=.105f)
            val hotspot=if(input.dragging)p.accent else accent
            Canvas(Modifier.fillMaxSize()){
                val step=22.dp.toPx()
                val cols=(size.width/step).toInt()
                val rows=(size.height/step).toInt()
                for(i in 1 until cols) for(j in 1 until rows)
                    drawCircle(dot,.85.dp.toPx(),center+Offset((i-cols/2f)*step,(j-rows/2f)*step))
                drawRect(Brush.radialGradient(listOf(plate,plate.copy(alpha=0f)),radius=210.dp.toPx()))
            }
            Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(10.dp),
                verticalArrangement=Arrangement.spacedBy(5.dp)){
                Glyph(when {
                    !active->Icons.Rounded.Lock
                    input.dragging->Icons.Rounded.PanTool
                    else->Icons.Rounded.TouchApp
                },hotspot,32)
                Txt(when {
                    !active->input.reason(false,live)
                    input.dragging->"드래그 중 · 탭하여 놓기"
                    else->if(precise)"정밀 이동" else "한 손가락으로 이동"
                },17,p.ink,weight=FontWeight.SemiBold,lines=4)
                if(active && !input.dragging)
                    Txt(if(tap)"두 손가락 스크롤 · 두 손가락 탭으로 우클릭" else "두 손가락으로 스크롤",13,p.muted,lines=2)
            }
            Canvas(Modifier.fillMaxSize()){
                for(point in contacts){
                    drawCircle(Brush.radialGradient(listOf(hotspot.copy(alpha=.44f),Color.Transparent),
                        point,58.dp.toPx()),58.dp.toPx(),point)
                    drawCircle(hotspot,27.dp.toPx(),point,style=Stroke(1.5.dp.toPx()))
                    drawCircle(hotspot,4.dp.toPx(),point)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val narrow=maxWidth<440.dp
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(if(narrow)4.dp else 8.dp)){
                for(i in if(left)listOf(1,2,0,3) else listOf(0,2,1,3)){
                    val drag=i==3
                    val wheel=i==2
                    val enabled=active && (!input.dragging || drag)
                    val label=when(i){
                        0->"좌클릭"
                        1->"우클릭"
                        2->if(narrow)"휠" else "휠 클릭"
                        else->if(input.dragging)"놓기" else "드래그"
                    }
                    val icon=when(i){
                        0->Icons.Rounded.Mouse
                        1->Icons.Rounded.MoreHoriz
                        2->Icons.Rounded.SwapVert
                        else->if(input.dragging)Icons.Rounded.PanTool else Icons.Rounded.OpenWith
                    }
                    val color=when{
                        !enabled->p.muted.copy(alpha=.6f)
                        drag && input.dragging->p.bg
                        drag->p.accent
                        else->p.ink
                    }
                    val background=when{
                        enabled && drag && input.dragging->p.accent
                        enabled && drag->p.accent.copy(alpha=.13f)
                        else->p.surface
                    }
                    val button=RoundedCornerShape(14.dp)
                    val scrollAction=if(wheel && enabled)Modifier.pointerInput(input.epoch,natural,scroll){
                        val gain=(scroll+10)/60f/density*(if(natural)1 else -1)
                        detectVerticalDragGestures{change,dy->
                            change.consume()
                            input.delta("scroll",0f,dy*gain)
                        }
                    } else Modifier
                    Row(Modifier.weight(if(narrow)1f else if(drag || wheel).72f else 1f)
                        .height(if(narrow)54.dp else 64.dp).clip(button)
                        .background(background).border(1.dp,edge,button)
                        .then(scrollAction)
                        .semantics{if(wheel)contentDescription="휠 클릭 또는 위아래로 밀어 스크롤"}
                        .clickable(enabled=enabled,role=Role.Button){
                            pending?.cancel()
                            feedback()
                            if(drag)input.drag(!input.dragging) else input.click(i)
                        },horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
                        verticalAlignment=Alignment.CenterVertically){
                        if(!narrow || wheel)Glyph(icon,color,20)
                        Txt(label,if(narrow)13 else 15,color,weight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
