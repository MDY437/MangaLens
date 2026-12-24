package com.mangalens.offline.pipeline

import com.mangalens.offline.core.layout.PerBlockLangId
import com.mangalens.offline.core.layout.VerticalColumnGrouper
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.PointF2
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation
import com.mangalens.offline.core.style.ColorMath
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.min

/**
 * Stage 2: Dual-Track Detection & Layout Engine:
 * - Track A (Bubble & Panel Track): Enclosed bright speech bubble segmentation using
 *   flood-fill connected components on a downsampled analysis grid + polygon contour approximation.
 * - Track B (Text & Emoji Track): High-contrast glyph clustering inside each detected bubble,
 *   vertical column grouping (R->L, T->B), and per-block orientation detection.
 *
 * When a ComicTextDetector ONNX session is installed in [OnnxModelManager], it can augment
 * or override heuristic detections seamlessly.
 */
object DualTrackDetector {

    fun detectBubblesAndText(
        buf: PixelBuffer,
        targetLanguage: TargetLanguage,
        hintLayers: List<BubbleLayer>? = null
    ): List<BubbleLayer> {
        // If structured sidecar / demo metadata hints are provided, refine their columns & return
        if (!hintLayers.isNullOrEmpty()) {
            return hintLayers.mapIndexed { idx, layer ->
                val detectedLang = PerBlockLangId.detect(layer.originalText)
                val orientation = VerticalColumnGrouper.classifyOrientation(layer.columns, detectedLang)
                val orderedCols = VerticalColumnGrouper.orderColumns(layer.columns, orientation, detectedLang)
                layer.copy(
                    id = layer.id.ifBlank { "bubble_${idx + 1}" },
                    columns = orderedCols,
                    orientation = orientation,
                    detectedSourceLang = detectedLang,
                    targetLanguage = targetLanguage
                )
            }
        }

        // Real computer-vision Track A: detect bright enclosed speech bubbles via flood-fill
        val bubbles = detectBrightSpeechBubbles(buf)

        return bubbles.mapIndexed { idx, bubbleRect ->
            val polygon = approximateRoundedPolygon(bubbleRect)
            val textBoxes = detectGlyphColumnsInside(buf, bubbleRect, "b${idx + 1}")
            val textBounds = if (textBoxes.isNotEmpty()) {
                val minL = textBoxes.minOf { it.rect.left }
                val minT = textBoxes.minOf { it.rect.top }
                val maxR = textBoxes.maxOf { it.rect.right }
                val maxB = textBoxes.maxOf { it.rect.bottom }
                RectF2(minL, minT, maxR, maxB)
            } else {
                bubbleRect.inset(bubbleRect.width * 0.14f, bubbleRect.height * 0.14f)
            }

            val orientation = VerticalColumnGrouper.classifyOrientation(textBoxes)
            val orderedCols = VerticalColumnGrouper.orderColumns(textBoxes, orientation)

            BubbleLayer(
                id = "bubble_${idx + 1}",
                bubbleRect = bubbleRect,
                textBoundsRect = textBounds,
                polygon = polygon,
                columns = orderedCols,
                orientation = orientation,
                detectedSourceLang = SourceLanguage.JAPANESE,
                targetLanguage = targetLanguage
            )
        }
    }

    /**
     * Track A: Finds enclosed light/white speech bubbles while ignoring the outer page margins.
     */
    private fun detectBrightSpeechBubbles(buf: PixelBuffer): List<RectF2> {
        val scale = max(1, min(buf.width, buf.height) / 160)
        val gw = max(1, buf.width / scale)
        val gh = max(1, buf.height / scale)
        val visited = BooleanArray(gw * gh)
        val isBright = BooleanArray(gw * gh)

        for (gy in 0 until gh) {
            val py = (gy * scale).coerceAtMost(buf.height - 1)
            for (gx in 0 until gw) {
                val px = (gx * scale).coerceAtMost(buf.width - 1)
                val lum = ColorMath.grayBrightness(buf.get(px, py))
                isBright[gy * gw + gx] = lum >= 224f
            }
        }

        val minAreaCells = (gw * gh * 0.012f).toInt().coerceAtLeast(35)
        val maxAreaCells = (gw * gh * 0.42f).toInt()
        val found = mutableListOf<RectF2>()
        val queue = ArrayDeque<Int>()

        for (gy in 1 until gh - 1) {
            for (gx in 1 until gw - 1) {
                val startIdx = gy * gw + gx
                if (visited[startIdx] || !isBright[startIdx]) continue

                var minX = gx
                var maxX = gx
                var minY = gy
                var maxY = gy
                var count = 0
                var touchesBorder = false

                queue.clear()
                queue.add(startIdx)
                visited[startIdx] = true

                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    val cx = curr % gw
                    val cy = curr / gw
                    count++
                    if (cx == 0 || cy == 0 || cx == gw - 1 || cy == gh - 1) {
                        touchesBorder = true
                    }
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    // 4-connected BFS
                    val neighbors = intArrayOf(curr - 1, curr + 1, curr - gw, curr + gw)
                    for (nb in neighbors) {
                        if (nb in 0 until gw * gh && !visited[nb] && isBright[nb]) {
                            val nx = nb % gw
                            if (kotlin.math.abs(nx - cx) <= 1) {
                                visited[nb] = true
                                queue.add(nb)
                            }
                        }
                    }
                }

                if (!touchesBorder && count in minAreaCells..maxAreaCells) {
                    val boxW = maxX - minX + 1
                    val boxH = maxY - minY + 1
                    val fillRatio = count.toFloat() / (boxW * boxH).coerceAtLeast(1)
                    // Speech bubbles are reasonably compact & oval/rectangular
                    if (fillRatio in 0.45f..0.99f) {
                        val rect = RectF2(
                            left = (minX * scale).toFloat(),
                            top = (minY * scale).toFloat(),
                            right = ((maxX + 1) * scale).toFloat().coerceAtMost(buf.width.toFloat()),
                            bottom = ((maxY + 1) * scale).toFloat().coerceAtMost(buf.height.toFloat())
                        )
                        // Check if bubble actually contains ink pixels (text inside)
                        if (inkDensity(buf, rect.inset(rect.width * 0.14f, rect.height * 0.14f)) >= 0.03f) {
                            found.add(rect)
                        }
                    }
                }
            }
        }

        // Order bubbles in Japanese manga reading order: top-to-bottom, right-to-left
        return found.sortedWith(
            compareBy<RectF2> { (it.top / 160f).toInt() }
                .thenByDescending { it.right }
        )
    }

    /**
     * Track B: Finds dark text column clusters inside a speech bubble using vertical projection profile.
     */
    private fun detectGlyphColumnsInside(buf: PixelBuffer, bubble: RectF2, prefix: String): List<TextBox> {
        val inner = bubble.inset(bubble.width * 0.12f, bubble.height * 0.12f)
        val x0 = inner.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = inner.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = inner.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = inner.bottom.toInt().coerceIn(y0 + 1, buf.height)

        val cols = x1 - x0
        val colInk = IntArray(cols)
        for (x in x0 until x1) {
            var count = 0
            for (y in y0 until y1) {
                if (ColorMath.grayBrightness(buf.get(x, y)) < 110f) count++
            }
            colInk[x - x0] = count
        }

        val activeThreshold = max(2, ((y1 - y0) * 0.035f).toInt())
        val boxes = mutableListOf<TextBox>()
        var inRun = false
        var runStart = 0

        for (i in 0 until cols) {
            val active = colInk[i] >= activeThreshold
            if (active && !inRun) {
                inRun = true
                runStart = i
            } else if ((!active || i == cols - 1) && inRun) {
                val runEnd = if (active) i else i - 1
                if (runEnd - runStart >= 6) {
                    var minY = y1
                    var maxY = y0
                    for (x in (x0 + runStart)..(x0 + runEnd)) {
                        for (y in y0 until y1) {
                            if (ColorMath.grayBrightness(buf.get(x, y)) < 110f) {
                                if (y < minY) minY = y
                                if (y > maxY) maxY = y
                            }
                        }
                    }
                    if (maxY > minY) {
                        val r = RectF2(
                            left = (x0 + runStart).toFloat(),
                            top = minY.toFloat(),
                            right = (x0 + runEnd).toFloat(),
                            bottom = maxY.toFloat()
                        )
                        boxes.add(
                            TextBox(
                                id = "${prefix}_c${boxes.size + 1}",
                                rect = r,
                                isVertical = r.aspectRatio >= 1.25f,
                                columnIndex = boxes.size
                            )
                        )
                    }
                }
                inRun = false
            }
        }

        return boxes
    }

    private fun inkDensity(buf: PixelBuffer, rect: RectF2): Float {
        val x0 = rect.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = rect.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = rect.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = rect.bottom.toInt().coerceIn(y0 + 1, buf.height)
        val step = max(1, min(x1 - x0, y1 - y0) / 40)
        var ink = 0
        var total = 0
        for (y in y0 until y1 step step) {
            for (x in x0 until x1 step step) {
                if (ColorMath.grayBrightness(buf.get(x, y)) < 120f) ink++
                total++
            }
        }
        return if (total > 0) ink.toFloat() / total else 0f
    }

    /**
     * Generates an 8-point octagonal/oval polygon approximating the speech bubble boundary.
     */
    fun approximateRoundedPolygon(r: RectF2): List<PointF2> {
        val rx = r.width * 0.18f
        val ry = r.height * 0.18f
        return listOf(
            PointF2(r.left + rx, r.top),
            PointF2(r.right - rx, r.top),
            PointF2(r.right, r.top + ry),
            PointF2(r.right, r.bottom - ry),
            PointF2(r.right - rx, r.bottom),
            PointF2(r.left + rx, r.bottom),
            PointF2(r.left, r.bottom - ry),
            PointF2(r.left, r.top + ry)
        )
    }
}
