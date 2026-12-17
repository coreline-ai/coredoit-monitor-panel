package com.coredoit.panel

import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable internal fun padPulse(link:MacSession):()->Unit {
    val context=LocalContext.current
    val strength=link.settings.number("strength",3).coerceIn(1,5)
    val on=link.settings.flag("buzz",true)
    return remember(context,on,strength){
        val motor=context.getSystemService(Vibrator::class.java)
        val effect=VibrationEffect.createOneShot(5L+strength*3,
            if(motor?.hasAmplitudeControl()==true)strength*50 else VibrationEffect.DEFAULT_AMPLITUDE)
        fun pulse(){
            if(on && motor?.hasVibrator()==true &&
                Settings.System.getInt(context.contentResolver,Settings.System.HAPTIC_FEEDBACK_ENABLED,1)==1)
                motor.vibrate(effect)
        }
        ::pulse
    }
}

internal val numberRows=listOf(
    listOf("(",")","%","⌫"),listOf("7","8","9","/"),listOf("4","5","6","*"),
    listOf("1","2","3","-"),listOf("0","00",".","+"),listOf(",","=","Enter")
)

@Composable internal fun RemoteNumberPad(link:MacSession){
    NumberGrid(link.remote,link.live,padPulse(link))
}

@Composable internal fun NumberGrid(input:RemoteStream,live:Boolean,pulse:()->Unit){
    val enabled=input.canType && live
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=580.dp).fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Txt(if(enabled)"Mac 숫자 입력 · 수식은 현재 앱으로 전송됩니다" else input.reason(true,live),14,p.muted,lines=2)
            numberRows.forEach{row->
                Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    row.forEach{value->
                        val enter=value=="Enter"
                        val numeric=value.first().isDigit()
                        Box(Modifier.weight(if(enter)2f else 1f).fillMaxHeight().clip(RoundedCornerShape(15.dp))
                            .background(if(enabled && enter)p.accent else if(numeric)p.surface else p.secondary)
                            .clickable(enabled=enabled,role=Role.Button){
                                pulse()
                                when(value){
                                    "⌫"->input.key("Backspace")
                                    "Enter"->input.key("Enter")
                                    else->input.text(value)
                                }
                            },contentAlignment=Alignment.Center){
                            Txt(value,if(enter)20 else 25,when{!enabled->p.muted;enter->p.bg;numeric->p.ink;else->p.accent},weight=FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
