package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import javax.xml.parsers.DocumentBuilderFactory
import java.io.File
import org.w3c.dom.Element

class TwentyTest {
    @Test fun switchLayoutPreservesAllTilesAndNoOverlap(){
        val b=Board().withPositions()
        assertTrue(b.free)
        assertTrue(b.tiles.validGrid())
        assertEquals(Board(),b.flowLayout())
        assertEquals(Cell(0,4,4),b.tiles.first {it.type==Tile.Cpu}.cell)
        val a=b.position(Tile.Cpu,4,0,4,4)
        assertTrue(a.tiles.validGrid())
        assertEquals(Cell(0,4,4),a.tiles.first { it.type==Tile.Memory }.cell)
        assertEquals(Cell(4,0,4),a.tiles.first { it.type==Tile.Cpu }.cell)
    }
    @Test fun moveAndResizeCannotLoseAnotherTile(){
        var b=Board().withPositions()
        for(t in Tile.entries) {
            b=b.position(t,0,0,9,5)
            assertTrue(b.tiles.validGrid())
        }
        assertEquals(Tile.entries.size,b.tiles.size)
        for(n in 0..60) {
            val t=Tile.entries[n%Tile.entries.size]
            b=b.position(t,n%20-1,n%15-3,n%14,n%12)
            assertTrue(b.tiles.validGrid())
            assertEquals(Tile.entries.size,b.tiles.distinctBy{it.type}.size)
        }
    }
    @Test fun persistedGridAndLegacyLayoutAreSeparateFromPrivileges(){
        val l=Layout(boards=listOf(Board().withPositions(),Board("기존 배치")))
        assertEquals(l,Layout.parse(JSONObject(l.export().toString())))
        val unsafe=l.export()
        unsafe.getJSONArray("boards").getJSONObject(0).getJSONArray("tiles").getJSONObject(0).put("x",4)
        assertThrows(IllegalArgumentException::class.java){Layout.parse(unsafe)}
        val partial=l.export()
        partial.getJSONArray("boards").getJSONObject(0).getJSONArray("tiles").getJSONObject(0).put("rows",1000000)
        assertThrows(IllegalArgumentException::class.java){Layout.parse(partial)}
    }
    @Test fun timeRulesCrossMidnightAndRestore(){
        val r=Rules(night=true,start="Desk",saver=true)
        assertEquals(r,Rules.decode(r.encode()))
        assertTrue(r.darkAt(22))
        assertTrue(r.darkAt(6))
        assertFalse(r.darkAt(7))
        assertFalse(r.darkAt(21))
        assertFalse(r.copy(from=7).darkAt(7))
        assertEquals(Page.Desk,startPage(r))
        assertEquals(Page.Dash,startPage(r.copy(start="bogus")))
    }
    @Test fun lowPowerRequiresActualLowBattery(){
        assertEquals(10,intervalFor(2,true,20,false))
        assertEquals(2,intervalFor(2,true,20,true))
        assertEquals(2,intervalFor(2,true,null,false))
        assertEquals(2,intervalFor(2,false,1,false))
    }
    @Test fun automationsDontInterruptSettingsOrManualNavigation(){
        assertEquals(Page.Power,chargingDestination(false,true,Page.Dash))
        assertEquals(Page.Dash,chargingDestination(true,false,Page.Power))
        assertNull(chargingDestination(null,false,Page.Power))
        assertNull(chargingDestination(true,true,Page.Dash))
        assertNull(chargingDestination(false,true,Page.Prefs))
        assertNull(chargingDestination(false,true,Page.Apps))
        assertEquals(2,Rules().alertsFor(80,true,42.0).size)
        assertTrue(Rules().alertsFor(90,false,null).isEmpty())
    }
    @Test fun optionalReferenceIsNotAutomaticHealth(){
        val ref=BatteryReference.parse("7518","7518","214",1000)!!
        assertNull(batteryHealth(null,ref.design))
        assertNull(BatteryReference.parse("50","","",1))
        assertNull(BatteryReference.parse("7518","","-1",1))
        assertNull(BatteryReference.parse("","","",1))
        assertEquals(0,BatteryReference.parse("7700","","0",1)?.cycles)
        assertEquals(214,ref.cycles)
    }
    @Test fun panelDoesNotTakeOverHomeOrUsePrivilegedPermissions(){
        val doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val alias=doc.getElementsByTagName("activity-alias").item(0) as Element
        assertEquals("false",alias.getAttribute("android:enabled"))
        assertEquals("com.coredoit.panel.HomeEntry",alias.getAttribute("android:name"))
        val service=doc.getElementsByTagName("service")
        repeat(service.length){
            val node=service.item(it) as Element
            assertEquals("false",node.getAttribute("android:exported"))
        }
        val perms=doc.getElementsByTagName("uses-permission")
        val forbidden=setOf("DUMP","WRITE_SECURE_SETTINGS","MANAGE_EXTERNAL_STORAGE","QUERY_ALL_PACKAGES","RECEIVE_BOOT_COMPLETED")
        repeat(perms.length){
            assertFalse((perms.item(it) as Element).getAttribute("android:name").substringAfterLast(".") in forbidden)
        }
    }
}
