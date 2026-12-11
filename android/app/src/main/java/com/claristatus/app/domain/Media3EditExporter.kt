package com.claristatus.app.domain

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaCodecInfo
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.claristatus.app.data.model.EditSettings
import com.claristatus.app.data.model.FilterPreset
import com.claristatus.app.data.model.TextOverlayPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Exports the optional edit step to a high-bitrate intermediate file
 * with AndroidX Media3 Transformer (already a dependency).
 *
 * The intermediate is deliberately NOT a Status file: it keeps the
 * source aspect ratio (capping only the long edge at 1920 so a 4K
 * source does not produce an oversized temporary file) and is encoded
 * at a high bitrate so the existing conversion pipeline — whose
 * presets and encode specs this class does not touch — receives a
 * near-lossless input and remains the single place that decides the
 * final Status size, bitrate and framing.
 *
 * Tools, all native Media3 effects:
 *  - colour/filter presets ([Contrast], [Brightness], [HslAdjustment],
 *    [RgbAdjustment]),
 *  - a static [TextOverlay] with top/center/bottom placement,
 *  - a constant speed change via
 *    [Effects.createExperimentalSpeedChangingEffect] (the Media3 1.5
 *    API; the newer EditedMediaItem.Builder.setSpeed arrived in 1.9).
 *
 * Original code written for ClariStatus. No third-party editor engine
 * (CapCraft or otherwise) is used or copied.
 */
class Media3EditExporter(private val context: Context) {

    private var activeTransformer: Transformer? = null
    private var progressPollingJob: Job? = null

    suspend fun export(
        sourceUri: Uri,
        outputFile: File,
        settings: EditSettings,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.Main) {
        cancelCurrentJob()
        if (outputFile.exists()) outputFile.delete()
        outputFile.parentFile?.mkdirs()

        suspendCancellableCoroutine { continuation ->
            val videoEffects = mutableListOf<Effect>()
            val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()

            // Speed first: its timestamp adjustment must see the
            // original timeline before the other effects run.
            if (settings.speed != 1.0f) {
                val speed = settings.speed
                val provider = object : SpeedProvider {
                    override fun getSpeed(timeUs: Long): Float = speed
                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                }
                val speedEffect = Effects.createExperimentalSpeedChangingEffect(provider)
                audioProcessors += speedEffect.first
                videoEffects += speedEffect.second
            } else {
                audioProcessors += SonicAudioProcessor().apply {
                    setOutputSampleRateHz(44100)
                }
            }

            videoEffects += filterEffects(settings.filter)

            if (settings.effectiveText.isNotEmpty()) {
                videoEffects += OverlayEffect(
                    listOf(textOverlay(settings.effectiveText, settings.textPosition))
                )
            }

            // Cap only the long edge of the intermediate; aspect ratio
            // is preserved exactly (even dimensions for the encoder),
            // so the final pipeline still makes every framing call.
            cappedDimensions(sourceWidth, sourceHeight)?.let { (w, h) ->
                videoEffects += Presentation.createForWidthAndHeight(
                    w, h, Presentation.LAYOUT_SCALE_TO_FIT
                )
            }

            val mediaItem = MediaItem.Builder().setUri(sourceUri).build()
            val editedItem = EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(audioProcessors, videoEffects))
                // Bound the intermediate frame rate: the final Status
                // encode is 30 fps, and an unbounded slow-motion
                // export would only inflate the temporary file.
                .setFrameRate(30)
                .build()
            val composition = Composition.Builder(
                listOf(EditedMediaItemSequence(listOf(editedItem)))
            ).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(INTERMEDIATE_VIDEO_BITRATE_BPS)
                        .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                        .setEncodingProfileLevel(
                            MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                            MediaCodecInfo.CodecProfileLevel.AVCLevel41
                        )
                        .setiFrameIntervalSeconds(1.0f)
                        .build()
                )
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder()
                        .setBitrate(INTERMEDIATE_AUDIO_BITRATE_BPS)
                        .build()
                )
                .setEnableFallback(true)
                .build()

            val transformer = Transformer.Builder(context)
                .setMuxerFactory(DefaultMuxer.Factory())
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setPortraitEncodingEnabled(true)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        Log.i("ClariStatus", "Edit intermediate complete: ${outputFile.name} (${outputFile.length()} bytes)")
                        stopProgressPolling()
                        activeTransformer = null
                        if (continuation.isActive) {
                            continuation.resume(Result.success(outputFile))
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        Log.e("ClariStatus", "Edit export error: ${exportException.errorCodeName}", exportException)
                        stopProgressPolling()
                        activeTransformer = null
                        if (continuation.isActive) {
                            continuation.resume(Result.failure(exportException))
                        }
                    }
                })
                .build()

            activeTransformer = transformer
            continuation.invokeOnCancellation {
                Log.w("ClariStatus", "Edit export cancelled via coroutine cancellation")
                transformer.cancel()
                stopProgressPolling()
                activeTransformer = null
            }

            val progressHolder = ProgressHolder()
            progressPollingJob = launch(Dispatchers.Main) {
                while (isActive) {
                    if (transformer.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 100))
                    }
                    delay(250L)
                }
            }

            try {
                Log.i(
                    "ClariStatus",
                    "Starting edit export: filter=${settings.filter}, speed=${settings.speed}, " +
                        "text=${settings.effectiveText.isNotEmpty()}, source=${sourceWidth}x${sourceHeight}"
                )
                transformer.start(composition, outputFile.absolutePath)
            } catch (e: Exception) {
                Log.e("ClariStatus", "Failed to start edit export", e)
                stopProgressPolling()
                activeTransformer = null
                if (continuation.isActive) {
                    continuation.resume(Result.failure(e))
                }
            }
        }
    }

    fun cancelCurrentJob() {
        stopProgressPolling()
        activeTransformer?.cancel()
        activeTransformer = null
    }

    private fun stopProgressPolling() {
        progressPollingJob?.cancel()
        progressPollingJob = null
    }

    private fun filterEffects(filter: FilterPreset): List<Effect> = when (filter) {
        FilterPreset.NONE -> emptyList()
        FilterPreset.VIVID -> listOf(
            Contrast(0.15f),
            HslAdjustment.Builder().adjustSaturation(30f).build()
        )
        FilterPreset.WARM -> listOf(
            RgbAdjustment.Builder()
                .setRedScale(1.12f)
                .setGreenScale(1.02f)
                .setBlueScale(0.88f)
                .build(),
            HslAdjustment.Builder().adjustSaturation(10f).build()
        )
        FilterPreset.COOL -> listOf(
            RgbAdjustment.Builder()
                .setRedScale(0.90f)
                .setGreenScale(1.0f)
                .setBlueScale(1.12f)
                .build(),
            HslAdjustment.Builder().adjustSaturation(10f).build()
        )
        FilterPreset.MONO -> listOf(
            HslAdjustment.Builder().adjustSaturation(-100f).build(),
            Contrast(0.10f)
        )
        FilterPreset.FADE -> listOf(
            Contrast(-0.20f),
            Brightness(0.08f),
            HslAdjustment.Builder().adjustSaturation(-30f).build()
        )
    }

    private fun textOverlay(text: String, position: TextOverlayPosition): TextOverlay {
        // Media3 rasterises overlay text at a fixed pixel size and
        // does not wrap it, so wrap by words here to keep long text
        // inside the frame instead of clipping at the edges.
        val wrapped = wrapText(text, MAX_CHARS_PER_LINE)
        val spannable = SpannableString(wrapped).apply {
            setSpan(
                ForegroundColorSpan(Color.WHITE),
                0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE
            )
            setSpan(
                BackgroundColorSpan(Color.argb(160, 0, 0, 0)),
                0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE
            )
        }
        // OverlaySettings anchors are in normalised device
        // coordinates: (-1,-1) bottom-left, (+1,+1) top-right. The
        // overlay anchor names the point of the text block that is
        // placed on the background-frame anchor point.
        val settings = when (position) {
            TextOverlayPosition.TOP -> OverlaySettings.Builder()
                .setBackgroundFrameAnchor(0f, 0.85f)
                .setOverlayFrameAnchor(0f, 1f)
                .build()
            TextOverlayPosition.CENTER -> OverlaySettings.Builder()
                .setBackgroundFrameAnchor(0f, 0f)
                .setOverlayFrameAnchor(0f, 0f)
                .build()
            TextOverlayPosition.BOTTOM -> OverlaySettings.Builder()
                .setBackgroundFrameAnchor(0f, -0.85f)
                .setOverlayFrameAnchor(0f, -1f)
                .build()
        }
        return TextOverlay.createStaticTextOverlay(spannable, settings)
    }

    companion object {
        /** High bitrate so the intermediate is near-lossless input
         *  for the unchanged final Status encode. */
        const val INTERMEDIATE_VIDEO_BITRATE_BPS = 16_000_000
        const val INTERMEDIATE_AUDIO_BITRATE_BPS = 192_000
        const val MAX_INTERMEDIATE_LONG_EDGE = 1920
        const val MAX_CHARS_PER_LINE = 20

        /**
         * Even dimensions with the long edge capped at
         * [MAX_INTERMEDIATE_LONG_EDGE], aspect preserved; null when
         * no cap is needed or the source size is unknown (the
         * decoder still sees the real frame size).
         */
        fun cappedDimensions(width: Int, height: Int): Pair<Int, Int>? {
            if (width <= 0 || height <= 0) return null
            val longEdge = maxOf(width, height)
            if (longEdge <= MAX_INTERMEDIATE_LONG_EDGE) return null
            val scale = MAX_INTERMEDIATE_LONG_EDGE.toFloat() / longEdge.toFloat()
            val cappedWidth = TargetConfigResolver.makeEven((width * scale).roundToInt())
            val cappedHeight = TargetConfigResolver.makeEven((height * scale).roundToInt())
            return Pair(cappedWidth, cappedHeight)
        }

        /** Word-wrap to at most [maxCharsPerLine] characters a line. */
        fun wrapText(text: String, maxCharsPerLine: Int): String {
            val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return text
            val lines = mutableListOf<String>()
            var current = StringBuilder()
            for (word in words) {
                when {
                    current.isEmpty() -> current.append(word)
                    current.length + 1 + word.length <= maxCharsPerLine -> {
                        current.append(' ').append(word)
                    }
                    else -> {
                        lines += current.toString()
                        current = StringBuilder(word)
                    }
                }
            }
            if (current.isNotEmpty()) lines += current.toString()
            return lines.joinToString("\n")
        }
    }
}
