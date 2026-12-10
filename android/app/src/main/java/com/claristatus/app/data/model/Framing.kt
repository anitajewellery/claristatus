package com.claristatus.app.data.model

/**
 * Framing applied to landscape source video when composing the
 * vertical Status canvas.
 */
enum class LandscapeFramingMode(val label: String) {
    FIT("Fit"),
    CROP("Crop"),
    ROTATE("Rotate")
}

/**
 * Rotation applied to landscape video in ROTATE framing mode.
 *
 * [degrees] is the value passed to Media3's ScaleAndRotateTransformation,
 * i.e. clockwise rotation in degrees.
 */
enum class RotationAngle(val degrees: Float, val label: String) {
    CLOCKWISE_90(90f, "90° Clockwise"),
    COUNTERCLOCKWISE_270(270f, "270° Counter-Clockwise");

    fun flipped(): RotationAngle =
        if (this == CLOCKWISE_90) COUNTERCLOCKWISE_270 else CLOCKWISE_90
}
