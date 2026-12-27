package com.mulaingeclip.app

import android.content.Context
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
 * Renders Center / Manual / Blur-BG / Split-Screen / Gaming+Facecam at 100+ FPS on GPU.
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
    private val aspectRatio: String = "9:16"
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
            aspectRatio = aspectRatio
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
    private val aspectRatio: String
) : BaseGlShaderProgram(useHdr, 1) {

    private val glProgram: GlProgram
    private var inW: Int = 1280
    private var inH: Int = 720

    // Normalized top-down rect uniforms: (x, y, w, h)
    private var modeInt: Int = 0
    private var rect1 = floatArrayOf(0f, 0f, 1f, 1f) // main / top / cam
    private var rect2 = floatArrayOf(0f, 0f, 1f, 1f) // bot / game
    private var dst1 = floatArrayOf(0f, 0f, 1f, 1f)  // destination rect1 in output (top-down)
    private var dst2 = floatArrayOf(0f, 0f, 1f, 1f)  // destination rect2 in output (top-down)
    private var bgRect = floatArrayOf(0f, 0f, 1f, 1f)

    init {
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
        computeLayout()
        return Size(outW, outH)
    }

    private fun computeCoverCrop(srcW: Float, srcH: Float, targetAspect: Float, panX: Float): FloatArray {
        var cw = min(srcW, srcH * targetAspect)
        var ch = min(srcH, cw / targetAspect)
        val x = (srcW - cw) * panX.coerceIn(0f, 1f)
        val y = (srcH - ch) * 0.5f
        return floatArrayOf(x / srcW, y / srcH, cw / srcW, ch / srcH)
    }

    private fun computeLayout() {
        val sw = inW.toFloat()
        val sh = inH.toFloat()
        val ow = outW.toFloat()
        val oh = outH.toFloat()
        val outAspect = ow / oh

        bgRect = computeCoverCrop(sw, sh, outAspect, 0.5f)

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
        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        glProgram.setIntUniform("uMode", modeInt)
        glProgram.setFloatsUniform("uRect1", rect1)
        glProgram.setFloatsUniform("uRect2", rect2)
        glProgram.setFloatsUniform("uDst1", dst1)
        glProgram.setFloatsUniform("uDst2", dst2)
        glProgram.setFloatsUniform("uBgRect", bgRect)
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
                if (uMode == 0) {
                    gl_FragColor = sampleTopDown(uRect1.xy + uv * uRect1.zw);
                } else if (uMode == 1) {
                    if (inRect(uv, uDst1)) {
                        vec2 local = (uv - uDst1.xy) / uDst1.zw;
                        gl_FragColor = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else {
                        gl_FragColor = sampleBlurBg(uv);
                    }
                } else if (uMode == 2) {
                    if (uv.y < 0.5) {
                        vec2 local = vec2(uv.x, uv.y * 2.0);
                        gl_FragColor = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else {
                        vec2 local = vec2(uv.x, (uv.y - 0.5) * 2.0);
                        gl_FragColor = sampleTopDown(uRect2.xy + local * uRect2.zw);
                    }
                } else {
                    if (inRect(uv, uDst1)) {
                        vec2 local = (uv - uDst1.xy) / uDst1.zw;
                        gl_FragColor = sampleTopDown(uRect1.xy + local * uRect1.zw);
                    } else if (inRect(uv, uDst2)) {
                        vec2 local = (uv - uDst2.xy) / uDst2.zw;
                        gl_FragColor = sampleTopDown(uRect2.xy + local * uRect2.zw);
                    } else {
                        gl_FragColor = sampleBlurBg(uv);
                    }
                }
            }
        """
    }
}
