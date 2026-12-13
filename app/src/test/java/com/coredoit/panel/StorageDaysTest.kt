package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class StorageDaysTest {
    private val id=Install(10222,1000)
    private fun point(day:Int,free:Long=5_000_000_000L-day*10_000_000L) =
        DiskPoint(1_700_000_000_000L+day*APP_SPACE_DAY,day.toLong(),10_000_000_000L,free,mapOf(id to day.toLong()),true)

    @Test fun retainOnlyFirstAndLastTodayThenCompact() {
        val first=point(0)
        var b=DiskHistory().plus(first)
        repeat(100) { n->b=b.plus(first.copy(at=first.at+n+1,free=first.free-n)) }
        assertEquals(2,b.samples.size)
        assertEquals(first,b.samples.first())
        assertEquals(first.free-99,b.samples.last().free)
        b=b.plus(point(1))
        assertEquals(2,b.samples.size)
        assertEquals(first.free-99,b.samples.first().free)
    }
    @Test fun boundedStorageAndLosslessAggregateCodec() {
        var history=DiskHistory()
        repeat(365) { i-> history=history.plus(point(i)) }
        assertEquals(90,history.samples.size)
        assertEquals(30,history.samples.count { it.apps.isNotEmpty() })
        assertEquals(history,DiskHistory.decode(history.encode()))
        assertThrows(Exception::class.java) { DiskHistory.decode("[[4,3,1,2,true,[]]]") }
        assertThrows(Exception::class.java) { DiskHistory.decode("bad") }
    }
    @Test fun invalidOrReversedPointsDoNotReplaceMeasurements() {
        val b=DiskHistory().plus(point(10))
        assertSame(b,b.plus(point(8)))
        assertSame(b,b.plus(point(11,-1)))
        assertSame(b,b.plus(point(11).copy(capacity=0)))
        assertSame(b,b.plus(point(12).copy(day=8)))
    }
    @Test fun matchOnlySameInstallationAndExcludeMissingOrNegativeGrowth() {
        val old=point(1).copy(apps=mapOf(id to 600L, Install(1,10) to 900L,Install(2,20) to 102L))
        val end=point(2).copy(apps=mapOf(id to 620L, Install(1,11) to 1_500L, Install(2,20) to 80L, Install(3,3) to 998L))
        assertEquals(listOf(AppDelta(id,20L,620L)),appGrowth(old,end))
        assertTrue(appGrowth(old,end.copy(capacity=7)).isEmpty())
    }
    @Test fun forecastNeedsConsistentGrowthAndSufficientObservations() {
        val series=(0..6).map { point(it) }
        assertEquals(DiskPrediction(10_000_000,494),predictDisk(series))
        assertNull(predictDisk(series.take(3)))
        assertNull(predictDisk(series.map { it.copy(day=0) }))
        assertNull(predictDisk(series.map { it.copy(free=600L) }))
        assertNull(predictDisk(series.mapIndexed { i,p->p.copy(free=if(i<3) 1_000_000_000L else 600_000_000L) }))
        assertNull(predictDisk(series.dropLast(1)+point(7).copy(capacity=99_000_000_000)))
        assertNull(predictDisk(series.mapIndexed {i,p->p.copy(free=100_000_000L*i)}))
    }
    @Test fun gapsCannotInventDaysOrFalselyCompressSlope() {
        val series=listOf(0,4,9,10).map { point(it) }
        assertEquals(DiskPrediction(10_000_000,490),predictDisk(series.reversed()))
        assertNull(predictDisk(series.mapIndexed {i,p->p.copy(at=point(0).at+i*MINUTE)}))
    }
}
