package com.coredoit.panel

import android.app.Application
import android.graphics.*
import android.os.SystemClock
import android.util.Base64
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject

internal val LocalMac=staticCompositionLocalOf<MacSession> { error("MacSession") }

internal class MacSession(app:Application):AndroidViewModel(app) {
    private val prefs=app.getSharedPreferences("mac-link",0)
    val settings=Album(prefs,"mac")
    var readings by mutableStateOf(emptyList<AiReading>())
        private set
    private var usageLog=AiLog()
    val aiSeries get()=usageLog.series
    var aiNotice by mutableStateOf("")
    var padFocus by mutableStateOf(false)
    var aiFocus by mutableStateOf(false)
    var focus by mutableStateOf(false)
    var latency by mutableStateOf<Long?>(null)
    var interval by mutableIntStateOf(1)
        private set
    fun refreshRate(seconds:Int){
        if(interval==seconds || seconds !in setOf(1,3,5)) return
        interval=seconds
        if(sample!=null) probe(SystemClock.elapsedRealtime())
    }
    var buttons by mutableStateOf(emptyMap<String,Bitmap>())
    var adaptive by mutableStateOf(false)
        private set
    var lastIssue by mutableStateOf("")
        private set
    private var probeAt=0L
    var traffic by mutableStateOf(emptyList<Triple<Long,Double?,Double?>>())
    var openMusic by mutableStateOf(false)
    private val pin get()=prefs.getString("pin","").orEmpty()
    var host by mutableStateOf(prefs.getString("host","127.0.0.1").orEmpty())
    var paired by mutableStateOf(pin.isNotEmpty())
        private set
    var active by mutableStateOf(false)
        private set
    var message by mutableStateOf("연결 안 됨")
    var code by mutableStateOf("")
    var approved by mutableStateOf(false)
    var sample by mutableStateOf<JSONObject?>(null)
        private set
    var icons by mutableStateOf(emptyMap<String,Bitmap>())
    var previous by mutableStateOf(emptyMap<Pair<String,String>,Int>())
    var art by mutableStateOf<Bitmap?>(null)
    var history by mutableStateOf(emptyList<Pair<Long,Double?>>())
    var stale by mutableStateOf(false)
    var sleeping by mutableStateOf(false)
    var seconds by mutableIntStateOf(0)
    var alert by mutableStateOf("")
    var feedback by mutableStateOf("")
    var busy by mutableStateOf(false)
    val live get()=sample!=null && !stale && !sleeping
    private var socket:WebSocket?=null
    private var loop:Job?=null
    private var retry=0
    private var candidate=""
    private var ready=""
    private var proofNonce=""
    private var window=MacWindow("")
    private var commandId=0L
    private var last=0L
    private var opened=0L
    private var armed=false
    private var suspendedByUser=false
    private var alerts=MacAlerts()
    private var previousTrack=""
    private var timeout:Job?=null

    var remoteOpen by mutableStateOf(false)
    val remote=RemoteStream { packet ->
        val ws=socket
        val stop=packet.optString("op") in setOf("release","stop")
        ws!=null && paired && ready.isNotBlank() && (live || stop) &&
            (stop || ws.queueSize()<16384) &&
            ws.send(packet.put("type","input").put("session",ready).put("v",1).toString())
    }

    val stability=StabilityRun(remote)

    val transport get()=MacTransport.values().firstOrNull{it.name==settings.get("transport")} ?: MacTransport.AUTO
    private val wifiHost get()=prefs.getString("wifiHost","").orEmpty()
    private var previousPath=""
    private var usbCheck:Job?=null
    private var nextUsbCheck=0L
    fun selectTransport(mode:MacTransport){
        if(mode==transport)return
        settings.set("transport",mode.name)
        if(!paired)return
        if(mode==MacTransport.USB || !macAddress(host))host=USB_HOST
        if(mode==MacTransport.WIFI && host==USB_HOST)host=wifiHost.ifEmpty{USB_HOST}
        if(active)connect()
    }
    private fun checkUsb(now:Long) {
        if(transport!=MacTransport.AUTO || host==USB_HOST || !paired || sleeping ||
            now<nextUsbCheck || usbCheck?.isActive==true)return
        nextUsbCheck=now+3000
        val current=socket ?: return
        val enrolled=pin
        usbCheck=viewModelScope.launch {
            val valid=withContext(Dispatchers.IO){registeredUsbAvailable(enrolled)}
            if(valid && current===socket && active && !sleeping && transport==MacTransport.AUTO){
                failed("등록된 USB 연결 확인")
            }
        }
    }
    fun resume() {
        if (paired && (armed || !suspendedByUser && settings.flag("reconnect")) && !active) connect()
    }
    fun pause() {
        val restore=paired && active
        disconnect()
        armed=restore
    }
    private fun clearData() {
        usbCheck?.cancel()
        stability.stop("연결 종료")
        remote.update(null)
        remote.diagnostics.connected(false,host=="127.0.0.1")
        remoteOpen=false
        sample=null
        readings=emptyList()
        usageLog=AiLog()
        aiNotice=""
        latency=null
        traffic=emptyList()
        last=0L
        history=emptyList()
        art=null
        icons=emptyMap()
        previous=emptyMap()
        buttons=emptyMap()
        previousTrack=""
        stale=false
        seconds=0
        alerts=MacAlerts()
        alert=""
        timeout?.cancel()
        busy=false
        feedback=""
    }
    fun connectUsb(){
        host="127.0.0.1"
        connect()
    }
    fun detach() {suspendedByUser=true;disconnect()}
    private fun disconnect() {
        previousPath=""
        focus=false
        active=false
        armed=false
        sleeping=false
        loop?.cancel()
        socket?.cancel()
        socket=null
        code=""
        approved=false
        clearData()
        message="연결 안 됨"
    }
    fun forget() {
        disconnect()
        prefs.edit { remove("pin");remove("host");remove("wifiHost") }
        settings.set("reconnect",false)
        settings.set("transport",MacTransport.AUTO.name)
        paired=false
        lastIssue=""
        runCatching { eraseMacKey() }
        host="127.0.0.1"
    }
    override fun onCleared() {disconnect()}

    private suspend fun rediscover(exclude:String=host):String? {
        val manager=getApplication<Application>().getSystemService(android.net.nsd.NsdManager::class.java) ?: return null
        val result=CompletableDeferred<String>()
        val search=MacDiscovery(manager,pin.take(12)) { if(macCandidate(it,exclude)) result.complete(it) }
        val lock=runCatching {
            getApplication<Application>().getSystemService(android.net.wifi.WifiManager::class.java)
                ?.createMulticastLock("coredoit-rediscovery")?.apply{acquire()}
        }.getOrNull()
        message="등록한 Mac 주소 검색 중"
        try {
            search.start()
            return withTimeoutOrNull(2100){result.await()}
        } finally {search.stop();runCatching{lock?.release()}}
    }
    private var padActive=false
    fun padMode(active:Boolean){
        padActive=active
        if(sample!=null)probe(SystemClock.elapsedRealtime())
    }
    private fun probe(now:Long) {
        if (!adaptive || ready.isEmpty()) return
        probeAt=now
        socket?.send(JSONObject().put("type","probe").put("v",1).put("session",ready)
            .put("padActive",padActive).put("token",now).put("interval",interval).toString())
    }
    fun connect(invite:MacInvite?=null) {
        if (invite!=null && paired && invite.pin!=pin) {message="등록한 Mac과 다릅니다";return}
        if (paired && invite!=null && !transport.allows(invite.address)){
            message="연결 방식 설정을 확인하세요";return
        }
        if (invite!=null) host=invite.address
        if(paired && transport==MacTransport.USB)host=USB_HOST
        if (!macAddress(host)) {message="같은 네트워크의 IPv4 주소를 입력하세요";return}
        disconnect()
        suspendedByUser=false
        lastIssue=""
        active=true
        retry=0
        loop=viewModelScope.launch {
            while (isActive && active) {
                if(paired && transport==MacTransport.WIFI && host==USB_HOST){
                    val address=wifiHost.takeIf{macCandidate(it,USB_HOST)} ?: rediscover()
                    if(address==null){message="등록된 Mac Wi-Fi 대기 중";delay(1500);continue}
                    host=address
                }
                runCatching {attempt(if(paired)null else invite)}.onFailure {failed("Mac 연결 준비 실패")}
                while (isActive && socket!=null) {
                    delay(500)
                    val now=SystemClock.elapsedRealtime()
                    checkUsb(now)
                    if (sleeping && socket!=null && sample==null && opened+12000L<now) {
                        failed("Mac 깨어나기 대기 중")
                    } else if (sample!=null) {
                        seconds=((now-last)/1000).toInt()
                        if (now-probeAt>=15000) probe(now)
                        stale=now-last>=macStaleMs(adaptive,interval)
                        if (seconds>=(if(adaptive) interval else 1)+9) failed("응답 없음")
                    } else if (now-opened > if (paired) 12000L else 120000L) failed("연결 시간 초과")
                }
                if(!active)break
                if(paired && !sleeping && transport==MacTransport.AUTO){
                    val next=transport.next(host,wifiHost,++retry)
                    message=if(next==USB_HOST)"USB 연결 확인 중" else "등록된 Mac Wi-Fi 확인 중"
                    delay(if(retry<3)250L else 1000L)
                    host=next ?: rediscover(USB_HOST) ?: USB_HOST
                    continue
                }
                val policy=if(paired && active)
                    macRetry(++retry,host=="127.0.0.1",sleeping,settings.flag("reconnect")) else null
                if(policy==null){
                    active=false
                    break
                }
                message=if(host=="127.0.0.1" && !sleeping)
                    "USB 연결 대기 중 · 케이블을 연결하면 자동으로 다시 시도합니다"
                    else lastIssue+" · "+(policy.waitMs/1000)+"초 후 재시도"
                delay(policy.waitMs)
                if(policy.search) rediscover()?.let{host=it}
            }
        }
    }
    private fun failed(reason:String) {
        socket?.cancel()
        socket=null
        clearData()
        code=""
        approved=false
        message=reason
        lastIssue=reason
    }
    private fun attempt(invite:MacInvite?) {
        adaptive=false
        candidate=""
        proofNonce=""
        ready=""
        opened=SystemClock.elapsedRealtime()
        message=if (retry==0) "Mac 연결 중" else "재연결 중 · $retry · 공유 상태 확인"
        socket=macSocket(host,invite?.pin ?: pin) { verifiedPin -> object:WebSocketListener(){
            fun dispatch(s:WebSocket,block:()->Unit) {
                viewModelScope.launch {
                    if (s===socket) runCatching(block).onFailure {failed("응답을 읽을 수 없습니다 · "+it.javaClass.simpleName)}
                }
            }
            override fun onOpen(webSocket:WebSocket,response:Response) = dispatch(webSocket) {
                candidate=verifiedPin().also{check(it.length==64)}
            }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String)=dispatch(webSocket){failed("Mac에서 연결 종료")}
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?)=dispatch(webSocket){
                if(t is javax.net.ssl.SSLException) {
                    val invalid=generateSequence<Throwable>(t){it.cause}.take(10).any{
                        it is java.security.cert.CertificateException || it is javax.net.ssl.SSLPeerUnverifiedException
                    }
                    if(invalid || !paired){
                        active=false
                        sleeping=false
                    }
                    if(invalid){
                        failed("Mac 인증서 확인 실패 · 등록 기기를 확인하세요")
                        return@dispatch
                    }
                }
                val app=getApplication<Application>()
                val usb=host==USB_HOST
                val cable=if(usb)runCatching {
                    val state=app.registerReceiver(null,android.content.IntentFilter("android.hardware.usb.action.USB_STATE"))
                    state?.takeIf{it.hasExtra("connected")}?.getBooleanExtra("connected",false)
                }.getOrNull() else null
                val wifi=if(!usb)runCatching {
                    val cm=app.getSystemService(android.net.ConnectivityManager::class.java)
                    val caps=cm?.getNetworkCapabilities(cm.activeNetwork)
                    if(caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)==true ||
                        caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)==true)null
                    else caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ?: false
                }.getOrNull() else null
                failed(macLinkIssue(usb,cable,wifi,t))
            }
            override fun onMessage(webSocket:WebSocket,text:String)=dispatch(webSocket){
                val m=macPacket(text) ?: error("version")
                when(m.getString("type")) {
                    "hello" -> {
                        check(proofNonce.isEmpty() && candidate.isNotEmpty())
                        val challenge=m.getString("nonce")
                        check(challenge.length==36)
                        proofNonce=challenge
                        val fingerprint=candidate
                        viewModelScope.launch {
                            val signed=withContext(Dispatchers.IO){runCatching{signMac(fingerprint,challenge,invite?.ticket.orEmpty())}}
                            if (socket!==webSocket) return@launch
                            val (packet,compare)=signed.getOrElse {failed("기기 키 생성 실패");return@launch}
                            if (!paired) code=compare
                            webSocket.send(packet)
                            message=if(paired) "기기 확인 중" else "Mac과 아래 코드가 같은지 확인하세요"
                        }
                    }
                    "pending" -> Unit
                    "ready" -> {
                        check(ready.isEmpty() && proofNonce.isNotEmpty() && proofNonce==m.getString("session"))
                        adaptive=m.optBoolean("adaptive")
                        remote.supported=m.optBoolean("remoteInput")
                        remote.extendedKeys=remote.supported && m.optBoolean("extendedKeys")
                        ready=proofNonce
                        window=MacWindow(ready)
                        if (paired || approved) finish()
                    }
                    "inputState" -> if(paired && padActive && live && ready.isNotBlank() && m.optString("session")==ready)
                        remote.update(m.optJSONObject("remote"))
                    "inputAck" -> if(ready.isNotBlank() && m.optString("session")==ready) remote.ack(m)
                    "echo" -> if(adaptive && m.optString("session")==ready && m.optLong("token")==probeAt)
                        latency=SystemClock.elapsedRealtime()-probeAt
                    "sample" -> if (paired && ready.isNotEmpty() && window.accept(m)) update(m)
                    "sleep" -> if (paired && ready.isNotEmpty() && m.optString("session",ready)==ready) {sleeping=true;opened=SystemClock.elapsedRealtime();clearData();message="Mac 잠자기"}
                    "result" -> if (busy && m.optLong("id")==commandId) {
                        busy=false
                        timeout?.cancel()
                        feedback=if(m.optBoolean("ok")) "요청 처리됨" else "Mac 권한 또는 대상 앱 확인 필요"
                    }
                }
            }
        }}
    }
    fun confirm() {
        if (code.isEmpty()) return
        approved=true
        message="Mac에서 읽기 전용 승인을 눌러 주세요"
        if (ready.isNotEmpty()) finish()
    }
    private fun finish() {
        prefs.edit {
            putString("pin",candidate);putString("host",host)
            if(host!=USB_HOST) putString("wifiHost",host)
        }
        paired=true
        code=""
        probe(SystemClock.elapsedRealtime())
        message="승인됨 · 첫 데이터 대기 중"
    }
    private fun update(m:JSONObject) {
        if(sample==null){
            val path=if(host==USB_HOST)"USB" else "Wi-Fi"
            remote.diagnostics.connected(true,host==USB_HOST)
            if(previousPath.isNotEmpty() && previousPath!=path && settings.flag("routeNotice",true)){
                android.widget.Toast.makeText(getApplication<Application>(),"Mac · $path 연결로 전환",android.widget.Toast.LENGTH_SHORT).show()
            }
            previousPath=path
        }
        remote.update(m.optJSONObject("remote"))
        val now=SystemClock.elapsedRealtime()
        if (last>0 && now-last>=macStaleMs(adaptive,interval)) {history=emptyList();traffic=emptyList();alerts=MacAlerts()}
        last=now
        seconds=0
        retry=0
        lastIssue=""
        sleeping=false
        stale=false
        if(!m.has("apps")){
            previous=emptyMap()
            icons=emptyMap()
        } else if(m.has("icons")){
            previous=sample?.let{old->listOf("apps","appCPU").flatMap{key->
                macRanks(old,key).map{row-> (key to row.name) to row.value}
            }.toMap()}.orEmpty()
            icons=decodeIcons(m.optJSONObject("icons"))
        }
        sample=m
        message="연결됨"
        val title=m.optString("title")+"|"+m.optString("artist")
        if(m.has("buttons")) buttons=decodeIcons(m.optJSONObject("buttons"))
        if(buttons.isNotEmpty()){
            val actions=m.optJSONArray("actions")
            buttons=buttons.filterKeys {id->actions!=null && (0 until actions.length()).any{actions.optJSONObject(it)?.optString("id")==id}}
        }
        if (title!=previousTrack) { art=null;previousTrack=title }
        if (m.has("title") && m.has("art")) {
            val source=socket
            viewModelScope.launch {
                val bmp=withContext(Dispatchers.Default){runCatching{
                    val bytes=Base64.decode(m.getString("art"),Base64.DEFAULT)
                    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                    if (bounds.outWidth in 1..320 && bounds.outHeight in 1..320)
                        BitmapFactory.decodeByteArray(bytes,0,bytes.size) else null
                }.getOrNull()}
                if (previousTrack==title && socket===source) art=bmp
            }
        }
        fun rate(key:String)=m.optLong(key,-1).takeIf{it>=0}?.toDouble()
        traffic=(traffic+Triple(now,rate("down"),rate("up"))).filter{now-it.first<=60000}.takeLast(61)
        history=(history+(now to m.optInt("cpu",-1).takeIf{it in 0..100}?.toDouble()))
            .filter{now-it.first<=60000}.takeLast(61)
        val stamp=m.optLong("time")/1000
        val raw=m.optJSONObject("ai")
        readings=withLastReading(aiReadings(raw,stamp),readings,raw,stamp)
        aiNotice=usageLog.next(readings,stamp,settings.flag("aiAlerts"))
        val hardwareAlert=alerts.next(now,m,settings.flag("alerts"))
        alert=aiNotice.ifBlank { hardwareAlert }
    }
    private fun decodeIcons(obj:JSONObject?):Map<String,Bitmap> = buildMap {
        obj?.keys()?.asSequence()?.take(10)?.forEach { name->
            runCatching {
                val image=obj.optString(name)
                require(image.length<7200)
                val bytes=Base64.decode(image,Base64.DEFAULT)
                val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                if(options.outWidth in 1..48 && options.outHeight in 1..48)
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.let{put(name,it)}
            }
        }
    }
    fun send(action:String,value:Int?=null,confirmed:Boolean=false) {
        if (!live || busy || SystemClock.elapsedRealtime()-last>=macStaleMs(adaptive,interval)) return
        val packet=JSONObject().put("v",1).put("type","command").put("session",ready)
            .put("id",++commandId).put("action",action).put("value",value).put("confirmed",confirmed)
        if(socket?.send(packet.toString())==true) {
            busy=true
            feedback="처리 중"
            timeout=viewModelScope.launch {delay(4000);busy=false;feedback="응답 지연 · 현재 상태를 확인하세요"}
        }
    }
}
