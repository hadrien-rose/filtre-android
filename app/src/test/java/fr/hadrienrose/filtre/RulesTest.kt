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

    @Test fun raw() {
        assertTrue(Rules.isCameraRaw("DCIM/Camera/", "image/x-adobe-dng", "PXL_1.RAW-02.ORIGINAL.dng"))
        assertTrue(Rules.isCameraRaw("DCIM/Camera/raw/", null, "PXL_1.dng"))
        assertFalse(Rules.isCameraRaw("DCIM/Camera/", "image/jpeg", "PXL_1.RAW-01.MP.COVER.jpg"))
        assertFalse(Rules.isCameraRaw("Download/", "image/x-adobe-dng", "a.dng"))
        val now = 100L * Rules.DAY_MS
        assertTrue(Rules.isOlderThan(now - 31 * Rules.DAY_MS, 0, now, 30))
        assertFalse(Rules.isOlderThan(now - 29 * Rules.DAY_MS, 0, now, 30))
        assertTrue(Rules.isOlderThan(0, (now - 40 * Rules.DAY_MS) / 1000, now, 30))
        assertFalse(Rules.isOlderThan(0, 0, now, 30))
    }

    @Test fun versions() {
        assertTrue(Rules.isNewer(102, 101))
        assertTrue(Rules.isReleaseApk("https://github.com/hadrien-rose/filtre-android/releases/download/v1.0.3/filtre-1.0.3.apk"))
        assertFalse(Rules.isReleaseApk("https://github.com/hadrien-rose/pim-android/releases/download/v1/a.apk"))
        assertFalse(Rules.isReleaseApk("https://github.com/hadrien-rose/filtre-android/releases/download/../x.apk"))
    }
}
