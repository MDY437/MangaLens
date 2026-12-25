package com.mangalens.offline.pipeline

import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.ExtractedStyle
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.style.ColorMath
import com.mangalens.offline.core.style.EmotionStyleAnalyzer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Stage 5: Style Extraction & Clean Inpainting:
 * 1. Background classification: SOLID_BUBBLE, GRADIENT, RAW_ART_SFX, or FREE_TRANSPARENT.
 * 2. Median RGB text color extraction (samples interior glyph pixels away from anti-aliased fringe).
 * 3. Emotion tone & font formatting analysis (anger, shouting, whispering, excited, sad, neutral).
 * 4. Adaptive Color-Sampled semi-transparent bubble synthesis for free vertical text without a bubble.
 * 5. Dilated-mask (2-4 px) clean inpainting.
 */
object StyleAndInpainter {

    fun extractStyle(buf: PixelBuffer, layer: BubbleLayer, enableAutoStroke: Boolean = true): ExtractedStyle {
        val r = layer.textBoundsRect
        val x0 = r.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = r.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = r.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = r.bottom.toInt().coerceIn(y0 + 1, buf.height)

        // Sample outer ring around the text box for background color analysis
        val ringColors = mutableListOf<Int>()
        val topColors = mutableListOf<Int>()
        val bottomColors = mutableListOf<Int>()
        val ringPad = if (layer.isFreeText) 10 else 6

        for (x in max(0, x0 - ringPad) until min(buf.width, x1 + ringPad) step max(1, (x1 - x0) / 20)) {
            val ct = buf.get(x, max(0, y0 - ringPad))
            val cb = buf.get(x, min(buf.height - 1, y1 + ringPad))
            ringColors.add(ct)
            ringColors.add(cb)
            topColors.add(ct)
            bottomColors.add(cb)
        }
        for (y in max(0, y0 - ringPad) until min(buf.height, y1 + ringPad) step max(1, (y1 - y0) / 20)) {
            ringColors.add(buf.get(max(0, x0 - ringPad), y))
            ringColors.add(buf.get(min(buf.width - 1, x1 + ringPad), y))
        }

        val bgColor = ColorMath.medianRgb(ringColors, ColorMath.rgb(255, 255, 255))
        val topBg = ColorMath.medianRgb(topColors, bgColor)
        val bottomBg = ColorMath.medianRgb(bottomColors, bgColor)
        val variance = ColorMath.colorVariance(ringColors)
        val gradientDelta = ColorMath.colorDistance(topBg, bottomBg)

        val bgType = when {
            layer.isFreeText -> BackgroundType.FREE_TRANSPARENT
            layer.isSfx || variance > 3200f -> BackgroundType.RAW_ART_SFX
            gradientDelta > 45 -> BackgroundType.GRADIENT
            else -> BackgroundType.SOLID_BUBBLE
        }

        // Collect interior glyph pixels whose distance from background is strong (avoiding AA edge)
        val bgLum = ColorMath.luminance(bgColor)
        val inkCandidates = mutableListOf<Int>()
        val step = max(1, min(x1 - x0, y1 - y0) / 48)
        for (y in y0 until y1 step step) {
            for (x in x0 until x1 step step) {
                val p = buf.get(x, y)
                val dist = ColorMath.colorDistance(p, bgColor)
                if (dist > 110) {
                    // Prefer interior glyph pixels: neighbor should also be non-bg
                    val nRight = buf.get(min(buf.width - 1, x + 1), y)
                    if (ColorMath.colorDistance(nRight, bgColor) > 85) {
                        inkCandidates.add(p)
                    }
                }
            }
        }

        val rawTextColor = if (inkCandidates.isNotEmpty()) {
            ColorMath.medianRgb(inkCandidates, ColorMath.bestTextColorFor(bgColor))
        } else {
            ColorMath.bestTextColorFor(bgColor)
        }

        // Detect emotional tone from original + translated text + extracted ink color
        val emotion = EmotionStyleAnalyzer.detectEmotion(
            originalText = layer.originalText,
            translatedText = layer.finalText.ifBlank { layer.translatedText },
            inkColorArgb = rawTextColor,
            isSfx = layer.isSfx
        )
        val emotionProfile = EmotionStyleAnalyzer.profileFor(emotion, isFreeText = layer.isFreeText)

        // For free/transparent vertical text without a speech bubble, synthesize an elegant
        // semi-transparent color-sampled bubble harmonious with the surrounding artwork.
        if (bgType == BackgroundType.FREE_TRANSPARENT) {
            val palette = EmotionStyleAnalyzer.sampleAdaptiveBubbleColors(
                ringColors = ringColors,
                preferredInkColorArgb = rawTextColor,
                tone = emotion
            )
            val strokeColor = if (enableAutoStroke) palette.recommendedStrokeColorArgb else null
            val strokeWidth = if (strokeColor != null) {
                (2.6f + emotionProfile.strokeWidthBoostPx).coerceAtLeast(2.2f)
            } else 0f
            val hasShadow = emotionProfile.preferDropShadow ||
                ColorMath.luminance(palette.recommendedTextColorArgb) > 0.55

            return ExtractedStyle(
                textColorArgb = palette.recommendedTextColorArgb,
                backgroundColorArgb = palette.sampledBgArgb,
                gradientEndColorArgb = null,
                strokeColorArgb = strokeColor,
                strokeWidthPx = strokeWidth,
                hasShadow = hasShadow,
                shadowColorArgb = if (ColorMath.luminance(palette.recommendedTextColorArgb) > 0.45) {
                    ColorMath.argb(175, 0, 0, 0)
                } else {
                    ColorMath.argb(120, 255, 255, 255)
                },
                shadowOffsetX = 2.0f,
                shadowOffsetY = 2.0f,
                backgroundType = BackgroundType.FREE_TRANSPARENT,
                contrastRatio = palette.contrastRatio,
                emotionTone = emotion,
                fontStylePreset = emotionProfile.preset,
                isSyntheticBubble = true,
                bubbleFillColorArgb = palette.fillArgb,
                bubbleBorderColorArgb = palette.borderArgb,
                letterSpacingEm = emotionProfile.letterSpacingEm,
                fontScaleMultiplier = emotionProfile.fontScaleMultiplier
            )
        }

        // Ensure text color is readable against background while preserving original hue when possible
        val finalTextColor = if (ColorMath.contrastRatio(rawTextColor, bgColor) >= 4.2f || bgType == BackgroundType.RAW_ART_SFX) {
            rawTextColor
        } else {
            ColorMath.bestTextColorFor(bgColor)
        }

        // Detect existing halo/stroke or apply protective stroke for raw art / SFX / intense emotions
        val contrast = ColorMath.contrastRatio(finalTextColor, bgColor)
        val strokeColor = if (enableAutoStroke) {
            when {
                bgType == BackgroundType.RAW_ART_SFX -> {
                    if (ColorMath.luminance(finalTextColor) > 0.45) ColorMath.rgb(15, 23, 42)
                    else ColorMath.rgb(255, 255, 255)
                }
                bgType == BackgroundType.GRADIENT && contrast < 6.0f -> {
                    ColorMath.ensureReadableStroke(finalTextColor, bgColor, 6.0f)
                }
                contrast < 4.5f -> ColorMath.ensureReadableStroke(finalTextColor, bgColor, 4.5f)
                emotionProfile.strokeWidthBoostPx >= 1.5f && bgType != BackgroundType.SOLID_BUBBLE -> {
                    if (ColorMath.luminance(finalTextColor) > 0.45) ColorMath.rgb(15, 23, 42)
                    else ColorMath.rgb(255, 255, 255)
                }
                else -> null
            }
        } else null

        val strokeWidth = when {
            strokeColor == null -> 0f
            bgType == BackgroundType.RAW_ART_SFX -> 4.2f + emotionProfile.strokeWidthBoostPx * 0.6f
            else -> 2.8f + emotionProfile.strokeWidthBoostPx * 0.5f
        }

        val hasShadow = bgType == BackgroundType.RAW_ART_SFX ||
            (bgType == BackgroundType.GRADIENT && bgLum < 0.35) ||
            (emotionProfile.preferDropShadow && bgType != BackgroundType.SOLID_BUBBLE)
        val shadowColor = if (ColorMath.luminance(finalTextColor) > 0.45) {
            ColorMath.argb(170, 0, 0, 0)
        } else {
            ColorMath.argb(140, 255, 255, 255)
        }

        return ExtractedStyle(
            textColorArgb = finalTextColor,
            backgroundColorArgb = bgColor,
            gradientEndColorArgb = if (bgType == BackgroundType.GRADIENT) bottomBg else null,
            strokeColorArgb = strokeColor,
            strokeWidthPx = strokeWidth,
            hasShadow = hasShadow,
            shadowColorArgb = shadowColor,
            shadowOffsetX = 2.5f,
            shadowOffsetY = 2.5f,
            backgroundType = bgType,
            contrastRatio = maxOf(
                contrast,
                strokeColor?.let { ColorMath.contrastRatio(finalTextColor, it) } ?: contrast
            ),
            emotionTone = emotion,
            fontStylePreset = emotionProfile.preset,
            isSyntheticBubble = false,
            bubbleFillColorArgb = null,
            bubbleBorderColorArgb = null,
            letterSpacingEm = emotionProfile.letterSpacingEm,
            fontScaleMultiplier = emotionProfile.fontScaleMultiplier
        )
    }

    /**
     * Inpaints all text bounds regions on [target] buffer using dilated masks (2-4 px).
     */
    fun inpaintAll(target: PixelBuffer, layers: List<BubbleLayer>) {
        val pageW = target.width.toFloat()
        val pageH = target.height.toFloat()
        for (layer in layers) {
            if (!BubbleFilterAndMerger.isDisplayableLayer(layer, pageW, pageH)) continue
            // Dilate text mask slightly (3 px) to erase anti-aliased glyph remnants
            val dilate = 3f
            val maskRect = RectF2(
                left = (layer.textBoundsRect.left - dilate).coerceAtLeast(layer.bubbleRect.left),
                top = (layer.textBoundsRect.top - dilate).coerceAtLeast(layer.bubbleRect.top),
                right = (layer.textBoundsRect.right + dilate).coerceAtMost(layer.bubbleRect.right),
                bottom = (layer.textBoundsRect.bottom + dilate).coerceAtMost(layer.bubbleRect.bottom)
            )
            when (layer.style.backgroundType) {
                BackgroundType.SOLID_BUBBLE -> fillSolid(target, maskRect, layer.style.backgroundColorArgb)
                BackgroundType.GRADIENT -> fillGradient(
                    target,
                    maskRect,
                    layer.style.backgroundColorArgb,
                    layer.style.gradientEndColorArgb ?: layer.style.backgroundColorArgb
                )
                BackgroundType.RAW_ART_SFX,
                BackgroundType.FREE_TRANSPARENT -> inpaintRawArtPatch(target, maskRect, layer.style.textColorArgb)
            }
        }
    }

    private fun fillSolid(buf: PixelBuffer, rect: RectF2, color: Int) {
        val x0 = rect.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = rect.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = rect.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = rect.bottom.toInt().coerceIn(y0 + 1, buf.height)
        for (y in y0 until y1) {
            val row = y * buf.width
            for (x in x0 until x1) {
                buf.pixels[row + x] = color
            }
        }
    }

    private fun fillGradient(buf: PixelBuffer, rect: RectF2, topColor: Int, bottomColor: Int) {
        val x0 = rect.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = rect.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = rect.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = rect.bottom.toInt().coerceIn(y0 + 1, buf.height)
        val h = max(1, y1 - y0 - 1).toFloat()

        val tr = ColorMath.red(topColor); val tg = ColorMath.green(topColor); val tb = ColorMath.blue(topColor)
        val br = ColorMath.red(bottomColor); val bg = ColorMath.green(bottomColor); val bb = ColorMath.blue(bottomColor)

        for (y in y0 until y1) {
            val t = ((y - y0) / h).coerceIn(0f, 1f)
            val c = ColorMath.rgb(
                (tr + (br - tr) * t).toInt(),
                (tg + (bg - tg) * t).toInt(),
                (tb + (bb - tb) * t).toInt()
            )
            val row = y * buf.width
            for (x in x0 until x1) {
                buf.pixels[row + x] = c
            }
        }
    }

    /**
     * Lightweight CPU neighbor-weighted diffusion inpainting for raw art / SFX regions.
     * Targets pixels close to glyph color (dilated mask) and smoothly propagates neighboring
     * artwork colors inward across multiple passes without blurring outside the mask.
     */
    private fun inpaintRawArtPatch(buf: PixelBuffer, rect: RectF2, glyphColor: Int) {
        val x0 = rect.left.toInt().coerceIn(1, buf.width - 2)
        val x1 = rect.right.toInt().coerceIn(x0 + 1, buf.width - 1)
        val y0 = rect.top.toInt().coerceIn(1, buf.height - 2)
        val y1 = rect.bottom.toInt().coerceIn(y0 + 1, buf.height - 1)
        val mw = x1 - x0
        val mh = y1 - y0
        val mask = BooleanArray(mw * mh)

        // Build dilated mask of pixels matching glyph ink / high-contrast outline
        for (my in 0 until mh) {
            val py = y0 + my
            for (mx in 0 until mw) {
                val px = x0 + mx
                val p = buf.get(px, py)
                val distInk = ColorMath.colorDistance(p, glyphColor)
                val isVeryLightStroke = ColorMath.grayBrightness(p) > 238f
                val isVeryDarkStroke = ColorMath.grayBrightness(p) < 28f
                if (distInk < 130 || (ColorMath.luminance(glyphColor) < 0.4 && isVeryLightStroke) ||
                    (ColorMath.luminance(glyphColor) > 0.6 && isVeryDarkStroke)
                ) {
                    // Dilate by 2px radius
                    for (dy in -2..2) {
                        for (dx in -2..2) {
                            val nx = mx + dx
                            val ny = my + dy
                            if (nx in 0 until mw && ny in 0 until mh) {
                                mask[ny * mw + nx] = true
                            }
                        }
                    }
                }
            }
        }

        // Propagate known artwork neighbors inward
        val known = BooleanArray(mw * mh) { !mask[it] }
        repeat(10) {
            var changed = false
            for (my in 0 until mh) {
                val py = y0 + my
                for (mx in 0 until mw) {
                    val idx = my * mw + mx
                    if (known[idx]) continue
                    var r = 0; var g = 0; var b = 0; var count = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = mx + dx
                            val ny = my + dy
                            val px = x0 + nx
                            val py2 = y0 + ny
                            val isInside = nx in 0 until mw && ny in 0 until mh
                            if (!isInside || known[ny * mw + nx]) {
                                val c = buf.get(px, py2)
                                r += ColorMath.red(c)
                                g += ColorMath.green(c)
                                b += ColorMath.blue(c)
                                count++
                            }
                        }
                    }
                    if (count > 0) {
                        buf.set(x0 + mx, py, ColorMath.rgb(r / count, g / count, b / count))
                        known[idx] = true
                        changed = true
                    }
                }
            }
            if (!changed) return
        }
    }
}
