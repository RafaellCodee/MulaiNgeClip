package com.mulaingeclip.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object SubtitleEngine {

    data class WordItem(val startSec: Double, val endSec: Double, val text: String)
    data class CueItem(val startSec: Double, val endSec: Double, val text: String)
    data class SubtitleResult(val cues: List<CueItem>, val words: List<WordItem>)

    fun fetchSubtitles(
        url: String,
        videoId: String,
        lang: String,
        cacheDir: File,
        startSec: Double,
        endSec: Double,
        wordsPerLine: Int = 2,
        timeOffsetMs: Int = 0
    ): SubtitleResult {
        val safeId = videoId.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "sub_${url.hashCode()}" }
        val safeLang = if (lang.isBlank() || lang == "auto") "id,en,ms" else "$lang,id,en"
        val subDir = File(cacheDir, "subs").apply { mkdirs() }

        var vttFile = findCachedVtt(subDir, safeId, lang)
        if (vttFile == null) {
            val outTpl = File(subDir, "${safeId}.%(ext)s").absolutePath
            try {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--skip-download")
                    addOption("--write-auto-subs")
                    addOption("--write-subs")
                    addOption("--sub-format", "vtt")
                    addOption("--sub-langs", safeLang)
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("-o", outTpl)
                }
                YoutubeDL.getInstance().execute(req, null, null)
            } catch (_: Exception) {
                val fallback = YoutubeDLRequest(url).apply {
                    addOption("--skip-download")
                    addOption("--write-auto-subs")
                    addOption("--write-subs")
                    addOption("--sub-format", "vtt")
                    addOption("--sub-langs", safeLang)
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--extractor-args", "youtube:player_client=web,tv")
                    addOption("-o", outTpl)
                }
                YoutubeDL.getInstance().execute(fallback, null, null)
            }
            vttFile = findCachedVtt(subDir, safeId, lang)
        }

        if (vttFile == null || !vttFile.exists()) {
            throw RuntimeException("Subtitle YouTube tidak tersedia untuk video ini.")
        }

        return parseVttForClip(vttFile.readText(Charsets.UTF_8), startSec, endSec, wordsPerLine, timeOffsetMs)
    }

    private fun findCachedVtt(subDir: File, safeId: String, lang: String): File? {
        val files = subDir.listFiles()?.filter { it.isFile && it.name.startsWith("${safeId}.") && it.name.endsWith(".vtt") }.orEmpty()
        if (files.isEmpty()) return null
        if (lang.isNotBlank() && lang != "auto") {
            files.firstOrNull { it.name.contains(".$lang.") }?.let { return it }
        }
        return files.firstOrNull { it.name.contains(".id.") }
            ?: files.firstOrNull { it.name.contains(".en.") }
            ?: files.first()
    }

    private fun parseVttTime(s: String): Double? {
        val p = s.trim().replace(',', '.').split(':')
        return try {
            when (p.size) {
                3 -> p[0].toDouble() * 3600.0 + p[1].toDouble() * 60.0 + p[2].toDouble()
                2 -> p[0].toDouble() * 60.0 + p[1].toDouble()
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseVttForClip(
        vttText: String,
        clipStartSec: Double,
        clipEndSec: Double,
        wordsPerLine: Int = 2,
        timeOffsetMs: Int = 0
    ): SubtitleResult {
        val lines = vttText.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val timeLineRegex = Regex("""(\d{1,2}:\d{2}:\d{2}[.,]\d{3}|\d{2}:\d{2}[.,]\d{3})\s*-->\s*(\d{1,2}:\d{2}:\d{2}[.,]\d{3}|\d{2}:\d{2}[.,]\d{3})""")
        val inlineTagRegex = Regex("""<(\d{1,2}:\d{2}:\d{2}[.,]\d{3}|\d{2}:\d{2}[.,]\d{3})>""")

        val rawWords = mutableListOf<WordItem>()
        val offsetSec = timeOffsetMs / 1000.0
        var lastLineText = ""

        var i = 0
        while (i < lines.size) {
            val m = timeLineRegex.find(lines[i])
            if (m != null) {
                val cueStart = parseVttTime(m.groupValues[1]) ?: 0.0
                val cueEnd = parseVttTime(m.groupValues[2]) ?: (cueStart + 1.0)
                val bodyLines = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].isNotBlank()) {
                    bodyLines.add(lines[i])
                    i++
                }
                if (cueEnd < clipStartSec - 0.5 || cueStart > clipEndSec + 0.5) continue

                val joined = bodyLines.joinToString(" ").trim()
                if (joined.isBlank()) continue

                if (inlineTagRegex.containsMatchIn(joined)) {
                    // YouTube word-level VTT: "word1<00:00:01.200><c> word2</c>"
                    val matches = inlineTagRegex.findAll(joined).toList()
                    val segments = mutableListOf<Pair<Double, String>>()
                    var prevIdx = 0
                    var curT = cueStart
                    for (tm in matches) {
                        val segText = cleanHtml(joined.substring(prevIdx, tm.range.first))
                        if (segText.isNotBlank()) segments.add(curT to segText)
                        curT = parseVttTime(tm.groupValues[1]) ?: curT
                        prevIdx = tm.range.last + 1
                    }
                    val tailText = cleanHtml(joined.substring(prevIdx))
                    if (tailText.isNotBlank()) segments.add(curT to tailText)

                    for (idx in segments.indices) {
                        val t0 = segments[idx].first
                        val t1 = if (idx + 1 < segments.size) segments[idx + 1].first else cueEnd
                        val toks = segments[idx].second.split(Regex("\\s+")).filter { it.isNotBlank() }
                        if (toks.isEmpty()) continue
                        val step = max(0.08, (t1 - t0) / toks.size)
                        toks.forEachIndexed { ti, w ->
                            val ws = t0 + ti * step + offsetSec - clipStartSec
                            val we = ws + step
                            if (we > 0.0 && ws < (clipEndSec - clipStartSec)) {
                                rawWords.add(WordItem(max(0.0, ws), min(clipEndSec - clipStartSec, we), w))
                            }
                        }
                    }
                } else {
                    // Standard VTT cue (deduplicate rolling lines)
                    val clean = cleanHtml(joined)
                    if (clean.isBlank() || clean == lastLineText) continue
                    val novel = if (lastLineText.isNotBlank() && clean.startsWith(lastLineText)) {
                        clean.removePrefix(lastLineText).trim()
                    } else clean
                    lastLineText = clean
                    if (novel.isBlank()) continue

                    val toks = novel.split(Regex("\\s+")).filter { it.isNotBlank() }
                    val dur = max(0.25, cueEnd - cueStart)
                    val step = dur / toks.size
                    toks.forEachIndexed { ti, w ->
                        val ws = cueStart + ti * step + offsetSec - clipStartSec
                        val we = ws + step
                        if (we > 0.0 && ws < (clipEndSec - clipStartSec)) {
                            rawWords.add(WordItem(max(0.0, ws), min(clipEndSec - clipStartSec, we), w))
                        }
                    }
                }
            } else {
                i++
            }
        }

        // Deduplicate rapid adjacent duplicate words from rolling auto-subs
        val deduped = mutableListOf<WordItem>()
        for (w in rawWords) {
            val prev = deduped.lastOrNull()
            if (prev != null && prev.text.equals(w.text, ignoreCase = true) && (w.startSec - prev.startSec) < 0.35) {
                continue
            }
            deduped.add(w)
        }

        val chunk = wordsPerLine.coerceIn(1, 6)
        val cues = mutableListOf<CueItem>()
        var idx = 0
        while (idx < deduped.size) {
            val endIdx = min(deduped.size, idx + chunk)
            val slice = deduped.subList(idx, endIdx)
            val cs = slice.first().startSec
            val ce = max(cs + 0.25, slice.last().endSec)
            cues.add(CueItem(cs, ce, slice.joinToString(" ") { it.text }))
            idx = endIdx
        }

        return SubtitleResult(cues, deduped)
    }

    private fun cleanHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun toJson(result: SubtitleResult): JSONObject {
        val cuesArr = JSONArray()
        result.cues.forEach { c ->
            cuesArr.put(
                JSONObject()
                    .put("startSec", c.startSec)
                    .put("endSec", c.endSec)
                    .put("text", c.text)
            )
        }
        val wordsArr = JSONArray()
        result.words.forEach { w ->
            wordsArr.put(
                JSONObject()
                    .put("startSec", w.startSec)
                    .put("endSec", w.endSec)
                    .put("text", w.text)
            )
        }
        return JSONObject().put("cues", cuesArr).put("words", wordsArr)
    }

    fun parseCustomFromParams(params: JSONObject): SubtitleResult? {
        val cuesArr = params.optJSONArray("customSubtitleCues") ?: return null
        if (cuesArr.length() == 0) return null
        val cues = mutableListOf<CueItem>()
        for (i in 0 until cuesArr.length()) {
            val o = cuesArr.optJSONObject(i) ?: continue
            val t = o.optString("text", "").trim()
            if (t.isBlank()) continue
            cues.add(CueItem(o.optDouble("startSec", 0.0), o.optDouble("endSec", 0.5), t))
        }
        val words = mutableListOf<WordItem>()
        val wordsArr = params.optJSONArray("customSubtitleWords")
        if (wordsArr != null && wordsArr.length() > 0) {
            for (i in 0 until wordsArr.length()) {
                val o = wordsArr.optJSONObject(i) ?: continue
                val t = o.optString("text", "").trim()
                if (t.isBlank()) continue
                words.add(WordItem(o.optDouble("startSec", 0.0), o.optDouble("endSec", 0.5), t))
            }
        }
        return if (cues.isNotEmpty()) SubtitleResult(cues, words) else null
    }
}

/**
 * Hardware-friendly GPU Karaoke Subtitle Overlay for AndroidX Media3 Transformer.
 * Caches rendered Bitmap per active word so GPU throughput stays at full speed.
 */
@OptIn(UnstableApi::class)
class SubtitleBitmapOverlay(
    private val outW: Int,
    private val outH: Int,
    private val cues: List<SubtitleEngine.CueItem>,
    private val words: List<SubtitleEngine.WordItem>,
    subStyle: JSONObject?
) : BitmapOverlay() {

    private val primaryColor: Int = parseColor(subStyle?.optString("primaryColor", "#ffffff"), Color.WHITE)
    private val highlightColor: Int = parseColor(subStyle?.optString("highlightColor", "#c8ff00"), Color.parseColor("#c8ff00"))
    private val borderMode: String = subStyle?.optString("borderMode", "outline") ?: "outline"
    private val textCase: String = subStyle?.optString("textCase", "lower") ?: "lower"
    private val fontSizeScale: Float = (subStyle?.optDouble("fontSize", 60.0) ?: 60.0).toFloat()
    private val marginV: Float = (subStyle?.optDouble("marginV", 440.0) ?: 440.0).toFloat()

    private val emptyBitmap: Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    private var cachedKey: String = ""
    private var cachedBitmap: Bitmap? = null
    private var previousBitmap: Bitmap? = null

    private fun parseColor(hex: String?, fallback: Int): Int {
        return try {
            if (hex.isNullOrBlank()) fallback else Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun formatCase(s: String): String = when (textCase) {
        "upper" -> s.uppercase(Locale.getDefault())
        "lower" -> s.lowercase(Locale.getDefault())
        "title" -> s.split(" ").joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
        else -> s
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val tSec = presentationTimeUs / 1_000_000.0
        val cueIdx = cues.indexOfFirst { tSec >= it.startSec && tSec <= it.endSec }
        if (cueIdx < 0) {
            cachedKey = ""
            return emptyBitmap
        }
        val cue = cues[cueIdx]
        val cueTokens = cue.text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (cueTokens.isEmpty()) return emptyBitmap

        // Determine active word index inside this cue
        var activeIdx = -1
        if (words.isNotEmpty()) {
            val activeWord = words.firstOrNull { tSec >= it.startSec && tSec <= it.endSec }
            if (activeWord != null) {
                activeIdx = cueTokens.indexOfFirst { it.equals(activeWord.text, ignoreCase = true) }
            }
        }
        if (activeIdx < 0) {
            val frac = ((tSec - cue.startSec) / max(0.1, cue.endSec - cue.startSec)).coerceIn(0.0, 0.999)
            activeIdx = (frac * cueTokens.size).toInt().coerceIn(0, cueTokens.lastIndex)
        }

        val key = "$cueIdx:$activeIdx"
        if (key == cachedKey && cachedBitmap != null) {
            return cachedBitmap!!
        }

        // Media3 BitmapOverlay caches GL texture by Bitmap instance identity,
        // so we MUST return a fresh Bitmap instance whenever text/highlight changes!
        previousBitmap?.let { if (!it.isRecycled) it.recycle() }
        previousBitmap = cachedBitmap
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        cachedBitmap = bmp
        val canvas = Canvas(bmp)

        val textPx = (fontSizeScale * (outW / 1080f) * 1.15f).coerceIn(28f, 110f)
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textPx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = primaryColor
        }
        val strokePaint = TextPaint(fillPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(6f, textPx * 0.16f)
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }

        val formattedTokens = cueTokens.map { formatCase(it) }
        val spaceW = fillPaint.measureText(" ")
        val widths = formattedTokens.map { fillPaint.measureText(it) }
        val totalW = widths.sum() + spaceW * max(0, formattedTokens.size - 1)

        // Position based on marginV (referenced to 1920px height)
        val bottomOffset = (marginV / 1920f) * outH
        val baselineY = (outH - bottomOffset).coerceIn(outH * 0.18f, outH * 0.92f)
        var curX = (outW - totalW) * 0.5f

        if (borderMode == "box") {
            val fm = fillPaint.fontMetrics
            val padX = textPx * 0.36f
            val padY = textPx * 0.22f
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(205, 10, 10, 14)
            }
            val rect = RectF(
                curX - padX,
                baselineY + fm.ascent - padY,
                curX + totalW + padX,
                baselineY + fm.descent + padY
            )
            canvas.drawRoundRect(rect, 18f, 18f, bgPaint)
        }

        formattedTokens.forEachIndexed { idx, tok ->
            val isActive = idx == activeIdx
            fillPaint.color = if (isActive) highlightColor else primaryColor
            if (borderMode == "outline") {
                canvas.drawText(tok, curX, baselineY, strokePaint)
            }
            canvas.drawText(tok, curX, baselineY, fillPaint)
            curX += widths[idx] + spaceW
        }

        cachedKey = key
        return bmp
    }

    override fun release() {
        super.release()
        cachedBitmap?.let { if (!it.isRecycled) it.recycle() }
        cachedBitmap = null
        previousBitmap?.let { if (!it.isRecycled) it.recycle() }
        previousBitmap = null
        if (!emptyBitmap.isRecycled) emptyBitmap.recycle()
    }
}
