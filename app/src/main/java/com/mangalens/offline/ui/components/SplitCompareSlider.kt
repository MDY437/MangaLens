package com.mangalens.offline.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.ui.theme.MangaColors
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive Before/After Split Slider allowing instant inspection to verify that
 * artwork is never covered outside the original speech bubble polygons.
 * Also supports tapping directly on any bubble to open its Layer Inspector sheet.
 */
@Composable
fun SplitCompareSlider(
    originalBitmap: Bitmap,
    renderedBitmap: Bitmap,
    layers: List<BubbleLayer>,
    selectedLayerId: String?,
    labelBefore: String,
    labelAfter: String,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    onLayerTapped: (BubbleLayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val origImage = remember(originalBitmap) { originalBitmap.asImageBitmap() }
    val rendImage = remember(renderedBitmap) { renderedBitmap.asImageBitmap() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF070A0F))
            .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            .onSizeChanged { containerSize = it }
            .pointerInput(originalBitmap, layers, containerSize) {
                detectTapGestures { tapOffset ->
                    if (containerSize.width <= 0 || containerSize.height <= 0) return@detectTapGestures
                    val fit = computeFitRect(
                        originalBitmap.width,
                        originalBitmap.height,
                        containerSize.width.toFloat(),
                        containerSize.height.toFloat()
                    )
                    val imgX = (tapOffset.x - fit.left) / (fit.width / originalBitmap.width)
                    val imgY = (tapOffset.y - fit.top) / (fit.height / originalBitmap.height)
                    val hit = layers.firstOrNull { layer ->
                        !layer.hidden && !layer.isFailed && layer.bubbleRect.contains(imgX, imgY)
                    }
                    if (hit != null) onLayerTapped(hit)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val w = containerSize.width.coerceAtLeast(1)
                    onSplitChange((change.position.x / w).coerceIn(0.02f, 0.98f))
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fit = computeFitRect(
                originalBitmap.width,
                originalBitmap.height,
                size.width,
                size.height
            )
            val dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt())
            val dstSize = IntSize(fit.width.roundToInt().coerceAtLeast(1), fit.height.roundToInt().coerceAtLeast(1))
            val splitX = size.width * splitFraction

            // Left side: Translated / Rendered
            clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                drawImage(
                    image = rendImage,
                    dstOffset = dstOffset,
                    dstSize = dstSize
                )
            }

            // Right side: Original
            clipRect(left = splitX, top = 0f, right = size.width, bottom = size.height) {
                drawImage(
                    image = origImage,
                    dstOffset = dstOffset,
                    dstSize = dstSize
                )
            }

            // Highlight selected bubble gently
            val selected = layers.firstOrNull { it.id == selectedLayerId }
            if (selected != null) {
                val scaleX = fit.width / originalBitmap.width
                val scaleY = fit.height / originalBitmap.height
                drawRect(
                    color = MangaColors.CyanPrimary,
                    topLeft = Offset(
                        fit.left + selected.bubbleRect.left * scaleX,
                        fit.top + selected.bubbleRect.top * scaleY
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        selected.bubbleRect.width * scaleX,
                        selected.bubbleRect.height * scaleY
                    ),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                )
            }

            // Divider line
            drawLine(
                color = MangaColors.CyanPrimary,
                start = Offset(splitX, 0f),
                end = Offset(splitX, size.height),
                strokeWidth = 4f
            )
        }

        // Top badges
        Text(
            text = labelAfter,
            color = MangaColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .background(Color(0xBB0B0E14), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Text(
            text = labelBefore,
            color = MangaColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .background(Color(0xBB0B0E14), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )

        // Draggable center knob
        if (containerSize.width > 0 && containerSize.height > 0) {
            val handlePx = 38.dp
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset {
                        IntOffset(
                            x = (containerSize.width * splitFraction).roundToInt() - handlePx.roundToPx() / 2,
                            y = 0
                        )
                    }
                    .size(handlePx)
                    .clip(CircleShape)
                    .background(MangaColors.CyanPrimary)
                    .border(2.dp, Color.White, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = Color(0xFF062030),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun computeFitRect(imgW: Int, imgH: Int, viewW: Float, viewH: Float): Rect {
    if (imgW <= 0 || imgH <= 0 || viewW <= 0f || viewH <= 0f) {
        return Rect(0f, 0f, viewW, viewH)
    }
    val scale = min(viewW / imgW, viewH / imgH)
    val w = imgW * scale
    val h = imgH * scale
    val left = (viewW - w) / 2f
    val top = (viewH - h) / 2f
    return Rect(left, top, left + w, top + h)
}
