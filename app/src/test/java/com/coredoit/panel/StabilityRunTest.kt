package com.coredoit.panel

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StabilityRunTest {
    private var now=0L
    private var sent=0
    private lateinit var last:JSONObject
    private val remote=RemoteStream({now}){
        assertEquals("measure",it.getString("op"))
        last=it
        sent++
        true
    }
    private val run=StabilityRun(remote){now}

    private fun connect(epoch:String="not-for-export"){
        remote.diagnostics.connected(true,true)
        remote.supported=true
        remote.update(JSONObject().put("epoch",epoch))
    }

    private fun completeRound(accept:Boolean=true){
        assertTrue(remote.measuring)
        repeat(100){
            remote.tick()
            now+=20
            remote.ack(last.put("ok",accept))
        }
        run.step(true)
    }

    private fun simulate(minutes:Int){
        connect()
        run.start(minutes)
        repeat(minutes*2){
            completeRound()
            repeat(28){now+=1000;run.step(true)}
        }
        assertFalse(run.running)
        val json=run.json()
        val final=JSONObject(json).getJSONObject("stability")
        assertEquals(minutes*200,sent)
        assertEquals(sent,final.getInt("replies"))
        assertEquals(minutes*60_000L,final.getLong("elapsedMs"))
        assertEquals("완료",final.getString("state"))
        assertEquals(3000,JSONObject(json).getJSONObject("first15Minutes").getInt("replies"))
        assertEquals(0,remote.diagnostics.snapshot().sent)
        assertFalse(json.contains("not-for-export"))
    }

    @Test fun quarterHourSchedule()=simulate(15)
    @Test fun hourSchedule()=simulate(60)

    @Test fun rejectedProbeCannotPass(){
        connect()
        run.start(15)
        completeRound(false)
        assertFalse(run.running)
        assertTrue(run.summary.contains("응답 부족"))
        assertEquals(100,sent)
        assertEquals(0,remote.diagnostics.snapshot().probeReplies)
    }

    @Test fun sessionChangeOrDelayInterruptsRun(){
        connect()
        run.start(60)
        remote.tick()
        connect("changed")
        run.step(true)
        assertFalse(run.running)
        assertTrue(run.summary.contains("권한 변경"))
        run.start(15)
        now+=10_001
        run.step(true)
        assertFalse(run.running || remote.measuring)
        assertTrue(run.summary.contains("검사 지연"))
        run.start(15)
        run.step(false)
        assertFalse(run.running || remote.measuring)
        assertEquals(1,sent)
    }

    @Test fun cancelPreservesPartialCounts(){
        connect()
        run.start(10)
        assertFalse(run.running)
        run.start(15)
        repeat(5){remote.tick()}
        run.stop("중단")
        remote.ack(last.put("ok",true))
        assertEquals(5,JSONObject(run.json()).getJSONObject("stability").getInt("requests"))
        assertEquals(0,remote.diagnostics.snapshot().probeReplies)
        assertTrue(remote.canMeasure)
    }
}
