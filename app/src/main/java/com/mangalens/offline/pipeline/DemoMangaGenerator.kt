package com.mangalens.offline.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation

data class DemoMangaSample(
    val bitmap: Bitmap,
    val title: String,
    val hintLayers: List<BubbleLayer>
)

/**
 * Generates an authentic, high-contrast synthetic manga page directly on-device so users
 * can immediately test the entire 6-stage Dual-Track Pipeline offline without picking a file:
 * - Solid white vertical Japanese speech bubble (with `!?` graphic symbol)
 * - Soft gradient dramatic bubble (with `♥` emoji layer)
 * - Dark tension bubble (testing adaptive white ink + outline)
 * - Raw-art explosive SFX `ドカン` over manga speedlines
 */
object DemoMangaGenerator {

    fun createDemoPage(targetLanguage: TargetLanguage = TargetLanguage.ARABIC): DemoMangaSample {
        val w = 900
        val h = 1280
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Base off-white manga paper
        canvas.drawColor(Color.rgb(246, 245, 240))

        // Panel 1 (top half): crisp manga border + dramatic sky/speedlines
        val p1 = RectF(34f, 34f, w - 34f, 610f)
        drawPanelBackground(canvas, p1, Color.rgb(30, 41, 59), Color.rgb(71, 85, 105), true)
        drawMangaCharacterSilhouette(canvas, p1)
        drawPanelBorder(canvas, p1)

        // Panel 2 (bottom left): soft twilight gradient
        val p2 = RectF(34f, 640f, 446f, h - 34f)
        drawPanelBackground(canvas, p2, Color.rgb(15, 23, 42), Color.rgb(51, 65, 85), false)
        drawPanelBorder(canvas, p2)

        // Panel 3 (bottom right): action burst panel with raw SFX
        val p3 = RectF(468f, 640f, w - 34f, h - 34f)
        drawPanelBackground(canvas, p3, Color.rgb(127, 29, 29), Color.rgb(24, 24, 27), true)
        drawActionBurst(canvas, p3)
        drawPanelBorder(canvas, p3)

        // Bubble 1: Solid white oval vertical Japanese dialogue (Top Right)
        val b1 = RectF2(520f, 68f, 836f, 390f)
        drawSpeechBubble(canvas, b1, Color.WHITE, null, Color.rgb(15, 23, 42))
        val b1TextRect = RectF2(562f, 112f, 796f, 348f)
        val b1Cols = listOf(
            TextBox("b1_c1", RectF2(716f, 116f, 782f, 336f), isVertical = true, columnIndex = 0, rawText = "先輩"),
            TextBox("b1_c2", RectF2(640f, 116f, 706f, 336f), isVertical = true, columnIndex = 1, rawText = "待ってくれ"),
            TextBox("b1_c3", RectF2(570f, 116f, 632f, 336f), isVertical = true, columnIndex = 2, rawText = "!?")
        )
        drawVerticalJapanese(canvas, b1Cols, Color.rgb(15, 23, 42), 38f)

        // Bubble 2: Solid white vertical Japanese dialogue (Top Left)
        val b2 = RectF2(68f, 90f, 376f, 378f)
        drawSpeechBubble(canvas, b2, Color.WHITE, null, Color.rgb(15, 23, 42))
        val b2TextRect = RectF2(110f, 132f, 336f, 334f)
        val b2Cols = listOf(
            TextBox("b2_c1", RectF2(256f, 138f, 322f, 328f), isVertical = true, columnIndex = 0, rawText = "大丈夫だ"),
            TextBox("b2_c2", RectF2(180f, 138f, 246f, 328f), isVertical = true, columnIndex = 1, rawText = "諦めるな"),
            TextBox("b2_c3", RectF2(114f, 138f, 170f, 328f), isVertical = true, columnIndex = 2, rawText = "ギルド")
        )
        drawVerticalJapanese(canvas, b2Cols, Color.rgb(15, 23, 42), 36f)

        // Bubble 3: Soft gradient speech bubble with heart emoji (Bottom Left)
        val b3 = RectF2(68f, 695f, 412f, 985f)
        drawSpeechBubble(
            canvas, b3,
            Color.rgb(254, 242, 242),
            Color.rgb(224, 231, 255),
            Color.rgb(30, 41, 59)
        )
        val b3TextRect = RectF2(110f, 738f, 372f, 940f)
        val b3Cols = listOf(
            TextBox("b3_c1", RectF2(290f, 744f, 356f, 932f), isVertical = true, columnIndex = 0, rawText = "ありがとう"),
            TextBox("b3_c2", RectF2(204f, 744f, 272f, 932f), isVertical = true, columnIndex = 1, rawText = "大好き"),
            TextBox("b3_c3", RectF2(126f, 744f, 192f, 932f), isVertical = true, columnIndex = 2, rawText = "♥")
        )
        drawVerticalJapanese(canvas, b3Cols, Color.rgb(190, 18, 60), 34f)

        // Bubble 4: Dark dramatic bubble (Bottom Left lower)
        val b4 = RectF2(72f, 1020f, 408f, 1205f)
        drawSpeechBubble(canvas, b4, Color.rgb(15, 23, 42), null, Color.rgb(56, 189, 248))
        val b4TextRect = RectF2(106f, 1054f, 374f, 1172f)
        val b4Cols = listOf(
            TextBox("b4_c1", RectF2(112f, 1068f, 368f, 1158f), isVertical = false, columnIndex = 0, rawText = "敵だ! 気をつけて!")
        )
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 250, 252)
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("敵だ! 気をつけて!", b4TextRect.centerX, b4TextRect.centerY + 11f, darkPaint)

        // SFX over Raw Art (Bottom Right)
        val sfxRect = RectF2(506f, 830f, 828f, 1025f)
        val sfxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 204, 21)
            textSize = 98f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val sfxStroke = Paint(sfxPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            strokeJoin = Paint.Join.ROUND
            color = Color.rgb(15, 23, 42)
        }
        canvas.drawText("ドカン!!", sfxRect.centerX, sfxRect.centerY + 34f, sfxStroke)
        canvas.drawText("ドカン!!", sfxRect.centerX, sfxRect.centerY + 34f, sfxPaint)

        val hints = listOf(
            BubbleLayer(
                id = "demo_1",
                bubbleRect = b1,
                textBoundsRect = b1TextRect,
                polygon = DualTrackDetector.approximateRoundedPolygon(b1),
                columns = b1Cols,
                orientation = TextOrientation.VERTICAL_CJK,
                detectedSourceLang = SourceLanguage.JAPANESE,
                originalText = "先輩待ってくれ!?",
                targetLanguage = targetLanguage
            ),
            BubbleLayer(
                id = "demo_2",
                bubbleRect = b2,
                textBoundsRect = b2TextRect,
                polygon = DualTrackDetector.approximateRoundedPolygon(b2),
                columns = b2Cols,
                orientation = TextOrientation.VERTICAL_CJK,
                detectedSourceLang = SourceLanguage.JAPANESE,
                originalText = "大丈夫だ諦めるなギルド",
                targetLanguage = targetLanguage
            ),
            BubbleLayer(
                id = "demo_3",
                bubbleRect = b3,
                textBoundsRect = b3TextRect,
                polygon = DualTrackDetector.approximateRoundedPolygon(b3),
                columns = b3Cols,
                orientation = TextOrientation.VERTICAL_CJK,
                detectedSourceLang = SourceLanguage.JAPANESE,
                originalText = "ありがとう大好き♥",
                targetLanguage = targetLanguage
            ),
            BubbleLayer(
                id = "demo_4",
                bubbleRect = b4,
                textBoundsRect = b4TextRect,
                polygon = DualTrackDetector.approximateRoundedPolygon(b4),
                columns = b4Cols,
                orientation = TextOrientation.HORIZONTAL_LTR,
                detectedSourceLang = SourceLanguage.JAPANESE,
                originalText = "敵だ気をつけて",
                targetLanguage = targetLanguage
            ),
            BubbleLayer(
                id = "demo_sfx_5",
                bubbleRect = sfxRect,
                textBoundsRect = sfxRect,
                polygon = emptyList(),
                columns = listOf(TextBox("sfx_c1", sfxRect, rawText = "ドカン!!")),
                orientation = TextOrientation.HORIZONTAL_LTR,
                detectedSourceLang = SourceLanguage.JAPANESE,
                originalText = "ドカン!!",
                targetLanguage = targetLanguage,
                isSfx = true,
                maxFontSizeSp = 64f
            )
        )

        return DemoMangaSample(
            bitmap = bmp,
            title = "صفحة تجريبية (Demo Manga Page)",
            hintLayers = hints
        )
    }

    private fun drawPanelBackground(
        canvas: Canvas,
        rect: RectF,
        topColor: Int,
        bottomColor: Int,
        speedlines: Boolean
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom, topColor, bottomColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(rect, paint)

        if (speedlines) {
            canvas.save()
            canvas.clipRect(rect)
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(46, 255, 255, 255)
                strokeWidth = 3f
            }
            val cx = rect.centerX()
            val cy = rect.centerY()
            for (i in 0 until 40) {
                val angle = (i * 9.0) * Math.PI / 180.0
                val x1 = (cx + Math.cos(angle) * 140).toFloat()
                val y1 = (cy + Math.sin(angle) * 140).toFloat()
                val x2 = (cx + Math.cos(angle) * 700).toFloat()
                val y2 = (cy + Math.sin(angle) * 700).toFloat()
                canvas.drawLine(x1, y1, x2, y2, linePaint)
            }
            canvas.restore()
        }
    }

    private fun drawMangaCharacterSilhouette(canvas: Canvas, panel: RectF) {
        canvas.save()
        canvas.clipRect(panel)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42) }
        // Dramatic shoulders + head silhouette in center
        canvas.drawCircle(panel.centerX(), panel.bottom - 190f, 78f, p)
        val torso = Path().apply {
            moveTo(panel.centerX() - 165f, panel.bottom + 20f)
            quadTo(panel.centerX() - 120f, panel.bottom - 110f, panel.centerX(), panel.bottom - 118f)
            quadTo(panel.centerX() + 120f, panel.bottom - 110f, panel.centerX() + 165f, panel.bottom + 20f)
            close()
        }
        canvas.drawPath(torso, p)
        canvas.restore()
    }

    private fun drawActionBurst(canvas: Canvas, panel: RectF) {
        canvas.save()
        canvas.clipRect(panel)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 251, 146, 60)
        }
        val path = Path()
        val cx = panel.centerX()
        val cy = panel.centerY()
        val points = 16
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) 210f else 105f
            val a = i * Math.PI / points
            val x = (cx + Math.cos(a) * r).toFloat()
            val y = (cy + Math.sin(a) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun drawPanelBorder(canvas: Canvas, rect: RectF) {
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            color = Color.rgb(15, 23, 42)
        }
        canvas.drawRect(rect, border)
    }

    private fun drawSpeechBubble(
        canvas: Canvas,
        r: RectF2,
        topColor: Int,
        bottomColor: Int?,
        strokeColor: Int
    ) {
        val oval = RectF(r.left, r.top, r.right, r.bottom)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (bottomColor != null) {
                shader = LinearGradient(r.left, r.top, r.left, r.bottom, topColor, bottomColor, Shader.TileMode.CLAMP)
            } else {
                color = topColor
            }
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = strokeColor
        }
        canvas.drawRoundRect(oval, r.width * 0.28f, r.height * 0.28f, fill)
        canvas.drawRoundRect(oval, r.width * 0.28f, r.height * 0.28f, stroke)
    }

    private fun drawVerticalJapanese(canvas: Canvas, cols: List<TextBox>, color: Int, textSize: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSize
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        for (col in cols) {
            val txt = col.rawText
            val step = (col.rect.height / txt.length.coerceAtLeast(1)).coerceAtLeast(textSize * 0.95f)
            var y = col.rect.top + textSize
            for (ch in txt) {
                canvas.drawText(ch.toString(), col.rect.centerX, y, paint)
                y += step
            }
        }
    }
}
