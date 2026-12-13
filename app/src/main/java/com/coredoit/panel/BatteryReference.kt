package com.coredoit.panel

import android.content.Context
import androidx.core.content.edit
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

// A locally entered, dated reference, never a live reading or a health sample.
internal data class BatteryReference(val design:Int?, val reported:Int?,val cycles:Int?,val recordedAt:Long) {
    fun save(ctx:Context) {
        ctx.getSharedPreferences("battery-reference",Context.MODE_PRIVATE).edit {
            putInt("design",design ?: -1).putInt("full",reported ?: -1)
            .putInt("cycles",cycles ?: -1).putLong("recorded",recordedAt)
        }
    }
    companion object {
        val empty=BatteryReference(null,null,null,0)
        fun read(ctx:Context):BatteryReference {
            val pref=ctx.getSharedPreferences("battery-reference",Context.MODE_PRIVATE)
            return BatteryReference(pref.getInt("design",-1).takeIf { it in 300..50000 },
                pref.getInt("full",-1).takeIf { it in 300..50000 },
                pref.getInt("cycles",-1).takeIf { it in 0..100000 },pref.getLong("recorded",0))
        }
        fun parse(a:String,b:String,c:String,at:Long):BatteryReference? {
            fun legal(text:String,range:IntRange)=text.isBlank() || text.toIntOrNull()?.let { it in range }==true
            if(!legal(a,300..50000) || !legal(b,300..50000) || !legal(c,0..100000)) return null
            if(a.isBlank() && b.isBlank() && c.isBlank())return null
            return BatteryReference(a.toIntOrNull(),b.toIntOrNull(),c.toIntOrNull(),at)
        }
    }
}

@Composable internal fun BatteryReferenceDialog(ref:BatteryReference,onClose:()->Unit,onSave:(BatteryReference)->Unit) {
    var a by rememberSaveable { mutableStateOf(ref.design?.toString().orEmpty()) }
    var b by rememberSaveable { mutableStateOf(ref.reported?.toString().orEmpty()) }
    var c by rememberSaveable { mutableStateOf(ref.cycles?.toString().orEmpty()) }
    @Composable fun field(name:String,value:String,change:(String)->Unit){
        OutlinedTextField(value,{ change(it.filter { ch -> ch in '0'..'9' }.take(6)) },
            label={Text(name)},singleLine=true,modifier=Modifier.fillMaxWidth(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
    }
    AlertDialog(onDismissRequest=onClose,title={ Text("배터리 기준값") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("기기 사양이나 ADB에서 확인한 항목만 입력하세요. 자동 측정값이 우선이며, 건강도 추정에는 설계 용량만 쓰입니다.")
                field("설계 용량 (mAh)",a){ a=it }
                field("기기 보고 완충량 (mAh)",b){ b=it }
                field("누적 사이클 (회)",c){ c=it }
                if(ref.recordedAt>0)TextButton(onClick={onSave(BatteryReference.empty)}){ Text("입력값 삭제") }
            }
        },confirmButton={
            TextButton(enabled=BatteryReference.parse(a,b,c,1)!=null,onClick={
                BatteryReference.parse(a,b,c,System.currentTimeMillis())?.let(onSave)
            }){ Text("저장") }
        },dismissButton={TextButton(onClick=onClose){Text("취소")}})
}
