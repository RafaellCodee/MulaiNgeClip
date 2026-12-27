package com.mulaingeclip.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min

/**
 * Full-Featured Hardware GPU Render Engine powered by AndroidX Media3 Transformer + ML Kit Face Detection.
 * Supports: Face Track, Auto 1/2/3+ Split, Group Stage 3+, Split Screen, Blur BG, Gaming + Facecam,
 * Karaoke Subtitles, Hook Title, Watermark, Progress Bar, and BGM Mixing — all at GPU speed.
 */
@OptIn(UnstableApi::class)
class RenderEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeTransformers = ConcurrentHashMap<String, Transformer>()
    private val cancelledJobs = ConcurrentHashMap.newKeySet<String>()

    data class ProbeInfo(val width: Int, val height: Int, val durationSec: Int, val hasAudio: Boolean)

    fun findFfmpegBinary(): File? {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val candidates = listOf(
            File(nativeDir, "libffmpeg.so"),
            File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/bin/ffmpeg"),
            File(context.filesDir, "youtubedl-android/packages/ffmpeg/usr/bin/ffmpeg")
        )
        return candidates.firstOrNull { it.exists() && it.canExecute() }
            ?: candidates.firstOrNull { it.exists() }
    }

    fun probeVideo(file: File): Triple<Int, Int, Int> {
        val info = probeVideoInfo(file)
        return Triple(info.width, info.height, info.durationSec)
    }

    fun probeVideoInfo(file: File): ProbeInfo {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasAud = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
            ProbeInfo(w, h, (durMs / 1000L).toInt(), hasAud)
        } catch (_: Exception) {
            ProbeInfo(1280, 720, 0, true)
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    fun cancel(jobId: String): Boolean {
        cancelledJobs.add(jobId)
        val t = activeTransformers.remove(jobId) ?: return false
        mainHandler.post {
            try { t.cancel() } catch (_: Exception) {}
        }
        return true
    }

    fun renderClip(
        jobId: String,
        inputFile: File,
        outputFile: File,
        workDir: File,
        bgmFile: File?,
        cacheDir: File,
        params: JSONObject,
        onProgress: (Int, String) -> Unit
    ) {
        workDir.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        onProgress(8, "Menyiapkan GPU Render...")

        val probe = probeVideoInfo(inputFile)
        val totalMs = max(1000L, probe.durationSec * 1000L)
        val startSec = max(0.0, params.optDouble("startSec", 0.0))
        val rawEnd = params.optDouble("endSec", startSec + 30.0)
        val durationSec = max(2.0, if (rawEnd > startSec) rawEnd - startSec else 30.0)
        val startMs = (startSec * 1000.0).toLong().coerceIn(0L, max(0L, totalMs - 1000L))
        val endMs = min(totalMs, ((startSec + durationSec) * 1000.0).toLong()).coerceAtLeast(startMs + 1000L)
        val clipDurationUs = (endMs - startMs) * 1000L

        val aspectRatio = params.optString("aspectRatio", "9:16")
        val quality = params.optString("quality", "fast")
        val cropMode = params.optString("cropMode", "center")
        val manualOffsetPct = params.optDouble("manualOffsetPct", 50.0).coerceIn(0.0, 100.0).toFloat()
        val hookDuration = params.optDouble("hookDuration", 3.5)
        val enableProgressBar = params.optBoolean("enableProgressBar", false)
        val progressBarColor = params.optString("progressBarColor", "#ff5b32")
        val bgmVolume = params.optDouble("bgmVolume", 0.14).coerceIn(0.02, 0.8).toFloat()

        val isHd = quality == "balanced"
        val (outW, outH) = when (aspectRatio) {
            "1:1" -> if (isHd) 1080 to 1080 else 720 to 720
            "16:9" -> if (isHd) 1920 to 1080 else 1280 to 720
            else -> if (isHd) 1080 to 1920 else 720 to 1280
        }

        // 1. Face Tracking analysis for face-track / auto-split / group-stage
        val keyframes = if (cropMode == "face-track" || cropMode == "auto-split" || cropMode == "group-stage") {
            FaceTrackerEngine.analyzeClip(inputFile, startMs, endMs, cropMode, onProgress)
        } else {
            emptyList()
        }

        // 2. Subtitles (custom edited cues OR auto-fetched from YouTube)
        var subtitleResult: SubtitleEngine.SubtitleResult? = null
        val enableSubs = params.optBoolean("enableSubs", false)
        if (enableSubs) {
            subtitleResult = SubtitleEngine.parseCustomFromParams(params)
            if (subtitleResult == null) {
                val ytUrl = params.optString("url", "").trim()
                val ytId = params.optString("videoId", "").trim()
                if (ytUrl.isNotBlank()) {
                    onProgress(24, "Mengambil subtitle YouTube...")
                    try {
                        val subStyle = params.optJSONObject("subStyle")
                        subtitleResult = SubtitleEngine.fetchSubtitles(
                            url = ytUrl,
                            videoId = ytId,
                            lang = params.optString("subLang", "auto"),
                            cacheDir = cacheDir,
                            startSec = startSec,
                            endSec = startSec + durationSec,
                            wordsPerLine = subStyle?.optInt("wordsPerLine", 2) ?: 2,
                            timeOffsetMs = subStyle?.optInt("timeOffsetMs", 0) ?: 0
                        )
                    } catch (_: Exception) {
                        // Continue render gracefully if video has no YouTube captions
                    }
                }
            }
        }

        val splitObj = params.optJSONObject("splitConfig")
        val splitTopX = (splitObj?.optDouble("topX", 0.0) ?: 0.0).toFloat()
        val splitBotX = (splitObj?.optDouble("botX", 100.0) ?: 100.0).toFloat()

        val gObj = params.optJSONObject("gamingConfig")
        val gameAspect = gObj?.optString("gameAspect", "4:3") ?: "4:3"
        val camCorner = gObj?.optString("camCorner", "br") ?: "br"
        val gamePanX = (gObj?.optDouble("gamePanX", 50.0) ?: 50.0).toFloat()
        val camSizePct = (gObj?.optDouble("camSize", 28.0) ?: 28.0).toFloat()
        val camCustomX = (gObj?.optDouble("camX", 75.0) ?: 75.0).toFloat()
        val camCustomY = (gObj?.optDouble("camY", 72.0) ?: 72.0).toFloat()

        val videoEffects = mutableListOf<Effect>(
            ClipLayoutEffect(
                outW = outW,
                outH = outH,
                cropMode = cropMode,
                manualOffsetPct = manualOffsetPct,
                splitTopX = splitTopX,
                splitBotX = splitBotX,
                gameAspect = gameAspect,
                camCorner = camCorner,
                gamePanX = gamePanX,
                camSizePct = camSizePct,
                camCustomX = camCustomX,
                camCustomY = camCustomY,
                aspectRatio = aspectRatio,
                keyframes = keyframes,
                clipDurationUs = clipDurationUs,
                enableProgressBar = enableProgressBar,
                progressBarColorHex = progressBarColor
            )
        )

        val overlays = mutableListOf<TextureOverlay>()
        val bitmapsToRecycle = mutableListOf<Bitmap>()

        // Watermark overlay
        decodeBase64Bitmap(params.optString("overlayPngBase64", ""))?.let { bmp ->
            bitmapsToRecycle.add(bmp)
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(bmp))
        }
        // Hook Title overlay (first N seconds)
        decodeBase64Bitmap(params.optString("hookPngBase64", ""))?.let { bmp ->
            bitmapsToRecycle.add(bmp)
            val maxUs = if (hookDuration > 0.0) (hookDuration * 1_000_000.0).toLong() else 0L
            overlays.add(TimedBitmapOverlay(bmp, maxUs))
        }
        // Karaoke Subtitle overlay
        if (subtitleResult != null && subtitleResult.cues.isNotEmpty()) {
            overlays.add(
                SubtitleBitmapOverlay(
                    outW = outW,
                    outH = outH,
                    cues = subtitleResult.cues,
                    words = subtitleResult.words,
                    subStyle = params.optJSONObject("subStyle")
                )
            )
        }

        if (overlays.isNotEmpty()) {
            videoEffects.add(OverlayEffect(ImmutableList.copyOf(overlays)))
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(inputFile))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()

        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        val latch = CountDownLatch(1)
        val errorRef = AtomicReference<Throwable?>(null)
        val finished = AtomicBoolean(false)

        mainHandler.post {
            if (cancelledJobs.remove(jobId)) {
                finished.set(true)
                latch.countDown()
                return@post
            }

            try {
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            activeTransformers.remove(jobId)
                            finished.set(true)
                            latch.countDown()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            activeTransformers.remove(jobId)
                            errorRef.set(exportException)
                            finished.set(true)
                            latch.countDown()
                        }
                    })
                    .build()

                activeTransformers[jobId] = transformer
                onProgress(26, "Merender dengan GPU HP...")

                if (bgmFile != null && bgmFile.exists()) {
                    val videoSeq = EditedMediaItemSequence.Builder(listOf(editedItem)).build()
                    val bgmItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(bgmFile)))
                        .setRemoveVideo(true)
                        .setEffects(Effects(listOf(SimpleVolumeAudioProcessor(bgmVolume)), emptyList()))
                        .build()
                    val bgmSeq = EditedMediaItemSequence.Builder(listOf(bgmItem))
                        .setIsLooping(true)
                        .build()
                    val comp = Composition.Builder(listOf(videoSeq, bgmSeq)).build()
                    transformer.start(comp, outputFile.absolutePath)
                } else {
                    transformer.start(editedItem, outputFile.absolutePath)
                }

                val holder = ProgressHolder()
                val poll = object : Runnable {
                    override fun run() {
                        if (finished.get() || cancelledJobs.contains(jobId)) return
                        val state = transformer.getProgress(holder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val p = holder.progress.coerceIn(0, 100)
                            val mapped = min(98, max(26, 26 + (p * 0.72).toInt()))
                            onProgress(mapped, "Merender GPU ($p%)...")
                        }
                        mainHandler.postDelayed(this, 200)
                    }
                }
                mainHandler.postDelayed(poll, 200)
            } catch (e: Throwable) {
                errorRef.set(e)
                finished.set(true)
                latch.countDown()
            }
        }

        latch.await()
        activeTransformers.remove(jobId)
        bitmapsToRecycle.forEach { try { it.recycle() } catch (_: Exception) {} }

        if (cancelledJobs.remove(jobId)) {
            outputFile.delete()
            throw RuntimeException("Render dibatalkan.")
        }
        errorRef.get()?.let { err ->
            outputFile.delete()
            throw RuntimeException("GPU Render gagal: ${err.message ?: err.javaClass.simpleName}")
        }
        if (!outputFile.exists() || outputFile.length() < 1024) {
            throw RuntimeException("File hasil render kosong.")
        }
        onProgress(100, "Selesai!")
    }

    private fun decodeBase64Bitmap(dataUrl: String): Bitmap? {
        if (dataUrl.isBlank()) return null
        val comma = dataUrl.indexOf(',')
        val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
        if (b64.isBlank()) return null
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    @OptIn(UnstableApi::class)
    private class TimedBitmapOverlay(
        private val bmp: Bitmap,
        private val maxUs: Long
    ) : BitmapOverlay() {
        private val transparentBmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            return if (maxUs <= 0L || presentationTimeUs <= maxUs) bmp else transparentBmp
        }
    }

    @OptIn(UnstableApi::class)
    private class SimpleVolumeAudioProcessor(private val gain: Float) : BaseAudioProcessor() {
        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val rem = inputBuffer.remaining()
            if (rem <= 0) return
            val out = replaceOutputBuffer(rem)
            while (inputBuffer.hasRemaining()) {
                val s = inputBuffer.short
                val scaled = (s * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                out.putShort(scaled)
            }
            out.flip()
        }
    }
}
