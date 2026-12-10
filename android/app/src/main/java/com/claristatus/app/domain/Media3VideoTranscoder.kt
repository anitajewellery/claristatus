package com.claristatus.app.domain

import android.content.Context
import android.media.MediaCodecInfo
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.effect.FrameDropEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.common.Effect
import androidx.media3.effect.ScaleAndRotateTransformation
import com.claristatus.app.R
import com.claristatus.app.data.model.CompressionPreset
import com.claristatus.app.data.model.LandscapeFramingMode
import com.claristatus.app.data.model.RotationAngle
import com.claristatus.app.data.model.TrimRange
import com.claristatus.app.service.TranscodeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Clean-room, 100% offline video transcoding engine powered by AndroidX Media3 Transformer.
 * Uses device hardware MediaCodec for fast, battery-efficient H.264 encoding with WhatsApp Status optimizations.
 */
class Media3VideoTranscoder(private val context: Context) {

    private val _transcodeState = MutableStateFlow<TranscodeState>(TranscodeState.Idle)
    val transcodeState: StateFlow<TranscodeState> = _transcodeState.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var progressPollingJob: Job? = null

    /**
     * Suspending transcode of a single segment on the Main Looper thread.
     * Guarantees safe execution with AndroidX Media3 Transformer.
     */
    suspend fun transcodeSegment(
        sourceUri: Uri,
        outputFile: File,
        trimRange: TrimRange,
        preset: CompressionPreset,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0,
        framingMode: LandscapeFramingMode = LandscapeFramingMode.FIT,
        rotationAngle: RotationAngle = RotationAngle.CLOCKWISE_90,
        hasIntroAnimation: Boolean = false,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.Main) {
        cancelCurrentJob()

        if (outputFile.exists()) {
            outputFile.delete()
        }
        outputFile.parentFile?.mkdirs()

        suspendCancellableCoroutine { continuation ->
            var effSrcWidth = sourceWidth
            var effSrcHeight = sourceHeight
            if (effSrcWidth <= 0 || effSrcHeight <= 0) {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, sourceUri)
                    val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val r = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (r == 90 || r == 270) {
                        effSrcWidth = h
                        effSrcHeight = w
                    } else {
                        effSrcWidth = w
                        effSrcHeight = h
                    }
                } catch (e: Exception) {
                    Log.w("ClariStatus", "Fallback metadata extraction failed", e)
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }

            val (targetW, targetH) = if (effSrcWidth > 0 && effSrcHeight > 0) {
                TargetConfigResolver.calculateTargetDimensions(
                    srcWidth = effSrcWidth,
                    srcHeight = effSrcHeight,
                    maxEdge = preset.maxEdge
                )
            } else {
                Pair(preset.maxEdge, preset.maxEdge)
            }

            Log.i("ClariStatus", "Configuring transcode: source=(${effSrcWidth}x${effSrcHeight}), target=(${targetW}x${targetH}), framing=$framingMode, angle=$rotationAngle, intro=$hasIntroAnimation, bitrate=${preset.targetBitrateBps}")

            val composition = createComposition(
                sourceUri = sourceUri,
                trimRange = trimRange,
                preset = preset,
                effSrcWidth = effSrcWidth,
                effSrcHeight = effSrcHeight,
                targetW = targetW,
                targetH = targetH,
                framingMode = framingMode,
                rotationAngle = rotationAngle,
                hasIntroAnimation = hasIntroAnimation
            )

            // 3. Configure hardware encoder constraints (AVC High Profile, VBR, 1s GOP cadence)
            val encoderSettings = VideoEncoderSettings.Builder()
                .setBitrate(preset.targetBitrateBps)
                .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                .setEncodingProfileLevel(
                    MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                    MediaCodecInfo.CodecProfileLevel.AVCLevel41
                )
                .setiFrameIntervalSeconds(preset.iFrameIntervalSeconds)
                .build()

            val audioEncoderSettings = AudioEncoderSettings.Builder()
                .setBitrate(128_000)
                .build()

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(encoderSettings)
                .setRequestedAudioEncoderSettings(audioEncoderSettings)
                .setEnableFallback(true)
                .build()

            // 4. Build Transformer instance
            val transformer = Transformer.Builder(context)
                .setMuxerFactory(DefaultMuxer.Factory())
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setPortraitEncodingEnabled(true)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        Log.i("ClariStatus", "Transcode complete: ${outputFile.name} (raw size: ${outputFile.length()} bytes)")
                        stopProgressPolling()
                        activeTransformer = null

                        // Faststart post-processing: moves moov atom to the front for WhatsApp Status fast-pass
                        val fastStartSuccess = Mp4FastStart.process(outputFile)
                        Log.i("ClariStatus", "Mp4FastStart result: $fastStartSuccess, final size: ${outputFile.length()} bytes")

                        if (continuation.isActive) {
                            continuation.resume(Result.success(outputFile))
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        Log.e("ClariStatus", "Transcode export error: ${exportException.errorCodeName}", exportException)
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
                Log.w("ClariStatus", "Transcode cancelled via coroutine cancellation")
                transformer.cancel()
                stopProgressPolling()
                activeTransformer = null
            }

            // 5. Start progress polling on Main dispatcher
            val progressHolder = ProgressHolder()
            progressPollingJob = launch(Dispatchers.Main) {
                while (isActive) {
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val progress = progressHolder.progress.coerceIn(0, 100)
                        onProgress(progress)
                    }
                    delay(250L)
                }
            }

            // 6. Launch export on main looper thread
            try {
                Log.i("ClariStatus", "Starting Transformer export to: ${outputFile.absolutePath}")
                transformer.start(composition, outputFile.absolutePath)
            } catch (e: Exception) {
                Log.e("ClariStatus", "Failed to start Transformer export", e)
                stopProgressPolling()
                activeTransformer = null
                if (continuation.isActive) {
                    continuation.resume(Result.failure(e))
                }
            }
        }
    }

    /**
     * Initiates video transcoding and trimming in the background.
     */
    fun startTranscode(
        scope: CoroutineScope,
        sourceUri: Uri,
        outputFile: File,
        trimRange: TrimRange,
        preset: CompressionPreset,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0,
        framingMode: LandscapeFramingMode = LandscapeFramingMode.FIT,
        rotationAngle: RotationAngle = RotationAngle.CLOCKWISE_90,
        hasIntroAnimation: Boolean = false
    ) {
        cancelCurrentJob()

        if (outputFile.exists()) {
            outputFile.delete()
        }
        outputFile.parentFile?.mkdirs()

        _transcodeState.value = TranscodeState.Processing(progressPercentage = 0)

        var effSrcWidth = sourceWidth
        var effSrcHeight = sourceHeight
        if (effSrcWidth <= 0 || effSrcHeight <= 0) {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, sourceUri)
                val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val r = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (r == 90 || r == 270) {
                    effSrcWidth = h
                    effSrcHeight = w
                } else {
                    effSrcWidth = w
                    effSrcHeight = h
                }
            } catch (e: Exception) {
                Log.w("ClariStatus", "Fallback metadata extraction failed in startTranscode", e)
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }

        val (targetW, targetH) = if (effSrcWidth > 0 && effSrcHeight > 0) {
            TargetConfigResolver.calculateTargetDimensions(
                srcWidth = effSrcWidth,
                srcHeight = effSrcHeight,
                maxEdge = preset.maxEdge
            )
        } else {
            Pair(preset.maxEdge, preset.maxEdge)
        }

        val composition = createComposition(
            sourceUri = sourceUri,
            trimRange = trimRange,
            preset = preset,
            effSrcWidth = effSrcWidth,
            effSrcHeight = effSrcHeight,
            targetW = targetW,
            targetH = targetH,
            framingMode = framingMode,
            rotationAngle = rotationAngle,
            hasIntroAnimation = hasIntroAnimation
        )

        // 3. Configure hardware encoder constraints (AVC High Profile, VBR, 1s GOP cadence)
        val encoderSettings = VideoEncoderSettings.Builder()
            .setBitrate(preset.targetBitrateBps)
            .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            .setEncodingProfileLevel(
                MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                MediaCodecInfo.CodecProfileLevel.AVCLevel41
            )
            .setiFrameIntervalSeconds(preset.iFrameIntervalSeconds)
            .build()

        val audioEncoderSettings = AudioEncoderSettings.Builder()
            .setBitrate(128_000)
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(encoderSettings)
            .setRequestedAudioEncoderSettings(audioEncoderSettings)
            .setEnableFallback(true) // Graceful fallback if device hardware encoder lacks High Profile
            .build()

        // 4. Build Transformer instance
        val transformer = Transformer.Builder(context)
            .setMuxerFactory(DefaultMuxer.Factory())
            .setEncoderFactory(encoderFactory)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setPortraitEncodingEnabled(true)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    stopProgressPolling()
                    Mp4FastStart.process(outputFile)
                    val outputSizeBytes = outputFile.length()
                    _transcodeState.value = TranscodeState.Success(
                        outputFile = outputFile,
                        outputSizeBytes = outputSizeBytes,
                        durationMs = trimRange.durationMs,
                        preset = preset
                    )
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    stopProgressPolling()
                    _transcodeState.value = TranscodeState.Error(
                        message = exportException.message ?: "Video transcoding failed",
                        throwable = exportException
                    )
                }
            })
            .build()

        activeTransformer = transformer

        // 5. Start background progress ticker (every 250ms)
        startProgressPolling(scope, transformer)

        // 6. Launch export
        try {
            transformer.start(composition, outputFile.absolutePath)
        } catch (e: Exception) {
            stopProgressPolling()
            _transcodeState.value = TranscodeState.Error(
                message = e.message ?: "Failed to start transcoder",
                throwable = e
            )
        }
    }

    /**
     * Cancels any ongoing transcoding job and cleans up temporary resources.
     */
    fun cancelCurrentJob() {
        stopProgressPolling()
        activeTransformer?.cancel()
        activeTransformer = null
        if (_transcodeState.value is TranscodeState.Processing) {
            _transcodeState.value = TranscodeState.Cancelled
        }
    }

    /**
     * Resets state to Idle.
     */
    fun reset() {
        cancelCurrentJob()
        _transcodeState.value = TranscodeState.Idle
    }

    private fun startProgressPolling(scope: CoroutineScope, transformer: Transformer) {
        val progressHolder = ProgressHolder()
        progressPollingJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val progress = progressHolder.progress.coerceIn(0, 100)
                    if (_transcodeState.value is TranscodeState.Processing) {
                        _transcodeState.value = TranscodeState.Processing(progress)
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressPollingJob?.cancel()
        progressPollingJob = null
    }

    /**
     * Builds an AndroidX Media3 Composition for a segment, handling rotation, aspect ratio framing,
     * HDR tone-mapping, and optional "Rotate Phone" intro concatenation.
     */
    private fun createComposition(
        sourceUri: Uri,
        trimRange: TrimRange,
        preset: CompressionPreset,
        effSrcWidth: Int,
        effSrcHeight: Int,
        targetW: Int,
        targetH: Int,
        framingMode: LandscapeFramingMode,
        rotationAngle: RotationAngle,
        hasIntroAnimation: Boolean
    ): Composition {
        val clippingBuilder = MediaItem.ClippingConfiguration.Builder()
        if (trimRange.startMs > 0) {
            clippingBuilder.setStartPositionMs(trimRange.startMs)
        }
        if (trimRange.endMs > trimRange.startMs) {
            clippingBuilder.setEndPositionMs(trimRange.endMs)
        }

        val userMediaItem = MediaItem.Builder()
            .setUri(sourceUri)
            .setClippingConfiguration(clippingBuilder.build())
            .build()

        val isLandscape = (effSrcWidth > effSrcHeight)
        val userVideoEffects = mutableListOf<Effect>()

        val layoutMode = when {
            isLandscape && framingMode == LandscapeFramingMode.ROTATE -> {
                userVideoEffects.add(
                    ScaleAndRotateTransformation.Builder()
                        .setRotationDegrees(rotationAngle.degrees)
                        .build()
                )
                // Rotated landscape fills the vertical status canvas
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            }
            isLandscape && framingMode == LandscapeFramingMode.CROP -> {
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            }
            isLandscape && framingMode == LandscapeFramingMode.FIT -> {
                Presentation.LAYOUT_SCALE_TO_FIT
            }
            else -> {
                val srcAspectRatio = if (effSrcHeight > 0) effSrcWidth.toFloat() / effSrcHeight.toFloat() else 1.0f
                if (srcAspectRatio > 0.62f) Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            }
        }

        val scaleEffect = Presentation.createForWidthAndHeight(
            targetW,
            targetH,
            layoutMode
        )
        userVideoEffects.add(scaleEffect)

        val frameDropEffect = FrameDropEffect.createDefaultFrameDropEffect(preset.frameRate)
        userVideoEffects.add(frameDropEffect)

        val audioProcessor = SonicAudioProcessor().apply {
            setOutputSampleRateHz(44100)
        }

        val userEditedItem = EditedMediaItem.Builder(userMediaItem)
            .setEffects(Effects(listOf(audioProcessor), userVideoEffects))
            .build()

        val sequenceItems = mutableListOf<EditedMediaItem>()
        if (hasIntroAnimation) {
            try {
                val introUri = Uri.parse("android.resource://${context.packageName}/${R.raw.rotation_animation}")
                val introMediaItem = MediaItem.Builder()
                    .setUri(introUri)
                    .build()
                val introScaleEffect = Presentation.createForWidthAndHeight(
                    targetW,
                    targetH,
                    Presentation.LAYOUT_SCALE_TO_FIT
                )
                val introAudioProcessor = SonicAudioProcessor().apply {
                    setOutputSampleRateHz(44100)
                }
                val introEditedItem = EditedMediaItem.Builder(introMediaItem)
                    .setEffects(Effects(listOf(introAudioProcessor), listOf(introScaleEffect, frameDropEffect)))
                    .build()
                sequenceItems.add(introEditedItem)
            } catch (e: Exception) {
                Log.e("ClariStatus", "Failed to load rotation animation template", e)
            }
        }
        sequenceItems.add(userEditedItem)

        return Composition.Builder(listOf(EditedMediaItemSequence(sequenceItems)))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }
}
