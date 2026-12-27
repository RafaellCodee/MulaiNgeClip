package com.mulaingeclip.app

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Hardware-accelerated OpenGL ES 2.0 video layout effect for MulaiNgeClip.
 * Supports: Center, Manual, Face Track, Auto 1/2/3+ Split, Group Stage 3+,
 * Split Screen 2P, Blur BG, Gaming + Facecam, and Top Progress Bar at 100+ FPS on GPU.
 */
@OptIn(UnstableApi::class)
class ClipLayoutEffect(
    private val outW: Int,
    private val outH: Int,
    private val cropMode: String,
    private val manualOffsetPct: Float = 50f,
    private val splitTopX: Float = 0f,
    private val splitBotX: Float = 100f,
    private val gameAspect: String = "4:3",
    private val camCorner: String = "br",
    private val gamePanX: Float = 50f,
    private val camSizePct: Float = 28f,
    private val camCustomX: Float = 75f,
    private val camCustomY: Float = 72f,
    private val aspectRatio: String = "9:16",
    private val keyframes: List<LayoutKeyframe> = emptyList(),
    private val clipDurationUs: Long = 30_000_000L,
    private val enableProgressBar: Boolean = false,
    private val progressBarColorHex: String = "#ff5b32"
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return ClipLayoutShaderProgram(
            useHdr = useHdr,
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
            progressBarColorHex = progressBarColorHex
        )
    }
}

@OptIn(UnstableApi::class)
private class ClipLayoutShaderProgram(
    useHdr: Boolean,
    private val outW: Int,
    private val outH: Int,
    private val cropMode: String,
    private val manualOffsetPct: Float,
    private val splitTopX: Float,
    private val splitBotX: Float,
    private val gameAspect: String,
    private val camCorner: String,
    private val gamePanX: Float,
    private val camSizePct: Float,
    private val camCustomX: Float,
    private val camCustomY: Float,
    private val aspectRatio: String,
    private val keyframes: List<LayoutKeyframe>,
    private val clipDurationUs: Long,
    private val enableProgressBar: Boolean,
    progressBarColorHex: String
) : BaseGlShaderProgram(useHdr, 1) {

    private val glProgram: GlProgram
    private var inW: Int = 1280
    private var inH: Int = 720

    private var modeInt: Int = 0
    private var rect1 = floatArrayOf(0f, 0f, 1f, 1f)
    private var rect2 = floatArrayOf(0f, 0f, 1f, 1f)
    private var dst1 = floatArrayOf(0f, 0f, 1f, 1f)
    private var dst2 = floatArrayOf(0f, 0f, 1f, 1f)
    private var bgRect = floatArrayOf(0f, 0f, 1f, 1f)
    private val progColor: FloatArray

    init {
        val c = try {
            Color.parseColor(progressBarColorHex)
        } catch (_: Exception) {
            Color.parseColor("#ff5b32")
        }
        progColor = floatArrayOf(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)

        glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        glProgram.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
        )
        glProgram.setBufferAttribute(
            "aTexSamplingCoord",
            GlUtil.getTextureCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        inW = max(2, inputWidth)
        inH = max(2, inputHeight)
        computeStaticLayout()
        return Size(outW, outH)
    }

    /** Computes a cover crop centered around normalized subject X (0..1) */
    private fun computeCenteredCrop(srcW: Float, srcH: Float, targetAspect: Float, centerXNorm: Float): FloatArray {
        val cw = min(srcW, srcH * targetAspect)
        val ch = min(srcH, cw / targetAspect)
        val maxOffX = max(0f, srcW - cw)
        val x = (centerXNorm * srcW - cw * 0.5f).coerceIn(0f, maxOffX)
        val y = (srcH - ch) * 0.5f
        return floatArrayOf(x / srcW, y / srcH, cw / srcW, ch / srcH)
    }

    /** Computes a cover crop with panX in 0..1 (0 = left edge, 1 = right edge) */
    private fun computeCoverCrop(srcW: Float, srcH: Float, targetAspect: Float, panX: Float): FloatArray {
        val cw = min(srcW, srcH * targetAspect)
        val ch = min(srcH, cw / targetAspect)
        val x = (srcW - cw) * panX.coerceIn(0f, 1f)
        val y = (srcH - ch) * 0.5f
        return floatArrayOf(x / srcW, y / srcH, cw / srcW, ch / srcH)
    }

    private fun applyDynamicKeyframe(timeUs: Long) {
        if (keyframes.isEmpty()) return
        val sw = inW.toFloat()
        val sh = inH.toFloat()
        val ow = outW.toFloat()
        val oh = outH.toFloat()

        var idx = 0
        for (i in keyframes.indices) {
            if (keyframes[i].timeUs <= timeUs) idx = i else break
        }
        val cur = keyframes[idx]
        var p1 = cur.panX1
        var p2 = cur.panX2

        if (idx + 1 < keyframes.size) {
            val next = keyframes[idx + 1]
            if (next.modeInt == cur.modeInt && next.timeUs > cur.timeUs) {
                val frac = ((timeUs - cur.timeUs).toFloat() / (next.timeUs - cur.timeUs).toFloat()).coerceIn(0f, 1f)
                p1 = cur.panX1 + (next.panX1 - cur.panX1) * frac
                p2 = cur.panX2 + (next.panX2 - cur.panX2) * frac
            }
        }

        when (cur.modeInt) {
            2 -> {
                modeInt = 2
                val panelAspect = ow / (oh * 0.5f)
                rect1 = computeCenteredCrop(sw, sh, panelAspect, p1)
                rect2 = computeCenteredCrop(sw, sh, panelAspect, p2)
                dst1 = floatArrayOf(0f, 0f, 1f, 0.5f)
                dst2 = floatArrayOf(0f, 0.5f, 1f, 0.5f)
            }
            4 -> {
                // Group Stage: Top = full-width wide group view, Bottom = zoomed speaker close-up
                modeInt = 3
                val topH = oh * 0.42f
                val srcAspect = sw / sh
                val wideH = min(topH, ow / srcAspect)
                val wideNormH = (wideH / oh).coerceIn(0.25f, 0.46f)
                val botNormH = 1f - wideNormH
                val botAspect = ow / (oh * botNormH)

                rect1 = floatArrayOf(0f, 0f, 1f, 1f)
                rect2 = computeCenteredCrop(sw, sh, botAspect, p1)
                dst1 = floatArrayOf(0f, 0f, 1f, wideNormH)
                dst2 = floatArrayOf(0f, wideNormH, 1f, botNormH)
            }
            else -> {
                modeInt = 0
                rect1 = computeCenteredCrop(sw, sh, ow / oh, p1)
            }
        }
    }

    private fun computeStaticLayout() {
        val sw = inW.toFloat()
        val sh = inH.toFloat()
        val ow = outW.toFloat()
        val oh = outH.toFloat()
        val outAspect = ow / oh

        bgRect = computeCoverCrop(sw, sh, outAspect, 0.5f)

        if (keyframes.isNotEmpty()) {
            applyDynamicKeyframe(0L)
            return
        }

        when (cropMode) {
            "blur-bg" -> {
                modeInt = 1
                val srcAspect = sw / sh
                val fgW: Float
                val fgH: Float
                if (srcAspect > outAspect) {
                    fgW = 1f
                    fgH = (ow / srcAspect) / oh
                } else {
                    fgH = 1f
                    fgW = (oh * srcAspect) / ow
                }
                dst1 = floatArrayOf((1f - fgW) * 0.5f, (1f - fgH) * 0.5f, fgW, fgH)
                rect1 = floatArrayOf(0f, 0f, 1f, 1f)
            }
            "split-screen" -> {
                modeInt = 2
                val panelAspect = ow / (oh * 0.5f)
                rect1 = computeCoverCrop(sw, sh, panelAspect, (splitTopX / 100f).coerceIn(0f, 1f))
                rect2 = computeCoverCrop(sw, sh, panelAspect, (splitBotX / 100f).coerceIn(0f, 1f))
                dst1 = floatArrayOf(0f, 0f, 1f, 0.5f)
                dst2 = floatArrayOf(0f, 0.5f, 1f, 0.5f)
            }
            "group-stage" -> {
                modeInt = 3
                val topH = oh * 0.42f
                val srcAspect = sw / sh
                val wideH = min(topH, ow / srcAspect)
                val wideNormH = (wideH / oh).coerceIn(0.25f, 0.46f)
                val botNormH = 1f - wideNormH
                rect1 = floatArrayOf(0f, 0f, 1f, 1f)
                rect2 = computeCoverCrop(sw, sh, ow / (oh * botNormH), 0.5f)
                dst1 = floatArrayOf(0f, 0f, 1f, wideNormH)
                dst2 = floatArrayOf(0f, wideNormH, 1f, botNormH)
            }
            "gaming-split" -> {
                val gameH = when (gameAspect) {
                    "16:9" -> ow * 9f / 16f
                    "fill" -> oh - floor(oh * 0.35f)
                    else -> ow * 3f / 4f
                }.coerceIn(2f, oh)
                val gameNormH = gameH / oh
                val gameRectSrc = computeCoverCrop(sw, sh, ow / gameH, (gamePanX / 100f).coerceIn(0f, 1f))

                if (camCorner == "none" || aspectRatio == "1:1") {
                    modeInt = 1
                    rect1 = gameRectSrc
                    dst1 = floatArrayOf(0f, (1f - gameNormH) * 0.5f, 1f, gameNormH)
                } else {
                    modeInt = 3
                    val topH = floor(oh * 0.35f).coerceAtLeast(2f)
                    val topNormH = topH / oh
                    val camW = (sw * (camSizePct / 100f).coerceIn(0.16f, 0.48f))
                    var camH = camW * (topH / ow)
                    var finalCamW = camW
                    if (camH > sh) {
                        camH = sh
                        finalCamW = camH * (ow / topH)
                    }
                    val padB = sh * 0.06f
                    var cx = max(0f, sw - finalCamW)
                    var cy = max(0f, sh - camH - padB)
                    when (camCorner) {
                        "bl" -> { cx = 0f; cy = max(0f, sh - camH - padB) }
                        "tr" -> { cx = max(0f, sw - finalCamW); cy = 0f }
                        "tl" -> { cx = 0f; cy = 0f }
                        "custom" -> {
                            cx = (sw - finalCamW) * (camCustomX / 100f).coerceIn(0f, 1f)
                            cy = (sh - camH) * (camCustomY / 100f).coerceIn(0f, 1f)
                        }
                    }
                    rect1 = floatArrayOf(cx / sw, cy / sh, finalCamW / sw, camH / sh)
                    rect2 = gameRectSrc
                    val stackH = min(1f, topNormH + gameNormH)
                    val startY = max(0f, (1f - stackH) * 0.5f)
                    dst1 = floatArrayOf(0f, startY, 1f, topNormH)
                    dst2 = floatArrayOf(0f, startY + topNormH, 1f, gameNormH)
                }
            }
            else -> {
                modeInt = 0
                val pan = if (cropMode == "manual") (manualOffsetPct / 100f).coerceIn(0f, 1f) else 0.5f
                rect1 = computeCoverCrop(sw, sh, outAspect, pan)
            }
        }
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (keyframes.isNotEmpty()) {
            applyDynamicKeyframe(presentationTimeUs)
        }
        val prog = if (enableProgressBar && clipDurationUs > 0L) {
            (presentationTimeUs.toFloat() / clipDurationUs.toFloat()).coerceIn(0f, 1f)
        } else {
            -1f
        }

        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        glProgram.setIntUniform("uMode", modeInt)
        glProgram.setFloatsUniform("uRect1", rect1)
        glProgram.setFloatsUniform("uRect2", rect2)
        glProgram.setFloatsUniform("uDst1", dst1)
        glProgram.setFloatsUniform("uDst2", dst2)
        glProgram.setFloatsUniform("uBgRect", bgRect)
        glProgram.setFloatUniform("uProg", prog)
        glProgram.setFloatsUniform("uProgColor", progColor)
        glProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun release() {
        super.release()
        glProgram.delete()
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            attribute vec4 aTexSamplingCoord;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = aTexSamplingCoord.xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform int uMode;
            uniform vec4 uRect1;
            uniform vec4 uRect2;
            uniform vec4 uDst1;
            uniform vec4 uDst2;
            uniform vec4 uBgRect;
            uniform float uProg;
            uniform vec3 uProgColor;
            varying vec2 vTexSamplingCoord;

            vec4 sampleTopDown(vec2 uv) {
                return texture2D(uTexSampler, vec2(uv.x, 1.0 - uv.y));
            }

            vec4 sampleBlurBg(vec2 outUv) {
                vec2 base = uBgRect.xy + outUv * uBgRect.zw;
                vec2 d = vec2(0.018, 0.018);
                vec4 c = sampleTopDown(clamp(base, 0.0, 1.0)) * 0.24;
                c += sampleTopDown(clamp(base + vec2(-d.x, -d.y), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2( d.x, -d.y), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2(-d.x,  d.y), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2( d.x,  d.y), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2(-d.x * 2.0, 0.0), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2( d.x * 2.0, 0.0), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2(0.0, -d.y * 2.0), 0.0, 1.0)) * 0.095;
                c += sampleTopDown(clamp(base + vec2(0.0,  d.y * 2.0), 0.0, 1.0)) * 0.095;
                return vec4(c.rgb * 0.72, 1.0);
            }

            bool inRect(vec2 p, vec4 r) {
                return p.x >= r.x && p.x <= (r.x + r.z) && p.y >= r.y && p.y <= (r.y + r.w);
            }

            void main() {
                vec2 uv = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
                vec4 col;
                if (uMode == 0) {
                    col = sampleTopDown(uRect1.xy + uv * uRect1.zw);
                } else if (uMode == 1) {
                    if (inRect(uv, uDst1)) {
                        vec2 local = (uv - uDst1.xy) / uDst1.zw;
                        col = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else {
                        col = sampleBlurBg(uv);
                    }
                } else if (uMode == 2) {
                    if (uv.y < 0.5) {
                        vec2 local = vec2(uv.x, uv.y * 2.0);
                        col = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else {
                        vec2 local = vec2(uv.x, (uv.y - 0.5) * 2.0);
                        col = sampleTopDown(uRect2.xy + local * uRect2.zw);
                    }
                } else {
                    if (inRect(uv, uDst1)) {
                        vec2 local = (uv - uDst1.xy) / uDst1.zw;
                        col = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else if (inRect(uv, uDst2)) {
                        vec2 local = (uv - uDst2.xy) / uDst2.zw;
                        col = sampleTopDown(uRect2.xy + local * uRect2.zw);
                    } else {
                        col = sampleBlurBg(uv);
                    }
                }

                if (uProg >= 0.0 && uv.y <= 0.008) {
                    if (uv.x <= uProg) {
                        col = vec4(uProgColor, 1.0);
                    } else {
                        col = mix(col, vec4(1.0, 1.0, 1.0, 1.0), 0.25);
                    }
                }

                gl_FragColor = col;
            }
        """
    }
}
