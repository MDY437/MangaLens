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
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.style.TypesettingMath
import kotlin.math.roundToInt

/**
 * Stage 6: Adaptive Horizontal RTL/LTR Typesetting & 4-Layer Compositor:
 * - Layer 1: Inpainted Base Bitmap
 * - Layer 2: Stroke / Outline & Drop Shadow Layer
 * - Layer 3: Arabic RTL / English LTR Shaped Text Layer (via Android StaticLayout)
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
        val updatedLayers = mutableListOf<BubbleLayer>()

        for (layer in layers) {
            if (layer.hidden) {
                updatedLayers.add(layer)
                continue
            }

            val displayText = layer.finalText.ifBlank { layer.translatedText }
            val isRtl = layer.targetLanguage == TargetLanguage.ARABIC

            val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }

            // Compute optimal font size using binary search if not manually overridden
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
                    textBoundsRect = layer.textBoundsRect,
                    bubbleRect = layer.bubbleRect,
                    backgroundType = layer.style.backgroundType,
                    allowSmartExpand = allowSmartExpand,
                    minFontSize = layer.minFontSizeSp,
                    maxFontSize = layer.maxFontSizeSp,
                    lineHeightMultiplier = 1.28f,
                    paddingRatio = 0.06f
                ) { s, size ->
                    measurePaint.textSize = size
                    measurePaint.measureText(s)
                }
            }

            val updated = layer.copy(
                fontSizeSp = fit.fontSizeSp,
                wrappedLines = fit.lines,
                expandedInsideBubble = fit.expandedInsideBubble,
                overflowRatio = fit.overflowRatio
            )
            updatedLayers.add(updated)

            // Clip strictly inside the bubble boundary so text never paints over artwork
            canvas.save()
            if (layer.polygon.size >= 3 && !layer.isSfx) {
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

            // Layer 2: Shadow / Stroke Outline
            val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = fit.fontSizeSp
                color = layer.style.textColorArgb
            }

            val textLayout = StaticLayout.Builder
                .obtain(textToDraw, 0, textToDraw.length, baseTextPaint, layoutWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(direction)
                .setLineSpacing(0f, 1.15f)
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
                    .setLineSpacing(0f, 1.15f)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(drawX + layer.style.shadowOffsetX, drawY + layer.style.shadowOffsetY)
                shadowLayout.draw(canvas)
                canvas.restore()
            }

            // Crisp stroke outline for legibility on dark/gradient/SFX backgrounds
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
                    .setLineSpacing(0f, 1.15f)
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
}
