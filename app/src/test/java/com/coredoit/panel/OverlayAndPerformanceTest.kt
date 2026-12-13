package com.coredoit.panel

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OverlayAndPerformanceTest {
    @get:Rule val tmp=TemporaryFolder()

    @Test fun statsIgnoreMissingValuesButKeepZero() {
        assertNull(performanceStats(listOf(null,null)))
        assertEquals(PerfStats(0,90,40,3),performanceStats(listOf(30,0,null,90)))
        assertEquals(PerfStats(320,600,460,2),performanceStats(listOf(320,600)))
    }

    @Test fun windowExcludesStaleAndFutureSamples() {
        val now=400_000L
        val rows=listOf(339_999L,340_000L,360_000L,400_000L,400_001L).map { Reading(uptime=it) }
        assertEquals(listOf(340_000L,360_000L,400_000L),observations(rows,now,MINUTE).map { it.uptime })
    }

    @Test fun zoneReaderExcludesUnlabelledUnsupportedCounterAndOutOfRangeValues() {
        val root=tmp.newFolder()
        fun zone(index:Int,name:String?,value:String) {
            val dir=File(root,"thermal_zone$index")
            dir.mkdirs()
            if (name!=null) File(dir,"type").writeText(name)
            File(dir,"temp").writeText(value)
        }
        zone(4,"gpu","46600\n")
        zone(3,"cpu","53000")
        zone(5,"bcl_current","5100")
        zone(1,null,"30000")
        zone(8,"pmi632-vbat-lvl0","3786")
        zone(9,"pmi632-ibat-lvl2","1300")
        zone(10,"camera-therm-usr","-32775")
        zone(11,"gpu-step","41800")
        zone(2,"cpu","-273150")
        zone(6,"unknown","320")
        zone(7,"no_sample","N/A")
        val reader=ThermalReader(root)
        assertEquals(listOf("cpu · #3" to 53.0,"gpu · #4" to 46.6),reader.sample())
        File(root,"thermal_zone4/temp").writeText("0")
        assertEquals(1,reader.sample().size)
    }

    @Test fun separatesHottestChipFromUnrelatedSensors() {
        val rows=listOf("cpuss-0-usr · #7" to 41.2,"cpu-1-usr · #8" to 44.8,
            "gpu-usr · #22" to 42.0,"camera" to 53.2)
        assertEquals(44.8,chipTemp(rows,true)!!,0.001)
        assertEquals(42.0,chipTemp(rows,false)!!,0.001)
        assertNull(chipTemp(emptyList(),true))
    }

    @Test fun dragLimitsAndRotationAreProportional() {
        val pos=OverlayPosition.from(-10,800,1200,600)
        assertEquals(0,pos.x(100))
        assertEquals(1200,pos.y(1200))
        val middle=OverlayPosition.from(200,400,400,800)
        assertEquals(400,middle.x(800))
        assertEquals(200,middle.y(400))
        assertEquals(0,middle.x(-1))
        assertEquals(OverlayPosition(0f,0f),OverlayPosition.from(1,1,0,-1))
    }

    @Test fun lastFieldCannotBeDisabled() {
        val single=OverlayConfig(fields=setOf(OverlayField.Cpu))
        assertEquals(single,single.toggle(OverlayField.Cpu))
        assertEquals(setOf(OverlayField.Gpu),single.toggle(OverlayField.Gpu).toggle(OverlayField.Cpu).fields)
    }

    @Test fun touchThroughNeverExceedsPlatformLimit() {
        val config=OverlayConfig(opacity=100)
        assertEquals(1f,config.alpha(false,.8f),.0001f)
        assertEquals(.78f,config.alpha(true,.8f),.0001f)
        assertEquals(.6f,config.alpha(true,.6f),.0001f)
        assertEquals(.4f,config.copy(opacity=40).alpha(true,.8f),.0001f)
    }

    @Test fun noUsagePercentIsInventedFromClockSpeed() {
        val data=Reading(perf=Performance(cores=listOf(Core(800,25,false)),gpuMHz=320,idleSupported=true))
        assertEquals("≈25%",overlayValue(OverlayField.Cpu,data))
        assertEquals("320 MHz",overlayValue(OverlayField.Gpu,data))
        assertEquals("—",overlayValue(OverlayField.Down,data))
        assertEquals("—",overlayValue(OverlayField.Level,data))
    }
}
