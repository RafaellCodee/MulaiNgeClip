package com.mulaingeclip.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class LocalClipServer(
    private val context: Context,
    port: Int = 3000
) : NanoHTTPD("127.0.0.1", port) {

    private val cacheDir = File(context.cacheDir, "media_cache").apply { mkdirs() }
    private val uploadDir = File(context.filesDir, "uploads").apply { mkdirs() }
    private val outputDir = File(context.filesDir, "outputs").apply { mkdirs() }
    private val bgmDir = File(context.filesDir, "bgm").apply { mkdirs() }
    private val tempDir = File(context.cacheDir, "temp").apply { mkdirs() }

    private fun getUnifiedMediaDir(): File {
        val canWriteRoot = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        if (canWriteRoot) {
            val pub = File(Environment.getExternalStorageDirectory(), "MulaiNgeClip/Media")
            if (pub.exists() || pub.mkdirs()) return pub
        }
        return uploadDir
    }

    private val renderEngine = RenderEngine(context)
    private val executor = Executors.newCachedThreadPool()

    data class JobState(
        val id: String,
        @Volatile var status: String = "queued",
        @Volatile var stage: String = "Menyiapkan...",
        @Volatile var progress: Int = 0,
        @Volatile var error: String? = null,
        @Volatile var outputName: String? = null
    ) {
        fun toJson(): JSONObject {
            val obj = JSONObject()
            obj.put("id", id)
            obj.put("status", status)
            obj.put("stage", stage)
            obj.put("progress", progress)
            if (error != null) obj.put("error", error)
            if (outputName != null) {
                val f = JSONObject()
                f.put("name", outputName)
                f.put("url", "/outputs/${URLEncoder.encode(outputName, "UTF-8").replace("+", "%20")}")
                obj.put("outputFile", f)
            }
            return obj
        }
    }

    private val jobs = ConcurrentHashMap<String, JobState>()

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val method = session.method

        return try {
            when {
                method == Method.GET && uri == "/api/health" -> handleHealth()
                method == Method.GET && uri == "/api/storage" -> handleStorage()
                method == Method.POST && uri == "/api/cache/clear" -> handleClearCache()
                method == Method.GET && uri == "/api/media/library" -> handleListMediaLibrary()
                method == Method.DELETE && uri.startsWith("/api/media/library/") -> handleDeleteMediaLibrary(uri.removePrefix("/api/media/library/"))
                method == Method.POST && uri == "/api/media/import-youtube" -> handleImportYoutube(session)
                method == Method.POST && uri == "/api/subtitles/preview" -> handleSubtitlePreview(session)
                method == Method.POST && uri == "/api/upload-video" -> handleUploadFile(session, getUnifiedMediaDir(), true)
                method == Method.GET && uri == "/api/bgm" -> handleListDir(bgmDir)
                method == Method.POST && uri == "/api/bgm/upload" -> handleUploadFile(session, bgmDir, false)
                method == Method.DELETE && uri.startsWith("/api/bgm/") -> handleDeleteFile(bgmDir, uri.removePrefix("/api/bgm/"))
                method == Method.POST && uri == "/api/render" -> handleRender(session)
                method == Method.GET && uri.matches(Regex("^/api/jobs/[^/]+/events$")) -> {
                    val id = uri.removePrefix("/api/jobs/").removeSuffix("/events")
                    handleJobEvents(id)
                }
                method == Method.GET && uri.matches(Regex("^/api/jobs/[^/]+$")) -> {
                    val id = uri.removePrefix("/api/jobs/")
                    val job = jobs[id] ?: return jsonRes(Response.Status.NOT_FOUND, JSONObject().put("error", "Job tidak ditemukan."))
                    jsonRes(Response.Status.OK, job.toJson())
                }
                method == Method.POST && uri.matches(Regex("^/api/jobs/[^/]+/cancel$")) -> {
                    val id = uri.removePrefix("/api/jobs/").removeSuffix("/cancel")
                    val ok = renderEngine.cancel(id)
                    jobs[id]?.apply { status = "cancelled"; stage = "Dibatalkan" }
                    jsonRes(Response.Status.OK, JSONObject().put("cancelled", ok))
                }
                method == Method.GET && uri == "/api/outputs" -> handleListDir(outputDir)
                method == Method.POST && uri.matches(Regex("^/api/outputs/.+/save-gallery$")) -> {
                    val name = decodeSegment(uri.removePrefix("/api/outputs/").removeSuffix("/save-gallery"))
                    handleSaveGallery(name)
                }
                method == Method.DELETE && uri.startsWith("/api/outputs/") -> handleDeleteFile(outputDir, uri.removePrefix("/api/outputs/"))
                method == Method.GET && uri.startsWith("/outputs/") -> serveRangeVideo(session, File(outputDir, decodeSegment(uri.removePrefix("/outputs/"))))
                method == Method.GET && uri.startsWith("/media/library/") -> serveMediaLibraryFile(session, decodeSegment(uri.removePrefix("/media/library/")))
                method == Method.GET && uri.startsWith("/media/cache/") -> serveRangeVideo(session, File(cacheDir, decodeSegment(uri.removePrefix("/media/cache/"))))
                method == Method.GET && uri.startsWith("/media/uploads/") -> serveRangeVideo(session, File(uploadDir, decodeSegment(uri.removePrefix("/media/uploads/"))))
                method == Method.GET && uri.startsWith("/fonts/") -> serveAsset("fonts/${decodeSegment(uri.removePrefix("/fonts/"))}")
                method == Method.GET -> serveWebAsset(uri)
                else -> jsonRes(Response.Status.NOT_FOUND, JSONObject().put("error", "Endpoint tidak ditemukan."))
            }
        } catch (e: Exception) {
            jsonRes(Response.Status.INTERNAL_ERROR, JSONObject().put("error", e.message ?: "Internal error"))
        }
    }

    private fun handleHealth(): Response {
        val ffmpegOk = renderEngine.findFfmpegBinary() != null
        val obj = JSONObject().apply {
            put("ok", true)
            put("isTermux", true) // Enables Save-to-Gallery button in React UI
            put("isAndroidApp", true)
            put("tools", JSONObject().apply {
                put("ffmpeg", JSONObject().put("ok", ffmpegOk))
                put("ytdlp", JSONObject().put("ok", true))
            })
        }
        return jsonRes(Response.Status.OK, obj)
    }

    private fun handleStorage(): Response {
        val cacheBytes = cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
        val obj = JSONObject().apply {
            put("cache", JSONObject().put("bytes", cacheBytes).put("files", cacheDir.listFiles()?.size ?: 0))
        }
        return jsonRes(Response.Status.OK, obj)
    }

    private fun handleClearCache(): Response {
        cacheDir.listFiles()?.forEach { it.delete() }
        return jsonRes(Response.Status.OK, JSONObject().put("cleared", true))
    }

    private fun handleImportYoutube(session: IHTTPSession): Response {
        val body = readJsonBody(session)
        val url = body.optString("url", "").trim()
        if (url.isBlank()) {
            return jsonRes(Response.Status.BAD_REQUEST, JSONObject().put("error", "URL YouTube wajib diisi."))
        }

        val pipeIn = PipedInputStream(64 * 1024)
        val pipeOut = PipedOutputStream(pipeIn)

        executor.execute {
            val emitLock = Any()
            val lastPct = AtomicInteger(8)
            val lastStage = AtomicReference("Mengambil info video...")
            val finished = AtomicBoolean(false)

            fun emit(obj: JSONObject) {
                synchronized(emitLock) {
                    try {
                        pipeOut.write((obj.toString() + "\n").toByteArray(Charsets.UTF_8))
                        pipeOut.flush()
                    } catch (_: Exception) {}
                }
            }

            // Heartbeat keeps HTTP stream alive while yt-dlp fetches info or downloads
            val heartbeat = Thread {
                try {
                    while (!finished.get()) {
                        Thread.sleep(2000)
                        if (!finished.get()) {
                            emit(JSONObject().put("type", "progress").put("progress", lastPct.get()).put("stage", lastStage.get()))
                        }
                    }
                } catch (_: InterruptedException) {}
            }.apply { isDaemon = true; start() }

            try {
                emit(JSONObject().put("type", "progress").put("progress", 8).put("stage", "Mengambil info video..."))
                val infoReq = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--ignore-no-formats-error")
                    addOption("--extractor-args", "youtube:player_client=android_vr,default")
                }
                val info = YoutubeDL.getInstance().getInfo(infoReq)
                val vidId = (info.id ?: UUID.randomUUID().toString().take(8)).replace(Regex("[^a-zA-Z0-9_-]"), "")
                val title = info.title ?: "Video YouTube"
                val thumb = info.thumbnail ?: ""
                var actualFile: File? = cacheDir.listFiles()
                    ?.filter { it.isFile && it.name.startsWith("${vidId}_720p") && !it.name.endsWith(".part") && it.length() > 50_000 }
                    ?.maxByOrNull { it.lastModified() }

                if (actualFile == null) {
                    lastPct.set(18)
                    lastStage.set("Mengunduh video ke HP...")
                    emit(JSONObject().put("type", "progress").put("progress", 18).put("stage", "Mengunduh video ke HP..."))
                    val dlProgress: (Float, Long, String) -> Unit = { pct, _, _ ->
                        val mapped = (18 + (pct.coerceIn(0f, 100f) * 0.8f)).toInt().coerceIn(18, 98)
                        val stageMsg = "Mengunduh ${pct.toInt()}%..."
                        lastPct.set(mapped)
                        lastStage.set(stageMsg)
                        emit(JSONObject().put("type", "progress").put("progress", mapped).put("stage", stageMsg))
                    }
                    val outTpl = File(cacheDir, "${vidId}_720p.%(ext)s").absolutePath
                    try {
                        val req = YoutubeDLRequest(url).apply {
                            addOption(
                                "-f",
                                "bestvideo[height<=720][vcodec^=avc1]+bestaudio[ext=m4a]/bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]/best"
                            )
                            addOption("--merge-output-format", "mp4")
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--extractor-args", "youtube:player_client=android_vr,default")
                            addOption("-o", outTpl)
                        }
                        YoutubeDL.getInstance().execute(req, null, dlProgress)
                    } catch (_: Exception) {
                        val fallbackReq = YoutubeDLRequest(url).apply {
                            addOption("--merge-output-format", "mp4")
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--extractor-args", "youtube:player_client=android_vr,ios,tv")
                            addOption("-o", outTpl)
                        }
                        YoutubeDL.getInstance().execute(fallbackReq, null, dlProgress)
                    }
                    actualFile = cacheDir.listFiles()
                        ?.filter { it.isFile && it.name.startsWith("${vidId}_720p") && !it.name.endsWith(".part") && it.length() > 10_000 }
                        ?.maxByOrNull { it.lastModified() }
                }

                val resolvedFile = actualFile ?: throw RuntimeException("File hasil unduhan tidak ditemukan di cache.")
                val cleanDisplay = "${title.replace(Regex("[^a-zA-Z0-9 _-]"), "").trim().take(48).ifBlank { vidId }}.mp4"
                val mediaDir = getUnifiedMediaDir()
                val unifiedFile = File(mediaDir, cleanDisplay)
                if (resolvedFile.absolutePath != unifiedFile.absolutePath) {
                    try {
                        resolvedFile.copyTo(unifiedFile, overwrite = true)
                        MediaScannerConnection.scanFile(context, arrayOf(unifiedFile.absolutePath), null, null)
                    } catch (_: Exception) {
                        saveVideoToPublicFolder(resolvedFile, "Media", cleanDisplay)
                    }
                }
                val finalName = if (unifiedFile.exists()) unifiedFile.name else resolvedFile.name
                saveMediaMeta(finalName, url, vidId, title, thumb)
                val finalFile = if (unifiedFile.exists() && unifiedFile.length() > 10_000) unifiedFile else resolvedFile
                val (_, _, durSec) = renderEngine.probeVideo(finalFile)
                val finalDur = if (durSec > 0) durSec else info.duration

                val media = JSONObject().apply {
                    put("id", "lib_${finalFile.name}")
                    put("videoId", vidId)
                    put("url", url)
                    put("title", title)
                    put("duration", finalDur)
                    put("thumbnail", thumb)
                    put("localCacheFile", finalFile.name)
                    put("localMediaFile", finalFile.name)
                    put("previewUrl", "/media/library/${URLEncoder.encode(finalFile.name, "UTF-8").replace("+", "%20")}")
                    put("suggestedClips", JSONArray())
                    put("heatmap", JSONArray())
                }
                emit(JSONObject().put("type", "done").put("progress", 100).put("media", media))
            } catch (e: Exception) {
                emit(JSONObject().put("type", "error").put("error", e.message ?: "Gagal mengunduh video."))
            } finally {
                finished.set(true)
                heartbeat.interrupt()
                try { pipeOut.close() } catch (_: Exception) {}
            }
        }

        return newChunkedResponse(Response.Status.OK, "application/x-ndjson; charset=utf-8", pipeIn)
    }

    private fun handleUploadFile(session: IHTTPSession, targetDir: File, isVideo: Boolean): Response {
        val rawName = decodeSegment(session.headers["x-file-name"] ?: if (isVideo) "video.mp4" else "music.mp3")
        val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val savedName = if (isVideo) "${UUID.randomUUID().toString().take(8)}_$safeName" else safeName
        val dest = File(targetDir, savedName)

        val contentLen = session.headers["content-length"]?.toLongOrNull() ?: -1L
        val inp = session.inputStream
        FileOutputStream(dest).use { out ->
            val buf = ByteArray(16 * 1024)
            var remaining = contentLen
            while (remaining != 0L) {
                val toRead = if (remaining > 0) minOf(buf.size.toLong(), remaining).toInt() else buf.size
                val n = inp.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                if (remaining > 0) remaining -= n
            }
        }

        return if (isVideo) {
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
            val (w, h, dur) = renderEngine.probeVideo(dest)
            jsonRes(Response.Status.OK, JSONObject().apply {
                put("localVideoFile", savedName)
                put("localMediaFile", savedName)
                put("previewUrl", "/media/library/${URLEncoder.encode(savedName, "UTF-8").replace("+", "%20")}")
                put("title", safeName.substringBeforeLast('.'))
                put("duration", dur)
                put("width", w)
                put("height", h)
                put("sizeBytes", dest.length())
            })
        } else {
            val res = JSONObject().put("uploaded", savedName).put("items", listDirJson(bgmDir))
            jsonRes(Response.Status.OK, res)
        }
    }

    private fun findLibraryFile(name: String): File? {
        val safe = File(name).name
        val dirs = listOf(getUnifiedMediaDir(), uploadDir, cacheDir).distinctBy { it.absolutePath }
        return dirs.map { File(it, safe) }.firstOrNull { it.exists() && it.isFile }
    }

    private fun handleListMediaLibrary(): Response {
        val videoExts = setOf("mp4", "mkv", "webm", "mov", "m4v")
        val seen = LinkedHashMap<String, File>()
        val dirs = listOf(getUnifiedMediaDir(), uploadDir, cacheDir).distinctBy { it.absolutePath }
        for (d in dirs) {
            d.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && it.length() > 10_000 && videoExts.contains(it.extension.lowercase()) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { f -> if (!seen.containsKey(f.name)) seen[f.name] = f }
        }
        val arr = JSONArray()
        val metaMap = loadMediaMetaMap()
        seen.values.sortedByDescending { it.lastModified() }.forEach { f ->
            val (_, _, dur) = renderEngine.probeVideo(f)
            val meta = metaMap.optJSONObject(f.name)
            val ytUrl = meta?.optString("url", "").orEmpty()
            val ytId = meta?.optString("videoId", "").orEmpty()
            val ytTitle = meta?.optString("title", "").orEmpty().ifBlank { f.name.substringBeforeLast('.') }
            val ytThumb = meta?.optString("thumbnail", "").orEmpty()
            arr.put(JSONObject().apply {
                put("id", "lib_${f.name}")
                put("type", if (ytUrl.isNotBlank()) "youtube" else "local")
                if (ytUrl.isNotBlank()) put("url", ytUrl)
                if (ytId.isNotBlank()) put("videoId", ytId)
                if (ytThumb.isNotBlank()) put("thumbnail", ytThumb)
                put("name", f.name)
                put("localMediaFile", f.name)
                put("localVideoFile", f.name)
                put("title", ytTitle)
                put("duration", dur)
                put("sizeBytes", f.length())
                put("previewUrl", "/media/library/${URLEncoder.encode(f.name, "UTF-8").replace("+", "%20")}")
            })
        }
        return jsonRes(Response.Status.OK, JSONObject().put("items", arr))
    }

    private fun loadMediaMetaMap(): JSONObject {
        val f = File(cacheDir, "media_meta.json")
        if (!f.exists()) return JSONObject()
        return try { JSONObject(f.readText(Charsets.UTF_8)) } catch (_: Exception) { JSONObject() }
    }

    private fun saveMediaMeta(fileName: String, url: String, videoId: String, title: String, thumbnail: String) {
        try {
            val map = loadMediaMetaMap()
            map.put(
                fileName,
                JSONObject()
                    .put("url", url)
                    .put("videoId", videoId)
                    .put("title", title)
                    .put("thumbnail", thumbnail)
            )
            File(cacheDir, "media_meta.json").writeText(map.toString(), Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    private fun handleSubtitlePreview(session: IHTTPSession): Response {
        val body = readJsonBody(session)
        val url = body.optString("url", "").trim()
        val videoId = body.optString("videoId", "").trim()
        val subLang = body.optString("subLang", "auto")
        val startSec = body.optDouble("startSec", 0.0)
        val endSec = body.optDouble("endSec", startSec + 30.0)
        val wordsPerLine = body.optInt("wordsPerLine", 2)
        val timeOffsetMs = body.optInt("timeOffsetMs", 0)

        if (url.isBlank()) {
            return jsonRes(Response.Status.BAD_REQUEST, JSONObject().put("error", "Subtitle otomatis memerlukan sumber video YouTube."))
        }

        return try {
            val result = SubtitleEngine.fetchSubtitles(
                url = url,
                videoId = videoId,
                lang = subLang,
                cacheDir = cacheDir,
                startSec = startSec,
                endSec = endSec,
                wordsPerLine = wordsPerLine,
                timeOffsetMs = timeOffsetMs
            )
            jsonRes(Response.Status.OK, SubtitleEngine.toJson(result))
        } catch (e: Exception) {
            jsonRes(Response.Status.BAD_REQUEST, JSONObject().put("error", e.message ?: "Gagal mengambil subtitle."))
        }
    }

    private fun handleDeleteMediaLibrary(rawName: String): Response {
        val safe = File(decodeSegment(rawName)).name
        var deleted = false
        val dirs = listOf(getUnifiedMediaDir(), uploadDir, cacheDir).distinctBy { it.absolutePath }
        for (d in dirs) {
            val f = File(d, safe)
            if (f.exists() && f.delete()) deleted = true
        }
        return jsonRes(Response.Status.OK, JSONObject().put("deleted", deleted))
    }

    private fun serveMediaLibraryFile(session: IHTTPSession, name: String): Response {
        val f = findLibraryFile(name)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        return serveRangeVideo(session, f)
    }

    private fun handleRender(session: IHTTPSession): Response {
        val body = readJsonBody(session)
        val mediaName = body.optString("localMediaFile", "").trim()
        val localName = body.optString("localVideoFile", "").trim()
        val cacheName = body.optString("localCacheFile", "").trim()
        val videoId = body.optString("videoId", "").replace(Regex("[^a-zA-Z0-9_-]"), "")

        val inputFile: File? = when {
            mediaName.isNotBlank() && findLibraryFile(mediaName) != null -> findLibraryFile(mediaName)
            localName.isNotBlank() && findLibraryFile(localName) != null -> findLibraryFile(localName)
            cacheName.isNotBlank() && findLibraryFile(cacheName) != null -> findLibraryFile(cacheName)
            videoId.isNotBlank() -> listOf(getUnifiedMediaDir(), cacheDir)
                .flatMap { it.listFiles()?.toList().orEmpty() }
                .filter { it.isFile && it.name.startsWith(videoId) && !it.name.endsWith(".part") && it.length() > 10_000 }
                .maxByOrNull { it.lastModified() }
            else -> null
        } ?: listOf(getUnifiedMediaDir(), uploadDir, cacheDir)
            .flatMap { it.listFiles()?.toList().orEmpty() }
            .filter { it.isFile && !it.name.endsWith(".part") && it.length() > 10_000 }
            .maxByOrNull { it.lastModified() }

        if (inputFile == null || !inputFile.exists()) {
            return jsonRes(Response.Status.BAD_REQUEST, JSONObject().put("error", "File video sumber tidak ditemukan."))
        }

        val jobId = UUID.randomUUID().toString().replace("-", "").take(12)
        val job = JobState(id = jobId, status = "running", stage = "Menyiapkan render...", progress = 5)
        jobs[jobId] = job

        executor.execute {
            val workDir = File(tempDir, jobId)
            try {
                val safeTitle = body.optString("clipTitle", "clip").replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
                val outName = "${safeTitle}_${System.currentTimeMillis() / 1000}.mp4"
                val outFile = File(outputDir, outName)
                val bgmName = body.optString("bgmFile", "")
                val bgmFile = if (bgmName.isNotBlank()) File(bgmDir, File(bgmName).name) else null

                renderEngine.renderClip(jobId, inputFile, outFile, workDir, bgmFile, cacheDir, body) { pct, stage ->
                    job.progress = pct
                    job.stage = stage
                }
                job.progress = 99
                job.stage = "Menyimpan ke MulaiNgeClip/Export..."
                val savedPublic = saveVideoToPublicFolder(outFile, "Export", outName)
                job.outputName = outName
                job.progress = 100
                job.stage = if (savedPublic != null) "Selesai! Tersimpan di $savedPublic" else "Selesai!"
                job.status = "done"
            } catch (e: Exception) {
                if (job.status != "cancelled") {
                    job.status = "error"
                    job.stage = "Gagal"
                    job.error = e.message ?: "Render gagal."
                }
            } finally {
                workDir.deleteRecursively()
            }
        }

        return jsonRes(Response.Status.ACCEPTED, JSONObject().put("jobId", jobId).put("job", job.toJson()))
    }

    private fun handleJobEvents(jobId: String): Response {
        val job = jobs[jobId] ?: return jsonRes(Response.Status.NOT_FOUND, JSONObject().put("error", "Job tidak ditemukan."))
        val pipeIn = PipedInputStream(32 * 1024)
        val pipeOut = PipedOutputStream(pipeIn)

        executor.execute {
            try {
                while (true) {
                    val payload = "data: ${job.toJson()}\n\n"
                    pipeOut.write(payload.toByteArray(Charsets.UTF_8))
                    pipeOut.flush()
                    if (job.status == "done" || job.status == "error" || job.status == "cancelled") break
                    Thread.sleep(350)
                }
            } catch (_: Exception) {
            } finally {
                try { pipeOut.close() } catch (_: Exception) {}
            }
        }

        return newChunkedResponse(Response.Status.OK, "text/event-stream", pipeIn).apply {
            addHeader("Cache-Control", "no-cache")
            addHeader("Connection", "keep-alive")
        }
    }

    private fun saveVideoToPublicFolder(src: File, subFolder: String, displayName: String = src.name): String? {
        if (!src.exists()) return null

        // 1. Try direct root folder /storage/emulated/0/MulaiNgeClip/<subFolder>/
        val canWriteRoot = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        if (canWriteRoot) {
            try {
                val rootDir = File(Environment.getExternalStorageDirectory(), "MulaiNgeClip/$subFolder")
                if (rootDir.exists() || rootDir.mkdirs()) {
                    val dest = File(rootDir, displayName)
                    src.copyTo(dest, overwrite = true)
                    MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
                    return "MulaiNgeClip/$subFolder/$displayName"
                }
            } catch (_: Exception) {
                // Fall through to MediaStore fallback
            }
        }

        // 2. Graceful fallback to Movies/MulaiNgeClip/<subFolder>/ if All Files Access not granted
        return try {
            val relPath = "${Environment.DIRECTORY_MOVIES}/MulaiNgeClip/$subFolder"
            val ext = displayName.substringAfterLast('.', "mp4").lowercase()
            val mime = when (ext) {
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                else -> "video/mp4"
            }
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, relPath)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { inp -> inp.copyTo(out) }
            }
            "$relPath/$displayName"
        } catch (_: Exception) {
            null
        }
    }

    private fun handleSaveGallery(name: String): Response {
        val src = File(outputDir, File(name).name)
        if (!src.exists()) return jsonRes(Response.Status.NOT_FOUND, JSONObject().put("error", "File tidak ditemukan."))
        val savedPath = saveVideoToPublicFolder(src, "Export", src.name)
            ?: return jsonRes(Response.Status.INTERNAL_ERROR, JSONObject().put("error", "Gagal menyimpan ke Galeri."))
        return jsonRes(Response.Status.OK, JSONObject().put("saved", true).put("savedPath", savedPath))
    }

    private fun handleListDir(dir: File): Response =
        jsonRes(Response.Status.OK, JSONObject().put("items", listDirJson(dir)))

    private fun listDirJson(dir: File): JSONArray {
        val arr = JSONArray()
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { f ->
            if (f.isFile) {
                arr.put(JSONObject().put("name", f.name).put("sizeBytes", f.length()))
            }
        }
        return arr
    }

    private fun handleDeleteFile(dir: File, rawName: String): Response {
        val f = File(dir, File(decodeSegment(rawName)).name)
        val ok = f.exists() && f.delete()
        return jsonRes(if (ok) Response.Status.OK else Response.Status.NOT_FOUND, JSONObject().put("deleted", ok).put("items", listDirJson(dir)))
    }

    private fun serveRangeVideo(session: IHTTPSession, file: File): Response {
        if (!file.exists()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        val fileLen = file.length()
        val range = session.headers["range"]
        if (range != null && range.startsWith("bytes=")) {
            val parts = range.removePrefix("bytes=").split("-")
            val start = parts[0].toLongOrNull() ?: 0L
            val end = parts.getOrNull(1)?.toLongOrNull()?.coerceAtMost(fileLen - 1) ?: (fileLen - 1)
            val len = (end - start + 1).coerceAtLeast(1L)
            val fis = FileInputStream(file)
            fis.skip(start)
            return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, "video/mp4", fis, len).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Range", "bytes $start-$end/$fileLen")
            }
        }
        return newFixedLengthResponse(Response.Status.OK, "video/mp4", FileInputStream(file), fileLen).apply {
            addHeader("Accept-Ranges", "bytes")
        }
    }

    private fun serveWebAsset(uri: String): Response {
        val clean = uri.removePrefix("/").ifBlank { "index.html" }
        val direct = tryOpenAsset("web/$clean")
        if (direct != null) return direct
        // SPA fallback for /project/:id
        return tryOpenAsset("web/index.html")
            ?: newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Web assets missing. Run npm run sync:android")
    }

    private fun serveAsset(path: String): Response =
        tryOpenAsset(path) ?: newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")

    private fun tryOpenAsset(assetPath: String): Response? {
        return try {
            val stream = context.assets.open(assetPath)
            val mime = when (assetPath.substringAfterLast('.', "").lowercase()) {
                "html" -> "text/html; charset=utf-8"
                "css" -> "text/css; charset=utf-8"
                "js" -> "application/javascript; charset=utf-8"
                "json" -> "application/json; charset=utf-8"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "svg" -> "image/svg+xml"
                "webm" -> "video/webm"
                "mp4" -> "video/mp4"
                "ttf" -> "font/ttf"
                else -> "application/octet-stream"
            }
            newChunkedResponse(Response.Status.OK, mime, stream)
        } catch (_: Exception) {
            null
        }
    }

    private fun readJsonBody(session: IHTTPSession): JSONObject {
        val len = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (len <= 0) return JSONObject()
        val buf = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = session.inputStream.read(buf, read, len - read)
            if (n <= 0) break
            read += n
        }
        val raw = String(buf, 0, read, Charsets.UTF_8)
        return if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }

    private fun decodeSegment(s: String): String =
        try { URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }

    private fun jsonRes(status: Response.Status, obj: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", obj.toString())
}
