package com.coredoit.panel

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val scanPeriods = linkedMapOf(0 to "끄기", 1 to "1분", 15 to "15분", 60 to "1시간",
    360 to "6시간", 1440 to "하루")
internal enum class ScanCause(val label:String) {
    FIRST("실행 시 자동 분석"), ACCESS("권한 변경"), SELECTED("선택 범위 재확인"),
    MANUAL("직접 실행"), TIMER("주기 갱신"), RESUME("중단 후 재시작")
}
// Never retain the report text, package details, paths or provider messages
// from older runs. A session keeps a small ring of timings and counts only.
internal data class ScanEvent(
    val cause:ScanCause,val at:Long,val durationMs:Long,
    val errors:Int,val partial:Int,val blocked:Int
)
internal data class ScanReport(
    val period:Int, val cause:ScanCause=ScanCause.FIRST, val steps:List<ScanStep> = emptyList(),
    val running:Boolean=false, val stopped:Boolean=false, val failed:Boolean=false,
    val finishedAt:Long?=null, val runs:Int=0,
    val recent:List<ScanEvent> = emptyList(),val lifetimeErrors:Int=0
) {
    val durationMs get()=recent.firstOrNull()?.durationMs ?: 0L
    val progress get() = percent(steps.size.toLong(), SCAN_STEP_COUNT.toLong()) ?: 0
    val complete get() = steps.count { it.status==ScanStatus.COMPLETE }
    val partial get() = steps.count { it.status==ScanStatus.PARTIAL }
    val blocked get() = steps.count { it.status==ScanStatus.BLOCKED }
    val errors get() = steps.count { it.status==ScanStatus.FAILED }
    fun diagnostic() = "CoredoitScan runs=$runs cause=${cause.name} period=$period running=$running " +
        "stopped=$stopped failed=$failed steps=${steps.size} complete=$complete partial=$partial blocked=$blocked errors=$errors " +
        "lastMs=$durationMs lifetimeErrors=$lifetimeErrors"

    fun fresh(reason:ScanCause,running:Boolean=false)=
        ScanReport(period,reason,running=running,runs=runs,recent=recent,lifetimeErrors=lifetimeErrors)

    fun ended(elapsedMs:Long,aborted:Boolean):ScanReport {
        val at=System.currentTimeMillis()
        val event=ScanEvent(cause,at,elapsedMs.coerceAtLeast(0),errors+if(aborted) 1 else 0,partial,blocked)
        return copy(running=false,failed=aborted,finishedAt=at,runs=if(aborted) runs else runs+1,
            recent=listOf(event)+recent.take(23),lifetimeErrors=lifetimeErrors+event.errors)
    }
}

// A monotonic deadline (not the wall clock). One due scan replaces any number
// of missed periods. No AlarmManager, wake locks or work while in background.
internal fun nextScanDelay(last:Long?, now:Long, period:Int):Long? {
    if (last==null || period !in scanPeriods || period==0) return null
    return (period*MINUTE - (now-last).coerceAtLeast(0)).coerceAtLeast(0L)
}

// State changes run on the activity's main dispatcher; IO runs in the section reader.
internal class ScanSession(
    initialPeriod:Int,
    private val elapsed:()->Long,
    private val grants:()->String,
    private val scan:suspend (suspend (ScanStep)->Unit)->Unit
) {
    private val state=MutableStateFlow(ScanReport(initialPeriod.takeIf { it in scanPeriods } ?: 0))
    val report=state.asStateFlow()
    private val signal=Channel<Unit>(Channel.CONFLATED)
    private val ownership=Mutex()
    private var access:String?=null
    private var last:Long?=null
    private var pending:ScanCause?=ScanCause.FIRST
    private var worker:Job?=null

    fun changePeriod(minutes:Int) {
        if (minutes !in scanPeriods || minutes==state.value.period) return
        state.value=state.value.copy(period=minutes)
        signal.trySend(Unit)
    }
    fun start() {
        if (state.value.running) return
        pending=ScanCause.MANUAL
        signal.trySend(Unit)
    }
    fun stop() {
        if (!state.value.running) return
        worker?.cancel()
        pending=null
        last=elapsed()
        state.value=state.value.copy(stopped=true,running=false)
    }
    private fun checkAccess(resuming:Boolean) {
        val current=grants()
        val cause=when {
            access==null -> ScanCause.FIRST
            current!=access -> ScanCause.ACCESS
            resuming && current.endsWith("1") -> ScanCause.SELECTED
            else -> null
        }
        access=current
        if(cause!=null) {
            if(cause!=ScanCause.FIRST) invalidateScanCache()
            pending=cause
            // Never display a previous scope's statistics after permission loss.
            state.value=state.value.fresh(cause)
        }
    }

    // Called exclusively inside repeatOnLifecycle(RESUMED). A recreated
    // activity waits for any cancelled binder/MediaStore work to wind down.
    suspend fun foreground() = ownership.withLock {
        try {
            runWhileVisible()
        } finally {
            invalidateScanCache()
        }
    }

    private suspend fun runWhileVisible() {
        checkAccess(true)
        while(currentCoroutineContext().isActive) {
            val delayMs=nextScanDelay(last,elapsed(),state.value.period)
            val cause=pending ?: ScanCause.TIMER.takeIf { delayMs==0L }
            if(cause==null) {
                // Drop expired rows even when no more tabs are opened and the
                // user has disabled recurring scans. No wakeups while paused.
                val wait=minOf(delayMs ?: Long.MAX_VALUE,30_000L)
                withTimeoutOrNull(wait) { signal.receive() }
                ScanReads.gate.expire()
                continue
            }
            pending=null
            try {
                val start=elapsed()
                coroutineScope {
                    val task=launch(start=CoroutineStart.LAZY) { measure(cause,start) }
                    worker=task
                    task.join()
                    // A provider can abort independently of a pause or user stop.
                    // Mark this pass failed rather than immediately retrying forever.
                    if(isActive && task.isCancelled && state.value.running) {
                        last=elapsed()
                        state.value=state.value.ended(elapsed()-start,true)
                    }
                }
                currentCoroutineContext().ensureActive()
                checkAccess(false)
            } finally {
                worker=null
                if(state.value.running) {
                    state.value=state.value.copy(running=false)
                    pending=ScanCause.RESUME
                }
            }
        }
    }

    private suspend fun measure(cause:ScanCause,start:Long) {
        state.value=state.value.fresh(cause,running=true)
        try {
            scan { step->
                currentCoroutineContext().ensureActive()
                state.value=state.value.copy(steps=state.value.steps+step)
            }
            currentCoroutineContext().ensureActive()
            check(state.value.steps.size==SCAN_STEP_COUNT)
            state.value=state.value.ended(elapsed()-start,false)
        } catch(e:CancellationException) {
            throw e
        } catch(_:Exception) {
            state.value=state.value.ended(elapsed()-start,true)
        }
        last=elapsed()
    }
}
