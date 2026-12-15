package com.coredoit.panel

import android.net.nsd.*
import android.os.Handler
import android.os.Looper
import android.graphics.Bitmap
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.net.Inet4Address
import android.os.Build

internal fun readMacQR(b:Bitmap):MacInvite? = runCatching {
    val pixels=IntArray(b.width*b.height)
    b.getPixels(pixels,0,b.width,0,0,b.width,b.height)
    val binary=BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width,b.height,pixels)))
    macInvite(QRCodeReader().decode(binary,mapOf(DecodeHintType.TRY_HARDER to true)).text)
}.getOrNull()

@Suppress("DEPRECATION")
internal class MacDiscovery(private val manager:NsdManager,private val identity:String="",val found:(String)->Unit):NsdManager.DiscoveryListener {
    private val main=Handler(Looper.getMainLooper())
    private var running=false
    private val queue=ArrayDeque<NsdServiceInfo>()
    private var resolving=false
    fun start() {
        running=true
        runCatching{manager.discoverServices("_coredoit._tcp",NsdManager.PROTOCOL_DNS_SD,this)}
            .onFailure{running=false;found("")}
    }
    fun stop() {
        if(running) runCatching {manager.stopServiceDiscovery(this)}
        running=false
        queue.clear()
    }
    override fun onStartDiscoveryFailed(type:String,code:Int) {main.post{if(running)found("");stop()}}
    override fun onStopDiscoveryFailed(type:String,code:Int) {}
    override fun onDiscoveryStarted(type:String) {}
    override fun onDiscoveryStopped(type:String) {}
    override fun onServiceLost(info:NsdServiceInfo) {}
    override fun onServiceFound(info:NsdServiceInfo) {
        if(identity.isNotEmpty() && !info.serviceName.startsWith("Coredoit Panel "+identity)) return
        main.post{if(running && queue.size<12) {queue.add(info);resolve()}}
    }
    private fun resolve(){
        if(!running || resolving || queue.isEmpty()) return
        resolving=true
        val listener=object:NsdManager.ResolveListener {
            override fun onResolveFailed(info:NsdServiceInfo,code:Int) {main.post{resolving=false;resolve()}}
            override fun onServiceResolved(info:NsdServiceInfo) {
                main.post{
                    val addresses=if(Build.VERSION.SDK_INT>=34) info.hostAddresses else listOfNotNull(info.host)
                    if(running && info.port==MAC_PORT) {
                        addresses.filterIsInstance<Inet4Address>().mapNotNull {it.hostAddress}
                            .filter(::macAddress).forEach(found)
                    }
                    resolving=false
                    resolve()
                }
            }
        }
        runCatching{manager.resolveService(queue.removeFirst(),listener)}.onFailure{resolving=false}
    }
}
