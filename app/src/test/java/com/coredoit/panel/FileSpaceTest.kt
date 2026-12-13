package com.coredoit.panel

import java.io.ByteArrayInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FileSpaceTest {
    private fun entry(id:String,bytes:Long,folder:String="Download",name:String=id) =
        SpaceEntry("content://test/$id",name,folder,bytes)

    @Test fun largeFilesUseDecimalThresholdAndOneUriPerFile() {
        val file=entry("one",100_000_000L)
        val bigger=entry("two",3_010_000_000L,"Movies")
        val index=FileIndex(listOf(file,file.copy(folder="Pictures"),entry("small",99_999_999L,"Download/nested"),bigger))
        assertEquals(listOf(bigger,file),index.large)
        assertEquals(3,index.count)
        assertEquals(3_209_999_999L,index.bytes)
        assertEquals(index.bytes,index.folders.sumOf { it.bytes })
        assertEquals(listOf("Movies","Download"),index.folders.map { it.name })
        assertEquals(2,index.folders.last().count)
    }

    @Test fun reviewIsCaseInsensitiveAndNotAnotherTotal() {
        val index=FileIndex(listOf(entry("movie.mp4",400_000_000L),entry("image.Iso",256_000_000L),
            entry("install.APK",40L),entry("record.tmp",9L),entry("apk",2L),entry("download.part",0L)))
        assertEquals(listOf(ReviewType.Archive,ReviewType.Installer,ReviewType.Temporary),index.review.map{it.review})
        assertEquals(2,index.large.size)
        assertEquals(656_000_051L,index.bytes)
    }

    @Test fun unknownAndOverflowingMetadataNeverBecomeZeroSizedDuplicates() {
        val index=FileIndex(listOf(entry("a",55),entry("b",-1),entry("c",Long.MAX_VALUE),
            entry("e",0),entry("f",0)))
        assertEquals(2,index.ignored)
        assertEquals(55L,index.bytes)
        assertEquals(0,index.plan.candidates)
    }

    @Test fun planSkipsOversizedGroupsKeepsWholePairsAndHonorsLimits() {
        val files=listOf(entry("a",90),entry("b",90),entry("c",20),entry("d",20),
            entry("e",5),entry("f",5),entry("g",5),entry("h",1))
        val plan=planMatches(files+files,byteLimit=52,fileLimit=4)
        assertEquals(7,plan.candidates)
        assertEquals(listOf("c","d","e","f"),plan.entries.map { it.name })
        assertEquals(50L,plan.bytes)
        assertTrue(planMatches(files,byteLimit=9).entries.isEmpty())
        assertTrue(planMatches(files,fileLimit=1).entries.isEmpty())
    }

    @Test fun onlyMatchingFullStreamsCountAsDuplicates()=runBlocking {
        val input=listOf("a","b","c","d","e","f","g").map { entry(it,3) }+entry("unique",1)
        val plan=FileIndex(input).plan
        val result=matchFiles(plan,{ file ->
            when(file.name) {
                "a","b","c" -> "abc".byteInputStream()
                "d" -> "abd".byteInputStream()
                "e" -> "ab".byteInputStream()
                "f" -> "abcd".byteInputStream()
                "g" -> throw IOException()
                else -> error("single size should not be opened")
            }
        })
        assertEquals(3,result.failed)
        assertEquals(listOf("a","b","c"),result.groups.single().members.map { it.name })
        assertEquals(6L,result.redundant)
    }

    @Test fun verifiesEveryChunkAndReportsProgress()=runBlocking {
        val source=ByteArray(160_000) { (it % 97).toByte() }
        val files=listOf("one","two","different").map { entry(it,source.size.toLong()) }
        var read=0L
        val done=matchFiles(planMatches(files),{ file ->
            ByteArrayInputStream(if(file.name=="different") source.copyOf().apply { this[lastIndex]++ } else source)
        }) { _,bytes-> assertTrue(bytes>=read); read=bytes }
        assertEquals(480_000L,read)
        assertEquals(160_000L,done.redundant)
    }

    @Test fun cancellationClosesTheActiveStreamWithoutOpeningOthers()=runBlocking {
        val plan=planMatches(listOf(entry("a",5),entry("b",5)))
        var closed=false
        var opens=0
        try {
            matchFiles(plan,{
                opens++
                object:ByteArrayInputStream(ByteArray(5)) {
                    override fun close() { closed=true; super.close() }
                }
            }) { _,_ -> throw CancellationException("cancelled") }
            fail("cancellation must not be classified as an inaccessible file")
        } catch(_:CancellationException) {
            assertTrue(closed)
            assertEquals(1,opens)
        }
    }
}
