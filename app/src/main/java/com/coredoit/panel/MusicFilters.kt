package com.coredoit.panel

import kotlin.math.*

internal val frequencies=listOf(31,63,125,250,500,1000,2000,4000,8000,16000)
internal val curves=linkedMapOf(
    "Flat" to List(10){0},
    "Jazz" to listOf(3,2,1,0,-1,0,1,2,3,3),
    "Rock" to listOf(4,3,2,-1,-2,0,2,3,4,3),
    "Pop" to listOf(-1,1,2,3,3,2,1,1,2,2),
    "Classic" to listOf(2,2,1,0,0,0,0,1,2,2),
    "Vocal" to listOf(-3,-2,-1,1,3,4,3,1,0,-1),
    "Bass" to listOf(6,5,4,2,0,0,0,0,0,0)
)
internal data class Tone(val bands:List<Int>,val bass:Int,val balance:Int,val normalize:Boolean)
internal fun Album.tone()=Tone(frequencies.indices.map {number("eq$it")},number("bass"),number("balance"),flag("normalize"))

private class Peak(hz:Int,db:Double,rate:Int,channels:Int) {
    private val w=2*PI*hz/rate
    private val alpha=sin(w)/2.8
    private val gain=10.0.pow(db/40)
    private val a=1+alpha/gain
    private val b0=(1+alpha*gain)/a
    private val b1=-2*cos(w)/a
    private val b2=(1-alpha*gain)/a
    private val a2=(1-alpha/gain)/a
    private val z1=DoubleArray(channels)
    private val z2=DoubleArray(channels)
    fun process(x:Double,ch:Int):Double {
        val y=b0*x+z1[ch]
        z1[ch]=b1*(x-y)+z2[ch]
        z2[ch]=b2*x-a2*y
        return y
    }
}

internal class Filters(val tone:Tone,val rate:Int,val channels:Int) {
    private val peaks=frequencies.mapIndexedNotNull {i,hz ->
        val db=tone.bands[i]+if(i<3) tone.bass*.06 else 0.0
        if(db==0.0 || hz>=rate*.49) null else Peak(hz,db,rate,channels)
    }.toTypedArray()
    private var gain=1.0
    private var energy=0.0
    private var count=0
    fun sample(raw:Short,ch:Int):Short {
        var x=raw.toDouble()
        for(filter in peaks) x=filter.process(x,ch)
        if(tone.normalize) {
            energy+=x*x
            if(++count>=rate*channels/10){
                val rms=sqrt(energy/count)
                if(rms>80) gain+=((4300/rms).coerceIn(.25,2.5)-gain)*.18
                count=0;energy=0.0
            }
            x*=gain
        }
        if(channels==2) x*=1-max(0,if(ch==0) tone.balance else -tone.balance)/100.0
        return x.roundToInt().coerceIn(-32768,32767).toShort()
    }
}

internal fun fadeFraction(remaining:Long,window:Long):Float =
    if(window<=0) 0f else (1f-remaining.toFloat()/window).coerceIn(0f,1f)
