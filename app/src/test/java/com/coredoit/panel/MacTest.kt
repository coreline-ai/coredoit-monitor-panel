package com.coredoit.panel

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MacTest {
    @Test fun sharedSample() {
        val sample=File("../protocol/sample.json").readText()
        val p=macPacket(sample)!!
        assertEquals(42,p.getInt("cpu"))
        assertFalse(p.has("gpu"))
        assertNull(macPacket(p.put("v",2).toString()))
        assertNull(macPacket("[]"))
        val window=MacWindow("demo")
        assertFalse(window.accept(p.put("session","other")))
        assertTrue(window.accept(p.put("session","demo")))
        assertFalse(window.accept(p))
        assertFalse(window.accept(p.put("seq",0)))
    }

    @Test fun localOnly() {
        for(addr in listOf("127.0.0.1","10.1.1.9","192.168.0.2","172.31.254.3")) assertTrue(macAddress(addr))
        for(addr in listOf("127.0.0.2","google.com","8.8.8.8","10.0.0.999","172.32.1.1","10.00.0.1","10.0.0.2:9000")) assertFalse(macAddress(addr))
        val pin="a".repeat(64)
        val ticket="f".repeat(36)
        assertNotNull(macInvite("panel1|10.0.0.2|$pin|$ticket"))
        assertNull(macInvite("panel1|127.0.0.1|bad|$ticket"))
    }
    @Test fun sustainedLoad() {
        val a=MacAlerts()
        val p=org.json.JSONObject().put("cpu",90)
        assertEquals("",a.next(0,p,true))
        assertEquals("",a.next(29999,p,true))
        assertTrue(a.next(30000,p,true).contains("CPU"))
        assertEquals("",a.next(40000,p,true))
        assertTrue(a.next(42000,p.put("pressure","위험"),true).contains("메모리"))
        assertEquals("",a.next(42001,p,false))
    }
    @Test fun routePriority() {
        fun route(old:MacRoute,page:Page,t:Long,online:Boolean=true,sleep:Boolean=false,blocked:Boolean=false)=
            macRoute(old,page,t,online,true,sleep,blocked,true,true,true,false,false)
        val entered=route(MacRoute(),Page.Desk,0)
        assertEquals(Page.Mac,entered.target)
        assertNull(route(entered,Page.Gallery,1).target)
        assertNull(route(entered,Page.Mac,2,blocked=true).target)
        assertNull(route(MacRoute(),Page.Setup,3).target)
        val night=route(entered,Page.Mac,4,false,true)
        assertEquals(Page.Night,night.target)
        assertEquals(Page.Mac,route(night,Page.Night,5).target)
        val lost=route(entered,Page.Mac,6,false)
        assertEquals(Page.Mac,route(lost,Page.Mac,10005,false).target)
        assertEquals(Page.Desk,route(lost,Page.Mac,10006,false).target)
    }

    @Test fun eightHourRouteSimulation() {
        var route=MacRoute()
        var page=Page.Dash
        var transitions=0
        for(second in 0 until 8*3600) {
            val sleep=second%1440 in 600..719
            val next=macRoute(route,page,second*1000L,!sleep,second==0,sleep,false,true,true,true,false,false)
            if(next.target!=page) transitions++
            page=next.target!!
            route=next
        }
        assertEquals(41,transitions)
        assertEquals(Page.Mac,page)
        assertEquals(Page.Dash,route.origin)
    }

    @Test fun diskAlertAndProtocolLimits() {
        val a=MacAlerts()
        val message=org.json.JSONObject()
        assertEquals("",a.next(0,message,true))
        message.put("volumes",org.json.JSONArray().put(org.json.JSONObject().put("external",true)))
        assertTrue(a.next(1000,message,true).contains("연결"))
        assertEquals("",a.next(9100,message,true))
        message.remove("volumes")
        assertTrue(a.next(10000,message,true).contains("분리"))
        assertNull(macPacket("x".repeat(192*1024+1)))
        assertFalse(macProof("a","b","c").contentEquals(macProof("x","b","c")))
    }

    @Test fun idleAndNightIntervals(){
        assertEquals(1,macInterval(false,true,600000))
        assertEquals(1,macInterval(true,false,119999))
        assertEquals(3,macInterval(true,false,120000))
        assertEquals(5,macInterval(true,true,0))
    }
    @Test fun boundedAppRanking(){
        val sample=org.json.JSONObject("""{"apps":["My  App  40 MiB","invalid","App  18 MiB"],"appCPU":["App  140%"]}""")
        assertEquals(listOf(MacRank("My  App",40,"40 MiB"),MacRank("App",18,"18 MiB")),macRanks(sample,"apps"))
        assertEquals(140,macRanks(sample,"appCPU").single().value)
        assertTrue(macRanks(sample,"unknown").isEmpty())
    }

    @Test fun staleIntervals(){
        assertEquals(5000L,macStaleMs(false,5))
        assertEquals(5000L,macStaleMs(true,0))
        assertEquals(7000L,macStaleMs(true,3))
        assertEquals(9000L,macStaleMs(true,5))
    }

    @Test fun reconnectPolicies(){
        assertFalse(macRetry(1,true,false,true)!!.search)
        assertEquals(4000L,macRetry(15,true,false,true)!!.waitMs)
        for(n in 1..120){
            val policy=requireNotNull(macRetry(n,true,false,false))
            assertFalse(policy.search)
            assertTrue(policy.waitMs in 1000L..4000L)
        }
        assertEquals(MacRetry(15000L,false),macRetry(100,true,true,false))
        assertNull(macRetry(6,false,false,false))
        assertEquals(MacRetry(15000L,true),macRetry(7,false,true,false))
        assertTrue(macRetry(1,false,false,false)!!.search)
        assertFalse(macCandidate("127.0.0.1","10.1.1.4"))
        assertFalse(macCandidate("10.1.1.4","10.1.1.4"))
        assertFalse(macCandidate("8.8.8.8","10.1.1.4"))
        assertTrue(macCandidate("10.1.1.5","10.1.1.4"))
    }
    @Test fun automaticTransportAlternatesAndRefreshes(){
        val wifi="192.168.1.10"
        val auto=MacTransport.AUTO
        assertEquals(wifi,auto.next(USB_HOST,wifi,1))
        assertEquals(USB_HOST,auto.next(wifi,wifi,2))
        assertNull(auto.next(USB_HOST,wifi,3))
        for(bad in listOf("",USB_HOST,"8.8.8.8","10.0.300.1"))assertNull(auto.next(USB_HOST,bad,1))
        assertFalse(MacTransport.WIFI.allows(USB_HOST))
        assertFalse(MacTransport.USB.allows(wifi))
        assertTrue(auto.allows(wifi) && auto.allows(USB_HOST))
        assertEquals(USB_HOST,MacTransport.USB.next(USB_HOST,wifi,1))
        assertEquals(wifi,MacTransport.WIFI.next(wifi,wifi,1))
    }
    @Test fun connectionHintsDoNotGuessAgentCrash(){
        val refused=java.net.ConnectException()
        val interrupted=javax.net.ssl.SSLHandshakeException("EOF")
        assertTrue(macLinkIssue(true,true,null,interrupted).contains("USB 감지"))
        assertTrue(macLinkIssue(false,null,true,interrupted).contains("보안 연결"))
        assertTrue(macLinkIssue(true,false,null,refused).contains("케이블"))
        assertTrue(macLinkIssue(true,true,null,refused).contains("USB 감지"))
        assertTrue(macLinkIssue(true,null,null,refused).contains("경로 확인"))
        assertTrue(macLinkIssue(false,null,false,refused).contains("Wi-Fi 연결 없음"))
        assertTrue(macLinkIssue(false,null,true,refused).contains("공유를 시작"))
        assertTrue(macLinkIssue(false,null,null,java.net.SocketTimeoutException()).contains("시간 초과"))
    }
}
