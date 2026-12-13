package com.coredoit.panel

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class ScanCacheStats(
    val hits:Long, val reads:Long, val joined:Long, val cached:Int,
    val failures:Long, val peakActive:Int
)

// A fixed number of typed lanes, not a map populated by every URI, package or
// refresh token. An IO coroutine owns the provider read. A second caller joins it
// without taking a permit. If the owner leaves its screen, a still-active waiter
// may retry. There is no application-wide job keeping reads alive after pause.
internal class ScanGate(
    private val elapsed:()->Long={System.nanoTime()/1_000_000L},
    private val lifetime:Long=30_000L
) {
    private class Entry<T>(val key:Any, val value:T, val at:Long)
    private class Flight<T>(val key:Any, val done:CompletableDeferred<T?> = CompletableDeferred())
    private val permits=Semaphore(2)
    private val lanes=mutableListOf<Lane<*>>()
    private var hits=0L
    private var reads=0L
    private var joined=0L
    private var failures=0L
    private var active=0
    private var peak=0

    @Synchronized fun <T:Any> lane(keep:(T)->Boolean={true}) =
        Lane(keep).also { lanes.add(it) }

    @Synchronized fun clear() { lanes.forEach { it.clear() } }
    @Synchronized fun expire() { lanes.forEach { it.hasEntry() } }
    @Synchronized fun failure() { failures++ }
    @Synchronized fun stats()=ScanCacheStats(hits,reads,joined,lanes.count { it.hasEntry() },failures,peak)

    inner class Lane<T:Any>(private val keep:(T)->Boolean) {
        private var entry:Entry<T>?=null
        private var running:Flight<T>?=null

        fun clear() = synchronized(this@ScanGate) {
            entry=null
            // A delayed binder read cannot repopulate a discarded generation.
            running=null
        }

        fun hasEntry():Boolean = synchronized(this@ScanGate) {
            val saved=entry ?: return@synchronized false
            if(elapsed()-saved.at !in 0L until lifetime) entry=null
            entry!=null
        }

        suspend fun get(key:Any, refresh:Boolean, cacheable:Boolean=true, load:suspend ()->T):T {
            while(true) {
                currentCoroutineContext().ensureActive()
                var owner=false
                val flight=synchronized(this@ScanGate) {
                    if(cacheable && !refresh && hasEntry()) {
                        entry?.takeIf { it.key==key }?.let { hits++;return it.value }
                    }
                    entry=null
                    running?.takeIf { it.key==key }?.also { joined++ } ?: Flight<T>(key).also {
                        owner=true
                        running=it
                    }
                }
                if(!owner) {
                    val shared=flight.done.await()
                    if(shared!=null) return shared
                    continue
                }
                try {
                    val result=permits.withPermit {
                        currentCoroutineContext().ensureActive()
                        synchronized(this@ScanGate) { reads++;active++;peak=maxOf(peak,active) }
                        try { load() } finally { synchronized(this@ScanGate) { active-- } }
                    }
                    currentCoroutineContext().ensureActive()
                    val retain=cacheable && keep(result)
                    synchronized(this@ScanGate) {
                        if(running===flight) {
                            running=null
                            if(retain) entry=Entry(key,result,elapsed())
                        }
                    }
                    flight.done.complete(result)
                    return result
                } catch(error:Throwable) {
                    synchronized(this@ScanGate) {
                        if(running===flight) running=null
                        if(error !is CancellationException) failures++
                    }
                    if(error is CancellationException) flight.done.complete(null)
                    else flight.done.completeExceptionally(error)
                    throw error
                }
            }
        }
    }
}

// Only the current foreground may reuse results. Partial or unreadable
// scopes are never retained. Storage picker URIs bypass all lanes.
internal object ScanReads {
    val gate=ScanGate()
    private fun keepApps(view:AppSpaceView)=view is AppSpaceView.Result &&
        view.skipped==0 && view.rows.size<=1500 && view.rows.sumOf { it.owner.packages.size }<=2000
    val apps=gate.lane(::keepApps)
    val labels=gate.lane(::keepApps)
    val usage=gate.lane<UsageView> { it is UsageView.Stats && it.entries.size<=1500 }
    val partition=gate.lane<PartitionResult> { it.slice!=null }
    val files=gate.lane<SpaceRead> {
        val index=it.index
        index!=null && !index.partial && index.ignored==0 && index.estimatedBytes<=2_000_000L
    }
    val media=gate.lane<MediaReport> { it.complete }
    fun clearApps() { apps.clear();labels.clear();usage.clear();partition.clear() }
    fun clearMedia() { files.clear();media.clear() }
}

internal fun invalidateScanCache()=ScanReads.gate.clear()
internal fun scanCacheStats()=ScanReads.gate.stats()

internal suspend fun cachedPartition(ctx:Context,refresh:Boolean=false):PartitionResult =
    withContext(Dispatchers.IO) {
        val app=ctx.applicationContext
        val allowed=runCatching { canQueryApps(app) }.getOrDefault(false)
        if(!allowed) {
            ScanReads.clearApps()
            return@withContext PartitionResult(System.currentTimeMillis(),null,"세부 구성을 보려면 사용 정보 접근이 필요합니다.")
        }
        val result=ScanReads.partition.get(Unit,refresh) { partition(app) }
        if(runCatching { canQueryApps(app) }.getOrDefault(false)) result
        else {
            ScanReads.clearApps()
            PartitionResult(System.currentTimeMillis(),null,"사용 정보 접근이 필요합니다.")
        }
    }

internal suspend fun cachedSpace(ctx:Context,tree:Uri?,refresh:Boolean=false):SpaceRead =
    withContext(Dispatchers.IO) {
        val app=ctx.applicationContext
        if(tree!=null) return@withContext readSpace(app,tree)
        val access=app.mediaAccess()
        val result=if(!access.any) {
            ScanReads.clearMedia()
            readSpace(app,null)
        } else ScanReads.files.get(access,refresh,cacheable=access.fullVisual && access.audio) {
            readSpace(app,null)
        }
        if(app.mediaAccess()==access) result
        else {
            ScanReads.clearMedia()
            SpaceRead(note="미디어 권한이 변경되었습니다. 권한을 확인하고 다시 분석하세요.")
        }
    }
