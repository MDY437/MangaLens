package com.mangalens.offline.pipeline

import com.mangalens.offline.core.layout.BubbleFilterAndMerger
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

        val enclosedLayers = bubbles.mapIndexed { idx, bubbleRect ->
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
                // Preliminary default: enclosed-bubble glyphs carry no text at detection time,
                // so PerBlockLangId cannot run here. TranslationPipeline Stage 3 refines this
                // via PerBlockLangId.detect(ocrText) once OCR produces real text.
                detectedSourceLang = SourceLanguage.JAPANESE,
                targetLanguage = targetLanguage
            )
        }

        // Track C: Detect free / transparent-background vertical text outside closed bubbles
        val freeTextLayers = detectFreeVerticalTextRegions(
            buf = buf,
            existingBubbles = bubbles,
            targetLanguage = targetLanguage,
            startIndex = enclosedLayers.size
        )

        val combined = (enclosedLayers + freeTextLayers).sortedWith(
            compareBy<BubbleLayer> { (it.bubbleRect.top / 160f).toInt() }
                .thenByDescending { it.bubbleRect.right }
        )

        val pageBounds = RectF2(0f, 0f, buf.width.toFloat(), buf.height.toFloat())
        val merged = BubbleFilterAndMerger.mergeNearbySubBoxes(
            layers = combined,
            pageBounds = pageBounds,
            polygonBuilder = { approximateRoundedPolygon(it) }
        )

        return merged.filter { layer ->
            BubbleFilterAndMerger.isValidBubbleGeometry(
                rect = layer.bubbleRect,
                pageWidth = buf.width.toFloat(),
                pageHeight = buf.height.toFloat(),
                isFreeText = layer.isFreeText,
                isSfx = layer.isSfx
            )
        }.sortedWith(
            compareBy<BubbleLayer> { (it.bubbleRect.top / 160f).toInt() }
                .thenByDescending { it.bubbleRect.right }
        )
    }

    /**
     * Track A: Finds enclosed light/white speech bubbles while ignoring the outer page margins,
     * huge washed-out panels, blurry/transparent backgrounds, and non-text artwork.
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
                isBright[gy * gw + gx] = lum >= 228f
            }
        }

        val minAreaCells = (gw * gh * 0.006f).toInt().coerceAtLeast(30)
        val maxAreaCells = (gw * gh * 0.18f).toInt()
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
                    if (fillRatio in 0.48f..0.99f) {
                        val rect = RectF2(
                            left = (minX * scale).toFloat(),
                            top = (minY * scale).toFloat(),
                            right = ((maxX + 1) * scale).toFloat().coerceAtMost(buf.width.toFloat()),
                            bottom = ((maxY + 1) * scale).toFloat().coerceAtMost(buf.height.toFloat())
                        )
                        val validGeo = BubbleFilterAndMerger.isValidBubbleGeometry(
                            rect = rect,
                            pageWidth = buf.width.toFloat(),
                            pageHeight = buf.height.toFloat(),
                            isFreeText = false,
                            isSfx = false
                        )
                        if (validGeo) {
                            val inner = rect.inset(rect.width * 0.14f, rect.height * 0.14f)
                            val density = inkDensity(buf, inner)
                            // Require text-like stroke density + crisp bubble boundary (rejects blurry bright panels)
                            if (density in 0.03f..0.48f &&
                                hasDefinedBubbleBorder(buf, rect) &&
                                hasTextLikeStrokes(buf, inner)
                            ) {
                                found.add(rect)
                            }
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
     * Verifies a speech bubble has at least moderate dark/contrast border definition around its
     * perimeter, rejecting faded/blurry bright backgrounds and transparent gradient washes.
     */
    private fun hasDefinedBubbleBorder(buf: PixelBuffer, rect: RectF2): Boolean {
        val x0 = rect.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = rect.right.toInt().coerceIn(x0 + 1, buf.width - 1)
        val y0 = rect.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = rect.bottom.toInt().coerceIn(y0 + 1, buf.height - 1)
        val pad = 4
        var edgeHits = 0
        var totalSamples = 0

        val stepX = max(1, (x1 - x0) / 14)
        for (x in x0..x1 step stepX) {
            val topOut = ColorMath.grayBrightness(buf.get(x, (y0 - pad).coerceAtLeast(0)))
            val topIn = ColorMath.grayBrightness(buf.get(x, (y0 + pad).coerceAtMost(buf.height - 1)))
            if (kotlin.math.abs(topIn - topOut) >= 45f || topOut < 190f) edgeHits++
            totalSamples++

            val botOut = ColorMath.grayBrightness(buf.get(x, (y1 + pad).coerceAtMost(buf.height - 1)))
            val botIn = ColorMath.grayBrightness(buf.get(x, (y1 - pad).coerceAtLeast(0)))
            if (kotlin.math.abs(botIn - botOut) >= 45f || botOut < 190f) edgeHits++
            totalSamples++
        }

        val stepY = max(1, (y1 - y0) / 14)
        for (y in y0..y1 step stepY) {
            val leftOut = ColorMath.grayBrightness(buf.get((x0 - pad).coerceAtLeast(0), y))
            val leftIn = ColorMath.grayBrightness(buf.get((x0 + pad).coerceAtMost(buf.width - 1), y))
            if (kotlin.math.abs(leftIn - leftOut) >= 45f || leftOut < 190f) edgeHits++
            totalSamples++

            val rightOut = ColorMath.grayBrightness(buf.get((x1 + pad).coerceAtMost(buf.width - 1), y))
            val rightIn = ColorMath.grayBrightness(buf.get((x1 - pad).coerceAtLeast(0), y))
            if (kotlin.math.abs(rightIn - rightOut) >= 45f || rightOut < 190f) edgeHits++
            totalSamples++
        }

        return totalSamples > 0 && (edgeHits.toFloat() / totalSamples) >= 0.28f
    }

    /**
     * Checks whether an interior region exhibits crisp alternating light/dark glyph strokes
     * rather than broad blurry shading or large empty background washes.
     */
    private fun hasTextLikeStrokes(buf: PixelBuffer, inner: RectF2): Boolean {
        val x0 = inner.left.toInt().coerceIn(0, buf.width - 1)
        val x1 = inner.right.toInt().coerceIn(x0 + 1, buf.width)
        val y0 = inner.top.toInt().coerceIn(0, buf.height - 1)
        val y1 = inner.bottom.toInt().coerceIn(y0 + 1, buf.height)
        val stepX = max(1, (x1 - x0) / 48)
        val stepY = max(1, (y1 - y0) / 48)
        var transitions = 0
        var activeRows = 0
        var totalRows = 0

        for (y in y0 until y1 step stepY) {
            totalRows++
            var rowTrans = 0
            var prevDark = ColorMath.grayBrightness(buf.get(x0, y)) < 130f
            for (x in (x0 + stepX) until x1 step stepX) {
                val dark = ColorMath.grayBrightness(buf.get(x, y)) < 130f
                if (dark != prevDark) {
                    rowTrans++
                    prevDark = dark
                }
            }
            transitions += rowTrans
            if (rowTrans >= 2) activeRows++
        }

        val activeRowRatio = if (totalRows > 0) activeRows.toFloat() / totalRows else 0f
        return transitions >= 12 && activeRowRatio >= 0.14f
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
     * Track C: Detects free-floating / transparent-background vertical text columns outside
     * enclosed speech bubbles, groups adjacent columns R -> L into cohesive blocks, and
     * builds rounded synthetic bubble bounds suitable for horizontal RTL/LTR translation.
     */
    private fun detectFreeVerticalTextRegions(
        buf: PixelBuffer,
        existingBubbles: List<RectF2>,
        targetLanguage: TargetLanguage,
        startIndex: Int
    ): List<BubbleLayer> {
        val w = buf.width
        val h = buf.height
        val cell = max(6, min(w, h) / 72)
        val gw = w / cell
        val gh = h / cell
        if (gw < 4 || gh < 4) return emptyList()

        // Flag cells that carry strong local contrast / glyph edge energy and lie outside existing bubbles
        val isTextCandidate = BooleanArray(gw * gh)
        for (gy in 1 until gh - 1) {
            val py0 = gy * cell
            val py1 = min(h, py0 + cell)
            for (gx in 1 until gw - 1) {
                val px0 = gx * cell
                val px1 = min(w, px0 + cell)
                val cx = (px0 + px1) * 0.5f
                val cy = (py0 + py1) * 0.5f
                if (existingBubbles.any { it.contains(cx, cy) }) continue

                var minLum = 255f
                var maxLum = 0f
                var transitions = 0
                var prevLum = ColorMath.grayBrightness(buf.get(px0, py0))
                val step = max(1, cell / 4)
                for (y in py0 until py1 step step) {
                    for (x in px0 until px1 step step) {
                        val lum = ColorMath.grayBrightness(buf.get(x, y))
                        if (lum < minLum) minLum = lum
                        if (lum > maxLum) maxLum = lum
                        if (kotlin.math.abs(lum - prevLum) > 75f) transitions++
                        prevLum = lum
                    }
                }
                // High local dynamic range + multiple ink/background stroke transitions indicate text glyphs
                if ((maxLum - minLum) >= 130f && transitions >= 2) {
                    isTextCandidate[gy * gw + gx] = true
                }
            }
        }

        // Group vertically elongated connected components (with 1-cell horizontal tolerance to merge R->L columns)
        val visited = BooleanArray(gw * gh)
        val queue = ArrayDeque<Int>()
        val rawColumns = mutableListOf<TextBox>()

        for (gy in 1 until gh - 1) {
            for (gx in 1 until gw - 1) {
                val startIdx = gy * gw + gx
                if (visited[startIdx] || !isTextCandidate[startIdx]) continue

                var minX = gx; var maxX = gx
                var minY = gy; var maxY = gy
                var cells = 0
                queue.clear()
                queue.add(startIdx)
                visited[startIdx] = true

                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    val cx = curr % gw
                    val cy = curr / gw
                    cells++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = cx + dx
                            val ny = cy + dy
                            if (nx in 1 until gw - 1 && ny in 1 until gh - 1) {
                                val nb = ny * gw + nx
                                if (!visited[nb] && isTextCandidate[nb]) {
                                    visited[nb] = true
                                    queue.add(nb)
                                }
                            }
                        }
                    }
                }

                val boxW = maxX - minX + 1
                val boxH = maxY - minY + 1
                val aspect = boxH.toFloat() / boxW.coerceAtLeast(1)
                val rectAreaRatio = (cells.toFloat() / (gw * gh).coerceAtLeast(1))
                // Look specifically for vertical text columns (taller than wide, compact, non-huge panel borders)
                if (cells >= 4 && boxH >= 4 && aspect >= 1.5f && rectAreaRatio in 0.002f..0.06f) {
                    val rect = RectF2(
                        left = (minX * cell).toFloat(),
                        top = (minY * cell).toFloat(),
                        right = ((maxX + 1) * cell).toFloat().coerceAtMost(w.toFloat()),
                        bottom = ((maxY + 1) * cell).toFloat().coerceAtMost(h.toFloat())
                    )
                    rawColumns.add(
                        TextBox(
                            id = "free_col_${rawColumns.size + 1}",
                            rect = rect,
                            isVertical = true,
                            columnIndex = rawColumns.size
                        )
                    )
                }
            }
        }

        if (rawColumns.isEmpty()) return emptyList()

        // Cluster nearby vertical columns horizontally so a multi-column free sentence becomes ONE coherent bubble
        val sortedByXDesc = rawColumns.sortedByDescending { it.rect.centerX }
        val clusters = mutableListOf<MutableList<TextBox>>()
        for (col in sortedByXDesc) {
            val match = clusters.firstOrNull { cluster ->
                val minL = cluster.minOf { it.rect.left }
                val maxR = cluster.maxOf { it.rect.right }
                val minT = cluster.minOf { it.rect.top }
                val maxB = cluster.maxOf { it.rect.bottom }
                val xGap = max(col.rect.left - maxR, minL - col.rect.right)
                val verticalOverlap = min(maxB, col.rect.bottom) - max(minT, col.rect.top)
                val avgColW = cluster.map { it.rect.width }.average().toFloat()
                xGap <= avgColW * 1.8f && verticalOverlap > min(col.rect.height, maxB - minT) * 0.35f
            }
            if (match != null) match.add(col) else clusters.add(mutableListOf(col))
        }

        val pageBounds = RectF2(0f, 0f, w.toFloat(), h.toFloat())
        return clusters.mapIndexedNotNull { idx, clusterCols ->
            // Vertical-CJK ordering default (free text has no readable text at detection time);
            // refined post-OCR by PerBlockLangId in TranslationPipeline Stage 3.
            val orderedCols = VerticalColumnGrouper.orderColumns(
                clusterCols,
                TextOrientation.VERTICAL_CJK,
                SourceLanguage.JAPANESE
            )
            val textRect = RectF2(
                left = orderedCols.minOf { it.rect.left },
                top = orderedCols.minOf { it.rect.top },
                right = orderedCols.maxOf { it.rect.right },
                bottom = orderedCols.maxOf { it.rect.bottom }
            )
            // Expand moderately horizontally so coherent horizontal RTL/LTR translation breathes without swallowing art
            val horizPad = max(18f, textRect.width * 0.28f).coerceAtMost(w * 0.08f)
            val vertPad = max(14f, textRect.height * 0.12f).coerceAtMost(h * 0.04f)
            val syntheticBubbleRect = textRect.expand(horizPad, vertPad, pageBounds)

            // Reject free-text regions that are too huge/thin or mostly overlap an existing enclosed bubble
            val validGeo = BubbleFilterAndMerger.isValidBubbleGeometry(
                rect = syntheticBubbleRect,
                pageWidth = w.toFloat(),
                pageHeight = h.toFloat(),
                isFreeText = true,
                isSfx = false
            )
            val overlapsBubble = existingBubbles.any { eb ->
                BubbleFilterAndMerger.intersectionArea(eb, textRect) / textRect.area.coerceAtLeast(1f) >= 0.45f
            }
            if (!validGeo || overlapsBubble) return@mapIndexedNotNull null

            BubbleLayer(
                id = "free_bubble_${startIndex + idx + 1}",
                bubbleRect = syntheticBubbleRect,
                textBoundsRect = textRect,
                polygon = approximateRoundedPolygon(syntheticBubbleRect),
                columns = orderedCols,
                orientation = TextOrientation.VERTICAL_CJK,
                // Preliminary default: free vertical text carries no readable text at detection
                // time; refined post-OCR by PerBlockLangId in TranslationPipeline Stage 3.
                detectedSourceLang = SourceLanguage.JAPANESE,
                targetLanguage = targetLanguage,
                isFreeText = true
            )
        }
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
