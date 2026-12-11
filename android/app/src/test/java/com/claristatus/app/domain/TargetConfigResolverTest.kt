package com.claristatus.app.domain

import android.net.Uri
import com.claristatus.app.data.model.CompressionPreset
import com.claristatus.app.data.model.VideoMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetConfigResolverTest {

    @Test
    fun `when duration is exactly 30 seconds, resolves 1080p FHD preset`() {
        val preset = TargetConfigResolver.resolvePreset(durationMs = 30_000L)
        assertEquals(1920, preset.maxEdge)
        assertEquals(TargetConfigResolver.FHD_TARGET_BITRATE, preset.targetBitrateBps)
        assertEquals(TargetConfigResolver.FHD_MAX_BITRATE, preset.maxBitrateBps)
        assertEquals("1080p FHD", preset.badgeLabel)
    }

    @Test
    fun `when duration is 29 seconds, resolves 1080p FHD preset`() {
        val preset = TargetConfigResolver.resolvePreset(durationMs = 29_000L)
        assertEquals(1920, preset.maxEdge)
        assertEquals(TargetConfigResolver.FHD_TARGET_BITRATE, preset.targetBitrateBps)
    }

    @Test
    fun `when duration exceeds 30 seconds by 1 ms, resolves 720p HD preset`() {
        val preset = TargetConfigResolver.resolvePreset(durationMs = 30_001L)
        assertEquals(1280, preset.maxEdge)
        assertEquals(TargetConfigResolver.HD_TARGET_BITRATE, preset.targetBitrateBps)
        assertEquals("720p HD", preset.badgeLabel)
    }

    @Test
    fun `when duration is 60 seconds, resolves 720p HD preset`() {
        val preset = TargetConfigResolver.resolvePreset(durationMs = 60_000L)
        assertEquals(1280, preset.maxEdge)
        assertEquals(TargetConfigResolver.HD_TARGET_BITRATE, preset.targetBitrateBps)
        assertEquals(TargetConfigResolver.HD_MAX_BITRATE, preset.maxBitrateBps)
    }

    @Test
    fun `when source video is 720p and duration under 30s, does not upscale`() {
        val metadata = VideoMetadata(
            uri = null,
            durationMs = 15_000L,
            rawWidth = 1280,
            rawHeight = 720
        )
        val preset = TargetConfigResolver.resolvePreset(durationMs = 15_000L, sourceMetadata = metadata)
        assertEquals(1280, preset.maxEdge) // Preserves 1280 without upscaling to 1920
    }

    @Test
    fun `makeEven forces odd numbers to preceding even integer`() {
        assertEquals(1080, TargetConfigResolver.makeEven(1080))
        assertEquals(1078, TargetConfigResolver.makeEven(1079))
        assertEquals(720, TargetConfigResolver.makeEven(721))
        assertEquals(2, TargetConfigResolver.makeEven(1))
    }

    @Test
    fun `calculateTargetDimensions correctly formats portrait to 1152x1920 status canvas`() {
        // 4K portrait: 2160x3840 -> PureStatus WhatsApp Status canvas (1152x1920)
        val (w, h) = TargetConfigResolver.calculateTargetDimensions(
            srcWidth = 2160,
            srcHeight = 3840,
            maxEdge = 1920
        )
        assertEquals(1152, w)
        assertEquals(1920, h)
        assertTrue(w % 2 == 0)
        assertTrue(h % 2 == 0)
    }

    @Test
    fun `calculateTargetDimensions correctly formats landscape to standard HD 768x1280 canvas`() {
        // 4K landscape: 3840x2160 -> max edge 1280 -> HD status canvas (768x1280)
        val (w, h) = TargetConfigResolver.calculateTargetDimensions(
            srcWidth = 3840,
            srcHeight = 2160,
            maxEdge = 1280
        )
        assertEquals(768, w)
        assertEquals(1280, h)
        assertTrue(w % 2 == 0)
        assertTrue(h % 2 == 0)
    }

    @Test
    fun `calculateTargetDimensions correctly formats landscape to standard FHD 1152x1920 canvas`() {
        // 4K landscape: 3840x2160 -> max edge 1920 -> FHD status canvas (1152x1920)
        val (w, h) = TargetConfigResolver.calculateTargetDimensions(
            srcWidth = 3840,
            srcHeight = 2160,
            maxEdge = 1920
        )
        assertEquals(1152, w)
        assertEquals(1920, h)
        assertTrue(w % 2 == 0)
        assertTrue(h % 2 == 0)
    }

    @Test
    fun `effective bitrate enforces the max cap`() {
        val capped = CompressionPreset(
            maxEdge = 1920,
            targetBitrateBps = 5_000_000,
            maxBitrateBps = 3_500_000,
            badgeLabel = "test",
            description = "test"
        )
        assertEquals(3_500_000, capped.effectiveBitrateBps)

        val uncapped = capped.copy(targetBitrateBps = 3_200_000)
        assertEquals(3_200_000, uncapped.effectiveBitrateBps)
    }

    @Test
    fun `current presets target below cap so enforcement changes nothing`() {
        val fhd = TargetConfigResolver.resolvePreset(durationMs = 30_000L)
        assertEquals(fhd.targetBitrateBps, fhd.effectiveBitrateBps)
        val hd = TargetConfigResolver.resolvePreset(durationMs = 60_000L)
        assertEquals(hd.targetBitrateBps, hd.effectiveBitrateBps)
    }
}
