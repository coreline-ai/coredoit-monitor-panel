package com.coredoit.panel

/**
 * In-memory diagnostics for a manually started session. Only points accepted
 * by the journal count; UI recomposition, notification refreshes and dropped
 * samples do not. Elapsed time, not wall time, determines sampling gaps.
 */
internal data class WatchHealth(
    val startTick:Long = 0,
    val lastTick:Long? = null,
    val lastAt:Long? = null,
    val samples:Int = 0,
    val background:Int = 0,
    val screenOff:Int = 0,
    val gaps:Int = 0,
    val longestGap:Long = 0,
    val error:String? = null
) {
    fun accept(point:BatteryPoint, fromService:Boolean):WatchHealth {
        val elapsed=point.tick-(lastTick ?: startTick)
        if (elapsed<0 || (lastTick!=null && elapsed<500L)) return this
        val gap=elapsed>BATTERY_MAX_GAP
        return copy(
            lastTick=point.tick,lastAt=point.at,
            samples=samples+1,
            background=background+if (fromService) 1 else 0,
            screenOff=screenOff+if (point.displayOn==false) 1 else 0,
            gaps=gaps+if (gap) 1 else 0,
            longestGap=if (gap) maxOf(elapsed,longestGap) else longestGap
        )
    }
}

internal enum class WatchAlertChange { UNCHANGED, POST, REFRESH, CLEAR }

// Retain only thresholds currently crossed. When one warning recovers while
// another persists, update the text without sounding the alarm a second time.
internal fun watchAlertChange(previous:Set<String>,current:Set<String>)=when {
    current==previous -> WatchAlertChange.UNCHANGED
    current.isEmpty() -> WatchAlertChange.CLEAR
    previous.containsAll(current) -> WatchAlertChange.REFRESH
    else -> WatchAlertChange.POST
}

internal data class WatchCheck(val label:String,val passed:Boolean)

/** Explicit dry run: no telemetry points, callbacks, preferences or notifications. */
internal fun Rules.watchChecks():List<WatchCheck> {
    val charge=alertsFor(chargeLimit,true,null)
    val hot=alertsFor(null,false,warm.toDouble())
    val both=alertsFor(chargeLimit,true,warm.toDouble())
    return listOf(
        WatchCheck("충전 ${chargeLimit}% 도달",charge.size==1 && alertsFor(chargeLimit-1,true,null).isEmpty()),
        WatchCheck("전원 분리 시 충전 알림 제외",alertsFor(chargeLimit,false,null).isEmpty()),
        WatchCheck("온도 ${warm}°C 도달",hot.size==1 && alertsFor(null,false,warm-0.1).isEmpty()),
        WatchCheck("동시 경고 및 중복 방지",both.size==2 && both.toSet()==(hot+charge).toSet() &&
            watchAlertChange(both.toSet(),both.toSet())==WatchAlertChange.UNCHANGED),
        WatchCheck("충전 연결 시 배터리 화면",chargingDestination(false,true,Page.Dash)==Page.Power),
        WatchCheck("충전 해제 시 대시보드",chargingDestination(true,false,Page.Power)==Page.Dash)
    )
}
