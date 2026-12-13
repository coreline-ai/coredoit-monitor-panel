package com.coredoit.panel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.*
import android.os.BatteryManager.*
import androidx.room.*
import androidx.room.Database
import java.net.Inet4Address
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Entity
data class Record(@PrimaryKey val minute: Long, val level: Int?, val temp: Double?, val plugged: Boolean,
                  val ram: Int?, val rx: Long?, val tx: Long?)

@Dao
interface Records {
    @Insert(onConflict=OnConflictStrategy.REPLACE)
    suspend fun add(r: Record)
    @Query("DELETE FROM Record WHERE minute < :old OR minute > :now")
    suspend fun prune(old: Long, now: Long)
    @Query("SELECT * FROM Record ORDER BY minute")
    fun observe(): Flow<List<Record>>
    @Query("DELETE FROM Record")
    suspend fun clear()
}
@Database(entities=[Record::class],version=1,exportSchema=false)
abstract class LogDB : RoomDatabase() {
    abstract fun samples(): Records
}

data class Reading(
    val time: Long = System.currentTimeMillis(), val uptime: Long = 0L,
    val level: Int? = null, val temp: Double? = null, val source: String = "—",
    val plugged: Boolean = false, val voltage: Int? = null, val current: Int? = null,
    val untilFull: Long? = null, val available: Long = 0, val total: Long = 0,
    val storage: Long = 0, val free: Long = 0, val rx: Long = -1L, val tx: Long = -1L,
    val down: Long? = null, val up: Long? = null, val network: String = "—",
    val ip: String = "—", val wifi: String? = null, val link: Int? = null,
    val thermal: String = "—", val volume: Int = 0, val maxVolume: Int = 0,
    val perf: Performance = Performance(), val onBattery: Boolean = false, val rejected:Int=0
) {
    val ramPercent get() = percent(total - available,total)
    val storagePercent get() = percent(storage - free,storage)
}
data class Live(val now: Reading = Reading(), val series: List<Reading> = emptyList(), val loggingFailed: Boolean = false,
    val unplugged: UnpluggedSession = UnpluggedSession())

class Sensors(private val app: Context, val records: Records) {
    private val am = app.getSystemService(ActivityManager::class.java)
    private val cm = app.getSystemService(ConnectivityManager::class.java)
    private val wm = app.getSystemService(WifiManager::class.java)
    private val bm = app.getSystemService(BatteryManager::class.java)
    private val pm = app.getSystemService(PowerManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    val graphics = runCatching { renderer() }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: ("OpenGL ES " + am.deviceConfigurationInfo.glEsVersion)
    val soc = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != Build.UNKNOWN)
        Build.SOC_MODEL else Build.HARDWARE
    @Suppress("DEPRECATION")
    private fun read(last: Reading?, monitor: PerformanceReader): Reading {
        val t = SystemClock.elapsedRealtime()
        val battery = runCatching { app.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        fun extra(key: String) = battery?.getIntExtra(key,Int.MIN_VALUE)?.takeUnless { it == Int.MIN_VALUE }
        val level = validLevel(extra(EXTRA_LEVEL),extra(EXTRA_SCALE))
        val raw=runCatching { bm.getIntProperty(BATTERY_PROPERTY_CURRENT_NOW) }.getOrNull()
        val ma=validMilliamps(raw)
        val mv=extra(EXTRA_VOLTAGE)?.takeIf { it in 1000..30_000 }
        val temperature=extra(EXTRA_TEMPERATURE)?.takeIf { it in -400..1000 }?.div(10.0)
        val rejected=listOf(
            extra(EXTRA_LEVEL)!=null && level==null,
            extra(EXTRA_TEMPERATURE)!=null && temperature==null,
            extra(EXTRA_VOLTAGE)!=null && mv==null,
            raw!=null && raw!=Int.MIN_VALUE && raw !in -30_000_000..30_000_000
        ).count { it }
        val charging = (extra(EXTRA_PLUGGED) ?: 0) != 0
        val supply = when (extra(EXTRA_PLUGGED)) {
            BATTERY_PLUGGED_AC -> "AC"
            BATTERY_PLUGGED_USB -> "USB"
            BATTERY_PLUGGED_WIRELESS -> "무선"
            else -> "외부 전원"
        }
        val label = when {
            extra(EXTRA_STATUS)==BATTERY_STATUS_FULL -> "충전 완료"
            extra(EXTRA_STATUS)==BATTERY_STATUS_CHARGING -> "$supply 충전 중"
            charging -> "$supply 연결됨"
            battery == null -> "—"
            else -> "배터리 사용 중"
        }
        val memory = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val disk = StatFs(app.filesDir.absolutePath)
        val net = runCatching { cm.activeNetwork }.getOrNull()
        val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull()
        val kind = when {
            caps == null -> "연결 없음"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "유선"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "모바일"
            else -> "기타"
        }
        val wifiInfo = if (kind=="Wi-Fi") runCatching { wm?.connectionInfo }.getOrNull() else null
        val ip = runCatching { cm.getLinkProperties(net)?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress }.getOrNull()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val gap = t - (last?.uptime ?: t)
        val thermal = runCatching { listOf("정상","약간 따뜻함","중간","높음","매우 높음","위험","종료 단계").getOrNull(pm.currentThermalStatus) }.getOrNull()
        return Reading(
            uptime=t, level=level, source=label, plugged=charging,
            temp=temperature,voltage=mv,current=ma,rejected=rejected,
            untilFull=if (charging) runCatching { bm.computeChargeTimeRemaining() }.getOrNull()?.takeIf { it>0 } else null,
            total=memory.totalMem,available=memory.availMem,
            storage=disk.totalBytes,free=disk.availableBytes,
            rx=rx,tx=tx,down=rate(rx,last?.rx ?: -1,gap),up=rate(tx,last?.tx ?: -1,gap),
            ip=ip ?: "—",network=kind,thermal=thermal ?: "정보 없음",
            wifi=wifiInfo?.rssi?.takeIf { it in -126..-1 }?.let { "$it dBm" },
            link=wifiInfo?.linkSpeed?.takeIf { it>0 },
            volume=runCatching { audio.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0),
            maxVolume=runCatching { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0),
            perf=monitor.read(),onBattery=extra(EXTRA_PLUGGED)==0
        )
    }
    private var history = emptyList<Reading>()
    private var stored = -1L
    private var unplugged = UnpluggedSession()
    fun stream(interval: Int, save: Boolean, saver: Boolean) = flow {
        val monitor = PerformanceReader()
        var prev: Reading? = null
        var failed = false
        while (currentCoroutineContext().isActive) {
            val started=SystemClock.elapsedRealtime()
            val next=try { read(prev,monitor) }
            catch (e:CancellationException) { throw e }
            catch (_:Exception) {
                Sampling.stats=Sampling.stats.failure()
                Sampling.failures.value=Sampling.stats.readFailures
                // Don't store invented levels or zeroes, or bridge network deltas.
                prev=null
                delay(maxOf(interval,3)*1000L)
                continue
            }
            val cadence = intervalFor(interval,saver,next.level,next.plugged)
            val continuous=prev!=null
            unplugged = unplugged.next(next,cadence,prev==null)
            prev = next
            history = history.filter { next.uptime-it.uptime in 0..5*MINUTE } + next
            val minute = next.time / MINUTE
            if (save && stored != minute) {
                try {
                    records.prune(minute - 1439,minute)
                    records.add(Record(minute,next.level,next.temp,next.plugged,next.ramPercent,
                        next.rx.takeIf { it>=0 }, next.tx.takeIf { it>=0 }))
                    stored=minute
                    failed=false
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { failed=true }
            }
            val ok = runCatching { BatteryJournal.sample(app,next,save) }.isSuccess
            Sampling.stats=Sampling.stats.accept(next,SystemClock.elapsedRealtime()-started,continuous,heapUse())
            Sampling.failures.value=0
            emit(Live(next,history,(failed && save) || !ok,unplugged))
            delay(cadence * 1000L)
        }
    }.flowOn(Dispatchers.IO)
}

// Tiny offscreen context for the GPU identity; no GL workload or continuous renderer.
private fun renderer(): String? {
    val egl=android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY)
    if (egl==android.opengl.EGL14.EGL_NO_DISPLAY) return null
    if (!android.opengl.EGL14.eglInitialize(egl,null,0,null,0)) return null
    var ctx = android.opengl.EGL14.EGL_NO_CONTEXT
    var surf = android.opengl.EGL14.EGL_NO_SURFACE
    try {
        val configs=arrayOfNulls<android.opengl.EGLConfig>(1)
        val n=IntArray(1)
        val attrs=intArrayOf(android.opengl.EGL14.EGL_SURFACE_TYPE,android.opengl.EGL14.EGL_PBUFFER_BIT,
            android.opengl.EGL14.EGL_RENDERABLE_TYPE,android.opengl.EGL14.EGL_OPENGL_ES2_BIT,android.opengl.EGL14.EGL_NONE)
        if (!android.opengl.EGL14.eglChooseConfig(egl,attrs,0,configs,0,1,n,0) || n[0]==0) return null
        ctx=android.opengl.EGL14.eglCreateContext(egl,configs[0],ctx,intArrayOf(android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION,2,android.opengl.EGL14.EGL_NONE),0)
        surf=android.opengl.EGL14.eglCreatePbufferSurface(egl,configs[0],intArrayOf(android.opengl.EGL14.EGL_WIDTH,1,android.opengl.EGL14.EGL_HEIGHT,1,android.opengl.EGL14.EGL_NONE),0)
        if (!android.opengl.EGL14.eglMakeCurrent(egl,surf,surf,ctx)) return null
        return android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER)
    } finally {
        android.opengl.EGL14.eglMakeCurrent(egl,android.opengl.EGL14.EGL_NO_SURFACE,android.opengl.EGL14.EGL_NO_SURFACE,android.opengl.EGL14.EGL_NO_CONTEXT)
        if(surf!=android.opengl.EGL14.EGL_NO_SURFACE) android.opengl.EGL14.eglDestroySurface(egl,surf)
        if(ctx!=android.opengl.EGL14.EGL_NO_CONTEXT) android.opengl.EGL14.eglDestroyContext(egl,ctx)
        android.opengl.EGL14.eglTerminate(egl)
    }
}
