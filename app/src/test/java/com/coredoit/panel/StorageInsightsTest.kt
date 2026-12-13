package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class StorageInsightsTest {
    @Test fun humanSizesAreDecimal() {
        assertEquals("—",storageSize(-1))
        assertEquals("0 B",storageSize(0))
        assertEquals("1.0 KB",storageSize(1000))
        assertEquals("2.5 MB",storageSize(2_500_000))
        assertEquals("4.3 GB",storageSize(4_300_000_000))
    }

    @Test fun incompleteOrInvalidSizesAreNotTreatedAsZero() {
        val tally=SizeTally()
        assertEquals("0개  ·  0 B",tally.label())
        tally.include(null)
        tally.include(-5)
        assertTrue(tally.label().contains("크기 미상"))
        tally.include(0)
        tally.include(30)
        assertEquals(4,tally.count)
        assertEquals(2,tally.unknown)
        assertEquals(30L,tally.bytes)
        assertTrue(tally.label().contains("2개 미상"))
    }

    @Test fun overflowingFileMetadataIsRejected() {
        val tally=SizeTally()
        tally.include(50)
        tally.include(Long.MAX_VALUE)
        assertEquals(1,tally.unknown)
        assertEquals(50L,tally.bytes)
    }
}
