package com.coredoit.panel

import org.json.JSONObject

internal data class MacInvite(val address:String,val pin:String,val ticket:String)
internal fun macAddress(host:String):Boolean {
    val parts=host.split('.')
    if (parts.size!=4 || parts.any { s-> s.isEmpty() || s.length>3 || s.any{it !in '0'..'9'} ||
        (s.length>1 && s.startsWith('0')) || s.toInt()>255 }) return false
    return host=="127.0.0.1" || parts[0]=="10" || host.startsWith("192.168.") ||
        parts[0]=="172" && parts[1].toInt() in 16..31 || host.startsWith("169.254.")
}
internal fun macInvite(raw:String):MacInvite? {
    val data=raw.split('|')
    if (data.size!=4 || data[0]!="panel1" || !macAddress(data[1]) ||
        !data[2].matches(Regex("[a-f0-9]{64}")) || !data[3].matches(Regex("[A-Fa-f0-9-]{36}"))) return null
    return MacInvite(data[1],data[2],data[3])
}

internal class MacAlerts {
    private var high:Long?=null
    private var lastHigh=-60000L
    private var pressure=false
    private var external:Int?=null
    private var until=0L
    private var text=""
    fun next(now:Long,m:JSONObject,enabled:Boolean):String {
        val disks=m.optJSONArray("volumes")
        val count=if (disks==null) 0 else (0 until disks.length()).count{disks.optJSONObject(it)?.optBoolean("external")==true}
        val warning=m.optString("pressure") in listOf("주의","위험")
        if (!enabled || m.optInt("cpu",-1)<90) high=null else if(high==null) high=now
        val notice=when {
            !enabled -> ""
            warning && !pressure -> "Mac 메모리 압력 상승"
            external!=null && count!=external -> if(count>external!!) "Mac 외장 디스크 연결" else "Mac 외장 디스크 분리"
            high!=null && now-high!!>=30000 && now-lastHigh>=60000 -> {
                lastHigh=now
                "Mac CPU 90% 이상 · 30초 지속"
            }
            else -> ""
        }
        pressure=warning
        external=count
        if (notice.isNotEmpty()) {until=now+8000;text=notice}
        return if(enabled && now<until) text else ""
    }
}

internal data class MacRoute(val origin:Page?=null,val target:Page?=null,val detached:Long?=null)
internal fun macRoute(
    old:MacRoute,page:Page,now:Long,online:Boolean,joined:Boolean,asleep:Boolean,
    blocked:Boolean,auto:Boolean,night:Boolean,restore:Boolean,idle:Boolean,album:Boolean
):MacRoute {
    if (blocked || (old.target!=null && page!=old.target)) return MacRoute()
    if (old.origin==null) {
        if (!joined || !auto || page !in listOf(Page.Dash,Page.Desk,Page.Gallery,Page.Power,Page.Net,Page.Device)) return MacRoute()
        return MacRoute(page,Page.Mac)
    }
    if (asleep && night) return MacRoute(old.origin,Page.Night)
    if (!online) {
        val start=old.detached ?: now
        return if (now-start<10000) old.copy(detached=start)
            else MacRoute(target=if(restore) old.origin else null)
    }
    return MacRoute(old.origin,if(idle || album) Page.Gallery else Page.Mac)
}

internal data class MacRank(val name:String,val value:Int,val text:String)
internal fun macRanks(m:JSONObject,key:String):List<MacRank> {
    val rows=m.optJSONArray(key) ?: return emptyList()
    return (0 until minOf(rows.length(),5)).mapNotNull {
        val entry=rows.optString(it)
        val text=entry.substringAfterLast("  ","")
        val value=text.takeWhile(Char::isDigit).toIntOrNull() ?: return@mapNotNull null
        MacRank(entry.substringBeforeLast("  "),value,text)
    }
}

internal fun macInterval(enabled:Boolean,night:Boolean,idleMillis:Long)=when {
    !enabled -> 1
    night -> 5
    idleMillis>=120000 -> 3
    else -> 1
}

internal fun macStaleMs(adaptive:Boolean,interval:Int) =
    4000L + 1000L * if(adaptive && interval in listOf(1,3,5)) interval else 1

internal val macCards=linkedMapOf("cpu" to "프로세서","ram" to "메모리","net" to "네트워크","disk" to "저장 공간")
internal fun macOrder(saved:List<String>)=(saved.filter{it in macCards}+macCards.keys).distinct()
internal fun macRows(order:List<String>,hidden:List<String>,wide:List<String>):List<List<String>> {
    val visible=macOrder(order).filterNot{it in hidden}.ifEmpty{listOf("cpu")}
    val result=mutableListOf<List<String>>()
    var i=0
    while(i<visible.size){
        val id=visible[i++]
        result+=if(id !in wide && i<visible.size && visible[i] !in wide) listOf(id,visible[i++]) else listOf(id)
    }
    return result
}

internal data class MacRetry(val waitMs:Long,val search:Boolean)
internal fun macRetry(attempt:Int,usb:Boolean,asleep:Boolean,keep:Boolean):MacRetry? {
    // A USB unplug can outlast the network retry budget. The user can always cancel.
    if(attempt>5 && !usb && !asleep && !keep)return null
    val wait=when {
        asleep -> 15000L
        usb -> if(attempt==1)1000L else if(attempt<=4)2000L else 4000L
        else -> (1000L shl (attempt-1).coerceIn(0,5))
    }
    return MacRetry(wait,!usb && attempt%3==1)
}
internal fun macCandidate(ip:String,failed:String)=ip!="127.0.0.1" && ip!=failed && macAddress(ip)

internal const val USB_HOST="127.0.0.1"
internal enum class MacTransport(val label:String) {
    AUTO("자동 · USB 우선"), USB("USB 전용"), WIFI("Wi-Fi 전용");
    fun allows(address:String)=macAddress(address) && when(this){
        AUTO -> true
        USB -> address==USB_HOST
        WIFI -> address!=USB_HOST
    }
    fun next(failed:String,cached:String,attempt:Int):String?=when {
        this==USB -> USB_HOST
        this==WIFI -> failed.takeIf{allows(it)}
        failed!=USB_HOST -> USB_HOST
        attempt==1 && macCandidate(cached,USB_HOST) -> cached
        else -> null // discover using the paired certificate fingerprint
    }
}

// Android can observe the USB data link, but cannot know whether adb reverse
// exists or whether the Mac process is running.
internal fun macLinkIssue(usb:Boolean,connected:Boolean?,wifi:Boolean?,error:Throwable):String {
    val refused=error is java.net.ConnectException
    return when {
        usb && connected==false -> "USB 데이터 연결 없음 · 케이블과 USB 디버깅을 확인하세요"
        usb && connected==true -> "USB 감지 · Mac Agent 연결 실패 · 앱 실행과 공유 시작, USB 자동 복구를 확인하세요"
        usb -> "USB 경로 확인 필요 · Mac Agent 실행 및 USB 디버깅 승인을 확인하세요"
        wifi==false -> "Wi-Fi 연결 없음 · 같은 네트워크에 연결하세요"
        error is javax.net.ssl.SSLException -> "보안 연결 중단 · Mac Agent 공유와 키체인 승인을 확인하세요"
        refused -> "Mac 연결 거부 · 응용 프로그램에서 Coredoit Mac Agent를 열고 공유를 시작하세요"
        error is java.net.SocketTimeoutException -> "Mac 응답 시간 초과 · 주소와 네트워크, 방화벽을 확인하세요"
        else -> "Mac 응답 없음 · Agent 실행과 로컬 네트워크 공유를 확인하세요"
    }
}
