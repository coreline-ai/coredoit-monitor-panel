package com.coredoit.panel

import java.util.Locale
import kotlin.math.roundToInt

const val MINUTE = 60_000L
fun decimal(x: Double) = String.format(Locale.US,"%.1f",x)
fun bytesGB(n: Long) = decimal(n / 1_000_000_000.0)
fun ramGB(n: Long) = decimal(n / 1073741824.0)
fun percent(used: Long, total: Long): Int? =
    if (total <= 0L) null else (used * 100.0 / total).roundToInt().coerceIn(0,100)

fun rate(now: Long, previous: Long, elapsedMs: Long): Long? {
    if (previous < 0 || now < previous || elapsedMs !in 200..15_000) return null
    return ((now - previous) * (1000.0 / elapsedMs)).toLong()
}

fun speed(n: Long?): String = when {
    n == null || n < 0 -> "—"
    n >= 1_000_000 -> decimal(n / 1e6) + " MB/s"
    n >= 1_000 -> decimal(n / 1e3) + " KB/s"
    else -> "$n B/s"
}

fun duration(ms: Long): String {
    val min = ms / MINUTE
    val days = min / 1440
    val hours = min / 60 % 24
    return (if (days > 0) days.toString()+"일 " else "") + (if (hours > 0) hours.toString()+"시간 " else "") + (min % 60).toString() + "분"
}
