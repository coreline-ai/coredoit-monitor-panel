package com.coredoit.panel
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiTest {
    @Test fun limits(){
        val data=JSONObject("""{"codex":{"at":1000,"windows":[{"used":0,"minutes":300,"reset":1010},{"used":100,"minutes":10080}]},"grok":{"at":1000,"tokens":321}}""")
        val rows=aiReadings(data,1000)
        assertEquals(listOf(0.0,100.0),rows[1].limits.map{it.used})
        assertEquals(321L,rows[2].tokens)
        assertTrue(rows[0].limits.isEmpty())
        assertEquals(1,aiReadings(data,1010)[1].limits.size)
        assertTrue(aiReadings(data,1400).all{it.tokens==null && it.limits.isEmpty()})
        assertTrue(aiReadings(null,1000).isEmpty())
        assertEquals("1일 1분",untilReset(86401))
        assertEquals("1시간",untilReset(3600))
    }

    @Test fun crossingAndRevoke(){
        val log=AiLog()
        fun push(t:Long,v:Double,r:Long=500)=log.next(listOf(AiReading("codex",t,listOf(AiLimit(300,v,r)))),t,true)
        assertTrue(push(100,69.0).isEmpty())
        assertTrue(push(120,70.0).contains("70%"))
        assertTrue(push(145,71.0).isEmpty())
        assertTrue(push(280,100.0).contains("100%"))
        assertTrue(push(510,1.0,1000).contains("초기화"))
        assertTrue(log.series.isNotEmpty())
        assertTrue(log.next(emptyList(),511,true).isEmpty())
        assertTrue(log.series.isEmpty())
    }

    @Test fun cardLayout(){
        assertEquals(listOf(listOf("cpu","ram"),listOf("net","disk")),macRows(emptyList(),emptyList(),emptyList()))
        assertEquals(listOf(listOf("disk"),listOf("cpu","net")),macRows(listOf("disk","disk","invalid"),listOf("ram"),listOf("disk")))
        assertEquals(listOf(listOf("cpu")),macRows(emptyList(),macCards.keys.toList(),emptyList()))
    }

    @Test fun temporaryFailure(){
        val old=listOf(AiReading("grok",100,tokens=123))
        val error=JSONObject("""{"grok":{"state":"error"}}""")
        fun at(now:Long)=withLastReading(aiReadings(error,now),old,error,now).last()
        assertEquals(123L,at(460).tokens)
        assertTrue(at(460).delayed)
        assertNull(at(461).tokens)
        assertTrue(withLastReading(emptyList(),old,null,110).isEmpty())
        val expired=listOf(AiReading("codex",100,listOf(AiLimit(300,82.0,200))))
        val failed=JSONObject("""{"error":true}""")
        assertTrue(withLastReading(aiReadings(failed,200),expired,failed,200)[1].limits.isEmpty())
    }

    @Test fun separateContextFromPlan(){
        val data=JSONObject("""{"claude":{"at":1000,"contextTokens":123},"codex":{"at":1000,"contextTokens":100}}""")
        val rows=aiReadings(data,1010)
        assertEquals(123L,rows.first().tokens)
        assertTrue(rows.first().limits.isEmpty())
        assertNull(rows[1].tokens)
        assertNull(aiReadings(data,1901).first().tokens)
        assertTrue(AiLog().next(rows,1010,true).isBlank())
    }

    @Test fun enablingAfterArrival(){
        val log=AiLog()
        val rows=listOf(AiReading("codex",100,listOf(AiLimit(300,100.0,400))))
        assertTrue(log.next(rows,100,false).isEmpty())
        assertTrue(log.next(rows,110,true).contains("100%"))
        assertTrue(log.next(rows,122,true).isEmpty())
        assertTrue(log.next(rows,125,false).isEmpty())
        assertTrue(log.next(rows.map{it.copy(delayed=true)},126,true).isEmpty())
    }
    @Test fun independentWindows(){
        val data=JSONObject("""{"claude":{"at":1000,"windows":[{"used":5,"minutes":300,"at":99},{"used":9,"minutes":10080,"at":100}]},
            "codex":{"at":1000,"plan":"plus","credit":"12.3","windows":[{"used":1,"minutes":300},{"used":2,"minutes":300,"group":"spark"}]},
            "grok":{"at":1000,"tokens":22,"planState":"unsupported"}}""")
        val rows=aiReadings(data,1000)
        assertEquals(100L, rows.first().limits.single().sampled)
        assertEquals("plus",rows[1].plan)
        assertTrue(rows[1].credit.contains("12.3"))
        assertTrue(rows[2].reason.contains("미지원"))
        val log=AiLog()
        log.next(rows,1000,false)
        assertEquals(setOf("claude/10080","codex/300","codex/spark/300"),log.series.keys)
        assertTrue(aiReadings(data,1001).first().limits.isEmpty())
    }
}
