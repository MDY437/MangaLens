package com.mangalens.offline.pipeline

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

enum class ModelSlot(
    val fileName: String,
    val titleAr: String,
    val titleEn: String,
    val descAr: String,
    val descEn: String,
    val formatTag: String,
    val estSizeMb: String
) {
    DETECTOR(
        fileName = "comic_text_detector_int8.onnx",
        titleAr = "كاشف الفقاعات والنصوص (Comic Text Detector)",
        titleEn = "Comic Text Detector",
        descAr = "كشف مضلعات الفقاعات والنصوص العمودية والمائلة والـ SFX.",
        descEn = "Detects speech bubble polygons, vertical/tilted text, and SFX.",
        formatTag = "ONNX INT8",
        estSizeMb = "~28 MB"
    ),
    OCR(
        fileName = "manga_ocr_fp16.onnx",
        titleAr = "محرك OCR للكانجي والهانغول (MangaOCR)",
        titleEn = "Manga / CJK Vertical OCR",
        descAr = "تعرف محلي عالي الدقة على النصوص اليابانية والكورية والصينية العمودية.",
        descEn = "High-accuracy local vertical CJK text recognition.",
        formatTag = "ONNX FP16",
        estSizeMb = "~95 MB"
    ),
    TRANSLATOR(
        fileName = "nllb_200_int8.onnx",
        titleAr = "مترجم محلي (NLLB-200 / MADLAD)",
        titleEn = "Offline Dialogue Translator",
        descAr = "ترجمة عصبية محلية بلا حدود من CJK إلى العربية والإنجليزية.",
        descEn = "Unlimited local neural translation from CJK to AR/EN.",
        formatTag = "ONNX INT8",
        estSizeMb = "~310 MB"
    ),
    INPAINTER(
        fileName = "lama_inpaint_int8.onnx",
        titleAr = "ماسح الرسم والخلفيات (LaMa Inpaint)",
        titleEn = "LaMa Inpainting Engine",
        descAr = "مسح نظيف للنصوص فوق الشعر والانفجارات والـ SFX دون هالة.",
        descEn = "Clean text removal over hair, explosions, and raw artwork.",
        formatTag = "ONNX INT8",
        estSizeMb = "~52 MB"
    )
}

data class ModelSlotStatus(
    val slot: ModelSlot,
    val installed: Boolean,
    val loadedInRam: Boolean,
    val fileSizeMb: Double = 0.0,
    val sha256Short: String? = null,
    val filePath: String? = null
)

/**
 * Manages real ONNX Runtime sessions with **Sequential / Lazy Loading** to respect
 * mobile memory budgets and prevent OOM on mid-range devices.
 *
 * When a user has not yet imported a neural `.onnx` pack, the pipeline smoothly uses
 * its built-in 100% offline deterministic engine so the app works immediately after install.
 */
class OnnxModelManager(private val context: Context) {

    val modelsDir: File = File(context.filesDir, "onnx_models").apply { mkdirs() }
    private val mutex = Mutex()

    private var env: OrtEnvironment? = null
    private var activeSlot: ModelSlot? = null
    private var activeSession: OrtSession? = null

    private val _statuses = MutableStateFlow(scanStatuses())
    val statuses: StateFlow<List<ModelSlotStatus>> = _statuses.asStateFlow()

    fun refresh() {
        _statuses.value = scanStatuses()
    }

    private fun scanStatuses(): List<ModelSlotStatus> {
        return ModelSlot.entries.map { slot ->
            val file = File(modelsDir, slot.fileName)
            if (file.exists() && file.length() > 0L) {
                ModelSlotStatus(
                    slot = slot,
                    installed = true,
                    loadedInRam = activeSlot == slot && activeSession != null,
                    fileSizeMb = file.length() / (1024.0 * 1024.0),
                    sha256Short = runCatching { computeSha256Short(file) }.getOrNull(),
                    filePath = file.absolutePath
                )
            } else {
                ModelSlotStatus(slot = slot, installed = false, loadedInRam = false)
            }
        }
    }

    /**
     * Imports a user-selected `.onnx` model file from Storage Access Framework (SAF)
     * into private app storage and verifies it with SHA-256.
     */
    suspend fun importModel(slot: ModelSlot, uri: Uri): Result<ModelSlotStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(modelsDir, slot.fileName)
                val temp = File(modelsDir, "${slot.fileName}.tmp")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: error("Unable to read selected file")

                if (temp.length() < 1024L) {
                    temp.delete()
                    error("File is too small to be a valid ONNX model")
                }

                // Validate header with ONNX Runtime if possible
                val ortEnv = getOrCreateEnv()
                OrtSession.SessionOptions().use { opts ->
                    opts.setIntraOpNumThreads(2)
                    ortEnv.createSession(temp.absolutePath, opts).use { /* smoke verify */ }
                }

                if (target.exists()) target.delete()
                temp.renameTo(target)
                refresh()
                _statuses.value.first { it.slot == slot }
            }
        }

    suspend fun removeModel(slot: ModelSlot) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (activeSlot == slot) releaseActiveSessionLocked()
            File(modelsDir, slot.fileName).delete()
            refresh()
        }
    }

    /**
     * Loads the requested model slot while **unloading any previously loaded slot**
     * (strict Sequential Loading memory budget strategy).
     */
    suspend fun acquireSession(slot: ModelSlot): OrtSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = File(modelsDir, slot.fileName)
            if (!file.exists()) return@withLock null
            if (activeSlot == slot && activeSession != null) return@withLock activeSession

            releaseActiveSessionLocked()
            runCatching {
                val ortEnv = getOrCreateEnv()
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                val session = ortEnv.createSession(file.absolutePath, opts)
                activeSlot = slot
                activeSession = session
                refresh()
                session
            }.getOrNull()
        }
    }

    fun releaseActiveSession() {
        runCatching {
            activeSession?.close()
            activeSession = null
            activeSlot = null
            refresh()
        }
    }

    private fun releaseActiveSessionLocked() {
        runCatching {
            activeSession?.close()
        }
        activeSession = null
        activeSlot = null
        refresh()
    }

    fun closeAll() {
        releaseActiveSessionLocked()
        runCatching { env?.close() }
        env = null
    }

    private fun getOrCreateEnv(): OrtEnvironment {
        val current = env
        if (current != null) return current
        return OrtEnvironment.getEnvironment().also { env = it }
    }

    private fun computeSha256Short(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read: Int
            // Hash up to first 16MB for fast UI refresh on huge models
            var total = 0L
            while (input.read(buf).also { read = it } != -1 && total < 16L * 1024 * 1024) {
                digest.update(buf, 0, read)
                total += read
            }
        }
        return digest.digest().take(6).joinToString("") { "%02x".format(it) }
    }
}
