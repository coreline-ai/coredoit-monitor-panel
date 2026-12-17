package com.coredoit.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*

// Retain the active composition locally. Never append an intermediate Hangul jamo.
internal fun committedPrefix(text:String,composition:TextRange?):String =
    text.take(composition?.min?.coerceIn(0,text.length) ?: text.length)

// Keep the IME buffer intact during composition. Gboard may replay the entire
// word on the final commit, including syllables it has already committed.
internal fun unsentPrefix(text:String,composition:TextRange?,sent:String):String? {
    val prefix=committedPrefix(text,composition)
    return if(prefix.startsWith(sent))prefix.drop(sent.length) else null
}

@Composable internal fun RemoteKeyboard(
    link:MacSession, modifier:Modifier=Modifier, compact:Boolean=false
){
    val input=link.remote
    val enabled=input.canType && link.live
    var draft by remember{mutableStateOf(TextFieldValue())}
    var sent by remember{mutableStateOf("")}
    fun clearDraft(){sent="";draft=TextFieldValue()}
    LaunchedEffect(draft,sent){
        if(sent.isNotEmpty() && draft.text==sent && draft.composition==null){
            kotlinx.coroutines.delay(150)
            if(draft.text==sent && draft.composition==null)clearDraft()
        }
    }
    var immediate by remember{mutableStateOf(false)}
    var mods by remember{mutableIntStateOf(0)}
    var sticky by remember{mutableStateOf(false)}
    var saveNext by remember{mutableStateOf(false)}
    var showDraft by remember{mutableStateOf(!compact)}
    var alternate by remember{mutableStateOf(false)}
    LaunchedEffect(enabled){
        if(!enabled){mods=0;sticky=false;saveNext=false}
    }
    fun key(code:String){
        if(!enabled)return
        if(code=="Layout"){
            if(input.key("Space",4)) mods=0
            return
        }
        if(!input.extendedKeys && requiresExtendedKeys(code)) {
            // Older agents accept literals but reject unknown physical key codes.
            if(saveNext || (mods and 7)!=0)return
            if(input.text(if(mods==8) keyLegend(code,true) else code) && !sticky)mods=0
            return
        }
        if(saveNext) {
            val favorites=listOf("$mods:$code")+link.settings.list("remoteKeys")
            link.settings.save("remoteKeys",favorites.distinct().take(16))
            link.settings.set("inputPreset","사용자")
            saveNext=false
            mods=0
            return
        }
        if(input.key(code,mods) && !sticky)mods=0
    }
    val pulse=padPulse(link)
    BoxWithConstraints(modifier.fillMaxSize()){
        val narrow=maxWidth<710.dp
        val gap=link.settings.number("keyGap").coerceIn(0,if(narrow)6 else 12).takeIf{it>0}?.dp ?: if(narrow || compact)4.dp else 8.dp
        val heightFactor=link.settings.number("keyHeight",100).coerceIn(80,130)/100f
        val rows=remember(narrow,alternate){keyboardRows(narrow,alternate)}
        val rowHeight=if(maxHeight==Dp.Infinity)48.dp else
            ((maxHeight - (if(!showDraft) 50.dp else if(compact) 116.dp else 146.dp) - gap*7)/5.8f).coerceIn(46.dp,110.dp).times(heightFactor).coerceAtLeast(44.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(gap)){
            if(showDraft)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(value=draft,onValueChange={next->
                    if(!immediate)draft=next else {
                        val delta=unsentPrefix(next.text,next.composition,sent)
                        if(delta!=null){
                            draft=next
                            if(delta.isNotEmpty() && input.text(delta))sent+=delta
                        }
                    }
                },modifier=Modifier.weight(1f),enabled=enabled,maxLines=3,shape=RoundedCornerShape(15.dp),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Default,autoCorrectEnabled=false),
                    placeholder={Txt(if(immediate)"조합 완료 시 전송" else "Mac에 보낼 문장 입력 또는 붙여넣기",15,p.muted)},
                    trailingIcon=if(draft.text.isEmpty())null else {
                        { TextButton(onClick={clearDraft()}){Txt("비우기",13,p.muted)} }
                    })
                Button(enabled=enabled && draft.text.length>sent.length,onClick={
                    if(input.text(draft.text.drop(sent.length)))clearDraft()
                },shape=RoundedCornerShape(15.dp), modifier=Modifier.height(54.dp)){Text("전송")}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),
                verticalAlignment=Alignment.CenterVertically){
                if(enabled && input.language.isNotEmpty())Txt("Mac "+input.language,14,p.accent)
                if(enabled)input.capsLock?.let{Txt(if(it)"● CAPS" else "○ CAPS",13,if(it)p.accent else p.muted)}
                if(compact)Choice(text=if(showDraft)"입력칸 접기" else if(draft.text.isEmpty())"문장 입력" else "작성 중",on=showDraft){showDraft=!showDraft}
                if(showDraft)Choice(enabled=enabled && draft.text.isEmpty(),text=if(immediate)"실시간 전송" else "문장 전송",on=immediate){
                    if(draft.text.isEmpty())immediate=!immediate
                }
                Choice(text=if(narrow){if(alternate)"ABC" else "#+= · F키"}else "이동 키",on=alternate){alternate=!alternate}
                Choice(enabled=enabled,text=if(saveNext)"저장할 키 선택" else "조합 저장",on=saveNext){saveNext=!saveNext}
                Choice(enabled=enabled,text="조합 고정",on=sticky){sticky=!sticky;if(!sticky)mods=0}
            }
            val hint=when{
                !enabled->input.reason(true,link.live)
                saveNext->"조합키와 키를 눌러 사용자 단축키에 저장하세요."
                sticky->"조합 고정 중 · 해제하려면 조합 고정을 다시 누르세요."
                !input.extendedKeys && (mods and 7)!=0->"숫자와 일부 기호의 조합키는 새 Mac Agent가 필요합니다."
                else->"한/영은 Mac의 ⌃ Space를 전송합니다. 문장 입력은 태블릿 자판을 사용하세요."
            }
            if(!compact || !enabled || saveNext || sticky)Txt(hint,13,if(!enabled||saveNext||sticky)p.accent else p.muted,lines=2)
            rows.forEachIndexed { index,row->
                Row(Modifier.fillMaxWidth().height(if(index==0) (rowHeight*.8f).coerceAtLeast(40.dp) else rowHeight),
                    horizontalArrangement=Arrangement.spacedBy(gap)){
                    row.forEach{cap->
                        val code=cap.code
                        val literal=!input.extendedKeys && requiresExtendedKeys(code)
                        val allowed=enabled && !(literal && (saveNext || (mods and 7)!=0)) && !(saveNext && code=="Layout")
                        KeyFace(cap,Modifier.weight(cap.units).fillMaxHeight(),allowed,narrow,
                            (mods and 8)!=0,(mods and cap.bit)!=0 || (code=="Fn" && alternate)){
                            pulse()
                            when{
                                code=="Fn"->alternate=!alternate
                                cap.bit!=0->mods=mods xor cap.bit
                                else->key(code)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun KeyFace(cap:MacCap,modifier:Modifier,enabled:Boolean,narrow:Boolean,
                               shift:Boolean,selectedKey:Boolean,press:()->Unit){
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val shape=RoundedCornerShape(if(narrow)8.dp else 12.dp)
    val active=enabled && (selectedKey || pressed)
    val symbol=cap.code.length==1 && !cap.code[0].isLetter()
    val legend=if(cap.code.length==1)keyLegend(cap.code,shift) else ""
    val base=if(active)p.accent else lerp(p.surface,p.ink,if(cap.code.length==1 || cap.code=="Space") .085f else .025f)
    val ink=when{
        active->if(base.luminance()>.42f)Color.Black else Color.White
        !enabled->p.muted.copy(alpha=.7f)
        else->p.ink
    }
    val first=if(shift && symbol)legend else cap.label
    val second=if(shift && symbol)cap.label else legend
    val labelSize=when{
        first.length>1->if(narrow)11 else 14
        narrow->16
        else->21
    }
    val depth by androidx.compose.animation.core.animateDpAsState(if(pressed)2.dp else 0.dp,
        animationSpec=androidx.compose.animation.core.tween(70),label="keyDepth")
    Box(modifier.background(lerp(base,p.bg,.5f),shape).padding(top=depth,bottom=2.dp-depth)
        .clip(shape).background(Brush.verticalGradient(listOf(lerp(base,Color.White,.045f),base)))
        .border(1.dp,p.line,shape)
        .semantics{
            contentDescription=if(cap.code=="Layout") "Mac 입력 소스 전환" else cap.code
            if(cap.bit!=0 || cap.code=="Fn")selected=selectedKey
        }
        .clickable(interactionSource=source,indication=null,enabled=enabled,role=Role.Button,onClick=press),
        contentAlignment=Alignment.Center){
        if(second.isEmpty()) Txt(first,labelSize,ink,weight=FontWeight.Medium)
        else if(narrow)Column(horizontalAlignment=Alignment.CenterHorizontally){
            Txt(first,labelSize,ink,weight=FontWeight.Medium)
            Txt(second,12,ink.copy(alpha=ink.alpha*.8f))
        }else{
            Txt(first,labelSize,ink,Modifier.align(Alignment.TopStart).padding(start=9.dp,top=3.dp),FontWeight.Medium)
            Txt(second,15,if(active || !enabled)ink else p.muted,Modifier.align(Alignment.BottomEnd).padding(end=9.dp,bottom=4.dp))
        }
    }
}
