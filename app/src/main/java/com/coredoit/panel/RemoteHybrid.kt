package com.coredoit.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class Shortcut(val label:String,val code:String,val flags:Int=0)
private val presets=linkedMapOf(
    "사용자" to emptyList<Shortcut>(),
    "일반" to listOf(Shortcut("복사","C",1),Shortcut("붙여넣기","V",1),Shortcut("전체 선택","A",1),Shortcut("실행 취소","Z",1),Shortcut("저장","S",1),Shortcut("앱 전환","Tab",1),Shortcut("검색","Space",1)),
    "개발" to listOf(Shortcut("중단 ⌃C","C",4),Shortcut("탭","Tab"),Shortcut("Esc","Esc"),Shortcut("↑","Up"),Shortcut("↓","Down"),Shortcut("Enter","Enter")),
    "AI 코딩" to listOf(Shortcut("줄바꿈","Enter",8),Shortcut("Enter","Enter"),Shortcut("Esc","Esc"),Shortcut("Tab","Tab"),Shortcut("붙여넣기","V",1)),
    "브라우저" to listOf(Shortcut("이전","[",1),Shortcut("다음","]",1),Shortcut("새 탭","T",1),Shortcut("새로고침","R",1),Shortcut("주소","L",1)),
    "미디어" to listOf(Shortcut("이전 곡","prev"),Shortcut("재생 / 정지","play"),Shortcut("다음 곡","next"),Shortcut("음소거","mute")),
    "발표" to listOf(Shortcut("이전","Left"),Shortcut("다음","Right"),Shortcut("종료","Esc"))
)

private fun Shortcut.icon()=with(Icons.Rounded){
    when(code){
        "C" -> if(flags==4)Stop else ContentCopy
        "V" -> ContentPaste
        "A" -> SelectAll
        "Z" -> Icons.AutoMirrored.Rounded.Undo
        "S" -> Save
        "Tab" -> if(flags==1)FlipToFront else Icons.AutoMirrored.Rounded.KeyboardTab
        "L","Space" -> Search
        "Esc" -> Close
        "Up" -> ArrowUpward
        "Down" -> ArrowDownward
        "[","Left" -> ChevronLeft
        "]","Right" -> ChevronRight
        "Enter" -> Icons.AutoMirrored.Rounded.KeyboardReturn
        "T" -> Add
        "R" -> Refresh
        "prev" -> SkipPrevious
        "next" -> SkipNext
        "play" -> PlayArrow
        "mute" -> Icons.AutoMirrored.Rounded.VolumeOff
        else -> Keyboard
    }
}

internal fun moveShortcut(ids:List<String>,id:String,steps:Int):List<String>{
    val index=ids.indexOf(id)
    if(index<0)return ids
    return ids.toMutableList().apply{
        removeAt(index)
        add((index+steps).coerceIn(0,size),id)
    }
}

private val choices=with(Icons.Rounded){linkedMapOf("즐겨찾기" to Star,"직장" to Work,"코드" to Code,
    "검색" to Search,"음악" to MusicNote,"키보드" to Keyboard,"저장" to Save)}

@Composable internal fun Hybrid(link:MacSession,wide:Boolean){
    val prefs=link.settings
    val reverse=prefs.flag("swapPad")
    var typing by remember { mutableStateOf(false) }
    val saved=prefs.number("padShare",60).coerceIn(40,70)
    var share by remember(saved){mutableFloatStateOf(saved/100f)}
    val panel:@Composable (Modifier)->Unit={modifier->
        if(typing){
            Column(modifier){
                TextButton(onClick={typing=false}){
                    Glyph(Icons.Rounded.ExpandLess,p.accent,20)
                    Txt("단축키로 돌아가기",14,p.accent)
                }
                RemoteKeyboard(link,Modifier.weight(1f).fillMaxWidth(),compact=true)
            }
        } else ShortcutPanel(link,modifier){link.remote.release();typing=true}
    }
    BoxWithConstraints(Modifier.fillMaxSize()){
    val horizontal=wide && !typing
    val span=with(LocalDensity.current){((if(horizontal)maxWidth else maxHeight)-26.dp).toPx().coerceAtLeast(1f)}
    val divider:@Composable ()->Unit={
        Box((if(horizontal)Modifier.fillMaxHeight().width(26.dp) else Modifier.fillMaxWidth().height(26.dp))
            .draggable(rememberDraggableState{delta->
                share=(share+delta/span*(if(horizontal && reverse)-1 else 1)).coerceIn(.4f,.7f)
            },if(horizontal)Orientation.Horizontal else Orientation.Vertical,
                onDragStarted={link.remote.release()},onDragStopped={prefs.set("padShare",(share*100).roundToInt())}),
            contentAlignment=Alignment.Center){
            Box((if(horizontal)Modifier.size(5.dp,60.dp) else Modifier.size(60.dp,5.dp))
                .background(p.accent.copy(.65f),RoundedCornerShape(4.dp)))
        }
    }
    if(horizontal)Row(Modifier.fillMaxSize()){
        if(reverse)panel(Modifier.weight(1f-share).fillMaxHeight())
        if(reverse)divider()
        TouchArea(link,Modifier.weight(share).fillMaxHeight())
        if(!reverse)divider()
        if(!reverse)panel(Modifier.weight(1f-share).fillMaxHeight())
    }else {
        val pad=if(typing).30f else share
        val showPad=!typing || maxHeight>=440.dp
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(if(typing)10.dp else 0.dp)){
            if(showPad)TouchArea(link,Modifier.weight(pad).fillMaxWidth())
            if(!typing)divider()
            panel(Modifier.weight(1f-pad).fillMaxWidth())

        }
    }
}

}

@Composable private fun ShortcutPanel(link:MacSession,modifier:Modifier,openKeyboard:()->Unit){
    val keys=link.live && link.remote.canType
    val prefs=link.settings
    val profile=prefs.get("inputPreset","일반").takeIf{it in presets} ?: "일반"
    val shortcuts=if(profile!="사용자") presets.getValue(profile) else
        prefs.list("remoteKeys").mapNotNull { saved->
            val flags=saved.substringBefore(":").toIntOrNull()?.takeIf{it in 0..15} ?: return@mapNotNull null
            val code=saved.substringAfter(":")
            val prefix=listOf("⌘","⌥","⌃","⇧").filterIndexed{i,_->flags and (1 shl i)!=0}.joinToString("")
            Shortcut(prefix+code,code,flags)
        }
    fun token(item:Shortcut)=if(profile=="사용자")"${item.flags}:${item.code}" else item.code
    fun iconKey(item:Shortcut)="rpIcon:$profile:"+token(item)
    fun icon(item:Shortcut)=choices[prefs.get(iconKey(item))] ?: item.icon()
    var edit by remember(profile){mutableStateOf(false)}
    val order=prefs.list("rpOrder"+profile)
    val hidden=prefs.list("rpHide"+profile)
    val sorted=shortcuts.sortedBy{order.indexOf(token(it)).takeIf{index->index>=0} ?: 999}
    val shown=sorted.filter{edit || token(it) !in hidden}
    BoxWithConstraints(modifier){
        val columns=(maxWidth/118.dp).toInt().coerceIn(2,5)
        val tight=maxWidth<270.dp
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.weight(1f)){
                    var menu by remember{mutableStateOf(false)}
                    Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                        .background(p.secondary).clickable{menu=true}.padding(horizontal=8.dp),
                        verticalAlignment=Alignment.CenterVertically){
                        Txt(profile,14,p.ink,Modifier.weight(1f),FontWeight.SemiBold)
                        Glyph(Icons.Rounded.ExpandMore,p.accent,18)
                    }
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                        presets.keys.forEach{name->
                            DropdownMenuItem(text={Text(name)},trailingIcon={
                                if(name==profile)Icon(Icons.Rounded.Check,null)
                            },onClick={prefs.set("inputPreset",name);menu=false})
                        }
                    }
                }
                Box{
                    var ratios by remember{mutableStateOf(false)}
                    IconButton(onClick={ratios=true}){Glyph(Icons.Rounded.ViewWeek,desc="패드 비율")}
                    DropdownMenu(expanded=ratios,onDismissRequest={ratios=false}){
                        for(percent in 40..70 step 10)DropdownMenuItem(text={Text("패드 $percent%")},trailingIcon={
                            if(percent==prefs.number("padShare",60))Icon(Icons.Rounded.Check,null)
                        },onClick={link.remote.release();prefs.set("padShare",percent);ratios=false})
                    }
                }
                IconButton(onClick={edit=!edit}){
                    if(edit)Glyph(Icons.Rounded.Check,p.accent,desc="편집 완료")
                    else Glyph(Icons.Rounded.Edit,desc="버튼 편집")
                }
                if(!tight)IconButton(onClick=openKeyboard,enabled=keys){
                    Glyph(Icons.Rounded.Keyboard,if(keys)p.accent else p.muted,desc="키보드 열기")
                }
            }
            key(profile,edit){
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    if(tight)Choice("키보드 열기",Modifier.fillMaxWidth(),enabled=keys,click=openKeyboard)
                    if(profile!="미디어" && !keys)Txt(link.remote.reason(true,link.live),13,p.accent,lines=4)
                    if(shortcuts.isEmpty())Txt("키보드에서 조합 저장을 누르고 키를 선택하세요.",14,p.muted,lines=4)
                    else if(shown.isEmpty())Txt("버튼 편집에서 단축키를 표시하세요.",14,p.muted,lines=3)
                    if(edit){
                        shown.forEach{item->
                            val id=token(item)
                            val ids=shown.map(::token)
                            var distance by remember(id){mutableFloatStateOf(0f)}
                            var choose by remember(id){mutableStateOf(false)}
                            Column(Modifier.fillMaxWidth().background(if(distance==0f)p.bg else p.secondary,RoundedCornerShape(10.dp))){
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.size(46.dp).pointerInput(ids,id){
                                        detectVerticalDragGestures(onDragCancel={distance=0f},onDragEnd={
                                            prefs.save("rpOrder"+profile,moveShortcut(ids,id,(distance/104.dp.toPx()).roundToInt()))
                                            distance=0f
                                        }){change,dy->change.consume();distance+=dy}
                                    },contentAlignment=Alignment.Center){Glyph(Icons.Rounded.DragHandle,desc="끌어서 순서 변경")}
                                    val offset=with(LocalDensity.current){(distance/104.dp.toPx()).roundToInt()}
                                    val position=moveShortcut(ids,id,offset).indexOf(id)+1
                                    Txt("$position  "+item.label,14,p.ink,Modifier.weight(1f),lines=2)
                                    Box{
                                        IconButton(onClick={choose=true}){Glyph(icon(item),p.accent,desc="아이콘 선택")}
                                        DropdownMenu(expanded=choose,onDismissRequest={choose=false}){
                                            for(name in listOf("기본")+choices.keys)DropdownMenuItem(text={Text(name)},
                                                leadingIcon={Glyph(choices[name] ?: item.icon())},
                                                onClick={prefs.set(iconKey(item),name);choose=false})
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                                IconButton(onClick={prefs.save("rpOrder"+profile,listOf(id)+order.filterNot{it==id})}){
                                    Glyph(Icons.Rounded.VerticalAlignTop,desc="맨 앞으로")
                                }
                                IconButton(onClick={prefs.save("rpHide"+profile,if(id in hidden)hidden-id else hidden+id)}){
                                    if(id in hidden)Glyph(Icons.Rounded.VisibilityOff,desc="표시")
                                    else Glyph(Icons.Rounded.Visibility,desc="숨김")
                                }
                                if(profile=="사용자")IconButton(onClick={prefs.save("remoteKeys",prefs.list("remoteKeys")-id)}){
                                    Glyph(Icons.Rounded.Delete,desc="삭제")
                                }
                                }
                            }
                        }
                        Choice("초기화"){shortcuts.forEach{prefs.set(iconKey(it),"")};prefs.save("rpOrder"+profile,emptyList());prefs.save("rpHide"+profile,emptyList())}
                    }else shown.chunked(columns).forEach{items->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            items.forEach{item->ShortcutTile(link,item,icon(item),profile=="미디어",Modifier.weight(1f))}
                            repeat(columns-items.size){Spacer(Modifier.weight(1f))}
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ShortcutTile(link:MacSession,item:Shortcut,icon:androidx.compose.ui.graphics.vector.ImageVector,media:Boolean,modifier:Modifier){
    val actions=link.sample?.optJSONArray("actions")
    val supported=!requiresExtendedKeys(item.code) || link.remote.extendedKeys
    val allowed=if(media) {
        !link.busy && actions!=null && (0 until actions.length()).any{actions.optJSONObject(it)?.optString("id")==item.code}
    } else link.remote.canType && supported
    val enabled=allowed && link.live
    val shape=RoundedCornerShape(14.dp)
    Column(modifier.heightIn(min=82.dp).clip(shape).background(p.surface).border(1.dp,p.line,shape)
        .clickable(enabled=enabled,role=Role.Button){
            if(media)link.send(item.code) else link.remote.key(item.code,item.flags)
        }.padding(6.dp),
        horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)){
        Glyph(icon,if(enabled)p.accent else p.muted.copy(alpha=.6f),24)
        Txt(item.label,14,if(enabled)p.ink else p.muted,weight=FontWeight.Medium,lines=2)
        if(!media && !supported)Txt("Agent 업데이트",12,p.muted,lines=2)
    }
}
