package com.mangalens.offline.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.graphics.DashPathEffect
import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.EmotionTone
import com.mangalens.offline.core.model.FontStylePreset
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.style.EmotionStyleAnalyzer
import com.mangalens.offline.core.style.TypesettingMath
import kotlin.math.roundToInt

/**
 * Stage 6: Adaptive Horizontal RTL/LTR Typesetting & 5-Layer Compositor:
 * - Layer 1: Inpainted Base Bitmap
 * - Layer 1.5: Synthetic Semi-Transparent / Color-Sampled Speech Bubble (for free vertical text)
 * - Layer 2: Stroke / Outline & Drop Shadow Layer
 * - Layer 3: Arabic RTL / English LTR Shaped Text Layer with Emotion Typography
 * - Layer 4: Independent Emoji & Manga Graphic Symbol Layer (♥, !?, 💢, ♪)
 *
 * Strictly clips text rendering inside the speech bubble polygon so overflow outside
 * closed bubbles is guaranteed to remain 0%.
 */
object LayerCompositor {

    fun compose(
        inpaintedBase: Bitmap,
        layers: List<BubbleLayer>,
        allowSmartExpand: Boolean = true,
        showDebugOverlays: Boolean = false
    ): Pair<Bitmap, List<BubbleLayer>> {
        val out = inpaintedBase.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val pageW = out.width.toFloat()
        val pageH = out.height.toFloat()
        val updatedLayers = mutableListOf<BubbleLayer>()

        for (layer in layers) {
            // Pre-display gate: never render failed, empty, legacy placeholder, or giant non-text boxes
            if (!BubbleFilterAndMerger.isDisplayableLayer(layer, pageW, pageH)) {
                updatedLayers.add(layer)
                if (showDebugOverlays && layer.isFailed) {
                    drawFailedDebugOverlay(canvas, layer)
                }
                continue
            }

            val displayText = layer.displayText
            val isRtl = layer.targetLanguage == TargetLanguage.ARABIC
            val emotionProfile = EmotionStyleAnalyzer.profileFor(
                tone = layer.style.emotionTone,
                isFreeText = layer.isFreeText
            )

            // Resolve typeface preserving emotional tone (bold/heavy shout/anger, soft whisper/thought)
            val resolvedTypeface = when (layer.style.fontStylePreset) {
                FontStylePreset.HEAVY_ANGER,
                FontStylePreset.BOLD_SHOUT -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                FontStylePreset.LIGHT_WHISPER -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                FontStylePreset.ITALIC_THOUGHT -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                FontStylePreset.NORMAL -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }

            val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = resolvedTypeface
                if (layer.style.letterSpacingEm != 0f) {
                    letterSpacing = layer.style.letterSpacingEm
                }
            }

            // Compute optimal font size using binary search if not manually overridden
            val effectiveMaxFont = (layer.maxFontSizeSp * layer.style.fontScaleMultiplier)
                .coerceIn(layer.minFontSizeSp + 2f, 54f)
            val effectiveMinFont = if (layer.style.emotionTone == EmotionTone.WHISPER) {
                (layer.minFontSizeSp * 0.9f).coerceAtLeast(9.5f)
            } else {
                layer.minFontSizeSp
            }

            val fit = if (layer.userEdited) {
                val safe = if (allowSmartExpand && layer.expandedInsideBubble) {
                    layer.bubbleRect.inset(layer.bubbleRect.width * 0.06f, layer.bubbleRect.height * 0.06f)
                } else {
                    layer.textBoundsRect.inset(layer.textBoundsRect.width * 0.06f, layer.textBoundsRect.height * 0.06f)
                }
                val lines = TypesettingMath.wrapBalanced(
                    text = displayText,
                    maxWidthPx = safe.width.coerceAtLeast(16f),
                    fontSizePx = layer.fontSizeSp
                ) { s, size ->
                    measurePaint.textSize = size
                    measurePaint.measureText(s)
                }
                val totalH = lines.size * layer.fontSizeSp * 1.28f
                val overflow = if (safe.height > 0f) ((totalH - safe.height) / safe.height).coerceAtLeast(0f) else 0f
                com.mangalens.offline.core.style.FitLayoutResult(
                    fontSizeSp = layer.fontSizeSp,
                    lines = lines,
                    targetRect = safe,
                    expandedInsideBubble = layer.expandedInsideBubble,
                    fitsWithoutOverflow = overflow <= 0.001f,
                    overflowRatio = overflow
                )
            } else {
                TypesettingMath.fitText(
                    text = displayText,
                    textBoundsRect = if (layer.style.isSyntheticBubble) layer.bubbleRect else layer.textBoundsRect,
                    bubbleRect = layer.bubbleRect,
                    backgroundType = layer.style.backgroundType,
                    allowSmartExpand = allowSmartExpand,
                    minFontSize = effectiveMinFont,
                    maxFontSize = effectiveMaxFont,
                    lineHeightMultiplier = if (layer.style.emotionTone == EmotionTone.WHISPER) 1.34f else 1.26f,
                    paddingRatio = if (layer.style.isSyntheticBubble) 0.10f else 0.06f
                ) { s, size ->
                    measurePaint.textSize = size
                    measurePaint.measureText(s)
                }
            }

            val updated = layer.copy(
                fontSizeSp = fit.fontSizeSp,
                wrappedLines = fit.lines,
                expandedInsideBubble = fit.expandedInsideBubble,
                overflowRatio = fit.overflowRatio,
                emotionTone = layer.style.emotionTone
            )
            updatedLayers.add(updated)

            // Layer 1.5: Draw elegant synthetic semi-transparent / color-sampled speech bubble
            // for free/transparent vertical text without an original speech bubble.
            if (layer.style.isSyntheticBubble && layer.style.bubbleFillColorArgb != null) {
                drawSyntheticBubble(canvas, layer, emotionProfile.borderWidthPx, emotionProfile.dashedBorder, emotionProfile.emphaticBorder)
            }

            // Clip strictly inside the bubble boundary so text never paints over artwork
            canvas.save()
            if (layer.style.isSyntheticBubble) {
                val corner = (minOf(layer.bubbleRect.width, layer.bubbleRect.height) * 0.24f).coerceIn(14f, 36f)
                val clipPath = Path().apply {
                    addRoundRect(
                        RectF(layer.bubbleRect.left, layer.bubbleRect.top, layer.bubbleRect.right, layer.bubbleRect.bottom),
                        corner,
                        corner,
                        Path.Direction.CW
                    )
                }
                canvas.clipPath(clipPath)
            } else if (layer.polygon.size >= 3 && !layer.isSfx) {
                val clipPath = Path().apply {
                    moveTo(layer.polygon.first().x, layer.polygon.first().y)
                    for (pt in layer.polygon.drop(1)) lineTo(pt.x, pt.y)
                    close()
                }
                canvas.clipPath(clipPath)
            } else {
                canvas.clipRect(
                    layer.bubbleRect.left,
                    layer.bubbleRect.top,
                    layer.bubbleRect.right,
                    layer.bubbleRect.bottom
                )
            }

            // Use explicit joined lines from balanced wrapper
            val textToDraw = fit.lines.joinToString("\n").ifBlank { displayText }
            val layoutWidth = fit.targetRect.width.roundToInt().coerceAtLeast(24)
            val direction = if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
            val lineSpacingMult = if (layer.style.emotionTone == EmotionTone.WHISPER) 1.22f else 1.15f

            // Layer 2: Shadow / Stroke Outline
            val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = resolvedTypeface
                textSize = fit.fontSizeSp
                color = layer.style.textColorArgb
                if (layer.style.letterSpacingEm != 0f) {
                    letterSpacing = layer.style.letterSpacingEm
                }
                if (layer.style.fontStylePreset == FontStylePreset.HEAVY_ANGER) {
                    isFakeBoldText = true
                }
            }

            val textLayout = StaticLayout.Builder
                .obtain(textToDraw, 0, textToDraw.length, baseTextPaint, layoutWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(direction)
                .setLineSpacing(0f, lineSpacingMult)
                .setIncludePad(false)
                .build()

            val drawX = fit.targetRect.left
            val drawY = fit.targetRect.top + ((fit.targetRect.height - textLayout.height) / 2f).coerceAtLeast(0f)

            // Optional drop shadow
            if (layer.style.hasShadow) {
                val shadowPaint = TextPaint(baseTextPaint).apply {
                    color = layer.style.shadowColorArgb
                }
                val shadowLayout = StaticLayout.Builder
                    .obtain(textToDraw, 0, textToDraw.length, shadowPaint, layoutWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(direction)
                    .setLineSpacing(0f, lineSpacingMult)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(drawX + layer.style.shadowOffsetX, drawY + layer.style.shadowOffsetY)
                shadowLayout.draw(canvas)
                canvas.restore()
            }

            // Crisp stroke outline for legibility on dark/gradient/SFX/emotional text
            val strokeColor = layer.style.strokeColorArgb
            if (strokeColor != null && layer.style.strokeWidthPx > 0.2f) {
                val strokePaint = TextPaint(baseTextPaint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = layer.style.strokeWidthPx * 2f
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                    color = strokeColor
                }
                val strokeLayout = StaticLayout.Builder
                    .obtain(textToDraw, 0, textToDraw.length, strokePaint, layoutWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(direction)
                    .setLineSpacing(0f, lineSpacingMult)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(drawX, drawY)
                strokeLayout.draw(canvas)
                canvas.restore()
            }

            // Layer 3: Sharp Foreground Arabic/English Text
            canvas.save()
            canvas.translate(drawX, drawY)
            textLayout.draw(canvas)
            canvas.restore()

            // Layer 4: Independent Emoji & Manga Symbol Layer (never distorted by translation)
            if (layer.emojis.isNotEmpty() && !displayText.contains(layer.emojis.first().symbol)) {
                val emoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                for (emo in layer.emojis) {
                    emoPaint.color = emo.colorArgb
                    emoPaint.textSize = (emo.rect.height * 0.85f).coerceIn(16f, 40f)
                    val fm = emoPaint.fontMetrics
                    val cy = emo.rect.centerY - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(emo.symbol, emo.rect.centerX, cy, emoPaint)
                }
            }

            canvas.restore()

            // Optional QA / Pipeline inspection overlay
            if (showDebugOverlays) {
                drawDebugOverlay(canvas, updated)
            }
        }

        return out to updatedLayers
    }

    private fun drawSyntheticBubble(
        canvas: Canvas,
        layer: BubbleLayer,
        borderWidthPx: Float,
        dashedBorder: Boolean,
        emphaticBorder: Boolean
    ) {
        val fillArgb = layer.style.bubbleFillColorArgb ?: return
        val rect = RectF(
            layer.bubbleRect.left,
            layer.bubbleRect.top,
            layer.bubbleRect.right,
            layer.bubbleRect.bottom
        )
        val corner = (minOf(rect.width(), rect.height()) * (if (emphaticBorder) 0.14f else 0.24f))
            .coerceIn(12f, 36f)

        // Subtle outer drop shadow for clean visual separation over artwork
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x33000000
        }
        val shadowRect = RectF(rect.left + 2f, rect.top + 3f, rect.right + 2f, rect.bottom + 3f)
        canvas.drawRoundRect(shadowRect, corner, corner, shadowPaint)

        // Semi-transparent color-sampled bubble fill
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillArgb
        }
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        // Harmonious border (dashed for whisper, bolder accent for anger/shout)
        val borderColor = layer.style.bubbleBorderColorArgb
        if (borderColor != null && borderWidthPx > 0.2f) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderWidthPx
                color = borderColor
                if (dashedBorder) {
                    pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
                }
            }
            canvas.drawRoundRect(rect, corner, corner, borderPaint)
        }
    }

    private fun drawDebugOverlay(canvas: Canvas, layer: BubbleLayer) {
        val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = if (layer.isSfx) 0xFFF59E0B.toInt() else 0xFF38BDF8.toInt()
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0xFF10B981.toInt()
        }
        if (layer.polygon.size >= 3) {
            val path = Path().apply {
                moveTo(layer.polygon.first().x, layer.polygon.first().y)
                layer.polygon.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            canvas.drawPath(path, bubblePaint)
        } else {
            canvas.drawRect(
                RectF(layer.bubbleRect.left, layer.bubbleRect.top, layer.bubbleRect.right, layer.bubbleRect.bottom),
                bubblePaint
            )
        }
        canvas.drawRect(
            RectF(layer.textBoundsRect.left, layer.textBoundsRect.top, layer.textBoundsRect.right, layer.textBoundsRect.bottom),
            textPaint
        )
    }

    private fun drawFailedDebugOverlay(canvas: Canvas, layer: BubbleLayer) {
        val failedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xFFF43F5E.toInt()
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        canvas.drawRect(
            RectF(layer.bubbleRect.left, layer.bubbleRect.top, layer.bubbleRect.right, layer.bubbleRect.bottom),
            failedPaint
        )
    }
}
