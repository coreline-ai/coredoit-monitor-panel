package com.coredoit.panel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DeviceProfileTest {
    private fun reading(perf: Performance = Performance()) = Reading(uptime = 1000, perf = perf)

    @Test fun uninitializedAndBaselineAreNotReportedAsRestricted() {
        assertEquals(ProbeState.Waiting, Reading().probe(true))
        assertEquals(ProbeState.Waiting, Reading().probe(false))
        val first = reading(Performance(listOf(Core(1100, null, false)), idleSupported = true,
            gpuMHz = 300, cpuBaseline = true))
        assertEquals(ProbeState.Waiting, first.probe(true))
        assertEquals(ProbeState.Clock, first.probe(false))
    }

    @Test fun idleFilesWithoutValidDeltasCannotClaimLoad() {
        val frozen = reading(Performance(listOf(Core(1400, null, false)), idleSupported = true))
        assertEquals(ProbeState.Clock, frozen.probe(true))
        assertEquals("최고 클럭만 1400 MHz", frozen.signalSummary(true))
        assertEquals(ProbeState.Limited, reading(Performance(idleSupported = true)).probe(true))
    }

    @Test fun noReadableMetricsMeansLimitedRatherThanZero() {
        for (cpu in listOf(true, false)) {
            assertEquals(ProbeState.Limited, reading().probe(cpu))
            assertFalse(reading().signalSummary(cpu).contains("0"))
        }
    }

    @Test fun realZeroLoadAndPartialCoreCoverageArePreserved() {
        val d = reading(Performance(listOf(Core(700, 0, true), Core(800, null, false)),
            gpuMHz = 300, gpuLoad = 0))
        assertEquals(ProbeState.Load, d.probe(true))
        assertEquals(ProbeState.Load, d.probe(false))
        assertEquals("약 0% · 1/2코어", d.signalSummary(true))
        assertEquals("사용률 0%", d.signalSummary(false))
    }

    @Test fun missingLoadWithPriorMeasurementIsAGapNotAClockSeries() {
        val d = reading(Performance(listOf(Core(1000, null, false)), gpuMHz = 400,
            cpuLoadSupported = true, gpuLoadSupported = true))
        assertEquals(ProbeState.Gap, d.probe(true))
        assertEquals(ProbeState.Gap, d.probe(false))
        assertEquals("사용률 누락 · 400 MHz", d.signalSummary(false))
    }

    @Test fun clockOnlyNeverShowsGpuPercent() {
        val d = reading(Performance(gpuMHz = 320))
        assertEquals(ProbeState.Clock, d.probe(false))
        assertEquals("클럭만 320 MHz", d.signalSummary(false))
    }

    @Test fun temperatureShowsOnlyObservedSensors() {
        val d = reading()
        assertEquals("센서 확인 중", d.thermalSummary(null))
        assertEquals("온도 센서 접근 제한", d.thermalSummary(emptyList()))
        assertEquals("기타 온도 센서 1개", d.thermalSummary(listOf("board" to 39.0)))
        val zones = listOf("cpu0" to 42.5, "cpu1" to 41.0, "board" to 44.0)
        assertEquals("배터리 36.2°C · CPU 42.5°C", d.copy(temp = 36.2).thermalSummary(zones))
    }
}
