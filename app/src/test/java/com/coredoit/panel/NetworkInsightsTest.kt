package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class NetworkInsightsTest {
    @Test fun signalQualityIsSeparateFromLinkRate() {
        assertEquals(5,wifiBars("-49 dBm"))
        assertEquals(4,wifiBars("-60 dBm"))
        assertEquals(3,wifiBars("-72 dBm"))
        assertEquals(2,wifiBars("-73 dBm"))
        assertEquals(1,wifiBars("-92 dBm"))
        assertNull(wifiBars("-127 dBm"))
        assertNull(wifiBars(null))
        assertNull(wifiBars("300 Mbps"))
    }

    @Test fun throughputUsesBitsAndElapsedNanoseconds() {
        assertEquals(3_000_000,PROBE_BYTES)
        assertEquals(12.0,downloadMbps(PROBE_BYTES,2_000_000_000L)!!,0.0001)
        assertNull(downloadMbps(0,100L))
        assertNull(downloadMbps(PROBE_BYTES-1,100L))
        assertNull(downloadMbps(PROBE_BYTES+1,100L))
        assertNull(downloadMbps(PROBE_BYTES,0L))
    }
}
