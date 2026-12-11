package com.claristatus.app.domain

import com.claristatus.app.data.model.EditSettings
import com.claristatus.app.data.model.FilterPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM checks for the optional edit step's settings and the
 * intermediate sizing/wrapping helpers. The Media3 export itself
 * needs a device/emulator and is covered by the CI APK build plus
 * on-phone testing, not by these unit tests.
 */
class EditSettingsTest {

    @Test
    fun defaultSettingsAreIdentity() {
        assertTrue(EditSettings().isIdentity)
        assertEquals("", EditSettings().summary())
    }

    @Test
    fun anyToolMakesSettingsNonIdentity() {
        assertFalse(EditSettings(textOverlay = "Hello").isIdentity)
        assertFalse(EditSettings(speed = 1.5f).isIdentity)
        assertFalse(EditSettings(filter = FilterPreset.VIVID).isIdentity)
        // Blank text alone is still identity: no overlay is rendered.
        assertTrue(EditSettings(textOverlay = "   ").isIdentity)
    }

    @Test
    fun effectiveDurationFollowsSpeed() {
        assertEquals(60_000L, EditSettings(speed = 1.0f).effectiveDurationMs(60_000L))
        assertEquals(30_000L, EditSettings(speed = 2.0f).effectiveDurationMs(60_000L))
        assertEquals(120_000L, EditSettings(speed = 0.5f).effectiveDurationMs(60_000L))
        assertEquals(40_000L, EditSettings(speed = 1.5f).effectiveDurationMs(60_000L))
    }

    @Test
    fun summaryListsActiveTools() {
        val settings = EditSettings(
            textOverlay = "Hi",
            speed = 1.5f,
            filter = FilterPreset.WARM
        )
        assertEquals("Warm • 1.5x • Text", settings.summary())
        assertEquals("2x", EditSettings.speedLabel(2.0f))
        assertEquals("0.75x", EditSettings.speedLabel(0.75f))
    }

    @Test
    fun cappedDimensionsOnlyCapOversizedSources() {
        // At or under the cap, and unknown sizes, need no scaling.
        assertNull(Media3EditExporter.cappedDimensions(1080, 1920))
        assertNull(Media3EditExporter.cappedDimensions(0, 0))
        // 4K portrait caps to a 1920 long edge, aspect preserved.
        assertEquals(Pair(1080, 1920), Media3EditExporter.cappedDimensions(2160, 3840))
        // Landscape caps the same way.
        assertEquals(Pair(1920, 1080), Media3EditExporter.cappedDimensions(3840, 2160))
    }

    @Test
    fun wrapTextKeepsLinesWithinLimit() {
        val wrapped = Media3EditExporter.wrapText(
            "a longer caption that should wrap onto more lines",
            Media3EditExporter.MAX_CHARS_PER_LINE
        )
        assertTrue(wrapped.lines().size > 1)
        assertTrue(
            wrapped.lines().all { it.length <= Media3EditExporter.MAX_CHARS_PER_LINE }
        )
        assertEquals("short", Media3EditExporter.wrapText("short", 20))
    }
}
