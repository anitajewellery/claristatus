package com.claristatus.app.domain

import com.claristatus.app.data.model.CompressionPreset
import com.claristatus.app.data.model.VideoMetadata

/**
 * Pure domain rule engine implementing the 30-second WhatsApp status compression rule.
 *
 * Rules:
 * - Selected duration <= 30.0s: Target resolution up to 1080p FHD (3.5 Mbps target, 3.8 Mbps ceiling).
 * - Selected duration > 30.0s: Target resolution up to 720p HD (1.8 Mbps target, 2.0 Mbps ceiling).
 * - Never upscale source videos that are smaller than the preset ceiling.
 * - Enforce even-integer dimensions for hardware encoder compatibility.
 */
object TargetConfigResolver {

    const val THIRTY_SECONDS_MS = 30_000L

    // FHD Presets (Exact PureStatus WhatsApp Status Canvas: 1152 x 1920)
    const val STATUS_FHD_WIDTH = 1152
    const val STATUS_FHD_HEIGHT = 1920
    const val FHD_MAX_EDGE = 1920
    const val FHD_TARGET_BITRATE = 3_200_000 // 3.2 Mbps (calibrated so 30s clips stay ~12.5-13.5 MB, safely under WhatsApp 16MB re-encode trigger)
    const val FHD_MAX_BITRATE = 3_500_000    // 3.5 Mbps ceiling

    // HD Presets (WhatsApp HD Canvas: 768 x 1280)
    const val STATUS_HD_WIDTH = 768
    const val STATUS_HD_HEIGHT = 1280
    const val HD_MAX_EDGE = 1280
    const val HD_TARGET_BITRATE = 2_200_000  // 2.2 Mbps
    const val HD_MAX_BITRATE = 2_500_000     // 2.5 Mbps ceiling

    // Landscape Presets (Standard 16:9 Canvas)
    const val LANDSCAPE_FHD_WIDTH = 1920
    const val LANDSCAPE_FHD_HEIGHT = 1080
    const val LANDSCAPE_HD_WIDTH = 1280
    const val LANDSCAPE_HD_HEIGHT = 720

    /**
     * Resolves the compression preset according to the selected duration and source video dimensions.
     */
    fun resolvePreset(durationMs: Long, sourceMetadata: VideoMetadata? = null): CompressionPreset {
        // Unknown dimensions (0 from the retriever) must not cap the preset
        // at 0: treat them like absent metadata and let the quality ceiling
        // apply. The decoder still sees the real frame size at transcode.
        val maxSourceEdge = if (sourceMetadata != null && sourceMetadata.hasKnownDimensions) {
            maxOf(sourceMetadata.displayWidth, sourceMetadata.displayHeight)
        } else {
            Int.MAX_VALUE
        }

        return if (durationMs <= THIRTY_SECONDS_MS) {
            // Videos up to 30 seconds: 1080p maximum
            val effectiveEdge = minOf(FHD_MAX_EDGE, maxSourceEdge)
            val isFullFhd = effectiveEdge >= 1080

            CompressionPreset(
                maxEdge = effectiveEdge,
                targetBitrateBps = if (isFullFhd) FHD_TARGET_BITRATE else 2_200_000,
                maxBitrateBps = if (isFullFhd) FHD_MAX_BITRATE else 2_500_000,
                frameRate = 30.0f,
                iFrameIntervalSeconds = 1.0f,
                badgeLabel = if (isFullFhd) "1080p FHD" else "${effectiveEdge}p Native",
                description = "Optimized for maximum visual clarity under 30s"
            )
        } else {
            // Videos longer than 30 seconds: 720p maximum
            val effectiveEdge = minOf(HD_MAX_EDGE, maxSourceEdge)

            CompressionPreset(
                maxEdge = effectiveEdge,
                targetBitrateBps = HD_TARGET_BITRATE,
                maxBitrateBps = HD_MAX_BITRATE,
                frameRate = 30.0f,
                iFrameIntervalSeconds = 1.0f,
                badgeLabel = "720p HD",
                description = "Optimized to prevent WhatsApp server-side compression on clips > 30s"
            )
        }
    }

    /**
     * Forces dimension to the nearest smaller even integer to satisfy MediaCodec requirements.
     */
    fun makeEven(dimension: Int): Int {
        val positive = dimension.coerceAtLeast(2)
        return if (positive % 2 == 0) positive else positive - 1
    }

    /**
     * Calculates target display dimensions based on video orientation and max edge.
     *
     * In WhatsApp Status, mobile clients enforce a vertical 9:16 container. If a horizontal
     * video (width > 1280) is uploaded directly, WhatsApp mobile forcibly downscales it to 720p @ 1.6 Mbps.
     * By placing landscape videos into the standard vertical 9:16 canvas (1152x1920 FHD / 768x1280 HD)
     * using LAYOUT_SCALE_TO_FIT (letterboxing), WhatsApp mobile treats the video as a native Full HD status
     * and does NOT re-encode or downscale it, preserving full 1080p visual fidelity and 0% cropping.
     *
     * The canvas depends only on [maxEdge], so unknown source dimensions
     * (0x0) are safe here and still yield a positive-size canvas.
     */
    fun calculateTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxEdge: Int
    ): Pair<Int, Int> {
        return if (maxEdge >= 1920) {
            Pair(STATUS_FHD_WIDTH, STATUS_FHD_HEIGHT) // 1152 x 1920
        } else {
            Pair(STATUS_HD_WIDTH, STATUS_HD_HEIGHT)   // 768 x 1280
        }
    }
}
