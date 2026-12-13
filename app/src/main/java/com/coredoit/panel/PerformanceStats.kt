package com.coredoit.panel

import kotlin.math.roundToInt

/** Arithmetic mean of available observations, never substituting 0 for gaps. */
internal data class PerfStats(val min: Int, val max: Int, val average: Int, val count: Int)

internal fun performanceStats(values: List<Int?>): PerfStats? {
    val samples = values.filterNotNull()
    if (samples.isEmpty()) return null
    return PerfStats(samples.min(), samples.max(), samples.average().roundToInt(), samples.size)
}

internal fun observations(series: List<Reading>, now: Long, span: Long): List<Reading> =
    series.filter { it.uptime <= now && it.uptime >= now-span }

// Report only contiguous valid, unplugged samples in the in-memory window.
// A USB reconnection or a long collection gap splits the run.
internal fun longestBatteryRunMs(samples:List<Pair<Long,Boolean>>, intervalSec:Int):Long {
    var start:Long? = null
    var previous = 0L
    var longest = 0L
    val maxGap = intervalSec.coerceIn(1,10) * 2500L
    for ((time, unplugged) in samples) {
        if (!unplugged) {
            start = null
            continue
        }
        if (start == null || time - previous !in 1..maxGap) start = time
        longest = maxOf(longest, time - start)
        previous = time
    }
    return longest
}
