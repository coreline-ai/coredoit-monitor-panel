package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class SampleAuditTest {
    @Test fun sensorSanityDoesNotClampOutliers() {
        assertNull(validLevel(200,100))
        assertNull(validLevel(0,0))
        assertNull(validLevel(null,100))
        assertEquals(50,validLevel(5,10))
        assertEquals(0,validLevel(0,100))
        assertNull(validMilliamps(Int.MIN_VALUE))
        assertNull(validMilliamps(500_000_000))
        assertNull(validMilliamps(0))
        assertEquals(-400,validMilliamps(-400000))
    }
    @Test fun cpuShareCanExceedOneCoreAndGapsAreUnknown() {
        assertEquals(125.0,processShare(5000,1000,5010,10)!!,0.01)
        assertNull(processShare(60_000,0,0,0))
        assertNull(processShare(1_000,0,0,1_000))
        assertNull(processShare(1,0,0,0))
    }
    @Test fun adaptiveTimingNeverExceedsSessionGap() {
        assertEquals(15,watchInterval(false,false,false,2))
        assertEquals(15,watchInterval(true,false,true,2))
        assertEquals(15,watchInterval(true,true,false,80))
        assertEquals(20,watchInterval(true,true,false,20))
        assertEquals(25,watchInterval(true,false,false,null))
        assertEquals(30,watchInterval(true,false,false,3))
        for(i in 0..100) assertTrue(watchInterval(true,false,false,i)*1000 < BATTERY_MAX_GAP)
    }
    @Test fun updateReminderIsNotAnAutomaticRestart() {
        assertNull(watchNotice(false,false,0,100,100))
        assertEquals(WatchNotice.UPDATE,watchNotice(false,false,0,100,110))
        assertEquals(WatchNotice.INTERRUPTED,watchNotice(false,true,110,100,110))
        assertNull(watchNotice(false,false,110,100,110))
        assertNull(watchNotice(true,true,0,100,110))
    }
    @Test fun stalledAndRecoveredAreNotConfusedWithHistoryOff() {
        val w=WatchHealth(startTick=1)
        assertNull(w.interruption(true,true,45001))
        assertNotNull(w.interruption(true,true,45002))
        assertNull(w.interruption(false,true,90000))
        assertNull(w.interruption(true,false,90000))
        assertNotNull(w.copy(lastTick=70000,gaps=1).interruption(true,true,80000))
    }
    @Test fun simulatedDayOfTelemetryAndInterruptedRead() {
        var s=Audit()
        repeat(86_400) { n->
            s=s.accept(Reading(uptime=n*1000L+1,rejected=if(n==0)1 else 0),5,true,1024)
        }
        assertEquals(86_400L,s.count)
        assertEquals(432_000L,s.cost)
        assertEquals(0L,s.gaps)
        assertEquals(1L,s.rejects)
        s=s.failure()
        assertEquals(1,s.readFailures)
        s=s.accept(Reading(uptime=s.last+60_000),12,true,2048)
        assertEquals(1L,s.errors)
        assertEquals(1L,s.gaps)
        assertEquals(0,s.readFailures)
        assertEquals(2048L,s.heapPeak)
    }
}
