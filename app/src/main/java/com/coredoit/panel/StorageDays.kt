package com.coredoit.panel

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil

// UID + install time: no package names, file paths, content, hashes or usage
// events on disk. Do not compare a shared UID or an app reinstalled under it.
internal data class Install(val uid:Int,val since:Long)
internal data class DiskPoint(
    val at:Long,val day:Long,val capacity:Long,val free:Long,
    val apps:Map<Install,Long> = emptyMap(), val complete:Boolean=false
) {
    val used get()=capacity-free
}
internal data class AppDelta(val install:Install,val delta:Long,val data:Long)
internal data class DiskPrediction(val daily:Long,val days:Long)
internal data class DiskHistory(val samples:List<DiskPoint> = emptyList(),val failed:Boolean=false) {
    // Keep the first and most recent sample today, last one alone on older
    // dates. Clock rollback must not wipe a valid newer snapshot.
    fun plus(now:DiskPoint):DiskHistory {
        if (now.capacity<=0 || now.free !in 0..now.capacity || now.at<=0 ||
            samples.lastOrNull()?.let { now.at<=it.at || now.day<it.day }==true) return this
        val old=samples.filter { now.day-it.day in 1..89 }.associateBy { it.day }.values.map {
            if (now.day-it.day>=30) it.copy(apps=emptyMap(),complete=false) else it
        }
        val first=samples.firstOrNull { it.day==now.day }
        return DiskHistory(old+listOfNotNull(first,now))
    }
    fun encode():String {
        val output=JSONArray()
        samples.forEach { p->
            val rows=JSONArray()
            p.apps.forEach { (k,v)-> rows.put(JSONArray(listOf(k.uid,k.since,v))) }
            output.put(JSONArray(listOf(p.at,p.day,p.capacity,p.free,p.complete,rows)))
        }
        return output.toString()
    }
    companion object {
        fun decode(text:String):DiskHistory {
            val input=JSONArray(text)
            require(input.length()<=91)
            val points=List(input.length()) { n->
                val row=input.getJSONArray(n)
                val data=row.getJSONArray(5)
                require(data.length()<=512)
                val apps=buildMap {
                    repeat(data.length()) { i->
                        val a=data.getJSONArray(i)
                        val id=Install(a.getInt(0),a.getLong(1))
                        val size=a.getLong(2)
                        require(id.uid>=0 && id.since>0 && size>=0)
                        put(id,size)
                    }
                }
                DiskPoint(row.getLong(0),row.getLong(1),row.getLong(2),row.getLong(3),apps,row.getBoolean(4))
                    .also { require(it.at>0 && it.capacity>0 && it.free in 0..it.capacity) }
            }
            require(points.zipWithNext().all { (a,b)->a.at<b.at && a.day<=b.day })
            return DiskHistory(points)
        }
    }
}

internal fun appGrowth(start:DiskPoint,end:DiskPoint):List<AppDelta> {
    if(start.at>=end.at || start.capacity!=end.capacity) return emptyList()
    return end.apps.mapNotNull { (key,size)->
        val old=start.apps[key] ?: return@mapNotNull null
        if(size>old) AppDelta(key,size-old,size) else null
    }.sortedByDescending { it.delta }
}

// Median pairwise slope on actual elapsed time, one point per local day.
// Never extrapolate a single big download, a capacity change or a flat series.
internal fun predictDisk(points:List<DiskPoint>):DiskPrediction? {
    val daily=points.sortedBy { it.at }.associateBy { it.day }.values.toList()
    if(daily.size<4) return null
    val last=daily.last()
    if(last.at-daily.first().at<3*APP_SPACE_DAY || daily.any { it.capacity!=last.capacity } ||
        last.free>=daily.first().free) return null
    val slopes=buildList {
        for(i in daily.indices) for(j in i+1 until daily.size) {
            val elapsed=daily[j].at-daily[i].at
            if(elapsed>=APP_SPACE_DAY/2) add((daily[i].free-daily[j].free).toDouble()*APP_SPACE_DAY/elapsed)
        }
    }.sorted()
    if(slopes.isEmpty() || slopes.count { it>0 }*3<slopes.size*2) return null
    val rate=((slopes[(slopes.size-1)/2]+slopes[slopes.size/2])/2).toLong()
    if(rate<1_000_000L) return null
    return DiskPrediction(rate,ceil(last.free.toDouble()/rate).toLong())
}

internal object StorageDays {
    private val lock=Mutex()
    private val stream=MutableStateFlow(DiskHistory())
    val report=stream.asStateFlow()
    private fun prefs(c:Context)=c.getSharedPreferences("disk-trends",Context.MODE_PRIVATE)
    private fun load(c:Context):DiskHistory {
        val raw=prefs(c).getString("daily-v1",null) ?: return DiskHistory()
        return DiskHistory.decode(raw)
    }
    // Need the commit result; do not replace corrupt checkpoints on failure.
    @android.annotation.SuppressLint("UseKtx")
    suspend fun capture(ctx:Context,rows:List<AppSpaceRow>?,complete:Boolean) = lock.withLock {
        try {
            val book=load(ctx)
            if (!ctx.preferences().first().history) {
                stream.value=book
                return@withLock
            }
            val fs=StatFs(ctx.filesDir.absolutePath)
            val at=System.currentTimeMillis()
            val day=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            val allowed=rows!=null && runCatching { canQueryApps(ctx) }.getOrDefault(false)
            val eligible=if(allowed) rows.orEmpty().filter { it.reviewable && it.owner.packages.first().installedAt>0 }
                .sortedByDescending { it.bytes.userData } else emptyList()
            val sizes=eligible.take(512).associate {
                Install(it.owner.uid,it.owner.packages.first().installedAt) to it.bytes.userData
            }
            val point=DiskPoint(at,day,fs.totalBytes,fs.availableBytes,sizes,allowed && complete && eligible.size<=512)
            val next=book.plus(point)
            currentCoroutineContext().ensureActive()
            if(next===book) stream.value=book.copy(failed=true)
            else if(book.samples.size>=2 && book.samples.last()==point.copy(at=book.samples.last().at) &&
                at-book.samples.last().at<MINUTE) stream.value=book
            else if(prefs(ctx).edit().putString("daily-v1",next.encode()).commit()) stream.value=next
            else stream.value=book.copy(failed=true)
        } catch(e:CancellationException) { throw e }
          catch(_:Exception) { stream.value=stream.value.copy(failed=true) }
    }

    // Only used by the existing, explicitly confirmed measurement-history reset.
    @android.annotation.SuppressLint("UseKtx")
    suspend fun clear(ctx:Context)=lock.withLock {
        if(prefs(ctx).edit().remove("daily-v1").commit()) stream.value=DiskHistory()
        else stream.value=stream.value.copy(failed=true)
    }
}

internal suspend fun captureStorageDay(context:Context,rows:List<AppSpaceRow>?,complete:Boolean) =
    withContext(Dispatchers.IO) { StorageDays.capture(context,rows,complete) }
