package com.coredoit.panel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RemoteTest {
    private var now=0L
    private val frames=mutableListOf<JSONObject>()
    private val remote=RemoteStream({now}){frames.add(it)}
    private fun enable(id:String="first"){
        remote.supported=true
        remote.update(JSONObject().put("epoch",id).put("pointer",true).put("keyboard",true).put("trusted",true))
    }
    @Test fun shortcutsAndNumbers(){
        val ids=listOf("A","B","C")
        assertEquals(listOf("B","C","A"),moveShortcut(ids,"A",12))
        assertEquals(listOf("C","A","B"),moveShortcut(ids,"C",-12))
        assertEquals(ids,moveShortcut(ids,"X",1))
        val keys=numberRows.flatten()
        assertEquals(keys.size,keys.distinct().size)
        assertTrue(keys.containsAll((0..9).map{it.toString()}+listOf("Enter","⌫","=",".","+","-","*","/")))
    }
    @Test fun keyboardStatePrivacy(){
        enable()
        val status=JSONObject().put("epoch","first").put("trusted",true).put("keyboard",true)
            .put("language","KO").put("capsLock",false)
        remote.update(status)
        assertEquals("KO",remote.language)
        assertEquals(false,remote.capsLock)
        remote.update(status.put("language","invalid name").put("capsLock",true))
        assertEquals("",remote.language)
        assertEquals(true,remote.capsLock)
        remote.update(status.put("keyboard",false).put("language","EN"))
        assertEquals("",remote.language)
        assertNull(remote.capsLock)
        enable()
        assertNull(remote.capsLock)
    }
    @Test fun oldLatencyExpires(){
        enable()
        remote.key("A")
        now=30
        remote.ack(JSONObject().put("epoch","first").put("n",1).put("ok",true))
        assertEquals(30L,remote.latency)
        now=5100
        remote.tick()
        assertNull(remote.latency)
    }
    @Test fun gboardReplayAndFinalConsonant(){
        var sent=""
        for((value,range) in listOf("ㅎ" to TextRange(0,1),"한" to TextRange(0,1),
            "한ㄱ" to TextRange(1,2),"한그" to TextRange(1,2),"한글" to TextRange(1,2),
            "한글" to null,"한글 " to null,"한글 " to null)){
            sent+=requireNotNull(unsentPrefix(value,range,sent))
        }
        assertEquals("한글 ",sent)
        assertNull(unsentPrefix("한",null,sent))
        assertEquals("",unsentPrefix("값",TextRange(0,1),""))
        assertEquals("갑",unsentPrefix("갑",null,""))
    }
    @Test fun anchoredPinchNeverStartsScroll(){
        for(sign in listOf(-1,1))for(d in 0..50){
            assertFalse(startScroll(d.toFloat(),sign*d.toFloat(),10f))
        }
        assertFalse(startScroll(10f,0f,10f))
        assertTrue(startScroll(11f,1f,10f))
        assertTrue(startScroll(60f,-20f,10f))
    }
    @Test fun multiTouchDirectionsAndDeadZone(){
        assertNull(pinchKey(30f,10f))
        assertEquals("=",pinchKey(31f,10f))
        assertEquals("-",pinchKey(-31f,10f))
        for(count in listOf(1,2,4))assertNull(spaceKey(count,Offset(100f,0f),10f))
        assertNull(spaceKey(3,Offset(30f,40f),10f))
        assertEquals("Up",spaceKey(3,Offset(0f,-60f),10f))
        assertEquals("Down",spaceKey(3,Offset(0f,60f),10f))
        assertEquals("Left",spaceKey(3,Offset(60f,0f),10f))
        assertEquals("Right",spaceKey(3,Offset(-60f,0f),10f))
    }
    @Test fun simulatedHourAtFourInputsPerSecond(){
        enable()
        repeat(14400){i->
            val value="값😀"+i
            assertTrue(remote.text(value))
            val frame=frames.removeAt(0)
            assertEquals(i+1,frame.getInt("n"))
            assertEquals(value,frame.getString("text"))
            now+=25
            remote.ack(JSONObject().put("epoch","first").put("n",i+1).put("ok",true))
            now+=225
            remote.tick()
        }
        assertEquals(3600000L,now)
        assertTrue(remote.canType && frames.isEmpty())
    }
    @Test fun movementOrder(){
        remote.click(0)
        assertTrue(frames.isEmpty())
        enable()
        repeat(10){remote.delta("move",.6f,-1.5f)}
        remote.click(0,2)
        remote.key("C",1)
        assertEquals(listOf("move","click","key"),frames.map{it.getString("op")})
        assertEquals(6,frames.first().getInt("x"))
        assertEquals(-15,frames.first().getInt("y"))
        assertEquals(2,frames[1].getInt("count"))
        assertEquals(listOf(1,2,3),frames.map{it.getInt("n")})
    }
    @Test fun cleanDisconnect(){
        enable()
        remote.drag(true)
        remote.delta("move",2f,1f)
        now=401
        remote.tick()
        remote.release()
        assertEquals(listOf("drag","move","keep","release"),frames.map{it.getString("op")})
        remote.update(null)
        remote.key("A")
        assertFalse(remote.pointer || remote.keyboard || remote.dragging)
        enable("second")
        remote.key("B")
        assertEquals(1,frames.last().getInt("n"))
        assertEquals("second",frames.last().getString("epoch"))
    }
    @Test fun timeoutAndOverflow(){
        enable()
        remote.click(1)
        now=1600
        remote.tick()
        assertFalse(remote.pointer)
        assertEquals("stop",frames.last().getString("op"))
        enable("next")
        repeat(70){remote.key("A")}
        assertFalse(remote.keyboard)
        assertEquals("stop",frames.last().getString("op"))
    }
    @Test fun unicode(){
        assertEquals("",committedPrefix("ㅎ",TextRange(0,1)))
        assertEquals("한",committedPrefix("한ㄱ",TextRange(1,2)))
        assertEquals("글😊",committedPrefix("글😊",null))
        enable()
        assertTrue(remote.text("한글 ABC 123 😊"))
        assertFalse(remote.text("한".repeat(257)))
    }
    @Test fun boundedBacklog(){
        enable()
        repeat(40){remote.delta("move",1f,1f);remote.tick()}
        assertEquals(4,frames.size)
        remote.ack(frames.first().put("ok",true))
        remote.tick()
        assertEquals(36,frames.last().getInt("x"))
        remote.update(null)
        remote.measure()
        assertFalse(remote.measuring)
    }
    @Test fun measurements(){
        enable()
        remote.measure()
        repeat(100){
            remote.tick()
            now+=it+1L
            remote.ack(frames.last().put("ok",true))
        }
        assertEquals(100,frames.size)
        assertTrue(remote.report.contains("중앙 50 ms") && remote.report.contains("p95 95 ms"))
        assertFalse(remote.measuring)
    }
    @Test fun independentPermissions(){
        enable()
        val info=JSONObject().put("trusted",true).put("epoch","mouse").put("pointer",true)
        remote.update(info)
        remote.click(0)
        assertFalse(remote.text("A") || remote.key("C",1))
        remote.update(info.put("epoch","keyboard").put("pointer",false).put("keyboard",true))
        remote.click(1)
        remote.drag(true)
        assertTrue(remote.key("C",1))
        remote.update(info.put("epoch","none").put("trusted",false))
        assertFalse(remote.canPoint || remote.canType || remote.key("A"))
        assertEquals(listOf("click","key"),frames.map{it.getString("op")})
    }

    @Test fun scrollDragAndLateAcknowledgement(){
        enable()
        remote.delta("scroll",10f,-11f)
        remote.drag(true)
        assertFalse(remote.canType || remote.canMeasure)
        remote.delta("move",50f,20f)
        remote.drag(false)
        assertEquals(listOf("scroll","drag","move","drag"),frames.map{it.getString("op")})
        enable("reconnected")
        remote.ack(frames.last().put("ok",false))
        assertTrue(remote.issue.isEmpty())
        assertFalse(remote.dragging)
    }

    @Test fun delayedMeasurementDoesNotDisableInput(){
        enable()
        remote.measure()
        assertFalse(remote.canPoint || remote.canType)
        repeat(80){remote.tick()}
        assertEquals(12,frames.size)
        now=3501
        remote.tick()
        assertFalse(remote.measuring)
        assertTrue(remote.canMeasure && remote.canType && remote.canPoint)
        assertTrue(remote.text("정상"))
        assertFalse(frames.any{it.optString("op")=="stop"})
    }

    @Test fun longRoundTripMergesMovement(){
        enable()
        remote.click(0)
        now=201
        remote.ack(frames.first().put("ok",true))
        repeat(10){remote.delta("move",1f,0f);remote.tick()}
        assertEquals(2,frames.size)
        remote.ack(frames.last().put("ok",true))
        remote.tick()
        assertEquals(9,frames.last().getInt("x"))
    }

    @Test fun compositionDeletionAndModifiers(){
        enable()
        assertEquals("",committedPrefix("갑",TextRange(0,1)))
        assertEquals("",committedPrefix("값",TextRange(0,1)))
        assertEquals("값",committedPrefix("값",null))
        assertTrue(remote.text("값 A😊"))
        repeat(3){assertTrue(remote.key("Backspace"))}
        remote.key("A",1)
        remote.key("Enter",8)
        remote.key("A")
        assertEquals(listOf(1,8,0),frames.takeLast(3).map{it.getInt("mods")})
        assertFalse(remote.text("\u0000"))
        assertEquals(7,frames.size)
    }

    @Test fun wifiQualityThresholds(){
        assertFalse(suggestWired(false,50,100))
        assertTrue(suggestWired(false,51,100))
        assertTrue(suggestWired(false,30,101))
        assertFalse(suggestWired(true,250,600))
        assertFalse(suggestWired(false,null,null))
    }

    @Test fun delayedMotionWindowRecoversGradually(){
        enable()
        remote.delta("move",1f,1f);remote.tick()
        now=350
        remote.ack(frames.last().put("ok",true))
        remote.delta("move",1f,1f);remote.tick()
        now+=10
        remote.ack(frames.last().put("ok",true))
        repeat(4){remote.delta("move",1f,1f);remote.tick()}
        assertEquals(3,frames.size)
        now+=10
        remote.ack(frames.last().put("ok",true))
        remote.tick()
        assertEquals(3,frames.last().getInt("x"))
    }

    @Test fun transportAndProbeStatus(){
        remote.diagnostics.connected(true,false)
        PanelSocketFactory.createSocket().use { assertTrue(it.tcpNoDelay) }
        enable()
        remote.measure()
        remote.dismissReport()
        assertTrue(remote.measuring && remote.report.isNotEmpty())
        repeat(100){
            remote.tick()
            now+=90
            remote.ack(frames.last().put("ok",true))
        }
        assertTrue(remote.report.contains("USB 권장"))
        remote.dismissReport()
        assertTrue(remote.report.isEmpty() && remote.canType)
    }
    @Test fun wifiProbesBoundCongestionAndComplete(){
        enable()
        remote.diagnostics.connected(true,false)
        remote.measure()
        repeat(20){remote.tick()}
        assertEquals(4,frames.size)
        repeat(100){i->
            now+=120
            remote.ack(frames[i].put("ok",true))
            repeat(10){remote.tick()}
            if(i>=1)assertTrue(frames.size-i-1<=2)
        }
        assertTrue(remote.report.contains("100/100") && remote.report.contains("USB 권장"))
    }
    @Test fun wifiStallCombinesMovementUntilAck(){
        enable()
        remote.diagnostics.connected(true,false)
        remote.delta("move",1f,1f)
        remote.tick()
        now=101
        repeat(20){remote.delta("move",1f,0f);remote.tick()}
        assertEquals(1,frames.size)
        remote.ack(frames.first().put("ok",true))
        remote.tick()
        assertEquals(20,frames.last().getInt("x"))
    }
    @Test fun twentyRouteChangesIsolateEpochs(){
        repeat(21){i->
            remote.diagnostics.connected(true,i%2==0)
            enable("route$i")
            assertTrue(remote.text("값ABC한글!"))
            if(i>0)remote.ack(frames[i-1].put("ok",false))
            assertTrue(remote.issue.isEmpty())
            remote.ack(frames.last().put("ok",true))
        }
        val stats=remote.diagnostics.snapshot()
        assertEquals(20,stats.reconnects)
        assertEquals(0,stats.unanswered)
        assertEquals(11,stats.accepted)
    }
}
