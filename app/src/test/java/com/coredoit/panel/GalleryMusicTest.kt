package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class GalleryMusicTest {
    @Test fun gain() {
        fun volume(hour:Int,level:Int=80)=musicGain(level,true,hour,22,7)
        assertEquals(.28f,volume(22),.0001f)
        assertEquals(.28f,volume(0),.0001f)
        assertEquals(.8f,volume(7),.0001f)
        assertEquals(0f,volume(12,-1),0f)
        assertEquals(1f,volume(12,120),0f)
        assertEquals(1f,musicGain(100,false,23,22,7),0f)
        assertEquals(1f,musicGain(100,true,7,7,7),0f)
    }
    @Test fun sleep(){
        assertNull(sleepDeadline(0L,0))
        assertEquals(901000L,sleepDeadline(1000L,15))
        assertEquals(7201000L,sleepDeadline(1000L,120))
    }
}
