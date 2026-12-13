package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class AppSpaceTest {
    private val now = 1_800_000_000_000L

    private fun pkg(uid: Int, name: String, days: Int?, system: Boolean=false) =
        SpacePackage(uid,name,name,system,now-365*APP_SPACE_DAY,days?.let { now-it*APP_SPACE_DAY })

    private fun row(
        uid: Int, size: AppSpaceBytes, days: Int?, system: Boolean=false, shared: Boolean=false
    ): AppSpaceRow {
        val list = listOf(pkg(uid,"app$uid",days,system)) +
            if (shared) listOf(pkg(uid,"sibling$uid",days)) else emptyList()
        return AppSpaceRow(spaceOwners(list,now).single(),size)
    }

    @Test fun cacheIsNotAddedTwice() {
        val size = AppSpaceBytes.fromStats(250_000_000L,3_200_000_000L,2_400_000_000L)!!
        assertEquals(3_450_000_000L,size.total)
        assertEquals(800_000_000L,size.userData)
        assertEquals(2_400_000_000L,size.cache)
        assertEquals(0L,AppSpaceBytes.fromStats(0,0,0)!!.total)
    }

    @Test fun malformedAndOverflowingStatsAreUnavailable() {
        assertNull(AppSpaceBytes.fromStats(-1,0,0))
        assertNull(AppSpaceBytes.fromStats(1,-1,0))
        assertNull(AppSpaceBytes.fromStats(1,50,-1))
        assertNull(AppSpaceBytes.fromStats(1,20,21))
        assertNull(AppSpaceBytes.fromStats(Long.MAX_VALUE,1,0))
    }

    @Test fun sharedUidIsOneMeasurementWithLatestUsage() {
        val a = pkg(5,"alpha",122)
        val b = pkg(5,"beta",4,true)
        val group = spaceOwners(listOf(b,a,a),now).single()
        assertTrue(group.system)
        assertTrue(group.shared)
        assertEquals(2,group.packages.size)
        assertEquals(b.lastUsed,group.lastUsed)
    }

    @Test fun useBeforeReinstallOutsideWindowOrInFutureIsUnknown() {
        val rows = spaceOwners(listOf(
            pkg(1,"one",40).copy(installedAt=now-APP_SPACE_DAY),
            pkg(2,"two",181),
            pkg(3,"three",-1),
            pkg(4,"four",null)
        ),now)
        assertTrue(rows.all { it.lastUsed==null })
    }

    @Test fun cacheAndIdleReviewExcludeSystemSharedAndUnknownIdle() {
        val large = AppSpaceBytes(0,10,100_000_000)
        val rows = listOf(
            row(1,large,30),
            row(2,large,29),
            row(3,large,null),
            row(4,large,75,system=true),
            row(5,large,50,shared=true),
            row(6,large.copy(cache=99_999_999),79)
        )
        assertEquals(listOf(1,2,3),orderAppSpace(rows,AppSpaceOrder.Heavy,now).map { it.owner.uid })
        assertEquals(listOf(1,6),orderAppSpace(rows,AppSpaceOrder.Idle,now).map { it.owner.uid })
    }

    @Test fun eachSortUsesItsOwnColumnAndUnknownTimestampsComeLast() {
        val rows = listOf(
            row(1,AppSpaceBytes(50,50,0),null),
            row(2,AppSpaceBytes(0,75,5),7),
            row(3,AppSpaceBytes(5,3,30),0)
        )
        fun ids(order: AppSpaceOrder) = orderAppSpace(rows,order,now).map { it.owner.uid }
        assertEquals(listOf(1,2,3),ids(AppSpaceOrder.Total))
        assertEquals(listOf(2,1,3),ids(AppSpaceOrder.Data))
        assertEquals(listOf(3,2,1),ids(AppSpaceOrder.Cache))
        assertEquals(listOf(3,2,1),ids(AppSpaceOrder.Recent))
        assertTrue(orderAppSpace(emptyList(),AppSpaceOrder.Total,now).isEmpty())
    }
}
