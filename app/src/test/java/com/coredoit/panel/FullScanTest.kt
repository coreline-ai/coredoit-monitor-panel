package com.coredoit.panel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FullScanTest {
    private val full=MediaAccess(true,true,true,false)
    private val none=MediaAccess(false,false,false,false)
    private val fixture=ScanStep("저장공간 구성","합계",ScanStatus.COMPLETE)

    private fun apps(skipped:Int=0):AppSpaceView.Result {
        val pkg=SpacePackage(101,"private.id","private-label",false,0,null)
        val app=AppSpaceRow(AppSpaceOwner(listOf(pkg),null),AppSpaceBytes(5,2_000_000_000,100_000_000))
        return AppSpaceView.Result(listOf(app),0,skipped,false)
    }

    private fun read(size:Long=100_000_000L,partial:Boolean=false):SpaceRead {
        val entries=listOf(
            SpaceEntry("private-uri","private-photo.jpg","private-folder",size),
            SpaceEntry("private-uri-2","private-song.mp3","private-subfolder",1000L)
        )
        val media=IndexedMedia().apply {
            include("image/jpeg",size)
            include("audio/mpeg",1000L)
        }
        return SpaceRead(FileIndex(entries,partial),media=media)
    }

    @Test fun boundedPassProducesOnlyAggregateSummaries() = runBlocking {
        val results=mutableListOf<ScanStep>()
        val caller=Thread.currentThread()
        var filesScanned=0
        scanSections({ fixture },{ apps() },{
            UsageView.Stats(listOf(UsageLine("private.id",MINUTE*3,2)),emptyMap(),0,MINUTE*4)
        },{
            filesScanned++
            full to read()
        }) {
            assertSame(caller,Thread.currentThread())
            results.add(it)
        }
        assertEquals(SCAN_STEP_COUNT,results.size)
        assertEquals(results.size,results.distinctBy { it.title }.size)
        assertEquals(1,filesScanned)
        assertTrue(results.all { it.status==ScanStatus.COMPLETE })
        assertTrue(results[1].summary.contains("2.1 GB"))
        assertTrue(results[2].summary.contains("3분"))
        assertTrue(results[3].summary.contains("2개"))
        assertTrue(results[4].summary.contains("사진 100.0 MB"))
        assertTrue(results[4].summary.contains("오디오 1.0 KB"))
        // Two suggestions about one app and one about the file group.
        assertTrue(results.last().summary.contains("앱 2건 · 파일 1건"))
        assertFalse(results.toString().contains("private"))
    }

    @Test fun deniedScopesAreNotReportedAsEmptySuccess() = runBlocking {
        val results=mutableListOf<ScanStep>()
        scanSections({ fixture },{ AppSpaceView.NoAccess },{ UsageView.Denied },
            { none to SpaceRead() }) { results.add(it) }
        assertEquals(SCAN_STEP_COUNT,results.size)
        assertTrue(results.drop(1).all { it.status==ScanStatus.BLOCKED })
    }

    @Test fun limitedMediaAndSkippedUidsArePartialThroughReview() = runBlocking {
        val results=mutableListOf<ScanStep>()
        scanSections({ fixture },{ apps(2) },{ UsageView.Denied },
            { MediaAccess(false,false,false,true) to read() }) { results.add(it) }
        assertEquals(ScanStatus.PARTIAL,results[1].status)
        assertTrue(results[1].summary.contains("2개 제외"))
        assertTrue(results.takeLast(3).all { it.status==ScanStatus.PARTIAL })
        assertFalse(results[4].summary.contains("오디오"))
    }

    @Test fun unknownLengthsAndCappedIndexesStayPartial() = runBlocking {
        for(input in listOf(read(-1),read(partial=true))) {
            val results=mutableListOf<ScanStep>()
            scanSections({ fixture },{ apps() },{ UsageView.Denied },{ full to input }) { results.add(it) }
            assertTrue(results.takeLast(3).all { it.status==ScanStatus.PARTIAL })
            if(input.index!!.ignored>0) assertTrue(results[4].summary.contains("사진 미상"))
        }
    }

    @Test fun unavailableSourceStillAllowsSuggestionsFromOtherSource() = runBlocking {
        val results=mutableListOf<ScanStep>()
        scanSections({ fixture },{ error("private") },{ throw SecurityException("private") },
            { full to read() }) { results.add(it) }
        assertEquals(ScanStatus.FAILED,results[1].status)
        assertEquals(ScanStatus.BLOCKED,results[2].status)
        assertEquals(ScanStatus.PARTIAL,results.last().status)
        assertTrue(results.last().summary.contains("파일 1건"))
        assertFalse(results.toString().contains("private"))
    }

    @Test fun providerFailureDoesNotInventAnEmptyReview() = runBlocking {
        val results=mutableListOf<ScanStep>()
        scanSections({ fixture },{ AppSpaceView.Failed },{ UsageView.Error },
            { full to SpaceRead(note="private") }) { results.add(it) }
        assertTrue(results.drop(1).all { it.status==ScanStatus.FAILED })
        assertFalse(results.toString().contains("private"))
    }

    @Test fun cancellationStopsFurtherQueriesAndCallbacks() = runBlocking {
        val results=mutableListOf<ScanStep>()
        try {
            scanSections({ fixture },{ throw CancellationException() },{ error("unexpected") },
                { error("unexpected") }) { results.add(it) }
            fail("Cancellation swallowed")
        } catch (_:CancellationException) {
            assertEquals(listOf(fixture),results)
        }
    }
}
