package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class SpaceBreakdownTest {
    @Test fun separatesReservedAndSharedBytesWithoutOvercount() {
        val s=partitionSpace(110000,6100,6300,57300,37770)!!
        assertEquals(46400L,s.privateAndOther)
        assertEquals(19530L,s.sharedFiles)
        assertEquals(200L,s.reserved)
        assertEquals(s.total,s.sharedApps+s.sharedFiles+s.privateAndOther+s.reserved+s.free)
    }
    @Test fun onlyPublicRootIsUsedForGrouping(){
        val files=FileIndex(listOf(
            SpaceEntry("dcim1","clip1.mp4","DCIM/Camera",2_000_000_000L),
            SpaceEntry("dcim2","clip2.mp4","DCIM/private",1_000_000_000L)))
        val line=spaceSuggestions(emptyList(),files).single()
        assertEquals("DCIM",line.name)
        assertEquals(3_000_000_000L,line.size)
    }
    @Test fun inconsistentStatsFailClosed() {
        assertNull(partitionSpace(10,2,1,3,1))
        assertNull(partitionSpace(10,0,1,10,1))
        assertNull(partitionSpace(10,2,2,5,7))
        assertNull(partitionSpace(10,2,2,5,-1))
        assertNull(partitionSpace(0,0,0,0,0))
    }
    @Test fun recommendationsDoNotCountAnArchiveAgainAsLargeOrRepeatUid() {
        val files=FileIndex(listOf(
            SpaceEntry("id1","one.iso","Podcasts",1_750_000_000L),
            SpaceEntry("id1","one.iso","Podcasts",1_750_000_000L),
            SpaceEntry("id2","two.mp4","private",250_000_000L)))
        val pkg=SpacePackage(1234,"org.test","Test",false,0,null)
        val app=AppSpaceRow(AppSpaceOwner(listOf(pkg),null),AppSpaceBytes(1,4_000_000_000L,150_000_000L))
        val sys=app.copy(owner=AppSpaceOwner(listOf(pkg.copy(uid=5,system=true)),null))
        val rows=spaceSuggestions(listOf(app,app,sys),files)
        assertEquals(listOf(4_000_000_000L,1_750_000_000L,250_000_000L,150_000_000L),rows.map{it.size})
        assertTrue(rows.none { "private" in it.name || "one.iso" in it.name })
        assertTrue(spaceSuggestions(emptyList(),null).isEmpty())
    }
}
