package com.coredoit.panel

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PerformanceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val first = Idle(1_000_000, listOf(100_000L, 300_000L), false)

    @Test fun includesEveryIdleStateAndUsesRealElapsedTime() {
        val second = Idle(3_000_000,listOf(500_000L,1_400_000L),false)
        assertEquals(25,activePercent(first,second))
        assertEquals(50,activePercent(first,second.copy(us=4_000_000)))
    }
    @Test fun firstMissingResetOrSlowSamplesAreGaps() {
        assertNull(activePercent(null, first))
        assertNull(activePercent(first, null))
        assertNull(activePercent(first,first))
        assertNull(activePercent(first,Idle(2_000_000,listOf(500_000,10),false)))
        assertNull(activePercent(first,Idle(2_000_000,listOf(500_000),false)))
        assertNull(activePercent(first,Idle(25_000_000,listOf(500_000,600_000),false)))
    }
    @Test fun sleepingCoreIsNotOneHundredPercentBusy() {
        val frozen = first.copy(us=3_000_000)
        assertNull(activePercent(first,frozen))
        assertEquals(0,activePercent(first.copy(parked=true),frozen.copy(parked=true)))
        assertNull(activePercent(first,frozen.copy(states=listOf(100_000,9_000_000))))
        assertEquals(0,activePercent(first,frozen.copy(states=listOf(105_000,2_300_000))))
    }
    @Test fun averageSkipsUnknownCounters() {
        val perf=Performance(listOf(Core(1220,10,false),Core(1220,null,false),Core(1800,0,true)))
        assertEquals(5,perf.cpuLoad)
        assertEquals(1800,perf.cpuMHz)
        assertNull(Performance().cpuLoad)
    }
    @Test fun clockNeverBecomesLoad() {
        assertEquals(320,toMHz("320000000",1_000_000))
        assertEquals(614,toMHz("614400",1000))
        assertNull(toMHz("-1",1000))
        assertNull(toMHz("N/A",1000))
        assertNull(gpuPercent("320000000"))
        assertEquals(56,gpuPercent(" 56 % "))
        assertNull(gpuPercent("101%"))
    }
    @Test fun driverBusyWindowRequiresValidTotal() {
        assertEquals(25,gpuBusy(" 250  1000\n"))
        assertNull(gpuBusy("0 0"))
        assertNull(gpuBusy("101 100"))
        assertNull(gpuBusy("1"))
        assertNull(gpuBusy(null))
    }
    @Test fun deviceWithClockOnlyContinuesToSampleLocally() {
        val cpu=tmp.newFolder("cpu")
        val gpu=tmp.newFolder("kgsl")
        val freq=File(gpu,"gpuclk")
        freq.writeText("320000000\n")
        val reader=PerformanceReader(cpu,gpu,2)
        val a=reader.read()
        assertFalse(a.gpuLoadSupported)
        assertNull(a.gpuLoad)
        assertNull(a.cpuLoad)
        assertEquals(320,a.gpuMHz)
        freq.writeText("450000000\n")
        assertEquals(450,reader.read().gpuMHz)
        freq.writeText("unknown")
        assertNull(reader.read().gpuMHz)
    }
    @Test fun missingStatesAndCountersAreNotFabricated() {
        val cpu = tmp.newFolder("cpu")
        File(cpu,"cpu0/cpuidle/state0").mkdirs()
        File(cpu,"cpu0/cpuidle/state1").mkdirs()
        File(cpu,"cpu0/cpuidle/state0/time").writeText("100")
        val a=PerformanceReader(cpu,tmp.newFolder("gpu"),1).read()
        assertFalse(a.idleSupported)
        assertNull(a.cpuLoad)
        assertNull(a.gpuLoad)
        assertNull(a.gpuMHz)
    }
    @Test fun newTilesFitAndLegacyCustomizationSurvives() {
        val legacy = Layout(listOf(Board(tiles=listOf(Slot(Tile.Battery),Slot(Tile.Memory),
            Slot(Tile.Disk),Slot(Tile.Traffic,7),Slot(Tile.Device),Slot(Tile.Shortcuts)))),theme=3)
        val upgraded=upgradeHome(legacy,true)
        assertEquals(3,upgraded.theme)
        assertEquals(listOf(Tile.Cpu,Tile.Gpu,Tile.Traffic),grid(upgraded.boards.first().tiles,1190)[1].map { it.type })
        assertEquals(legacy,upgradeHome(legacy,false))
        val custom=legacy.copy(boards=listOf(legacy.boards.first().copy(title="내 홈")))
        assertEquals(custom,upgradeHome(custom,true))
        assertEquals(upgraded,Layout.parse(upgraded.export()))
    }
    @Test fun usbVerificationExcludesChargingAndSuspendedIntervals() {
        val series = listOf(0L to true, 2000L to true, 4000L to false,
            6000L to true, 8000L to true, 10000L to true, 50000L to true)
        assertEquals(4000L, longestBatteryRunMs(series, 2))
        assertEquals(0L, longestBatteryRunMs(emptyList(), 2))
        assertEquals(0L, longestBatteryRunMs(listOf(0L to false,10000L to true),10))
    }
}
