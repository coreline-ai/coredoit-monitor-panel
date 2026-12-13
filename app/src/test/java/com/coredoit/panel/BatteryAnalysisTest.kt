package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class BatteryAnalysisTest {
    private val start=40*BATTERY_DAY
    private fun point(i: Int) = BatteryPoint(
        at=start+30_000L*i,tick=30_000L*i,source="USB",state="충전",level=20+i/4,
        currentMa=-4200,voltageMv=4000,chargeUah=1_400_000L+i*35_000L,displayOn=true)
    private fun runOf(n: Int)= (0..n).fold(BatteryBook()) { book,i -> book.withPoint(point(i)) }

    @Test fun chargeUsesNetCurrentAndCounterRatherThanReportedFull() {
        val run=runOf(120).active!!
        assertEquals(-4200.0,run.maHours,.0001)
        assertEquals(16.8,run.watts!!,.0001)
        assertEquals(100*MINUTE,run.remaining)
        assertEquals(14_000,run.fit()?.mah)
        assertEquals(14_000,run.copy(maHours=4200.0).fit()?.mah)
    }

    @Test fun refusesStaleNoisyOrUnsupportedReadings() {
        val run=runOf(120).active!!
        assertNull(runOf(96).active!!.fit())
        assertNull(run.copy(firstUah=null).fit())
        assertNull(run.copy(lastUah=run.firstUah).fit())
        assertNull(run.copy(counterSteps=1).fit())
        assertNull(run.copy(maHours=900.0).fit())
        assertNull(run.copy(validMs=56*MINUTE).fit())
        assertNull(run.copy(invalidStep=true).fit())
        assertNull(run.copy(ms=14*MINUTE).fit())
        assertNull(run.copy(state="방전").fit())
    }
    @Test fun capacityRequiresThreeRecentAndConsistentSessions() {
        val fits=listOf(BatteryFit(3,6800),BatteryFit(2,7000),BatteryFit(1,6900))
        assertNull(batteryConsensus(fits.take(2)))
        assertNull(batteryConsensus(listOf(BatteryFit(4,5000))+fits))
        assertEquals(6900,batteryConsensus(fits))
        assertEquals(92,batteryHealth(6900,7518))
        assertNull(batteryHealth(6900,null))
        assertNull(batteryHealth(7700,7518))
        assertNull(batteryHealth(7519,7518))
        assertNull(batteryHealth(null,7518))
    }
    @Test fun sampleGapsClockJumpsAndPowerChangesNeverBridge() {
        val book=runOf(10)
        assertSame(book,book.withPoint(point(10)))
        assertSame(book,book.withPoint(point(10).copy(tick=300_120L)))
        val source=book.withPoint(point(11).copy(source="AC"))
        val gap=book.withPoint(point(13))
        val phase=book.withPoint(point(11).copy(state="완충"))
        val jumped=book.withPoint(point(11).copy(at=start+50*MINUTE))
        for (newBook in listOf(source,gap,phase,jumped)) {
            assertEquals(5*MINUTE,newBook.runs.single().ms)
            assertEquals(0L,newBook.active!!.ms)
        }
    }
    @Test fun integrationIsSignedAndMissingSamplesReduceCoverage() {
        val book=BatteryBook().withPoint(point(0))
            .withPoint(point(1).copy(currentMa=4200))
            .withPoint(point(2).copy(currentMa=null))
        val run=requireNotNull(book.active)
        assertEquals(0.0,run.maHours,.0001)
        assertEquals(30_000L,run.validMs)
        assertEquals(30_000L,run.powerMs)
    }
    @Test fun drainIsSplitOnlyAcrossKnownEqualScreenStates() {
        fun use(i:Int,on:Boolean?)=point(i).copy(state="방전",source="배터리",level=80-i/5,displayOn=on)
        var book=BatteryBook()
        for(i in 0..10) book=book.withPoint(use(i,true))
        assertEquals(195*MINUTE,book.active!!.remaining)
        for(i in 11..21) book=book.withPoint(use(i,false))
        book=book.withPoint(use(22,null)).withPoint(use(23,null))
        val latest=book.active!!
        assertEquals(BatteryDrain(5*MINUTE,2),latest.on)
        assertEquals(BatteryDrain(5*MINUTE,2),latest.off)
        assertEquals(24.0,latest.off.rate!!,.0001)
        assertNull(batteryRate(4*MINUTE,2))
        assertNull(batteryRate(5*MINUTE,1))
        assertNull(batteryRate(5*MINUTE,-3))
    }
    @Test fun persistedCheckpointRestartsWithoutSpuriousIntegration() {
        val book=runOf(120)
        val at=point(120).at
        val restored=BatteryCodec.decode(BatteryCodec.encode(book),at)
        assertNull(restored.active)
        assertEquals(book.active,restored.runs.single())
        assertEquals(14_000,restored.fits.single().mah)
        val again=BatteryCodec.decode(BatteryCodec.encode(restored),at)
        assertEquals(restored,again)
        val lastMonth=again.archive(at+2*BATTERY_DAY)
        assertTrue(lastMonth.runs.isEmpty())
        assertEquals(1,lastMonth.fits.size)
        assertTrue(lastMonth.archive(at+31*BATTERY_DAY).fits.isEmpty())
    }

    @Test fun reversalOrLevelJumpInvalidatesAChargingEstimate() {
        val book=runOf(120)
        assertNull(book.withPoint(point(121).copy(level=49)).active!!.fit())
        assertNull(book.withPoint(point(121).copy(level=55)).active!!.fit())
        assertNull(book.withPoint(point(121).copy(chargeUah=2)).active!!.fit())
    }
}
