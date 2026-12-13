package com.coredoit.panel

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

private const val HOUR_MS = 60 * MINUTE
private const val BLOCK_MS = 5 * MINUTE
internal const val DOCK_HOT_C = 42

/** Only intervals with two usable voltage and current readings contribute to power. */
internal data class BatteryEnergy(val ms: Long = 0, val wh: Double = 0.0) {
    val watts get() = if (ms > 0L) wh * HOUR_MS / ms else null
    operator fun plus(other: BatteryEnergy) = BatteryEnergy(ms+other.ms, wh+other.wh)
}

/** Cumulative opt-in observation, not time since a charger was physically attached.
 * Never bridge a sampling gap, an opt-in change, clock jumps or power transitions.
 * Crossing the threshold is not counted as a whole interval above the threshold. */
internal data class DockExposure(
    val first: Long = 0L, val powered: Long = 0L, val full: Long = 0L,
    val observed: Long = 0L, val hot: Long = 0L
) {
    fun add(a: BatteryPoint?, b: BatteryPoint): DockExposure {
        if (a==null || b.dockRevision==null || b.dockRevision!=a.dockRevision ||
            b.source=="배터리" || b.source!=a.source || !sameBatteryClock(a,b)) return this
        val dt=b.tick-a.tick
        val known=a.tempC!=null && b.tempC!=null
        val above=known && a.tempC>=DOCK_HOT_C && b.tempC>=DOCK_HOT_C
        return copy(first=if (powered==0L) a.at else first, powered=powered+dt,
            full=full+if (a.state=="완충" && b.state=="완충") dt else 0L,
            observed=observed+if (known) dt else 0L, hot=hot+if (above) dt else 0L)
    }
}

internal fun sameBatteryClock(a: BatteryPoint,b: BatteryPoint): Boolean {
    val dt=b.tick-a.tick
    return dt in 500L..BATTERY_MAX_GAP && b.at>=a.at && kotlin.math.abs(b.at-a.at-dt)<=5000L
}

// Bounded in-memory buckets keep the time chart independent of the sample
// interval. A power/state change or a missing interval starts a fresh chart.
internal data class BatteryBlock(
    val start:Long, val end:Long, val ms:Long, val delta:Int, val energy:BatteryEnergy
)

internal fun List<BatteryBlock>.addPowerSample(a:BatteryPoint,b:BatteryPoint,
                                                slice:BatteryEnergy):List<BatteryBlock> {
    val dt=b.tick-a.tick
    val delta=b.level-a.level
    val last=lastOrNull()
    return if (last==null || last.ms>=BLOCK_MS)
        takeLast(11)+BatteryBlock(a.at,b.at,dt,delta,slice)
    else dropLast(1)+last.copy(end=b.at,ms=last.ms+dt,delta=last.delta+delta,energy=last.energy+slice)
}

internal data class BatteryWindow(val ms:Long,val delta:Int,val start:Long) {
    val drain get()=batteryRate(ms,-delta)
}

internal fun BatteryBook.recent():BatteryWindow? {
    val run=active ?: return null
    if (blocks.isEmpty()) return BatteryWindow(run.ms,run.delta,run.start)
    val part=blocks.takeLast(6)
    return BatteryWindow(part.sumOf { it.ms },part.sumOf { it.delta },part.first().start)
}

internal data class BatteryForecast(
    val remainingMs:Long, val basisMs:Long, val rate:Double,
    val activeIncluded:Boolean, val previousCount:Int
)

/** Rate is based on the current, contiguous discharge window. Stabilize it
 * with up to five recent, distinct completed discharges. History alone needs
 * two sessions; estimates never cross from plugged to battery operation. */
internal fun BatteryBook.forecast(now:Long):BatteryForecast? {
    val current=active ?: return null
    if (current.state!="방전" || current.level !in 1..100 || now-current.end !in 0..BATTERY_MAX_GAP) return null
    val window=recent() ?: return null
    val live=window.drain?.takeIf { window.ms>=10*MINUTE && window.delta<=-3 }
    val history=runs.asSequence().filter { it.state=="방전" && it.ms>=10*MINUTE &&
        it.delta<=-3 && now-it.end in 0..BATTERY_DAY && it.end<=current.start }
        .distinctBy { it.end }.take(5).toList()
    val rates=history.mapNotNull { it.rate }.sorted()
    val historical=if (rates.size<2) null else (rates[(rates.size-1)/2]+rates[rates.size/2])/2
    val blended=when {
        live!=null && historical!=null -> (2*live+historical)/3
        live!=null -> live
        historical!=null -> historical
        else -> return null
    }
    val time=(if (live!=null) window.ms else 0L)+(if (historical!=null) history.sumOf { it.ms } else 0L)
    return BatteryForecast((current.level*HOUR_MS/blended).roundToLong(),time,blended,live!=null,
        if(historical==null) 0 else rates.size)
}

internal enum class BatteryFlag { HEAT, RAPID_DRAIN, STALLED_CHARGE }

/** These are review cues, not a hardware diagnosis or an OS control. */
internal fun BatteryBook.signals(now:Long,tempC:Double?,warm:Int): Set<BatteryFlag> = buildSet {
    if (tempC!=null && tempC.isFinite() && tempC>=warm) add(BatteryFlag.HEAT)
    val run=active ?: return@buildSet
    val span=recent() ?: return@buildSet
    if (now-run.end !in 0..BATTERY_MAX_GAP) return@buildSet
    if (run.state=="방전" && span.ms>=10*MINUTE && span.delta<=-5 && (span.drain ?: 0.0)>=30.0)
        add(BatteryFlag.RAPID_DRAIN)
    if ((run.state=="충전" || run.state=="연결") && run.level<80 && span.ms>=15*MINUTE && span.delta<=0)
        add(BatteryFlag.STALLED_CHARGE)
}

internal data class BatteryEvidence(val values:Int,val spread:Double?,val label:String)
internal fun batteryEvidence(fits:List<BatteryFit>):BatteryEvidence {
    val values=fits.take(3).map { it.mah }.sorted()
    if(values.size<3 || values[1]<=0) return BatteryEvidence(values.size,null,"표본 부족")
    val spread=(values.last()-values.first())*100.0/values[1]
    val label=when {
        batteryConsensus(fits)==null -> "편차 큼"
        spread<=5 -> "일관성 높음"
        else -> "일관성 보통"
    }
    return BatteryEvidence(values.size,spread,label)
}

// Preserve the existing 30-day fit archive. In addition, remember at most one
// *measured* value per local day for the 90-day chart. No gap interpolation.
internal fun batteryDays(fits:List<BatteryFit>,now:Long,days:Int,
                          zone:ZoneId=ZoneId.systemDefault()):List<BatteryFit> {
    require(days in 1..90)
    fun day(at:Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
    val today=day(now)
    return fits.asSequence().filter { it.at<=now && it.mah in 300..50_000 }
        .sortedByDescending { it.at }
        .distinctBy { day(it.at) }.takeWhile { today-day(it.at)<days }.take(days).toList()
}

/** Compare separate 3-day medians, never an individual first and last value. */
internal fun capacityChange(daily:List<BatteryFit>):Int? {
    if(daily.size<6) return null
    val late=batteryConsensus(daily) ?: return null
    val early=batteryConsensus(daily.takeLast(3)) ?: return null
    return late-early
}
