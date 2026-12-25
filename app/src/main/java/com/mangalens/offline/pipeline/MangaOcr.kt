package com.mangalens.offline.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Android implementation of the verified MangaOCR INT8 encoder/decoder export. */
object MangaOcr {
    private const val IMAGE_SIZE = 224
    private const val MAX_TOKENS = 128
    private const val HIDDEN_SIZE = 768
    private const val CLS_ID = 2L
    private const val SEP_ID = 3L
    private const val VOCAB_SIZE = 6144

    suspend fun recognize(
        bitmap: Bitmap,
        region: com.mangalens.offline.core.model.RectF2,
        env: OrtEnvironment,
        encoder: OrtSession,
        decoder: OrtSession,
        vocabFile: File
    ): String {
        val vocab = loadVocabulary(vocabFile)
        currentCoroutineContext().ensureActive()
        val input = preprocess(bitmap, region)
        val pixelTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong()))
        try {
            val encoded = encoder.run(mapOf("pixel_values" to pixelTensor))
            try {
                currentCoroutineContext().ensureActive()
                val hiddenTensor = encoded.get("last_hidden_state").get() as OnnxTensor
                val ids = mutableListOf(CLS_ID)
                repeat(MAX_TOKENS) {
                    currentCoroutineContext().ensureActive()
                    val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(ids.toLongArray()), longArrayOf(1, ids.size.toLong()))
                    try {
                        val decoderResult = decoder.run(mapOf(
                            "input_ids" to idsTensor,
                            "encoder_hidden_states" to hiddenTensor
                        ))
                        try {
                            val logits = (decoderResult.get("logits").get() as OnnxTensor).value as Array<*>
                            val sequence = logits.firstOrNull() as? Array<*> ?: error("Unexpected decoder logits rank")
                            val finalStep = sequence.lastOrNull() as? FloatArray ?: error("Unexpected decoder logits type")
                            check(finalStep.size == VOCAB_SIZE) { "Unexpected decoder vocabulary dimension ${finalStep.size}" }
                            val nextId = finalStep.indices.maxByOrNull { finalStep[it] }?.toLong()
                                ?: error("Decoder returned empty logits")
                            if (nextId == SEP_ID) return decode(ids.drop(1), vocab)
                            if (nextId < 0L || nextId >= VOCAB_SIZE.toLong()) error("Decoder produced invalid token id $nextId")
                            ids += nextId
                        } finally {
                            decoderResult.close()
                        }
                    } finally {
                        idsTensor.close()
                    }
                }
                return decode(ids.drop(1), vocab)
            } finally {
                encoded.close()
            }
        } finally {
            pixelTensor.close()
        }
    }

    private fun loadVocabulary(file: File): List<String> {
        val tokens = file.readLines(Charsets.UTF_8)
        require(tokens.size == VOCAB_SIZE && tokens.toSet().size == VOCAB_SIZE) { "Invalid MangaOCR vocabulary" }
        require(tokens[0] == "[PAD]" && tokens[1] == "[UNK]" && tokens[2] == "[CLS]" && tokens[3] == "[SEP]" && tokens[4] == "[MASK]") {
            "MangaOCR vocabulary special-token IDs do not match the verified contract"
        }
        return tokens
    }

    private fun decode(ids: List<Long>, vocab: List<String>): String = buildString {
        for (id in ids) {
            if (id < 0L || id >= vocab.size.toLong()) continue
            val token = vocab[id.toInt()]
            if (token.startsWith("<unused") || token in setOf("[PAD]", "[CLS]", "[SEP]", "[MASK]")) continue
            append(if (token == "[UNK]") '\uFFFD' else token)
        }
    }.trim()

    private suspend fun preprocess(bitmap: Bitmap, region: com.mangalens.offline.core.model.RectF2): FloatArray {
        val left = region.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = region.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = kotlin.math.ceil(region.right.toDouble()).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = kotlin.math.ceil(region.bottom.toDouble()).toInt().coerceIn(top + 1, bitmap.height)
        require(right > left && bottom > top) { "OCR crop is empty" }
        val gray = Bitmap.createBitmap(IMAGE_SIZE, IMAGE_SIZE, Bitmap.Config.ARGB_8888)
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            }
            Canvas(gray).drawBitmap(bitmap, Rect(left, top, right, bottom), RectF(0f, 0f, IMAGE_SIZE.toFloat(), IMAGE_SIZE.toFloat()), paint)
            currentCoroutineContext().ensureActive()
            val pixels = IntArray(IMAGE_SIZE * IMAGE_SIZE)
            gray.getPixels(pixels, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)
            val plane = IMAGE_SIZE * IMAGE_SIZE
            val values = FloatArray(plane * 3)
            for (i in pixels.indices) {
                val normalized = (Color.red(pixels[i]) / 127.5f) - 1f
                values[i] = normalized
                values[plane + i] = normalized
                values[2 * plane + i] = normalized
            }
            return values
        } finally {
            gray.recycle()
        }
    }
}
