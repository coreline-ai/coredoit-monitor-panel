package com.coredoit.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun MusicSettings(d:MusicDeck,modifier:Modifier) {
    val a=d.settings
    fun set(k:String,v:Int){a.set(k,v);d.applySound()}
    @Composable fun scale(label:String,key:String,min:Int,max:Int,unit:String="") {
        val n=a.number(key)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Txt(label,14,p.ink,Modifier.width(94.dp))
            Slider(n.toFloat(),{set(key,it.roundToInt())},Modifier.weight(1f),valueRange=min.toFloat()..max.toFloat())
            Txt("  $n$unit",13,p.muted,Modifier.width(66.dp))
        }
    }
    Column(modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Plate {
            Txt("취침 예약 · "+d.transitions.label,16,p.ink)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf(0,1,2,15,30,60,90,120).forEach { n ->
                    Choice(when(n){0->"끄기";1->"곡 종료";2->"앨범 종료";else->"${n}분"}){d.transitions.sleep(n)}
                }
            }
            a.choices("speed","재생 속도",listOf("0.5×","0.75×","1×","1.25×","1.5×","2×"),2)
            a.toggle("skip","무음 구간 건너뛰기")
            a.toggle("normalize","음량 평준화")
            scale("크로스페이드","fade",0,10,"초")
            Txt("0초는 기본 연속 재생입니다. 겹쳐 재생은 정속·순차 재생, 충분히 긴 곡에서 작동하며 곡·앨범 종료 예약 중에는 쉽니다.",13,p.muted,lines=4)
        }
        Plate {
            Txt("10밴드 이퀄라이저",17,p.ink)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                curves.forEach{ (label,curve) ->
                    Choice(label,on=a.tone().bands==curve){
                        curve.forEachIndexed{i,v->a.set("eq$i",v)}
                        d.applySound()
                    }
                }
            }
            scale("저음 강화","bass",0,100,"%")
            scale("좌 ↔ 우","balance",-100,100)
            frequencies.forEachIndexed {i,hz->scale("$hz Hz","eq$i",-10,10," dB")}
        }
    }
    LaunchedEffect(a.number("speed",2),a.flag("skip"),a.flag("normalize")){d.applySound()}
}
