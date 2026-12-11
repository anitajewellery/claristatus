package com.claristatus.app.data.model

/**
 * Encapsulates codec parameters and resolution targets chosen by the 30-second rule engine.
 */
data class CompressionPreset(
    val maxEdge: Int,
    val targetBitrateBps: Int,
    val maxBitrateBps: Int,
    val frameRate: Float = 30.0f,
    val iFrameIntervalSeconds: Float = 1.0f,
    val badgeLabel: String,
    val description: String
) {
    /**
     * Bitrate actually requested from the encoder: the target, capped
     * by [maxBitrateBps]. Media3 1.5's VideoEncoderSettings has no
     * separate max-bitrate knob, so the cap is enforced here, at the
     * one value handed to the encoder, instead of existing only as an
     * unenforced preset field. Current presets all target below their
     * cap (3.2/3.5 Mbps FHD, 2.2/2.5 Mbps HD), so enforcing it does
     * not change today's output quality; it only stops a future or
     * misconfigured preset from requesting above its stated ceiling.
     */
    val effectiveBitrateBps: Int
        get() = minOf(targetBitrateBps, maxBitrateBps)

    /**
     * Estimates output file size in megabytes based on selected duration and target bitrate + 128k audio.
     */
    fun estimateOutputSizeMb(durationMs: Long): Float {
        val totalBitsPerSecond = effectiveBitrateBps + 128_000L
        val totalBytes = (totalBitsPerSecond * (durationMs / 1000.0f)) / 8.0f
        return totalBytes / (1024.0f * 1024.0f)
    }
}
