package com.coredoit.panel

import android.os.SystemClock
import java.io.File
import kotlin.math.roundToInt

data class Core(val mhz: Int?, val active: Int?, val parked: Boolean)
data class Performance(
    val cores: List<Core> = emptyList(),
    val idleSupported: Boolean = false,
    val gpuMHz: Int? = null,
    val gpuLoad: Int? = null,
    val gpuLoadSupported: Boolean = false,
    val cpuBaseline: Boolean = false,
    val cpuLoadSupported: Boolean = cores.any { it.active != null }
) {
    // Exclude missing measurements; never turn an unreadable counter into 0 or 100%.
    val measured = cores.mapNotNull { it.active }
    val cpuLoad = measured.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val cpuMHz = cores.mapNotNull { it.mhz }.maxOrNull()
}

internal data class Idle(val us: Long, val states: List<Long>, val parked: Boolean)

internal fun activePercent(prev: Idle?, next: Idle?): Int? {
    if (prev == null || next == null || prev.states.isEmpty() ||
        prev.states.size != next.states.size) return null
    val elapsed = next.us - prev.us
    if (elapsed !in 200_000L..15_000_000L) return null
    var idle = 0L
    for (i in prev.states.indices) {
        val before = prev.states[i]
        val after = next.states[i]
        if (before < 0 || after < before || after - before > elapsed * 11 / 10) return null
        idle += after - before
    }
    // A long idle residency is posted on exit. A frozen counter by itself is
    // ambiguous, not proof of 100% load. Qualcomm can park cores via core_ctl.
    if (idle == 0L) return if (prev.parked && next.parked) 0 else null
    if (idle > elapsed * 11 / 10) return null
    return percent((elapsed - idle).coerceAtLeast(0), elapsed)
}

internal fun gpuPercent(raw: String?): Int? =
    raw?.trim()?.removeSuffix("%")?.trim()?.toIntOrNull()?.takeIf { it in 0..100 }

private val whitespace = Regex("\\s+")
internal fun gpuBusy(raw: String?): Int? {
    // KGSL gpubusy reports a pair (busy time, total time) for a driver window.
    val fields = raw?.trim()?.split(whitespace) ?: return null
    if (fields.size != 2) return null
    val busy = fields[0].toLongOrNull() ?: return null
    val total = fields[1].toLongOrNull() ?: return null
    return if (busy in 0..total) percent(busy, total) else null
}

internal fun toMHz(raw: String?, divisor: Int): Int? =
    raw?.trim()?.toLongOrNull()?.takeIf { it >= 0 && divisor > 0 }?.let {
        (it / divisor).takeIf { n -> n in 0..20_000L }?.toInt()
    }

private fun File.line(): String? = runCatching {
    bufferedReader(bufferSize = 128).use { it.readLine()?.trim() }
}.getOrNull()

private fun File.readable(): File? = takeIf { !it.line().isNullOrBlank() }
private val idleDir = Regex("state[0-9]+")

private class CoreReader(dir: File) {
    private val freq = File(dir, "cpufreq/scaling_cur_freq").readable()
    private val isolated = File(dir, "isolate").readable()
    private val online = File(dir, "online").readable()
    private val states = runCatching { File(dir, "cpuidle").list() }.getOrNull().orEmpty()
        .filter { it.matches(idleDir) }.sorted().map { File(dir,"cpuidle/$it/time") }
    // Do not sum a subset: an unreadable deep state would look like busy time.
    val supported = states.isNotEmpty() && states.all { it.line()?.toLongOrNull() != null }
    private var last: Idle? = null

    private fun snapshot(parked: Boolean): Idle? {
        if (!supported) return null
        val start = SystemClock.elapsedRealtimeNanos()
        val times = states.map { it.line()?.toLongOrNull() ?: return null }
        return Idle((start + SystemClock.elapsedRealtimeNanos()) / 2000, times, parked)
    }

    fun sample(): Core {
        val offline = online?.line() == "0"
        val parked = offline || isolated?.line() == "1"
        val now = if (offline) null else snapshot(parked)
        val active = activePercent(last, now)
        last = now
        return Core(if (offline) null else toMHz(freq?.line(), 1000), active, parked)
    }
}

// Constructed once per foreground collection on Dispatchers.IO. A resume or
// interval change starts a new baseline, not a delta across sleep/background.
internal class PerformanceReader(
    cpu: File = File("/sys/devices/system/cpu"),
    gpu: File = File("/sys/class/kgsl/kgsl-3d0"),
    count: Int = Runtime.getRuntime().availableProcessors()
) {
    private val cores = List(count.coerceIn(1,128)) { CoreReader(File(cpu,"cpu$it")) }
    private val gpuFreq = File(gpu, "gpuclk").readable() ?: File(gpu, "devfreq/cur_freq").readable()
    private val load = File(gpu, "gpu_busy_percentage").readable()
    // A published percentage node can be unreadable or malformed on some boots.
    private val busy = File(gpu, "gpubusy").readable()
    private var hasLoadSample = false
    private var hasCpuLoadSample = false
    private var first = true

    fun read(): Performance {
        val utilization = gpuPercent(load?.line()) ?: gpuBusy(busy?.line())
        if (utilization != null) hasLoadSample = true
        val sampled = cores.map { it.sample() }
        if (sampled.any { it.active != null }) hasCpuLoadSample = true
        val baseline = first && cores.any { it.supported }
        first = false
        return Performance(
            sampled,
            cores.any { it.supported },
            toMHz(gpuFreq?.line(), 1_000_000),
            utilization, hasLoadSample, cpuBaseline = baseline, cpuLoadSupported = hasCpuLoadSample
        )
    }
}
