package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class PanelTest {
    @Test fun ratesUseElapsedTime() {
        assertEquals(750L,rate(2000,500,2000))
        assertEquals(0L,rate(80,80,1000))
    }
    @Test fun unsupportedAndResetCountersAreGaps(){
        assertNull(rate(2,-1,2000))
        assertNull(rate(1,3,1000))
        assertNull(rate(100,1,0))
        assertNull(rate(100,1,60000))
    }
    @Test fun safePercentage() {
        assertNull(percent(0,0))
        assertEquals(100,percent(510,500))
        assertEquals(0,percent(-30,50))
        assertEquals(94,percent(1036,1100))
    }
    @Test fun preciseUnits(){
        assertEquals("—",speed(null))
        assertEquals("500 B/s",speed(500))
        assertEquals("4.1 KB/s",speed(4100))
        assertEquals("1.2 MB/s",speed(1200000))
        assertEquals("1일 1시간 1분",duration(1501*MINUTE))
    }
    @Test fun firstBoardFitsLandscape(){
        assertEquals(listOf(12,12,12),grid(Board().tiles,1190).map { row -> row.sumOf {it.width} })
    }
    @Test fun portraitUsesPairsAndFullWidthControls(){
        val tiles=Board().tiles
        for (width in listOf(580, 658, 700, 869)) {
            val rows=grid(tiles,width)
            assertEquals(listOf(2,2,2,1),rows.map { it.size })
            assertTrue(rows.all { row -> row.sumOf { it.width }==12 })
            assertEquals(tiles.map{it.type},rows.flatten().map{it.type})
        }
        assertTrue(grid(tiles,430).all{it.size==1})
    }
    @Test fun reorderAndCompactWrap(){
        for(w in listOf(340,700,960,1180)){
            val tiles=Tile.entries.reversed().map{Slot(it)}
            val rows=grid(tiles,w)
            assertEquals(tiles.map {it.type},rows.flatten().map {it.type})
            assertTrue(rows.all {row->row.sumOf {it.width}<=12})
        }
    }
    @Test fun layoutRoundtrip() {
        val l=Layout(listOf(Board(),Board("두 번째",listOf(Slot(Tile.Device,8,4),Slot(Tile.Battery)))),3,110,true)
        assertEquals(l,Layout.parse(JSONObject(l.export().toString())))
    }
    @Test fun rejectBadImport(){
        for(tiles in listOf(emptyList(),listOf(Slot(Tile.Time),Slot(Tile.Time)),listOf(Slot(Tile.Disk,13)))){
            val bad=Layout(listOf(Board("새 페이지",tiles))).export()
            assertThrows(IllegalArgumentException::class.java){Layout.parse(bad)}
        }
    }
}
