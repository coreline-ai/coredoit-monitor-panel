package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class UnpluggedSessionTest {
    private fun sample(t:Long, cpu:Int?=40, gpu:Int?=320, external:Boolean=false) =
        Reading(uptime=t, plugged=external, onBattery=!external,
            perf=Performance(cores=listOf(Core(1800,cpu,false)),gpuMHz=gpu))

    @Test fun keepsLongRunOutsideGraphWindowAndThroughReconnect(){
        var s=UnpluggedSession()
        for(i in 0..3600) s=s.next(sample(2000L*i),2,false)
        assertEquals(3601L,s.valid)
        assertEquals(7_200_000L,s.longestMs)
        s=s.next(sample(7_202_000L,external=true),2,false)
        assertTrue(s.connectedAgain)
        assertEquals(7_200_000L,s.longestMs)
        val next=s.next(sample(7_204_000L),2,false)
        assertEquals(0L,next.longestMs)
        assertEquals(1L,next.valid)
    }

    @Test fun invalidReadingsResumeAndSleepBreakContinuity(){
        var s=UnpluggedSession().next(sample(500L,10),2,false)
        s=s.next(sample(2500L,70),2,false).next(sample(4500L,gpu=null),2,false)
        s=s.next(sample(6500L),2,false).next(sample(8500L),2,true)
        s=s.next(sample(65000L),2,false)
        assertEquals(2000L,s.longestMs)
        assertEquals(3L,s.breaks)
        assertEquals(5L,s.valid)
        assertEquals(10,s.minCpu)
        assertEquals(70,s.maxCpu)
    }

    @Test fun cadenceIsDecidedByPreviousSample(){
        val first=UnpluggedSession().next(sample(0),10,false)
        val second=first.next(sample(10100L),1,false)
        assertEquals(10100L,second.runningMs)
        val third=second.next(sample(20100L),10,false)
        assertEquals(0L,third.runningMs)
        assertEquals(1L,third.breaks)
    }

    @Test fun absentPowerAndCpuAreNotReliableTelemetry(){
        val run=UnpluggedSession().next(Reading(),2,true).next(sample(3000L,cpu=null),2,false)
        assertEquals(0L,run.valid)
        assertNull(run.minCpu)
        assertFalse(run.connectedAgain)
        assertEquals("1분 31초",runTime(91000L))
    }
}
