package com.coredoit.panel

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal const val BATTERY_DAY = 24 * 60 * MINUTE
internal const val BATTERY_MAX_GAP = 45_000L

internal data class BatteryPoint(
    val at: Long, val tick: Long, val source: String, val state: String,
    val level: Int, val currentMa: Int?, val voltageMv: Int?,
    val chargeUah: Long?, val displayOn: Boolean?,
    val tempC:Double?=null, val dockRevision:Long?=null
) {
    val watts: Double? get() = if (currentMa == null || voltageMv == null) null
        else abs(currentMa.toDouble()) * voltageMv / 1_000_000
    fun energyTo(next:BatteryPoint):BatteryEnergy {
        val first=watts ?: return BatteryEnergy()
        val second=next.watts ?: return BatteryEnergy()
        val dt=next.tick-tick
        return BatteryEnergy(dt,(first+second)*0.5*dt/3_600_000.0)
    }
}

internal data class BatteryDrain(val ms: Long = 0L, val drop: Int = 0) {
    operator fun plus(other: BatteryDrain) = BatteryDrain(ms + other.ms, drop + other.drop)
    val rate get() = batteryRate(ms, drop)
}

// With whole-percent gauges a short sample is too noisy for a time remaining estimate.
internal fun batteryRate(ms: Long, delta: Int): Double? =
    if (ms >= 5*MINUTE && delta >= 2) delta * 3_600_000.0 / ms else null

internal data class BatteryFit(val at: Long, val mah: Int)
internal data class BatteryRun(
    val start: Long, val end: Long, val source: String, val state: String,
    val initial: Int, val level: Int, val ms: Long = 0L,
    val maHours: Double = 0.0, val validMs: Long = 0,
    val wh: Double = 0.0, val powerMs: Long = 0L,
    val firstUah: Long?, val lastUah: Long?, val invalidStep: Boolean = false,
    val on: BatteryDrain = BatteryDrain(), val off: BatteryDrain = BatteryDrain(),
    val counterSteps: Int = 0, val onEnergy:BatteryEnergy=BatteryEnergy(),
    val offEnergy:BatteryEnergy=BatteryEnergy()
) {
    companion object {
        fun start(p: BatteryPoint) = BatteryRun(p.at,p.at,p.source,p.state,p.level,p.level,
            firstUah=p.chargeUah,lastUah=p.chargeUah)
    }
    val delta get() = level - initial
    val rate get() = when(state) {
        "방전" -> batteryRate(ms,-delta)
        "충전" -> batteryRate(ms,delta)
        else -> null
    }
    val watts get() = if (powerMs == 0L) null else wh * 3_600_000 / powerMs
    val remaining get() = rate?.let { perHour ->
        val points = when(state) {
            "충전" -> 100 - level
            "방전" -> level
            else -> 0
        }
        if (points <= 0) null else (points * 3_600_000.0 / perHour).roundToLong()
    }

    // Net current is integrated with its original sign: some manufacturers
    // reverse the Android convention, and net discharge while plugged in is possible.
    fun extend(a: BatteryPoint, b: BatteryPoint, energy:BatteryEnergy=a.energyTo(b)): BatteryRun {
        val dt = b.tick - a.tick
        val hours = dt / 3_600_000.0
        val ma = if (a.currentMa != null && b.currentMa != null)
            (a.currentMa.toDouble()+b.currentMa)/2 else null
        val drain = BatteryDrain(dt,a.level-b.level)
        val screenKnown = state=="방전" && a.displayOn==b.displayOn
        val counterChange = if (a.chargeUah!=null && b.chargeUah!=null) b.chargeUah-a.chargeUah else 0L
        return copy(end=b.at,level=b.level,ms=ms+dt,
            maHours=maHours+(ma ?: 0.0)*hours, validMs=validMs+if(ma==null)0L else dt,
            wh=wh+energy.wh, powerMs=powerMs+energy.ms,
            lastUah=b.chargeUah,invalidStep=invalidStep || b.level-a.level !in 0..2 || counterChange<0,
            counterSteps=counterSteps+if(counterChange>0L)1 else 0,
            on=if(screenKnown && b.displayOn==true) on+drain else on,
            off=if(screenKnown && b.displayOn==false) off+drain else off,
            onEnergy=if(screenKnown && b.displayOn==true) onEnergy+energy else onEnergy,
            offEnergy=if(screenKnown && b.displayOn==false) offEnergy+energy else offEnergy)
    }

    // Prefer no estimate to dividing a stale firmware counter by a small
    // change in state of charge. Require two agreeing measurement paths.
    fun fit(): BatteryFit? {
        if (state!="충전" || invalidStep || delta<25 || ms<15*MINUTE ||
            validMs<ms*.95 || firstUah==null || lastUah==null || counterSteps<3) return null
        val byCounter=(lastUah-firstUah)/1000.0 * 100 / delta
        val byCurrent=abs(maHours) * 100 / delta
        if (byCounter !in 300.0..50_000.0 || abs(byCurrent-byCounter)>byCounter*.12) return null
        return BatteryFit(end,((byCounter+byCurrent)/2).roundToInt())
    }
}

// Estimates are intentionally not clamped to 100%. A ratio outside the plausible
// range is withheld instead of presenting a convincing but misleading figure.
internal fun batteryConsensus(fits: List<BatteryFit>): Int? {
    val recent=fits.take(3).map { it.mah }.sorted()
    if (recent.size!=3 || recent.last()-recent.first() > recent[1]*.10) return null
    return recent[1]
}
internal fun batteryHealth(capacity: Int?, reference: Int?): Int? {
    if (capacity==null || reference==null || capacity>reference || reference<=0) return null
    return (100.0*capacity/reference).roundToInt().takeIf { it in 1..100 }
}

internal data class BatteryBook(
    val previous: BatteryPoint? = null,
    val active: BatteryRun? = null,
    val runs: List<BatteryRun> = emptyList(),
    val fits: List<BatteryFit> = emptyList(),
    val daily:List<BatteryFit> = emptyList(),
    val dock:DockExposure=DockExposure(),
    val blocks:List<BatteryBlock> = emptyList()
) {
    fun archive(now: Long): BatteryBook {
        val finished=active?.takeIf { it.ms>=1_000 }
        val records=listOfNotNull(finished)+runs
        val accepted=listOfNotNull(finished?.fit())+fits
        return BatteryBook(runs=records.filter { now-it.end in 0..BATTERY_DAY }.take(128),
            fits=accepted.filter { now-it.at in 0..30*BATTERY_DAY }.distinctBy { it.at }.take(90),
            daily=batteryDays(accepted+daily,now,90),dock=dock)
    }
    fun withPoint(next: BatteryPoint): BatteryBook {
        val prev=previous
        val dt=next.tick-(prev?.tick ?: next.tick)
        if (prev!=null && dt in -500L..499L) return this // optional service and activity can overlap
        val exposure=dock.add(prev,next)
        if (active==null || prev==null || !sameBatteryClock(prev,next) ||
            prev.state!=next.state || prev.source!=next.source ||
            active.ms>=BATTERY_DAY) {
            return archive(next.at).copy(previous=next,active=BatteryRun.start(next),dock=exposure)
        }
        val slice=prev.energyTo(next)
        return copy(previous=next,active=active.extend(prev,next,slice),
            dock=exposure,blocks=blocks.addPowerSample(prev,next,slice),
            runs=runs.dropLastWhile { next.at-it.end>BATTERY_DAY },
            fits=fits.dropLastWhile { next.at-it.at>30*BATTERY_DAY })
    }
}
