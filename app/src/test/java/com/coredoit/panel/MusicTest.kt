package com.coredoit.panel
import org.junit.Assert.*
import org.junit.Test

class MusicTest {
    @Test fun bundledSleeves() {
        assertEquals(4,builtInCovers.values.toSet().size)
        for ((track,cover) in builtInCovers) {
            assertEquals(cover,coverResource("android.resource://com.coredoit.panel/$track"))
            assertNull(coverResource("content://com.coredoit.panel/$track"))
            assertNull(coverResource("android.resource://another.app/$track"))
        }
    }
    @Test fun photoTonesAndBlur() {
        assertEquals(0,blurRadius(0,-1))
        assertEquals(17,blurRadius(0,101))
        for (type in 1..3) assertEquals(0,blurRadius(type,100))
        val tone=sleeveTone(IntArray(100) { if(it==0) 0xff8000 else if(it%2==0) 0xffffff else 0 })
        assertTrue((tone shr 16)>240)
        assertTrue((tone and 255)<15)
    }
    @Test fun durationBounds(){
        assertEquals("0:00",musicTime(-1))
        assertEquals("61:01",musicTime(3661000))
    }
    @Test fun library(){
        val a=Song("content://file/slow%20beat","Slow","Sound","A","Jazz")
        val b=Song("b","B")
        assertTrue(a.matches("slow beat"))
        assertTrue(a.matches("SOUND"))
        assertEquals("Jazz",a.group(3))
        assertEquals(listOf(b,a),orderedSongs(listOf(a,b),listOf("b","gone",a.uri)))
    }
    @Test fun gallery(){
        assertEquals(0,galleryPolicy(true,0))
        assertEquals(1,galleryPolicy(false,0))
        assertEquals(2,galleryPolicy(false,2))
        assertEquals(3,galleryPolicy(true,3))
    }
    @Test fun frequencies(){
        val tone=FloatArray(1024){kotlin.math.sin(2*Math.PI*520*it/44100).toFloat()*.1f}
        val bins=spectrum(tone,44100)
        assertEquals(12,bins.indices.maxBy { bins[it] })
        assertTrue(spectrum(FloatArray(1024),48000).all{it==0f})
    }
    @Test fun sound(){
        val flat=Tone(List(10){0},0,0,false)
        val f=Filters(flat,44100,2)
        assertEquals(32000,f.sample(32000,0).toInt())
        assertEquals(0,Filters(flat.copy(balance=100),44100,2).sample(300,0).toInt())
        val boost=Filters(flat.copy(bands=List(10){10}),44100,2)
        assertEquals(32767,boost.sample(32000,0).toInt())
        assertEquals(.5f,fadeFraction(500,1000),0f)
        assertEquals(0f,fadeFraction(0,0),0f)
        assertEquals(1f,fadeFraction(-1,1000),0f)
    }
    @Test fun estimate(){
        assertNull(playEstimate(14*MINUTE,3,75))
        assertNull(playEstimate(30*MINUTE,2,75))
        assertEquals(375*MINUTE,playEstimate(15*MINUTE,3,75))
    }
    @Test fun fullLayout(){
        assertTrue(playerWide(1097,686))
        assertFalse(playerWide(686,1097))
        assertFalse(playerWide(510,420))
    }
    @Test fun blurAndColor(){
        val flat=IntArray(12){0xff5588cc.toInt()}
        assertArrayEquals(flat,boxPass(boxPass(flat,4,3,8),3,4,8))
        assertEquals(0x5588cc,sleeveTone(flat))
        assertEquals(0x596f87,sleeveTone(intArrayOf()))
    }
    @Test fun seekBounds(){
        assertEquals(0L,positionAt(.5f,-1))
        assertEquals(15000L,positionAt(.25f,60000))
        assertEquals(60L,positionAt(2f,60))
    }
    @Test fun stage(){
        assertEquals(5,fullStyles.size)
        assertTrue(centeredPlayer(1,true))
        assertTrue(centeredPlayer(0,false))
        assertFalse(centeredPlayer(2,true))
        assertEquals(1f,barGain(.95f,180),0f)
        assertEquals(0f,barGain(-1f,80),0f)
    }
    @Test fun gestures(){
        assertEquals(Swipe.Ignore,swipeKind(.02f,.5f,100f,0f))
        assertEquals(Swipe.Queue,swipeKind(.4f,.9f,1f,-80f))
        assertEquals(Swipe.Next,swipeKind(.4f,.5f,-70f,2f))
        assertEquals(Swipe.Volume,swipeKind(.8f,.5f,0f,90f))
        assertFalse(idleReady(60000,0))
        assertTrue(idleReady(5000,5))
    }
    @Test fun backdrops(){
        val config=Backdrop(type=5,uri="content://test",shade=45,tint=false)
        assertEquals(config,readBackdrop(config.encode()))
        assertEquals(Backdrop(),readBackdrop("broken"))
        assertEquals(160,readBackdrop(config.copy(zoom=999).encode()).zoom)
        assertEquals(6,backgrounds.size)
    }
}
