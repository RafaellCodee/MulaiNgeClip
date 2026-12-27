package com.mulaingeclip.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class RenderEngine(private val context: Context) {

    private val runningProcs = ConcurrentHashMap<String, Process>()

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

    data class ProbeInfo(val width: Int, val height: Int, val durationSec: Int, val hasAudio: Boolean)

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
        val p = runningProcs.remove(jobId) ?: return false
        try { p.destroyForcibly() } catch (_: Exception) {}
        return true
    }

    fun renderClip(
        jobId: String,
        inputFile: File,
        outputFile: File,
        workDir: File,
        bgmFile: File?,
        params: JSONObject,
        onProgress: (Int, String) -> Unit
    ) {
        val ffmpegBin = findFfmpegBinary()
            ?: throw IllegalStateException("Binary FFmpeg belum siap di perangkat.")

        workDir.mkdirs()
        onProgress(10, "Menganalisis video...")
        val probe = probeVideoInfo(inputFile)
        val srcW = probe.width
        val srcH = probe.height
        val hasAudio = probe.hasAudio
        onProgress(15, "Menyiapkan filter...")

        val startSec = max(0.0, params.optDouble("startSec", 0.0))
        val rawEnd = params.optDouble("endSec", startSec + 30.0)
        val durationSec = max(2.0, if (rawEnd > startSec) rawEnd - startSec else 30.0)

        val aspectRatio = params.optString("aspectRatio", "9:16")
        val quality = params.optString("quality", "fast")
        val cropMode = params.optString("cropMode", "center")
        val manualOffsetPct = params.optDouble("manualOffsetPct", 50.0).coerceIn(0.0, 100.0)
        val enableAudioNorm = params.optBoolean("enableAudioNorm", true)
        val bgmVolume = params.optDouble("bgmVolume", 0.14).coerceIn(0.02, 0.6)
        val hookDuration = params.optDouble("hookDuration", 3.5)

        val isHd = quality == "balanced"
        val (outW, outH) = when (aspectRatio) {
            "1:1" -> if (isHd) 1080 to 1080 else 720 to 720
            "16:9" -> if (isHd) 1920 to 1080 else 1280 to 720
            else -> if (isHd) 1080 to 1920 else 720 to 1280
        }

        // Decode optional PNG overlays
        val overlayFile = decodeBase64Png(params.optString("overlayPngBase64", ""), File(workDir, "overlay.png"))
        val hookFile = decodeBase64Png(params.optString("hookPngBase64", ""), File(workDir, "hook.png"))

        val args = mutableListOf(
            ffmpegBin.absolutePath,
            "-nostdin",
            "-y",
            "-ss", String.format(Locale.US, "%.2f", startSec),
            "-t", String.format(Locale.US, "%.2f", durationSec),
            "-i", inputFile.absolutePath
        )

        var nextIdx = 1
        val overlayIdx = if (overlayFile != null) {
            args.addAll(listOf("-loop", "1", "-t", String.format(Locale.US, "%.2f", durationSec), "-i", overlayFile.absolutePath))
            nextIdx++
        } else -1

        val hookIdx = if (hookFile != null) {
            args.addAll(listOf("-loop", "1", "-t", String.format(Locale.US, "%.2f", durationSec), "-i", hookFile.absolutePath))
            nextIdx++
        } else -1

        val bgmIdx = if (bgmFile != null && bgmFile.exists()) {
            args.addAll(listOf("-stream_loop", "-1", "-t", String.format(Locale.US, "%.2f", durationSec), "-i", bgmFile.absolutePath))
            nextIdx++
        } else -1

        val filters = mutableListOf<String>()
        var currentV = "[0:v]"

        when (cropMode) {
            "blur-bg" -> {
                filters.add("${currentV}split=2[bgsrc][fgsrc]")
                filters.add("[bgsrc]scale=$outW:$outH:force_original_aspect_ratio=increase,crop=$outW:$outH,boxblur=22:4,eq=brightness=-0.16,setsar=1[vbg]")
                filters.add("[fgsrc]scale=$outW:$outH:force_original_aspect_ratio=decrease:flags=lanczos,setsar=1[vfg]")
                filters.add("[vbg][vfg]overlay=(W-w)/2:(H-h)/2[vbase]")
                currentV = "[vbase]"
            }
            "split-screen" -> {
                val halfH = outH / 2
                val panelAspect = outW.toDouble() / halfH.toDouble()
                var cropW = min(srcW, (srcH * panelAspect).roundToInt())
                var cropH = min(srcH, (cropW / panelAspect).roundToInt())
                cropW = max(2, cropW - (cropW % 2))
                cropH = max(2, cropH - (cropH % 2))
                val splitObj = params.optJSONObject("splitConfig")
                val topPct = (splitObj?.optDouble("topX", 0.0) ?: 0.0).coerceIn(0.0, 100.0) / 100.0
                val botPct = (splitObj?.optDouble("botX", 100.0) ?: 100.0).coerceIn(0.0, 100.0) / 100.0
                val maxOffX = max(0, srcW - cropW)
                val topX = (maxOffX * topPct).roundToInt()
                val botX = (maxOffX * botPct).roundToInt()
                val offY = max(0, (srcH - cropH) / 2)

                filters.add("${currentV}split=2[sl][sr]")
                filters.add("[sl]crop=$cropW:$cropH:$topX:$offY,scale=$outW:$halfH:flags=lanczos,setsar=1[vtop]")
                filters.add("[sr]crop=$cropW:$cropH:$botX:$offY,scale=$outW:$halfH:flags=lanczos,setsar=1[vbot]")
                filters.add("[vtop][vbot]vstack=inputs=2[vbase]")
                currentV = "[vbase]"
            }
            "gaming-split" -> {
                val gObj = params.optJSONObject("gamingConfig")
                val gameAspect = gObj?.optString("gameAspect", "4:3") ?: "4:3"
                val corner = gObj?.optString("camCorner", "br") ?: "br"
                val gamePan = (gObj?.optDouble("gamePanX", 50.0) ?: 50.0).coerceIn(0.0, 100.0) / 100.0
                val camSizePct = (gObj?.optDouble("camSize", 28.0) ?: 28.0).coerceIn(16.0, 48.0) / 100.0

                var gameH = when (gameAspect) {
                    "16:9" -> (outW * 9.0 / 16.0).roundToInt()
                    "fill" -> outH - floor(outH * 0.35).toInt()
                    else -> (outW * 3.0 / 4.0).roundToInt()
                }
                gameH = max(2, min(outH, gameH - (gameH % 2)))
                var srcGameW = min(srcW, (srcH * (outW.toDouble() / gameH.toDouble())).roundToInt())
                var srcGameH = srcH
                if (srcGameW >= srcW) {
                    srcGameW = srcW
                    srcGameH = min(srcH, (srcW * (gameH.toDouble() / outW.toDouble())).roundToInt())
                }
                srcGameW = max(2, srcGameW - (srcGameW % 2))
                srcGameH = max(2, srcGameH - (srcGameH % 2))
                val srcGameX = ((srcW - srcGameW) * gamePan).roundToInt()
                val srcGameY = ((srcH - srcGameH) / 2)

                if (corner == "none" || aspectRatio == "1:1") {
                    filters.add("${currentV}split=2[gbg][ggame]")
                    filters.add("[gbg]scale=$outW:$outH:force_original_aspect_ratio=increase,crop=$outW:$outH,boxblur=22:4,eq=brightness=-0.16,setsar=1[vbg]")
                    filters.add("[ggame]crop=$srcGameW:$srcGameH:$srcGameX:$srcGameY,scale=$outW:$gameH:flags=lanczos,setsar=1[vfg]")
                    filters.add("[vbg][vfg]overlay=0:(H-h)/2[vbase]")
                } else {
                    val topH = max(2, floor(outH * 0.35).toInt().let { it - (it % 2) })
                    var camW = (srcW * camSizePct).roundToInt()
                    var camH = (camW * (topH.toDouble() / outW.toDouble())).roundToInt()
                    if (camH > srcH) {
                        camH = srcH
                        camW = (camH * (outW.toDouble() / topH.toDouble())).roundToInt()
                    }
                    camW = max(2, camW - (camW % 2))
                    camH = max(2, camH - (camH % 2))
                    val padB = (srcH * 0.06).roundToInt()
                    var camX = max(0, srcW - camW)
                    var camY = max(0, srcH - camH - padB)
                    when (corner) {
                        "bl" -> { camX = 0; camY = max(0, srcH - camH - padB) }
                        "tr" -> { camX = max(0, srcW - camW); camY = 0 }
                        "tl" -> { camX = 0; camY = 0 }
                        "custom" -> {
                            val rx = (gObj?.optDouble("camX", 75.0) ?: 75.0).coerceIn(0.0, 100.0) / 100.0
                            val ry = (gObj?.optDouble("camY", 72.0) ?: 72.0).coerceIn(0.0, 100.0) / 100.0
                            camX = ((srcW - camW) * rx).roundToInt()
                            camY = ((srcH - camH) * ry).roundToInt()
                        }
                    }
                    val stackH = min(outH, topH + gameH)
                    val startY = max(0, (outH - stackH) / 2)
                    filters.add("${currentV}split=3[gbg][gcam][ggame]")
                    filters.add("[gbg]scale=$outW:$outH:force_original_aspect_ratio=increase,crop=$outW:$outH,boxblur=22:4,eq=brightness=-0.18,setsar=1[vbg]")
                    filters.add("[gcam]crop=$camW:$camH:$camX:$camY,scale=$outW:$topH:flags=lanczos,setsar=1[vcam]")
                    filters.add("[ggame]crop=$srcGameW:$srcGameH:$srcGameX:$srcGameY,scale=$outW:$gameH:flags=lanczos,setsar=1[vgame]")
                    filters.add("[vbg][vcam]overlay=0:$startY[vs1]")
                    filters.add("[vs1][vgame]overlay=0:${startY + topH}[vbase]")
                }
                currentV = "[vbase]"
            }
            else -> {
                // center / manual / face-track fallback
                val targetAspect = outW.toDouble() / outH.toDouble()
                var cropW = min(srcW, (srcH * targetAspect).roundToInt())
                var cropH = min(srcH, (cropW / targetAspect).roundToInt())
                cropW = max(2, cropW - (cropW % 2))
                cropH = max(2, cropH - (cropH % 2))
                val pct = if (cropMode == "manual") manualOffsetPct / 100.0 else 0.5
                val offX = ((srcW - cropW) * pct).roundToInt()
                val offY = max(0, (srcH - cropH) / 2)
                filters.add("${currentV}crop=$cropW:$cropH:$offX:$offY,scale=$outW:$outH:flags=lanczos,setsar=1[vbase]")
                currentV = "[vbase]"
            }
        }

        if (overlayIdx >= 0) {
            filters.add("[$overlayIdx:v]scale=$outW:$outH,format=rgba[ovl]")
            filters.add("${currentV}[ovl]overlay=0:0:shortest=1[vov1]")
            currentV = "[vov1]"
        }

        if (hookIdx >= 0) {
            filters.add("[$hookIdx:v]scale=$outW:$outH,format=rgba[hkl]")
            val enableExpr = if (hookDuration > 0.0) ":enable='lte(t,${String.format(Locale.US, "%.2f", hookDuration)})'" else ""
            filters.add("${currentV}[hkl]overlay=0:0$enableExpr:shortest=1[vov2]")
            currentV = "[vov2]"
        }

        // Audio filter chain
        var mapAudio = "0:a?"
        if (bgmIdx >= 0 && hasAudio) {
            val voiceFilter = if (enableAudioNorm) "loudnorm=I=-16:TP=-1.5:LRA=11" else "anull"
            filters.add("[0:a]$voiceFilter[va]")
            filters.add("[$bgmIdx:a]volume=${String.format(Locale.US, "%.2f", bgmVolume)}[ba]")
            filters.add("[va][ba]amix=inputs=2:duration=first:dropout_transition=2[aout]")
            mapAudio = "[aout]"
        } else if (bgmIdx >= 0) {
            filters.add("[$bgmIdx:a]volume=${String.format(Locale.US, "%.2f", bgmVolume)}[aout]")
            mapAudio = "[aout]"
        } else if (enableAudioNorm && hasAudio) {
            filters.add("[0:a]loudnorm=I=-16:TP=-1.5:LRA=11[aout]")
            mapAudio = "[aout]"
        }

        args.addAll(
            listOf(
                "-filter_complex", filters.joinToString(";"),
                "-map", currentV,
                "-map", mapAudio,
                "-c:v", "libx264",
                "-preset", "ultrafast",
                "-crf", if (isHd) "21" else "24",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                "-b:a", "128k",
                "-movflags", "+faststart",
                outputFile.absolutePath
            )
        )

        onProgress(20, "Merender klip dengan FFmpeg...")
        val pb = ProcessBuilder(args)
        pb.redirectErrorStream(true)
        val env = pb.environment()
        val libPaths = listOf(
            File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").absolutePath,
            File(context.filesDir, "youtubedl-android/packages/ffmpeg/usr/lib").absolutePath,
            File(context.noBackupFilesDir, "youtubedl-android/packages/python/usr/lib").absolutePath,
            context.applicationInfo.nativeLibraryDir
        ).filter { File(it).exists() }
        env["LD_LIBRARY_PATH"] = (libPaths + listOfNotNull(env["LD_LIBRARY_PATH"])).joinToString(":")

        val proc = pb.start()
        try { proc.outputStream.close() } catch (_: Exception) {}
        runningProcs[jobId] = proc

        val timeRegex = Regex("""time=(\d+):(\d+):(\d+(?:\.\d+)?)""")
        val reader = BufferedReader(InputStreamReader(proc.inputStream))
        var lastLine = ""
        reader.forEachLine { line ->
            lastLine = line
            val m = timeRegex.find(line)
            if (m != null) {
                val cur = m.groupValues[1].toDouble() * 3600 +
                    m.groupValues[2].toDouble() * 60 +
                    m.groupValues[3].toDouble()
                val pct = min(98, max(20, (20 + (cur / durationSec) * 78).roundToInt()))
                onProgress(pct, "Merender klip ($pct%)...")
            }
        }

        val exitCode = proc.waitFor()
        runningProcs.remove(jobId)
        if (exitCode != 0) {
            throw RuntimeException("FFmpeg gagal (exit $exitCode): $lastLine")
        }
        onProgress(100, "Selesai!")
    }

    private fun decodeBase64Png(dataUrl: String, dest: File): File? {
        if (dataUrl.isBlank()) return null
        val comma = dataUrl.indexOf(',')
        val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
        if (b64.isBlank()) return null
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            dest.writeBytes(bytes)
            dest
        } catch (_: Exception) {
            null
        }
    }
}
