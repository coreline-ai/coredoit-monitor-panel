package com.coredoit.panel

import org.junit.Assert.*
import org.junit.Test

class StorageToolsTest {
    private val now=1_800_000_000_000L
    private fun file(id:String,size:Long=1024L,time:Long?=null)=
        SpaceEntry("content://test/$id",id,"private/sub",size,time)

    @Test fun treemapAreaTracksVolumeAndNeverOverlaps() {
        val storage=listOf(1L,55L,0L,223L,17L,2L,1000L)
        for(aspect in listOf(.6,1.0,3.9)) {
            val cells=volumeMap(storage,aspect)
            assertEquals(storage.count { it>0 },cells.size)
            assertEquals(1.0,cells.sumOf { it.width*it.height },1e-9)
            cells.forEachIndexed { i,a ->
                assertTrue(a.x>=0 && a.y>=0 && a.width>0 && a.height>0)
                assertTrue(a.x+a.width<=1.00001 && a.y+a.height<=1.00001)
                assertEquals(storage[a.index].toDouble()/storage.sum(),a.width*a.height,1e-9)
                cells.drop(i+1).forEach { b ->
                    assertTrue(a.x+a.width<=b.x+1e-9 || b.x+b.width<=a.x+1e-9 ||
                        a.y+a.height<=b.y+1e-9 || b.y+b.height<=a.y+1e-9)
                }
            }
        }
    }

    @Test fun noRectanglesForMissingOrConflictingData() {
        assertTrue(volumeMap(listOf(1L,0L,-1L),1.0).isEmpty())
        assertTrue(volumeMap(listOf(1L),Double.NaN).isEmpty())
        assertTrue(volumeMap(listOf(0L,0L),1.0).isEmpty())
        assertEquals(VolumeCell(1,0.0,0.0,1.0,1.0),volumeMap(listOf(0L,1L),3.0).single())
    }

    @Test fun thresholdsUseDecimalInclusiveSizesSortedLargestFirst() {
        val entries=listOf(99_999_999L,100_000_000L,499_999_999L,500_000_000L,
            999_999_999L,1_000_000_000L,4_999_999_999L,5_000_000_000L)
        val index=FileIndex(entries.map { file(it.toString(),it) })
        assertEquals(listOf(7,5,3,1),FileThreshold.entries.map { index.atLeast(it).size })
        FileThreshold.entries.forEach { threshold ->
            assertEquals(threshold.bytes,index.atLeast(threshold).last().bytes)
        }
    }

    @Test fun datesAreNormalizedWithoutOverflowOrFutureAttribution() {
        assertEquals(now,modifiedTime(now/1000,true,now))
        assertEquals(now-100,modifiedTime(now-100,false,now))
        assertNull(modifiedTime(0,true,now))
        assertNull(modifiedTime(null,false,now))
        assertNull(modifiedTime(Long.MAX_VALUE,true,now))
        assertNull(modifiedTime(now+1,false,now))
    }

    @Test fun ageExcludesUnknownFutureOrRecentTimestamps() {
        val cutoff=now-90*FILE_DAY_MS
        val files=listOf(file("exact",10,cutoff),file("recent",30,cutoff+1),
            file("a",20,null),file("b",20,0),file("future",20,now+1),file("old",60,cutoff-1))
        val index=FileIndex(files)
        assertEquals(3,index.unknownDates(now))
        assertEquals(listOf("old","exact"),index.unchanged(90,now).map { it.name })
        assertTrue(index.unchanged(365,now).isEmpty())
    }

    @Test fun candidateRequiresAllDatesAndAUniqueOldestEntry() {
        val older=file("prior",time=now-200)
        val newer=file("later",time=now)
        assertEquals(older,FileMatch(listOf(newer,older)).earliestCandidate(now))
        for(other in listOf(null,0L,now+1,older.modifiedAt)) {
            assertNull(FileMatch(listOf(newer,older,file("other",time=other))).earliestCandidate(now))
        }
    }

    @Test fun metadataBudgetStopsEnumerationAndExposesPartialState() {
        val one=file("one")
        val cost=metadataCost(one.uri,one.name,one.folder)
        val budget=IndexBudget(cost)
        assertTrue(budget.reserve(one.uri,one.name,one.folder))
        assertFalse(budget.reserve("two","",""))
        assertTrue(budget.limited)
        val index=FileIndex(listOf(one,one),memoryLimited=budget.limited)
        assertTrue(index.partial)
        assertEquals(cost,index.estimatedBytes)
        assertFalse(IndexBudget().reserve("ok","X".repeat(1025),"ok"))
    }

    @Test fun duplicateQueueCountsAllPairsBeyondItsWorkLimit() {
        val files=listOf(file("a",10),file("b",10),file("c",5),file("d",5),
            file("e",5),file("unused",1))
        val plan=planMatches(files,fileLimit=2)
        assertEquals(5,plan.candidates)
        assertEquals(listOf("a","b"),plan.entries.map { it.name })
        assertEquals(20L,plan.bytes)
    }

    @Test fun reviewGradesSeparateBackupSensitiveDataAndOnlyLinkSingleApps() {
        val pkg=SpacePackage(1,"org.test.user","user",false,0,null)
        val single=AppSpaceRow(AppSpaceOwner(listOf(pkg),null),AppSpaceBytes(4,2_000_000_000,200_000_000))
        val shared=single.copy(owner=AppSpaceOwner(listOf(pkg,pkg.copy(id="org.test.other")),null))
        val index=FileIndex(listOf(file("item.apk"),file("item.iso"),file("video.part"),file("photo",120_000_000)))
        val lines=spaceSuggestions(listOf(single),index)
        assertTrue(spaceSuggestions(listOf(shared),null).isEmpty())
        assertEquals(listOf(ReviewGrade.Backup,ReviewGrade.Cache),lines.filter { it.packageName==pkg.id }.map { it.grade })
        val files=lines.filter { it.packageName==null }
        assertEquals(ReviewGrade.Keep,files.single { it.name==ReviewType.Temporary.label }.grade)
        assertEquals(ReviewGrade.Check,files.single { it.name==ReviewType.Installer.label }.grade)
        assertEquals(2,files.count { it.grade==ReviewGrade.Backup })
        assertTrue(files.none { it.name.contains("private") || it.name.contains("item.") })
    }
}
