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
