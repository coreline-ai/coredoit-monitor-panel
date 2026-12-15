package com.coredoit.panel

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MusicRender(ctx:Context,val dsp:MusicAudio):DefaultRenderersFactory(ctx){
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean)=
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(dsp)).build()
}

// Goertzel bins across the audible range, sampled only while the player is visible.
internal fun spectrum(samples:FloatArray,rate:Int)=FloatArray(32){ bin ->
    val frequency=65.0*2.0.pow(bin/4.0)
    val coefficient=2*cos(2*PI*frequency/rate)
    var u=0.0
    var v=0.0
    for(x in samples){
        val t=x+coefficient*u-v
        v=u;u=t
    }
    val power=max(0.0,u*u+v*v-coefficient*u*v)
    (sqrt(power)/samples.size*12).pow(.55).toFloat().coerceIn(0f,1f)
}

internal data class Signal(val left:Float=0f,val right:Float=0f,val bins:FloatArray=FloatArray(32))
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MusicAudio:BaseAudioProcessor(){
    @Volatile var tone=Tone(List(10){0},0,0,false)
    private var filters:Filters?=null
    override fun onFlush(streamMetadata:AudioProcessor.StreamMetadata){filters=null;cursor=0;l=0f;r=0f;signal=Signal()}
    @Volatile var watching=false
    @Volatile var signal=Signal()
    private val samples=FloatArray(1024)
    private var cursor=0
    private var l=0f
    private var r=0f
    private var last=0L
    override fun onConfigure(input:AudioProcessor.AudioFormat)=
        if(input.encoding==C.ENCODING_PCM_16BIT) input else AudioProcessor.AudioFormat.NOT_SET
    override fun queueInput(inputBuffer:ByteBuffer) {
        val out=replaceOutputBuffer(inputBuffer.remaining())
        val channels=inputAudioFormat.channelCount
        val current=tone
        val bank=filters?.takeIf{it.tone==current && it.rate==inputAudioFormat.sampleRate && it.channels==channels}
            ?: Filters(current,inputAudioFormat.sampleRate,channels).also{filters=it}
        while(inputBuffer.remaining()>=channels*2) {
            var left=0f
            var right=0f
            for(ch in 0 until channels){
                val x=bank.sample(inputBuffer.short,ch)
                out.putShort(x)
                if(ch==0) left=x/32768f else if(ch==1) right=x/32768f
            }
            if(!watching) continue
            if(channels==1) right=left
            l=max(l,abs(left));r=max(r,abs(right))
            samples[cursor++]=(left+right)*.5f
            if(cursor==samples.size) {
                val now=System.nanoTime()
                if(now-last>45000000L) {
                    signal=Signal(l,r,spectrum(samples,inputAudioFormat.sampleRate))
                    last=now;l=0f;r=0f
                }
                cursor=0
            }
        }
        out.flip()
    }
}
