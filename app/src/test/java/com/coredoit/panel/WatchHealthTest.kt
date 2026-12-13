package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class WatchHealthTest {
    private fun point(tick:Long,on:Boolean?)=BatteryPoint(
        at=1_700_000_000_000L+tick,tick=tick,source="배터리",state="방전",
        level=65,currentMa=450,voltageMv=3800,chargeUah=null,displayOn=on
    )

    @Test fun onlyActualAcceptedPointsAndKnownScreenStatesCount() {
        val initial=WatchHealth(startTick=1000L)
        assertSame(initial,initial.accept(point(900L,true),false))
        val first=initial.accept(point(1000L,true),false)
        assertSame(first,first.accept(point(1200L,false),true))
        assertSame(first,first.accept(point(999L,false),true))
        val result=first.accept(point(16_000L,null),true).accept(point(31_000L,false),true)
        assertEquals(3,result.samples)
        assertEquals(2,result.background)
        assertEquals(1,result.screenOff)
        assertEquals(0,result.gaps)
        assertEquals(1_700_000_031_000L,result.lastAt)
    }

    @Test fun gapsUseElapsedClockAndNeverGenerateExtraSamples() {
        val first=WatchHealth().accept(point(0L,true),false)
        val boundary=first.accept(point(45_000L,false).copy(at=1L),true)
        assertEquals(0,boundary.gaps)
        val interrupted=boundary.accept(point(90_001L,true),false)
            .accept(point(220_001L,false),true)
        assertEquals(4,interrupted.samples)
        assertEquals(2,interrupted.gaps)
        assertEquals(130_000L,interrupted.longestGap)
    }

    @Test fun alertChangesRefreshStaleWarningsWithoutRepeatedAlerts() {
        val charge=setOf("charge")
        val both=charge+"heat"
        assertEquals(WatchAlertChange.POST, watchAlertChange(emptySet(),charge))
        assertEquals(WatchAlertChange.POST, watchAlertChange(charge,both))
        assertEquals(WatchAlertChange.UNCHANGED, watchAlertChange(both,both))
        assertEquals(WatchAlertChange.REFRESH, watchAlertChange(both,charge))
        assertEquals(WatchAlertChange.CLEAR, watchAlertChange(charge,emptySet()))
        assertEquals(WatchAlertChange.UNCHANGED, watchAlertChange(emptySet(),emptySet()))
        assertEquals(WatchAlertChange.POST, watchAlertChange(charge,setOf("heat")))
    }

    @Test fun diagnosticChecksTrackSelectedThresholdsWithoutEnablingSettings() {
        for (limit in listOf(50,80,100)) for (temperature in listOf(35,42,50)) {
            val rules=Rules(chargeLimit=limit,warm=temperature)
            val checks=rules.watchChecks()
            assertEquals(6,checks.size)
            assertTrue(checks.all { it.passed })
            assertTrue(checks.any { "$limit%" in it.label })
            assertTrue(checks.any { "$temperature°C" in it.label })
            assertFalse(rules.chargeView)
            assertFalse(rules.night)
        }
    }

    @Test fun invalidInputsNeverRaiseThresholdWarnings() {
        assertTrue(Rules().alertsFor(101,true,Double.POSITIVE_INFINITY).isEmpty())
        assertTrue(Rules().alertsFor(null,true,Double.NaN).isEmpty())
        assertTrue(Rules().alertsFor(-1,true,null).isEmpty())
        assertEquals(1,Rules().alertsFor(null,false,42.0).size)
    }
}
