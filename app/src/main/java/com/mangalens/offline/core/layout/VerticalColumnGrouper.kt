package com.mangalens.offline.core.layout

import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation
import kotlin.math.abs

/**
 * Classifies reading orientation from bounding box aspect ratios and groups vertical
 * CJK columns right-to-left (top-to-bottom within each column) inside a speech bubble,
 * preventing the classic manga translation failure of reading each column as an isolated sentence.
 */
object VerticalColumnGrouper {

    /**
     * Detect overall orientation of a collection of text boxes inside a bubble or page.
     */
    fun classifyOrientation(boxes: List<TextBox>, languageHint: SourceLanguage = SourceLanguage.AUTO): TextOrientation {
        if (boxes.isEmpty()) return TextOrientation.VERTICAL_CJK

        var verticalVotes = 0
        var horizontalVotes = 0
        for (box in boxes) {
            val ratio = box.rect.aspectRatio
            when {
                box.isVertical || ratio >= 1.35f -> verticalVotes++
                ratio <= 0.78f -> horizontalVotes++
            }
        }

        return when {
            verticalVotes > 0 && horizontalVotes == 0 -> TextOrientation.VERTICAL_CJK
            horizontalVotes > 0 && verticalVotes == 0 -> {
                if (languageHint == SourceLanguage.ARABIC) TextOrientation.HORIZONTAL_RTL
                else TextOrientation.HORIZONTAL_LTR
            }
            verticalVotes > horizontalVotes -> TextOrientation.VERTICAL_CJK
            horizontalVotes > verticalVotes -> {
                if (languageHint == SourceLanguage.ARABIC) TextOrientation.HORIZONTAL_RTL
                else TextOrientation.HORIZONTAL_LTR
            }
            else -> TextOrientation.MIXED
        }
    }

    /**
     * Orders text boxes into cohesive reading order:
     * - Japanese / Traditional Chinese vertical: columns R -> L, inside each column T -> B.
     * - Korean / English horizontal: rows T -> B, inside each row L -> R.
     * - Arabic horizontal: rows T -> B, inside each row R -> L.
     */
    fun orderColumns(
        boxes: List<TextBox>,
        orientation: TextOrientation,
        sourceLang: SourceLanguage = SourceLanguage.JAPANESE
    ): List<TextBox> {
        if (boxes.size <= 1) {
            return boxes.mapIndexed { idx, box -> box.copy(columnIndex = idx) }
        }

        val effectiveOrientation = if (orientation == TextOrientation.MIXED) {
            if (sourceLang == SourceLanguage.JAPANESE || sourceLang == SourceLanguage.CHINESE) {
                TextOrientation.VERTICAL_CJK
            } else {
                TextOrientation.HORIZONTAL_LTR
            }
        } else orientation

        return when (effectiveOrientation) {
            TextOrientation.VERTICAL_CJK -> groupVerticalRightToLeft(boxes)
            TextOrientation.HORIZONTAL_RTL -> groupHorizontal(boxes, rightToLeft = true)
            else -> groupHorizontal(boxes, rightToLeft = false)
        }
    }

    private fun groupVerticalRightToLeft(boxes: List<TextBox>): List<TextBox> {
        val avgWidth = boxes.map { it.rect.width.coerceAtLeast(1f) }.average().toFloat()
        val columnThreshold = (avgWidth * 0.75f).coerceAtLeast(10f)

        // Cluster boxes whose X centers fall within the same vertical column
        val sortedByXDesc = boxes.sortedByDescending { it.rect.centerX }
        val columns = mutableListOf<MutableList<TextBox>>()

        for (box in sortedByXDesc) {
            val existing = columns.firstOrNull { col ->
                val colCenter = col.map { it.rect.centerX }.average().toFloat()
                abs(colCenter - box.rect.centerX) <= columnThreshold
            }
            if (existing != null) {
                existing.add(box)
            } else {
                columns.add(mutableListOf(box))
            }
        }

        // Sort columns R -> L and glyphs inside each column T -> B
        val result = mutableListOf<TextBox>()
        columns.sortedByDescending { col -> col.map { it.rect.centerX }.average() }
            .forEachIndexed { colIdx, col ->
                col.sortedBy { it.rect.top }.forEach { box ->
                    result.add(box.copy(isVertical = true, columnIndex = colIdx))
                }
            }
        return result
    }

    private fun groupHorizontal(boxes: List<TextBox>, rightToLeft: Boolean): List<TextBox> {
        val avgHeight = boxes.map { it.rect.height.coerceAtLeast(1f) }.average().toFloat()
        val rowThreshold = (avgHeight * 0.65f).coerceAtLeast(10f)

        val sortedByY = boxes.sortedBy { it.rect.centerY }
        val rows = mutableListOf<MutableList<TextBox>>()

        for (box in sortedByY) {
            val existing = rows.firstOrNull { row ->
                val rowCenter = row.map { it.rect.centerY }.average().toFloat()
                abs(rowCenter - box.rect.centerY) <= rowThreshold
            }
            if (existing != null) {
                existing.add(box)
            } else {
                rows.add(mutableListOf(box))
            }
        }

        val result = mutableListOf<TextBox>()
        rows.sortedBy { row -> row.map { it.rect.centerY }.average() }
            .forEachIndexed { rowIdx, row ->
                val ordered = if (rightToLeft) {
                    row.sortedByDescending { it.rect.centerX }
                } else {
                    row.sortedBy { it.rect.centerX }
                }
                ordered.forEach { box ->
                    result.add(box.copy(isVertical = false, columnIndex = rowIdx))
                }
            }
        return result
    }

    /**
     * Merges ordered columns into a single connected sentence before translation.
     */
    fun mergeColumnsToSentence(orderedBoxes: List<TextBox>, sourceLang: SourceLanguage): String {
        val parts = orderedBoxes.map { it.rawText.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        return when (sourceLang) {
            SourceLanguage.JAPANESE, SourceLanguage.CHINESE -> parts.joinToString(separator = "")
            else -> parts.joinToString(separator = " ")
        }.replace(Regex("\\s+"), " ").trim()
    }
}
