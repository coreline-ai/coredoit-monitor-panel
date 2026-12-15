package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class GalleryTest {
    private val x=Photo("x","a",1,1280,720)
    private val y=Photo("y","Screenshot.png",2,600,800)
    @Test fun samplesAreOptIn() {
        val photos=samplePhotos.values.toList()
        assertEquals(7,photos.size)
        assertTrue(photos.all { it.uri.startsWith("android.resource://com.coredoit.panel/raw/sample_") })
        assertTrue(visiblePhotos(emptyList(),emptyList()).isEmpty())
        assertEquals(listOf(x), visiblePhotos(listOf(x,photos.first()),listOf(photos.first().uri)))
        assertEquals(photos,visiblePhotos(photos+photos,emptyList()))
    }
    @Test fun sources(){
        val folders=Selection(true,listOf("folder"),screens=true,edge=720,shape=1)
        assertTrue(folders.accept(x))
        assertFalse(folders.accept(y))
        assertTrue(folders.copy(folders=false).accept(y))
        assertEquals(listOf(x),visiblePhotos(listOf(x,x,y),listOf("y")))
        assertTrue(visiblePhotos(listOf(x),listOf("x")).isEmpty())
    }
    @Test fun playback(){
        assertEquals(listOf(y,x),photoOrder(listOf(x,y),2))
        assertEquals(setOf(x,y),photoOrder(listOf(x,y),4).toSet())
        assertNull(nextSlide(1,1,2,false))
        assertEquals(0,nextSlide(1,1,2,true))
        assertEquals(1,nextSlide(0,-1,2,true))
    }
    @Test fun frameDefaults(){
        assertFalse(defaultInfo(0,0))
        assertTrue(defaultInfo(1,3))
        assertFalse(defaultInfo(1,4))
        assertTrue(defaultInfo(2,7))
        assertFalse(defaultInfo(3,8))
    }
    @Test fun automation(){
        val r=Rules(galleryIdle=true,galleryNight=true,galleryCharge=true,galleryUnplug=true)
        assertEquals(r,Rules.decode(r.encode()))
        fun go(hour:Int,power:Boolean=false,level:Int=70,was:Boolean=false,page:Page=Page.Gallery)=
            galleryDestination(r,page,was,power,level,hour,true,page==Page.Gallery,page==Page.Night)
        assertEquals(Page.Night,go(0))
        assertEquals(Page.Gallery,go(7,page=Page.Night))
        assertEquals(Page.Dash,go(23,level=15))
        assertEquals(Page.Dash,go(12,was=true))
        assertEquals(Page.Gallery,go(12,true,page=Page.Dash))
        assertNull(go(23,page=Page.Dash))
        assertNull(go(12,page=Page.Prefs))
    }
    @Test fun schedules(){
        val plans=listOf(GallerySlot("night",22,7),GallerySlot("morning",6,10),GallerySlot("off",0,0))
        assertEquals("night",scheduled(plans,6,"base"))
        assertEquals("morning",scheduled(plans,7,"base"))
        assertEquals("base",scheduled(plans,10,"base"))
        assertEquals("night",scheduled(plans,0,"base"))
        assertNotEquals(profileKey("a","photos"),profileKey("b","photos"))
        assertNotEquals(profileKey("a","trees"),profileKey("a","photos"))
    }
    @Test fun exactCopies()=kotlinx.coroutines.runBlocking {
        val z=x.copy(uri="z",bytes=99)
        val list=listOf(x,y,z)
        assertEquals(listOf(x,z),distinctImages(list) { check(it!=z); "same" })
        assertEquals(list,distinctImages(list){ null })
    }
}
