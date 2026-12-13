package com.coredoit.panel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class BatteryHealthTest {
    private val epoch=200*BATTERY_DAY+12*60*MINUTE

    private fun sample(i:Int, plugged:Boolean=true) = BatteryPoint(
        epoch+i*30_000L, i*30_000L, if(plugged)"USB" else "배터리", if(plugged)"충전" else "방전",
        if(plugged) 20+i/4 else 90-i/4, if(plugged) 1000 else -1000,4000,null,true,
        tempC=42.0,dockRevision=1L
    )
    private fun continuous(n:Int,plugged:Boolean=true) =
        (0..n).fold(BatteryBook()) { book,i->book.withPoint(sample(i,plugged)) }

    @Test fun energyTraceRetainsOnlyTwelveBlocksAndResetsOnDiscontinuity() {
        val book=continuous(130)
        assertEquals(12,book.blocks.size)
        assertEquals(60*MINUTE,book.blocks.sumOf { it.ms })
        assertEquals(4.0,book.blocks.sumOf { it.energy.wh },.0001)
        assertEquals(30*MINUTE,book.recent()?.ms)
        assertTrue(book.withPoint(sample(133)).blocks.isEmpty())
        assertTrue(book.withPoint(sample(131,false)).blocks.isEmpty())
    }

    @Test fun screenEnergyCountsOnlyEqualStatesWithPowerReadings() {
        val book=continuous(10,false).withPoint(sample(11,false).copy(displayOn=false))
            .withPoint(sample(12,false).copy(displayOn=false))
            .withPoint(sample(13,false).copy(displayOn=false,voltageMv=null))
        val run=book.active!!
        assertEquals(5*MINUTE,run.onEnergy.ms)
        assertEquals(30_000L,run.offEnergy.ms)
        assertEquals(MINUTE,run.off.ms)
        assertEquals(4.0,run.onEnergy.watts!!,.0001)
        assertEquals(4.0,run.offEnergy.watts!!,.0001)
        assertNull(BatteryEnergy().watts)
        val restored=BatteryCodec.decode(BatteryCodec.encode(book),run.end)
        assertEquals(run,restored.runs.single())
    }

    @Test fun dockRequiresTwoOptedInPoweredEndpointsAndIgnoresGaps() {
        val d=DockExposure()
        val a=sample(0)
        val b=sample(1)
        assertSame(d,d.add(a,b.copy(dockRevision=null)))
        assertSame(d,d.add(a.copy(dockRevision=null),b))
        assertSame(d,d.add(a,b.copy(dockRevision=3L)))
        assertSame(d,d.add(a,sample(2)))
        assertSame(d,d.add(a,b.copy(at=b.at+12_000L)))
        assertSame(d,d.add(sample(0,false),sample(1,false)))
        assertSame(d,d.add(a,b.copy(source="AC")))
        val x=d.add(a,b)
        assertEquals(30_000L,x.hot)
        assertEquals(30_000L,x.observed)
        assertEquals(30_000L,x.powered)
        assertEquals(0L,x.full)
    }

    @Test fun dockCountsFullAndTemperatureIndependentlyAcrossPhaseChanges() {
        var book=BatteryBook()
        book=book.withPoint(sample(0)).withPoint(sample(1).copy(state="완충",tempC=41.9))
            .withPoint(sample(2).copy(state="완충")).withPoint(sample(3).copy(state="완충",tempC=null))
        assertEquals(90_000L,book.dock.powered)
        assertEquals(MINUTE,book.dock.full)
        assertEquals(MINUTE,book.dock.observed)
        assertEquals(0L,book.dock.hot)
        val restored=BatteryCodec.decode(BatteryCodec.encode(book),epoch+90_000L)
        assertEquals(book.dock,restored.dock)
        assertEquals(book.dock,restored.withPoint(sample(4)).dock)
    }

    @Test fun estimatesNeedFreshAndSubstantialDischargeEvidence() {
        assertNull(continuous(20).forecast(epoch+10*MINUTE))
        assertNull(continuous(19,false).forecast(epoch+10*MINUTE))
        val now=epoch+10*MINUTE
        val current=continuous(20,false)
        assertNull(current.forecast(now+BATTERY_MAX_GAP+1))
        val forecast=current.forecast(now)!!
        assertEquals(30.0,forecast.rate,.01)
        assertEquals(170*MINUTE,forecast.remainingMs)
        assertTrue(forecast.activeIncluded)
        assertEquals(0,forecast.previousCount)
    }

    @Test fun recentPatternUsesTwoDistinctSessionsAndDoesNotCountOldOnes() {
        val live=continuous(20,false)
        val older=live.active!!.copy(start=epoch-30*MINUTE,end=epoch-10*MINUTE,ms=20*MINUTE)
        val earlier=older.copy(start=epoch-60*MINUTE,end=epoch-40*MINUTE)
        val now=epoch+10*MINUTE
        assertEquals(25.0,live.copy(runs=listOf(older,earlier)).forecast(now)!!.rate,.001)
        val short=continuous(1,false)
        assertNull(short.copy(runs=listOf(older,older)).forecast(epoch+30_000L))
        assertNull(short.copy(runs=listOf(older,earlier.copy(end=epoch-BATTERY_DAY))).forecast(epoch+30_000L))
        val predicted=short.copy(runs=listOf(older,earlier)).forecast(epoch+30_000L)!!
        assertFalse(predicted.activeIncluded)
        assertEquals(15.0,predicted.rate,.01)
    }

    @Test fun anomalySignalsAreIndependentOfHealthPercentage() {
        val now=epoch+10*MINUTE
        val rapid=continuous(20,false)
        assertEquals(setOf(BatteryFlag.HEAT,BatteryFlag.RAPID_DRAIN),rapid.signals(now,42.0,42))
        assertTrue(rapid.signals(now+MINUTE,null,42).isEmpty())
        assertTrue(continuous(19,false).signals(now,41.9,42).isEmpty())
        fun plateau(n:Int,level:Int)=(0..n).fold(BatteryBook()){ b,i->b.withPoint(sample(i).copy(level=level)) }
        val at=epoch+15*MINUTE
        assertEquals(setOf(BatteryFlag.STALLED_CHARGE),plateau(30,79).signals(at,null,42))
        assertTrue(plateau(30,80).signals(at,null,42).isEmpty())
        assertTrue(plateau(29,79).signals(at,null,42).isEmpty())
    }

    @Test fun consistencyIsNotAHealthOrAccuracyPercentage() {
        fun evidence(vararg caps:Int)=batteryEvidence(caps.mapIndexed { i,mah->BatteryFit(epoch-i,mah) })
        assertNull(evidence(7000,7050).spread)
        assertEquals("일관성 높음",evidence(7000,7050,7010).label)
        assertEquals("일관성 보통",evidence(6800,6900,7350).label)
        assertEquals("편차 큼",evidence(6200,6900,7400).label)
    }

    @Test fun capacityTrendsSelectOneLastFitPerDayAndExpireAfterNinetyDays() {
        val series=(0..95).map { BatteryFit(epoch-it*BATTERY_DAY,6900+it) }+
            BatteryFit(epoch-1000,5000)+BatteryFit(epoch+5,4500)
        val daily=batteryDays(series,epoch,90,ZoneOffset.UTC)
        assertEquals(90,daily.size)
        assertEquals(6900,daily.first().mah)
        assertEquals(7,batteryDays(series,epoch,7,ZoneOffset.UTC).size)
        assertEquals(30,batteryDays(series,epoch,30,ZoneOffset.UTC).size)
        assertNull(capacityChange(daily.take(5)))
        assertEquals(-87,capacityChange(daily))
        assertNull(capacityChange(listOf(BatteryFit(epoch,4000))+daily.drop(1)))
        val checkpoint=BatteryBook(fits=series.take(30),daily=daily)
        val restored=BatteryCodec.decode(BatteryCodec.encode(checkpoint),epoch)
        assertEquals(90,restored.daily.size)
        assertEquals(30,restored.fits.size)
        assertEquals(restored,BatteryCodec.decode(BatteryCodec.encode(restored),epoch))
        assertTrue(restored.archive(epoch+90*BATTERY_DAY).daily.isEmpty())
    }

    @Test fun v231JournalIsReadableAndDoesNotInventHistoricalEnergyOrHotTime() {
        val row=JSONArray(listOf(epoch-MINUTE,epoch,"배터리","방전",85,84,MINUTE,-18.5,
            MINUTE,0.06,MINUTE,-1,-1,true,MINUTE,1,0,0,0))
        val old=JSONObject().put("runs",JSONArray().put(row))
            .put("fits",JSONArray().put(JSONArray(listOf(epoch-1L,7040))))
        val book=BatteryCodec.decode(old.toString(),epoch)
        assertEquals(1,book.runs.size)
        assertEquals(BatteryDrain(MINUTE,1),book.runs.single().on)
        assertEquals(BatteryEnergy(),book.runs.single().onEnergy)
        assertEquals(DockExposure(),book.dock)
        assertEquals(book.fits,book.daily)
        assertEquals(book,BatteryCodec.decode(BatteryCodec.encode(book),epoch))
    }
}
