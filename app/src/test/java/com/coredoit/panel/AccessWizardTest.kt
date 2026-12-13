package com.coredoit.panel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AccessWizardTest {
    private val none=MediaAccess(false,false,false,false)

    @Test fun legacyStorageIsASingleOptionalGrant() {
        for (sdk in 29..32) {
            assertEquals(listOf(AccessStep.Apps,AccessStep.Storage),accessSteps(sdk))
        }
        val access=AnalysisAccess(false, MediaAccess(true,true,true,false))
        assertEquals(AccessLevel.Full,access.level(AccessStep.Storage))
        assertEquals(AccessLevel.None,access.level(AccessStep.Apps))
        assertEquals("01110",access.key)
    }

    @Test fun granularGrantsKeepAudioSeparateFromPhotosAndVideos() {
        for (sdk in 33..36) {
            assertEquals(listOf(AccessStep.Apps,AccessStep.Visual,AccessStep.Audio),accessSteps(sdk))
        }
        val photos=AnalysisAccess(true,none.copy(images=true))
        val movies=AnalysisAccess(true,none.copy(movies=true))
        assertEquals(AccessLevel.Photos,photos.level(AccessStep.Visual))
        assertEquals(AccessLevel.Videos,movies.level(AccessStep.Visual))
        assertEquals(AccessLevel.None,photos.level(AccessStep.Audio))
        assertNotEquals(photos.key,movies.key)
        assertNotEquals(photos.key,photos.copy(usage=false).key)
        val audio=AnalysisAccess(true,none.copy(audio=true))
        assertEquals(AccessLevel.Full,audio.level(AccessStep.Audio))
        assertEquals(AccessLevel.None,audio.level(AccessStep.Visual))
        assertEquals("10010",audio.key)
    }

    @Test fun selectedPhotosAreNotUnrestrictedMediaAccess() {
        val picked=none.copy(partial=true)
        val selected=AnalysisAccess(false,picked)
        assertEquals(AccessLevel.Selected,selected.level(AccessStep.Visual))
        assertEquals("00001",selected.key)
        val mixed=selected.copy(media=picked.copy(movies=true))
        assertEquals(AccessLevel.Mixed,mixed.level(AccessStep.Visual))
        assertEquals("00101",mixed.key)
        val all=selected.copy(media=picked.copy(images=true,movies=true))
        assertEquals(AccessLevel.Full,all.level(AccessStep.Visual))
        assertEquals("01100",all.key)
    }

    @Test fun unavailableChecksDoNotGrantAccess() {
        val unsupported=AnalysisAccess(null,null)
        val denied=AnalysisAccess(false,none)
        AccessStep.entries.forEach {
            assertEquals(AccessLevel.Unknown,unsupported.level(it))
            assertEquals(AccessLevel.None,denied.level(it))
        }
        assertEquals("00000",unsupported.key)
        assertEquals("00000",denied.key)
    }
}
