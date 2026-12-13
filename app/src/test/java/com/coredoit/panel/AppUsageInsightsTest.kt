package com.coredoit.panel

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class AppUsageInsightsTest {
    @Test fun sessionSpanningMidnightIsNotASecondLaunch() {
        val ledger=UsageLedger(1_000,5_000)
        ledger.resume("video","player",100)
        ledger.pause("video","player",2_000)
        assertEquals(UsageLine("video",1_000,0),ledger.lines().single())
    }

    @Test fun activityTransitionsDoNotDoubleCount() {
        val ledger=UsageLedger(0,10_000)
        ledger.resume("shop","main",0)
        ledger.resume("shop","detail",100)
        ledger.pause("shop","main",130)
        ledger.pause("shop","detail",2_000)
        ledger.resume("shop","main",2_100)
        ledger.pause("shop","main",3_000)
        ledger.pause("shop","main",3_300)
        assertEquals(UsageLine("shop",2_900,1),ledger.lines().single())
    }

    @Test fun lockAndAppSwitchCreateNewVisits() {
        val ledger=UsageLedger(0,10_000)
        ledger.resume("a","a",100)
        ledger.breakAt(900)
        ledger.resume("a","a",1_500)
        ledger.pause("a","a",1_700)
        ledger.resume("b","b",1_800)
        ledger.pause("b","b",1_900)
        ledger.resume("a","a",2_000)
        ledger.breakAt(10_300)
        val all=ledger.lines().associateBy { it.id }
        assertEquals(UsageLine("a",9_000,3),all["a"])
        assertEquals(UsageLine("b",100,1),all["b"])
    }

    @Test fun unclosedSpanDoesNotIncludeDeviceDowntime() {
        val ledger=UsageLedger(0,10_000)
        ledger.resume("video","player",100)
        ledger.breakAt(8_000,discardUnclosed=true)
        ledger.breakAt(10_000)
        assertEquals(0L,ledger.lines().single().ms)
    }

    @Test fun sevenDaysInclTodayRespectsLocalCalendar() {
        val zone=ZoneId.of("Asia/Seoul")
        val now=ZonedDateTime.of(2026,12,13,1,30,0,0,zone).toInstant().toEpochMilli()
        assertEquals(90*MINUTE,now-usageStart(now,1,zone))
        assertEquals((6*1440+90)*MINUTE,now-usageStart(now,7,zone))
    }
}
