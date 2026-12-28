package com.mulaingeclip.app

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dynamic layout keyframe evaluated at GPU render time.
 * modeInt: 0 = single pan crop, 2 = 2-person split-screen, 4 = group-stage (top wide + bottom zoom)
 */
data class LayoutKeyframe(
    val timeUs: Long,
    val modeInt: Int,
    val panX1: Float,
    val panX2: Float
)

/**
 * Fast offline on-device Face Tracker powered by Google ML Kit.
 * Analyzes sampled frames in ~0.5–1.0s to drive Face Track, Auto 1/2/3+ Split, and Group Stage modes.
 */
object FaceTrackerEngine {

    fun analyzeClip(
        videoFile: File,
        startMs: Long,
        endMs: Long,
        cropMode: String,
        onProgress: (Int, String) -> Unit
    ): List<LayoutKeyframe> {
        val durationMs = max(1000L, endMs - startMs)
        val stepMs = max(1200L, durationMs / 18L) // ~18 exact frames -> fast & accurate
        val sampleTimesMs = mutableListOf<Long>()
        var t = 0L
        while (t < durationMs) {
            sampleTimesMs.add(t)
            t += stepMs
        }
        if (sampleTimesMs.isEmpty()) sampleTimesMs.add(0L)

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.04f)
            .build()
        val detector = FaceDetection.getClient(options)
        val mmr = MediaMetadataRetriever()
        val keyframes = mutableListOf<LayoutKeyframe>()

        var smoothPan1 = 0.5f
        var smoothPan2 = 0.78f

        try {
            mmr.setDataSource(videoFile.absolutePath)
            sampleTimesMs.forEachIndexed { idx, relMs ->
                val pct = 10 + ((idx.toFloat() / sampleTimesMs.size) * 14f).toInt()
                onProgress(pct, "Mendeteksi wajah (${idx + 1}/${sampleTimesMs.size})...")

                val absUs = (startMs + relMs) * 1000L
                val rawBmp = try {
                    mmr.getFrameAtTime(absUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: mmr.getFrameAtTime(absUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } catch (_: Exception) {
                    null
                }
                if (rawBmp == null) {
                    keyframes.add(LayoutKeyframe(relMs * 1000L, defaultMode(cropMode), smoothPan1, smoothPan2))
                    return@forEachIndexed
                }

                // Downscale to max 480px width for blazing-fast ML Kit detection (~15ms)
                val bmp = if (rawBmp.width > 480) {
                    val nh = max(64, (rawBmp.height * (480f / rawBmp.width)).toInt())
                    val scaled = Bitmap.createScaledBitmap(rawBmp, 480, nh, false)
                    rawBmp.recycle()
                    scaled
                } else {
                    rawBmp
                }
                val w = max(1f, bmp.width.toFloat())

                val faces = try {
                    val img = InputImage.fromBitmap(bmp, 0)
                    Tasks.await(detector.process(img))
                } catch (_: Exception) {
                    emptyList()
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }

                // Sort faces by area descending (largest = primary speaker)
                val sortedBySize = faces.sortedByDescending { it.boundingBox.width() * it.boundingBox.height() }
                val sortedByX = faces.sortedBy { it.boundingBox.centerX() }

                when (cropMode) {
                    "face-track" -> {
                        val targetX = if (sortedBySize.isNotEmpty()) {
                            (sortedBySize.first().boundingBox.centerX() / w).coerceIn(0.08f, 0.92f)
                        } else {
                            smoothPan1
                        }
                        smoothPan1 = if (idx == 0) targetX else (smoothPan1 * 0.45f + targetX * 0.55f)
                        keyframes.add(LayoutKeyframe(relMs * 1000L, 0, smoothPan1, 0.5f))
                    }
                    "auto-split" -> {
                        if (sortedByX.size >= 2) {
                            val leftX = (sortedByX.first().boundingBox.centerX() / w).coerceIn(0.05f, 0.48f)
                            val rightX = (sortedByX.last().boundingBox.centerX() / w).coerceIn(0.52f, 0.95f)
                            if (abs(rightX - leftX) >= 0.22f) {
                                smoothPan1 = leftX
                                smoothPan2 = rightX
                                keyframes.add(LayoutKeyframe(relMs * 1000L, 2, smoothPan1, smoothPan2))
                            } else {
                                val mid = (sortedBySize.first().boundingBox.centerX() / w).coerceIn(0.08f, 0.92f)
                                smoothPan1 = mid
                                keyframes.add(LayoutKeyframe(relMs * 1000L, 0, smoothPan1, 0.5f))
                            }
                        } else if (sortedBySize.size == 1) {
                            val cx = (sortedBySize.first().boundingBox.centerX() / w).coerceIn(0.08f, 0.92f)
                            smoothPan1 = if (idx == 0) cx else (smoothPan1 * 0.45f + cx * 0.55f)
                            keyframes.add(LayoutKeyframe(relMs * 1000L, 0, smoothPan1, 0.5f))
                        } else {
                            keyframes.add(LayoutKeyframe(relMs * 1000L, 0, smoothPan1, 0.5f))
                        }
                    }
                    "group-stage" -> {
                        val focusX = if (sortedBySize.isNotEmpty()) {
                            (sortedBySize.first().boundingBox.centerX() / w).coerceIn(0.10f, 0.90f)
                        } else {
                            smoothPan1
                        }
                        smoothPan1 = if (idx == 0) focusX else (smoothPan1 * 0.45f + focusX * 0.55f)
                        keyframes.add(LayoutKeyframe(relMs * 1000L, 4, smoothPan1, 0.5f))
                    }
                    else -> {
                        keyframes.add(LayoutKeyframe(relMs * 1000L, 0, 0.5f, 0.5f))
                    }
                }
            }
        } catch (_: Exception) {
            // Graceful fallback to center
        } finally {
            try { mmr.release() } catch (_: Exception) {}
            try { detector.close() } catch (_: Exception) {}
        }

        return keyframes
    }

    private fun defaultMode(cropMode: String): Int = when (cropMode) {
        "group-stage" -> 4
        "split-screen" -> 2
        else -> 0
    }
}
