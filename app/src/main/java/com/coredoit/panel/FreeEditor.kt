package com.coredoit.panel

import android.content.*
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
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

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex

private val Board.endRow get()=tiles.maxOf { val c=checkNotNull(it.cell);c.y+c.rows }

@Composable internal fun FreeDashboard(s:BoardState,b:Board,modifier:Modifier){
    BoxWithConstraints(modifier){
        val gap=12.dp
        val dx=(maxWidth+gap)/12
        val dy=maxOf(63.dp*max(1f,LocalDensity.current.fontScale),(maxHeight+gap)/maxOf(10,b.endRow))
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){
            Box(Modifier.fillMaxWidth().height(dy*b.endRow-gap)){
                b.tiles.forEach { slot->key(slot.type){
                    val c=checkNotNull(slot.cell)
                    DashboardTile(s,slot,Modifier.offset(dx*c.x,dy*c.y).size(dx*slot.width-gap,dy*c.rows-gap))
                } }
            }
        }
    }
}

@Composable internal fun FreeEditor(b:Board,modifier:Modifier,update:(Board)->Unit) {
    var selected by remember { mutableStateOf(b.tiles.first().type) }
    val tile=b.tiles.find {it.type==selected} ?: b.tiles.first()
    val pos=checkNotNull(tile.cell)
    val scroll=rememberScrollState()
    var add by remember {mutableStateOf(false)}
    fun change(x:Int=pos.x,y:Int=pos.y,w:Int=tile.width,h:Int=pos.rows) {
        update(b.position(tile.type,x,y,w,h))
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Txt("카드를 끌어 옮기고 오른쪽 아래 모서리로 크기를 조절하세요. 좁은 화면은 위치 순으로 다시 정렬됩니다.",13,p.muted,lines=2)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(4.dp)){
            Choice("위젯 추가",on=add,icon=Icons.Rounded.Add){add=!add}
            Txt(tile.type.title+"   "+tile.width+" × "+pos.rows,14,p.accent,Modifier.padding(horizontal=12.dp),FontWeight.SemiBold)
            Key(Icons.AutoMirrored.Rounded.ArrowBack,"왼쪽",pos.x>0){change(x=pos.x-1)}
            Key(Icons.AutoMirrored.Rounded.ArrowForward,"오른쪽",pos.x+tile.width<12){change(x=pos.x+1)}
            Key(Icons.Rounded.ArrowUpward,"위",pos.y>0){change(y=pos.y-1)}
            Key(Icons.Rounded.ArrowDownward,"아래",pos.y+pos.rows<FREE_ROWS){change(y=pos.y+1)}
            Txt("너비",13,p.muted)
            Key(Icons.Rounded.Remove,"너비 축소",tile.width>4){change(w=tile.width-1)}
            Key(Icons.Rounded.Add,"너비 확대",tile.width<12){change(w=tile.width+1)}
            Txt("높이",13,p.muted)
            Key(Icons.Rounded.Remove,"높이 축소",pos.rows>tile.type.minRows){change(h=pos.rows-1)}
            Key(Icons.Rounded.Add,"높이 확대",pos.rows<10){change(h=pos.rows+1)}
            Key(Icons.Rounded.Palette,"색상 변경") { update(b.copy(tiles=b.tiles.map {
                if(it.type==tile.type)it.copy(color=(it.color+1)%6) else it
            })) }
            Key(Icons.Rounded.DeleteOutline,"위젯 삭제",b.tiles.size>1,tint(rose)) {
                val list=b.tiles-tile
                selected=list.first().type
                update(b.copy(tiles=list))
            }
        }
        if(add) {
            val available=Tile.entries.filter {type->b.tiles.none {it.type==type}}
            if(available.isEmpty())Txt("모든 위젯이 배치되어 있습니다.",14,p.muted)
            else Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                available.forEach {t->Choice(t.title,icon=t.glyph()){
                    val next=b.position(t,0,b.endRow,t.span,t.minRows)
                    if(next!=b){
                        update(next); selected=t; add=false
                    }
                }}
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.secondary)){
            val dx=maxWidth/12
            val dy=(maxHeight/12).coerceIn(32.dp,56.dp)
            val gridColor=p.line
            val cells=(b.endRow+3).coerceIn(12,FREE_ROWS)
            val dxPx=with(LocalDensity.current){dx.toPx()}
            val dyPx=with(LocalDensity.current){dy.toPx()}
            LaunchedEffect(b.tiles.size) {
                if(pos.y*dyPx>scroll.value+scroll.viewportSize-dyPx*2)scroll.animateScrollTo((pos.y*dyPx).toInt())
            }
            Box(Modifier.fillMaxSize().verticalScroll(scroll)){
                Box(Modifier.fillMaxWidth().height(dy*cells)){
                    Canvas(Modifier.matchParentSize()){
                        for(i in 1..11) drawLine(gridColor,Offset(i*dxPx,0f),Offset(i*dxPx,size.height))
                        for(i in 1 until cells) drawLine(gridColor,Offset(0f,i*dyPx),Offset(size.width,i*dyPx))
                    }
                    b.tiles.forEach { item->key(item.type) {
                        val c=checkNotNull(item.cell)
                        val color=tint(tones.getOrNull(item.color-1) ?: item.type.defaultColor())
                        val chosen=item.type==tile.type
                        var delta by remember { mutableStateOf(Offset.Zero) }
                        var resizing by remember { mutableStateOf(false) }
                        val freshUpdate by rememberUpdatedState(update)
                        val dX=(delta.x/dxPx).roundToInt()
                        val dY=(delta.y/dyPx).roundToInt()
                        val w=if(resizing)(item.width+dX).coerceIn(4,12-c.x) else item.width
                        val h=if(resizing)(c.rows+dY).coerceIn(item.type.minRows,minOf(10,FREE_ROWS-c.y)) else c.rows
                        val x=if(resizing)c.x else (c.x+dX).coerceIn(0,12-w)
                        val y=if(resizing)c.y else (c.y+dY).coerceIn(0,FREE_ROWS-h)
                        val shape=RoundedCornerShape(12.dp)
                        Box(Modifier.offset(dx*x,dy*y).size(dx*w,dy*h).padding(3.dp)
                            .zIndex(if(delta!=Offset.Zero)3f else if(chosen)1f else 0f).clip(shape)
                            .background(lerp(p.surface,color,if(chosen).20f else .08f))
                            .border(if(chosen)2.dp else 1.dp,color.copy(if(chosen).84f else .28f),shape)
                            .pointerInput(b,item,dxPx,dyPx){
                                detectDragGestures(onDragStart={ at->
                                    selected=item.type; delta=Offset.Zero
                                    resizing=at.x>size.width-48.dp.toPx() && at.y>size.height-48.dp.toPx()
                                },onDragCancel={delta=Offset.Zero;resizing=false},onDragEnd={
                                    val col=(delta.x/dxPx).roundToInt()
                                    val row=(delta.y/dyPx).roundToInt()
                                    val next=if(resizing)b.position(item.type,c.x,c.y,(item.width+col).coerceAtMost(12-c.x),c.rows+row)
                                        else b.position(item.type,c.x+col,c.y+row,item.width,c.rows)
                                    delta=Offset.Zero;resizing=false;freshUpdate(next)
                                }){change,move->change.consume();delta+=move}
                            }.clickable{selected=item.type}){
                            Row(Modifier.align(Alignment.CenterStart).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                Glyph(item.type.glyph(),color,20)
                                Txt(item.type.title,14,p.ink,Modifier.weight(1f),FontWeight.Medium)
                                if(dx*w>220.dp)Txt("$w × $h",13,p.muted,modifier=Modifier.padding(end=25.dp))
                            }
                            Box(Modifier.align(Alignment.BottomEnd).padding(6.dp)){ Glyph(Icons.Rounded.OpenInFull,color,19) }
                        }
                    }}
                }
            }
        }
    }
}
