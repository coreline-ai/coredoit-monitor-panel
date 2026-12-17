package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class RemoteKeyLayoutTest {
    @Test fun allRowsReachableInBothWidths(){
        val expected=(('A'..'Z')+('0'..'9')+"`-=[]\\;',./".toList()).map{it.toString()}+
            (1..12).map{"F$it"}+listOf("Esc","Tab","Layout","Enter","Space","Backspace","Delete",
                "Up","Left","Right","Down","Home","End","PageUp","PageDown","Ctrl","Opt","Cmd","Shift")
        for(narrow in listOf(true,false)){
            val keys=listOf(true,false).flatMap{keyboardRows(narrow,it).flatten()}
            assertTrue(keys.map{it.code}.containsAll(expected))
            assertEquals(setOf(1,2,4,8),keys.map{it.bit}.filter{it!=0}.toSet())
            assertTrue(keys.all{it.units>0})
        }
    }
    @Test fun keyMappings(){
        assertEquals("ㅂ",keyLegend("Q",false))
        assertEquals("ㅃ",keyLegend("Q",true))
        assertEquals("ㅡ",keyLegend("M",true))
        assertEquals("~!@#\$%^&*()_+{}|:\"<>?", "`1234567890-=[]\\;',./".map{keyLegend(it.toString(),true)}.joinToString(""))
        assertFalse(requiresExtendedKeys("A"))
        assertFalse(requiresExtendedKeys("["))
        assertTrue(requiresExtendedKeys("8"))
        assertTrue(requiresExtendedKeys("/"))
    }
}
