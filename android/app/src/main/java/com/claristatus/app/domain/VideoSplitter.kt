package com.claristatus.app.domain

import com.claristatus.app.data.model.SplitSegment
import com.claristatus.app.data.model.TrimRange

/**
 * Handles video duration limits and calculates consecutive 30-second split intervals for WhatsApp Status.
 */
object VideoSplitter {

    /**
     * Maximum allowed input video duration (4 minutes / 240 seconds).
     * Prevents thermal throttling, memory exhaustion, and WhatsApp spam.
     */
    const val MAX_SUPPORTED_DURATION_MS = 240_000L // 4 minutes

    /**
     * Standard WhatsApp status slice duration (30 seconds).
     */
    const val SEGMENT_DURATION_MS = 30_000L

    /**
     * Verifies if the source video duration is within the 4-minute limit.
     */
    fun isDurationSupported(durationMs: Long): Boolean {
        return durationMs in 1L..MAX_SUPPORTED_DURATION_MS
    }

    /**
     * Calculates consecutive segments within an arbitrary trimmed range.
     * E.g. trimmed range [10s..85s] with 30s slices -> [10..40s, 40..70s, 70..85s].
     * If an intro animation is enabled (e.g. 5.0s), Part 1 budgets (30s - 5s = 25s) of video
     * so that the stitched Part 1 status clip never exceeds the 30.0s status limit.
     */
    fun calculateSplitsForRange(
        range: TrimRange,
        segmentDurationMs: Long = SEGMENT_DURATION_MS,
        introDurationMs: Long = 0L
    ): List<SplitSegment> {
        val duration = range.durationMs
        if (duration <= 0L) return emptyList()

        val stepMs = segmentDurationMs.coerceAtLeast(5_000L)
        val segments = mutableListOf<SplitSegment>()
        var currentStart = range.startMs
        var partIndex = 1

        while (currentStart < range.endMs) {
            val remainingMs = range.endMs - currentStart
            // If remaining tail duration is less than 1.5 seconds, merge into previous segment
            // to avoid awkward 1-frame or ultra-short secondary clips
            if (remainingMs < 1_500L && segments.isNotEmpty()) {
                val last = segments.removeAt(segments.size - 1)
                segments.add(
                    last.copy(
                        trimRange = TrimRange(startMs = last.trimRange.startMs, endMs = range.endMs)
                    )
                )
                break
            }

            val currentStep = if (partIndex == 1 && introDurationMs > 0L) {
                (stepMs - introDurationMs).coerceAtLeast(1_000L)
            } else {
                stepMs
            }

            val currentEnd = minOf(currentStart + currentStep, range.endMs)
            segments.add(
                SplitSegment(
                    partIndex = partIndex,
                    totalParts = 0,
                    trimRange = TrimRange(startMs = currentStart, endMs = currentEnd),
                    hasIntroAnimation = (partIndex == 1 && introDurationMs > 0L)
                )
            )
            currentStart = currentEnd
            partIndex++
        }

        val totalCount = segments.size
        return segments.map { it.copy(totalParts = totalCount) }
    }

    /**
     * Calculates consecutive segments from a video's total duration.
     */
    fun calculateSplits(
        totalDurationMs: Long,
        segmentDurationMs: Long = SEGMENT_DURATION_MS,
        introDurationMs: Long = 0L
    ): List<SplitSegment> {
        val effectiveDuration = totalDurationMs.coerceAtMost(MAX_SUPPORTED_DURATION_MS)
        return calculateSplitsForRange(TrimRange(0L, effectiveDuration), segmentDurationMs, introDurationMs)
    }
}
