package com.coredoit.panel

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ScanSessionTest {
    private var clock=10L
    private var grants="11110"
    private var started=0
    private val sample=ScanStep("Test","summary",ScanStatus.COMPLETE)
    private fun session(period:Int=0, before:suspend ()->Unit={}) =
        ScanSession(period,{clock},{grants}) { emit ->
            started++
            before()
            repeat(SCAN_STEP_COUNT) { emit(sample) }
        }

    private suspend fun ScanSession.waitFor(runs:Int) = withTimeout(2500L) {
        report.first { it.runs==runs && !it.running }
    }

    @Test fun onlyConfiguredIntervalsAndNoCatchUpStorm() {
        assertNull(nextScanDelay(null,5000,1))
        assertNull(nextScanDelay(10,5000,0))
        assertNull(nextScanDelay(10,5000,-1))
        assertNull(nextScanDelay(10,5000,2))
        assertEquals(MINUTE,nextScanDelay(20,10,1))
        assertEquals(1L,nextScanDelay(100,MINUTE+99,1))
        assertEquals(0L,nextScanDelay(100,MINUTE+100,1))
        assertEquals(0L,nextScanDelay(100,Long.MAX_VALUE,1440))
    }

    @Test fun initialAndManualAreDistinctAndManualRequestsCoalesce() = runBlocking {
        val scanner=session(-1)
        val job=launch { scanner.foreground() }
        val first=scanner.waitFor(1)
        assertEquals(0,first.period)
        assertEquals(ScanCause.FIRST,first.cause)
        assertEquals(100,first.progress)
        yield()
        scanner.start()
        scanner.start()
        val next=scanner.waitFor(2)
        assertEquals(ScanCause.MANUAL,next.cause)
        assertEquals(2,started)
        job.cancelAndJoin()
    }

    @Test fun resumeWithoutNewGrantsDoesNotRepeatButRevocationRefreshes() = runBlocking {
        val scanner=session()
        var job=launch { scanner.foreground() }
        scanner.waitFor(1)
        job.cancelAndJoin()
        job=launch(start=CoroutineStart.UNDISPATCHED) { scanner.foreground() }
        yield()
        assertEquals(1,started)
        job.cancelAndJoin()
        grants="00000"
        job=launch(start=CoroutineStart.UNDISPATCHED) { scanner.foreground() }
        assertTrue(scanner.report.value.steps.isEmpty())
        assertEquals(ScanCause.ACCESS,scanner.waitFor(2).cause)
        job.cancelAndJoin()
        grants="11110"
        job=launch { scanner.foreground() }
        assertEquals(ScanCause.ACCESS,scanner.waitFor(3).cause)
        job.cancelAndJoin()
    }

    @Test fun selectedPhotosMayChangeWithoutNewPermissionBits() = runBlocking {
        grants="10001"
        val scanner=session()
        val initial=launch { scanner.foreground() }
        scanner.waitFor(1)
        initial.cancelAndJoin()
        val next=launch { scanner.foreground() }
        assertEquals(ScanCause.SELECTED,scanner.waitFor(2).cause)
        next.cancelAndJoin()
    }

    @Test fun timerCatchesUpOnlyOnceWhenReturningAndCanBeDisabled() = runBlocking {
        val scanner=session(15)
        val initial=launch { scanner.foreground() }
        scanner.waitFor(1)
        initial.cancelAndJoin()
        clock+=90*MINUTE
        val job=launch { scanner.foreground() }
        assertEquals(ScanCause.TIMER,scanner.waitFor(2).cause)
        scanner.changePeriod(0)
        yield()
        job.cancelAndJoin()
        clock+=120*MINUTE
        val next=launch(start=CoroutineStart.UNDISPATCHED) { scanner.foreground() }
        yield()
        assertEquals(2,started)
        next.cancelAndJoin()
    }

    @Test fun backgroundCancelsIoAndRestartsUnfinishedPassOnReturn() = runBlocking {
        val scanner=session { if(started==1) awaitCancellation() }
        val initial=launch { scanner.foreground() }
        withTimeout(2500) { scanner.report.first { it.running } }
        initial.cancelAndJoin()
        assertFalse(scanner.report.value.running)
        assertEquals(0,scanner.report.value.runs)
        val next=launch { scanner.foreground() }
        assertEquals(ScanCause.RESUME,scanner.waitFor(1).cause)
        next.cancelAndJoin()
    }

    @Test fun userStopDoesNotAutoRestartAndNoDoubleWorkers() = runBlocking {
        val scanner=session { if(started==1) awaitCancellation() }
        val job=launch { scanner.foreground() }
        withTimeout(2500) { scanner.report.first { it.running } }
        scanner.start()
        scanner.stop()
        job.cancelAndJoin()
        assertTrue(scanner.report.value.stopped)
        val next=launch(start=CoroutineStart.UNDISPATCHED) { scanner.foreground() }
        yield()
        assertEquals(1,started)
        scanner.start()
        assertEquals(ScanCause.MANUAL,scanner.waitFor(1).cause)
        next.cancelAndJoin()
    }

    @Test fun progressIsNotPermissionCoverageOrFileCoverage() {
        val steps=ScanStatus.entries.map { sample.copy(status=it) }
        val report=ScanReport(0,steps=steps)
        assertEquals(67,report.progress)
        assertEquals(1,report.complete)
        assertEquals(1,report.partial)
        assertEquals(1,report.blocked)
        assertEquals(1,report.errors)
        assertFalse(report.diagnostic().contains(sample.summary))
    }
}
