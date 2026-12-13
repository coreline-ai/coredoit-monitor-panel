package com.coredoit.panel

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ScanGateTest {
    @Test fun expiryScopeChangesRefreshAndPressureInvalidateRows() = runBlocking {
        var now=7L
        val gate=ScanGate({now},lifetime=30_000L)
        val lane=gate.lane<Int>()
        var work=0
        suspend fun read(key:String="A",refresh:Boolean=false)=lane.get(key,refresh) { ++work }
        assertEquals(1,read())
        now+=29_999
        assertEquals(1,read())
        now++
        assertEquals(2,read())
        assertEquals(3,read("B"))
        assertEquals(4,read("B",true))
        gate.clear()
        assertEquals(0,gate.stats().cached)
        assertEquals(5,read("B"))
        now=0L
        assertEquals(6,read("B"))
        assertEquals(1L,gate.stats().hits)
        assertEquals(6L,gate.stats().reads)
    }

    @Test fun concurrentRequestsShareOneReadEvenWhenTheValueCannotBeKept() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int> { false }
        val release=CompletableDeferred<Unit>()
        val requests=List(64) { id ->
            async(start=CoroutineStart.UNDISPATCHED) {
                lane.get(Unit,refresh=id%2==1) { release.await();id }
            }
        }
        release.complete(Unit)
        assertTrue(requests.awaitAll().all { it==0 })
        assertEquals(ScanCacheStats(0L,1L,63L,0,0L,1),gate.stats())
        assertEquals(70,lane.get(Unit,false){70})
    }

    @Test fun partialGrantCannotReusePreviousSelectionWithIdenticalBits() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int>()
        assertEquals(1,lane.get("full",false) { 1 })
        assertEquals(2,lane.get("selected",false,cacheable=false) { 2 })
        assertEquals(3,lane.get("selected",false,cacheable=false) { 3 })
        assertEquals(0,gate.stats().cached)
        assertEquals(0L,gate.stats().hits)
    }

    @Test fun independentProvidersHaveBoundedConcurrency() = runBlocking {
        val gate=ScanGate()
        val release=CompletableDeferred<Unit>()
        val requests=List(8) { n ->
            val lane=gate.lane<Int>()
            async(start=CoroutineStart.UNDISPATCHED) {
                lane.get(Unit,false) { release.await();n }
            }
        }
        assertEquals(2L,gate.stats().reads)
        release.complete(Unit)
        assertEquals((0..7).toList(),requests.awaitAll())
        assertEquals(2,gate.stats().peakActive)
    }

    @Test fun cancellingTheOwnerDoesNotStrandAVisibleWaiter() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int>()
        val owner=launch(start=CoroutineStart.UNDISPATCHED) {
            lane.get(Unit,false) { awaitCancellation() }
        }
        val waiter=async(start=CoroutineStart.UNDISPATCHED) { lane.get(Unit,false) { 13 } }
        owner.cancelAndJoin()
        assertEquals(13,withTimeout(2000) { waiter.await() })
        assertEquals(0L,gate.stats().failures)
        assertEquals(2L,gate.stats().reads)
    }

    @Test fun cancellingAWaiterDoesNotStopTheOwner() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int>()
        val release=CompletableDeferred<Unit>()
        val owner=async(start=CoroutineStart.UNDISPATCHED) {
            lane.get(Unit,false) { release.await();12 }
        }
        val waiter=launch(start=CoroutineStart.UNDISPATCHED) { lane.get(Unit,false) { 13 } }
        waiter.cancelAndJoin()
        release.complete(Unit)
        assertEquals(12,owner.await())
        assertEquals(12,lane.get(Unit,false) { 14 })
        assertEquals(1L,gate.stats().reads)
    }

    @Test fun discardedGenerationCannotRepopulateAfterBackgrounding() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int>()
        val release=CompletableDeferred<Unit>()
        val old=async(start=CoroutineStart.UNDISPATCHED) {
            lane.get(Unit,false) { release.await();1 }
        }
        gate.clear()
        assertEquals(2,lane.get(Unit,false) { 2 })
        release.complete(Unit)
        old.await()
        assertEquals(2,lane.get(Unit,false) { 3 })
        assertEquals(1,gate.stats().cached)
    }

    @Test fun errorsAndPartialRowsAreNotSticky() = runBlocking {
        val gate=ScanGate()
        val lane=gate.lane<Int> { it>0 }
        assertEquals(-1,lane.get(Unit,false){-1})
        assertEquals(0,gate.stats().cached)
        val result=runCatching { lane.get(Unit,false) { error("sensitive") } }
        assertTrue(result.isFailure)
        assertEquals(1L,gate.stats().failures)
        assertFalse(gate.stats().toString().contains("sensitive"))
        assertEquals(5,lane.get(Unit,false){5})
        assertEquals(3L,gate.stats().reads)
    }

    @Test fun fileIndexesRespectSizePartialAndUnknownLengthLimits() = runBlocking {
        invalidateScanCache()
        suspend fun checkIndex(index:FileIndex,retained:Boolean) {
            ScanReads.files.get(Unit,true) { SpaceRead(index) }
            assertEquals(retained,ScanReads.files.hasEntry())
        }
        val small=listOf(SpaceEntry("test","test.dat","",1))
        checkIndex(FileIndex(small),true)
        checkIndex(FileIndex(small,partial=true),false)
        checkIndex(FileIndex(small.map { it.copy(bytes=-1) }),false)
        val many=List(5100){ small.first().copy(uri="test-$it") }
        checkIndex(FileIndex(many),false)
        invalidateScanCache()
    }

    @Test fun simulatedDayPreservesBoundedStateAndRecordsErrorsWithoutPayloads() = runBlocking {
        var now=0L
        var calls=0
        val scanner=ScanSession(1,{now},{"11110"}) { emit ->
            calls++
            now+=22
            repeat(SCAN_STEP_COUNT) { index ->
                val status=if(calls%100==0 && index==1) ScanStatus.FAILED else ScanStatus.COMPLETE
                emit(ScanStep("example","sensitive",status))
            }
        }
        // Simulated monotonic time; not a claim of real-device battery endurance.
        withTimeout(15_000) {
            repeat(1440) { tick ->
                val job=launch { scanner.foreground() }
                val report=scanner.report.first { it.runs==tick+1 }
                assertEquals(if(tick==0) ScanCause.FIRST else ScanCause.TIMER,report.cause)
                assertTrue(report.recent.size<=24)
                assertEquals(22L,report.durationMs)
                job.cancelAndJoin()
                now+=MINUTE
            }
        }
        val report=scanner.report.value
        assertEquals(1440,calls)
        assertEquals(24,report.recent.size)
        assertEquals(14,report.lifetimeErrors)
        assertFalse(report.diagnostic().contains("sensitive"))
        assertFalse(report.recent.toString().contains("sensitive"))
        assertEquals(0,scanCacheStats().cached)
    }

    @Test fun providerAbortIsRecordedOnceAndCanBeRetried() = runBlocking {
        var calls=0
        val scanner=ScanSession(0,{0L},{"11110"}) { emit ->
            if(++calls==1) throw CancellationException("sensitive")
            repeat(SCAN_STEP_COUNT) { emit(ScanStep("sample","data",ScanStatus.COMPLETE)) }
        }
        val job=launch { scanner.foreground() }
        val failure=withTimeout(2500) { scanner.report.first { it.failed } }
        assertEquals(1,failure.lifetimeErrors)
        assertFalse(failure.recent.toString().contains("sensitive"))
        scanner.start()
        val result=withTimeout(2500) { scanner.report.first { it.runs==1 } }
        assertEquals(listOf(0,1),result.recent.map { it.errors })
        assertEquals(2,calls)
        job.cancelAndJoin()
    }
}
