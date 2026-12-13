package com.coredoit.panel

import java.io.File
import kotlin.math.abs

// Linux thermal_zone*/temp is defined as millidegrees Celsius. Some vendors
// expose other units or battery/current limit counters here. Do not guess.
internal fun thermalDegrees(value: String?): Double? {
    val milli = value?.trim()?.toIntOrNull() ?: return null
    if (milli !in -30_000..150_000 || abs(milli) < 1_000) return null
    return milli / 1000.0
}

private val nonTemperature=listOf("bcl","current","voltage","ibat","vbat","threshold","step-chg","soc-percent","-lvl")
internal fun chipTemp(zones:List<Pair<String,Double>>, cpu:Boolean):Double? {
    val prefix=if(cpu)"cpu" else "gpu"
    return zones.filter { it.first.startsWith(prefix,ignoreCase=true) }.maxOfOrNull { it.second }
}

private val zoneName = Regex("thermal_zone([0-9]+)")

internal class ThermalReader(root: File = File("/sys/class/thermal")) {
    private data class Probe(val label: String, val file: File)

    private fun read(file: File): String? = runCatching {
        file.bufferedReader(bufferSize=96).use { it.readLine()?.trim() }
    }.getOrNull()

    // Probe once on entering the page, on IO. Avoid repeatedly reading
    // inaccessible entries, unknown counters and synthetic threshold zones.
    private val probes = root.listFiles().orEmpty()
        .mapNotNull { dir -> zoneName.matchEntire(dir.name)?.groupValues?.get(1)?.toIntOrNull()?.let { it to dir } }
        .sortedBy { it.first }
        .mapNotNull { (number,dir) ->
            val type = read(File(dir,"type"))?.takeIf { it.length in 1..60 } ?: return@mapNotNull null
            val key = type.lowercase()
            // Qualcomm exports voltage and current levels under thermal_zone
            // as well (e.g. pmi632-vbat-lvl0 is 3786 mV, not 3.8 °C).
            if (nonTemperature.any { key.contains(it) } || key=="socd" ||
                key.endsWith("-step") || key.endsWith("-lowc") || key.endsWith("-lowf"))
                return@mapNotNull null
            val file = File(dir,"temp")
            if (read(file)?.toIntOrNull() == null) null else Probe("$type · #$number",file)
        }

    fun sample(): List<Pair<String, Double>> =
        probes.mapNotNull { probe -> thermalDegrees(read(probe.file))?.let { probe.label to it } }
}
