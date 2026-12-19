package fr.hadrienrose.filtre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test fun photosDeLAppareil() {
        assertTrue(Rules.isCameraPhoto("DCIM/Camera/", "image/jpeg", "PXL_20261219_142121078.jpg"))
        assertTrue(Rules.isCameraPhoto("DCIM/Camera", "image/jpeg", "PXL_20261219_103156670.PORTRAIT.jpg"))
        assertFalse(Rules.isCameraPhoto("Pictures/Filtré/", "image/jpeg", "PXL_1_filtre.jpg"))
        assertFalse(Rules.isCameraPhoto("DCIM/Camera/", "image/jpeg", "PXL_1_filtre.jpg"))
        assertFalse(Rules.isCameraPhoto("Pictures/Screenshots/", "image/png", "Screenshot.png"))
        assertFalse(Rules.isCameraPhoto("DCIM/Camera/", "image/x-adobe-dng", "PXL_1.RAW-01.dng"))
        assertFalse(Rules.isCameraPhoto("DCIM/Camera/Sub/", "image/jpeg", "a.jpg"))
        assertFalse(Rules.isCameraPhoto(null, "image/jpeg", "a.jpg"))
    }

    @Test fun nomDeLaCopie() {
        assertEquals("PXL_20261219_142121078_filtre.jpg", Rules.outputName("PXL_20261219_142121078.jpg"))
        assertEquals("PXL_1.PORTRAIT_filtre.jpg", Rules.outputName("PXL_1.PORTRAIT.jpg"))
        assertEquals("sansext_filtre.jpg", Rules.outputName("sansext"))
    }

    @Test fun nouvelles() {
        assertTrue(Rules.isNew(1000, 900, 5, setOf(1, 2)))
        assertFalse(Rules.isNew(800, 900, 5, emptySet()))
        assertFalse(Rules.isNew(1000, 900, 2, setOf(1, 2)))
        assertEquals(500, Rules.trimDone((1L..800L).toList()).size)
        assertEquals(800L, Rules.trimDone((1L..800L).toList()).last())
    }

    @Test fun versions() {
        assertTrue(Rules.isNewer(102, 101))
        assertTrue(Rules.isReleaseApk("https://github.com/hadrien-rose/filtre-android/releases/download/v1.0.3/filtre-1.0.3.apk"))
        assertFalse(Rules.isReleaseApk("https://github.com/hadrien-rose/pim-android/releases/download/v1/a.apk"))
        assertFalse(Rules.isReleaseApk("https://github.com/hadrien-rose/filtre-android/releases/download/../x.apk"))
    }
}
