package com.claristatus.app.data.model

/**
 * Optional pre-convert edit step (native Media3 subset).
 *
 * This is a small, original tool set built on AndroidX Media3
 * Transformer effects that are already a dependency of the app:
 * a static text overlay, a constant speed change, and colour/filter
 * presets. It is inspired by the tool list of full editors such as
 * CapCraft; no CapCraft code is used or copied.
 *
 * The edit step is always optional. When [isIdentity] is true the
 * quick convert + post path runs on the picked video exactly as
 * before. When it is not, the editor first exports a high-bitrate
 * intermediate file and the existing Status conversion pipeline then
 * converts that intermediate with its unchanged presets.
 */
enum class FilterPreset(val label: String) {
    NONE("None"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    MONO("Mono"),
    FADE("Fade")
}

/** Vertical placement of the static text overlay. */
enum class TextOverlayPosition(val label: String) {
    TOP("Top"),
    CENTER("Center"),
    BOTTOM("Bottom")
}

data class EditSettings(
    val textOverlay: String = "",
    val textPosition: TextOverlayPosition = TextOverlayPosition.BOTTOM,
    /** Constant playback speed multiplier; 1.0 is unchanged. */
    val speed: Float = 1.0f,
    val filter: FilterPreset = FilterPreset.NONE
) {
    /** Trimmed overlay text actually rendered (blank means no overlay). */
    val effectiveText: String
        get() = textOverlay.trim().take(MAX_TEXT_LENGTH)

    /** True when applying these settings would change nothing. */
    val isIdentity: Boolean
        get() = effectiveText.isEmpty() &&
            speed == 1.0f &&
            filter == FilterPreset.NONE

    /**
     * Duration after the speed change, in milliseconds. Speeding up
     * shortens the clip, slowing down lengthens it.
     */
    fun effectiveDurationMs(sourceDurationMs: Long): Long {
        if (sourceDurationMs <= 0L || speed <= 0f) return sourceDurationMs
        return (sourceDurationMs / speed).toLong()
    }

    /** Short human summary for the editor card, e.g. "Vivid • 1.5x • Text". */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (filter != FilterPreset.NONE) parts += filter.label
        if (speed != 1.0f) parts += speedLabel(speed)
        if (effectiveText.isNotEmpty()) parts += "Text"
        return parts.joinToString(" • ")
    }

    companion object {
        const val MAX_TEXT_LENGTH = 80

        /** Speed choices offered in the edit step, slowest first. */
        val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.5f, 2.0f)

        fun speedLabel(speed: Float): String =
            if (speed == speed.toLong().toFloat()) "${speed.toLong()}x" else "${speed}x"
    }
}
