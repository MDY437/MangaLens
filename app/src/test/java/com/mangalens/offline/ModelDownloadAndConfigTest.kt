package com.mangalens.offline

import com.mangalens.offline.core.model.DownloadPhase
import com.mangalens.offline.core.model.ModelDownloadValidator
import com.mangalens.offline.pipeline.ModelSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModelDownloadAndConfigTest {

    @Test
    fun allModelSlotsHaveValidDirectHttpsUrlsAndSha256() {
        assertEquals(4, ModelSlot.entries.size)
        ModelSlot.entries.forEach { slot ->
            assertTrue("${slot.name} should have at least one artifact", slot.artifacts.isNotEmpty())
            assertTrue("${slot.name} should have a primary ONNX artifact", slot.artifacts.any { it.isPrimaryOnnx })
            assertTrue("${slot.name} source URL should be HTTPS", ModelDownloadValidator.isAllowedDownloadUrl(slot.sourcePageUrl))

            slot.artifacts.forEach { art ->
                assertTrue("${art.fileName} URL must be HTTPS", ModelDownloadValidator.isAllowedDownloadUrl(art.downloadUrl))
                assertTrue("${art.fileName} expected size must be > 0", art.expectedSizeBytes > 0L)
                assertTrue(
                    "${art.fileName} expected SHA-256 must be valid 64-hex",
                    ModelDownloadValidator.isValidSha256Hex(art.expectedSha256)
                )
            }

            // Verify tuned optimization settings are within sane mobile bounds
            val opt = slot.optimization
            assertTrue("${slot.name} intraOpThreads in 1..8", opt.intraOpThreads in 1..8)
            assertTrue("${slot.name} interOpThreads in 1..2", opt.interOpThreads in 1..2)
            assertTrue("${slot.name} Arabic optimization note non-empty", opt.notesAr.isNotBlank())
            assertTrue("${slot.name} English optimization note non-empty", opt.notesEn.isNotBlank())
        }
    }

    @Test
    fun mangaOcrSlotUsesAndroidCompatibleInt8AndBasicOpt() {
        val ocr = ModelSlot.OCR
        assertEquals("INT8", ocr.optimization.precision)
        assertEquals("BASIC_OPT", ocr.optimization.optLevel)
        assertFalse("Arena must stay OFF for decoder loop RAM", ocr.optimization.cpuArenaAllocator)
        assertTrue(ocr.artifacts.any { it.fileName == "encoder_model.onnx" && it.isPrimaryOnnx })
        assertTrue(ocr.artifacts.any { it.fileName == "decoder_model.onnx" && it.isPrimaryOnnx })
        assertTrue(ocr.artifacts.any { it.fileName == "vocab.txt" && !it.isPrimaryOnnx })
        assertFalse(
            "Broken fp16 decoder must not be used",
            ocr.artifacts.any { it.fileName.contains("fp16", ignoreCase = true) || it.downloadUrl.contains("fp16", ignoreCase = true) }
        )
    }

    @Test
    fun verifyArtifactFileAcceptsMatchingFileAndRejectsCorruptionOrWrongSize() {
        val tmp = File.createTempFile("mangalens_test_model", ".onnx")
        try {
            val payload = "onnx-integrity-test-payload-1234567890".toByteArray(Charsets.UTF_8)
            tmp.writeBytes(payload)
            val realSha = ModelDownloadValidator.computeFileSha256(tmp)

            val ok = ModelDownloadValidator.verifyArtifactFile(tmp, payload.size.toLong(), realSha)
            assertTrue("Expected valid verification: $ok", ok.valid)
            assertEquals(realSha, ok.actualSha256)

            val badSize = ModelDownloadValidator.verifyArtifactFile(tmp, payload.size.toLong() + 10L, realSha)
            assertFalse("Wrong size must fail", badSize.valid)

            val wrongSha = "0".repeat(64)
            val badSha = ModelDownloadValidator.verifyArtifactFile(tmp, payload.size.toLong(), wrongSha)
            assertFalse("Wrong SHA-256 must fail", badSha.valid)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun combinedMultiFileProgressCalculatesAccurateFractionAndPercent() {
        val progress = ModelDownloadValidator.computeCombinedProgress(
            completedFilesBytes = 50L,
            currentFileDownloaded = 25L,
            totalExpectedBytes = 100L,
            currentFileIndex = 2,
            totalFiles = 3,
            currentFileName = "decoder.onnx",
            phase = DownloadPhase.DOWNLOADING
        )
        assertEquals(0.75f, progress.fraction, 0.001f)
        assertEquals(75, progress.percent)
        assertTrue(progress.isActive)
        assertEquals(2, progress.currentFileIndex)
        assertEquals(3, progress.totalFiles)
    }

    @Test
    fun urlValidatorRejectsInsecureOrMalformedUrls() {
        assertFalse(ModelDownloadValidator.isAllowedDownloadUrl("http://example.com/model.onnx"))
        assertFalse(ModelDownloadValidator.isAllowedDownloadUrl("https://example.com/bad model.onnx"))
        assertTrue(ModelDownloadValidator.isAllowedDownloadUrl("https://huggingface.co/org/repo/resolve/main/model.onnx"))
    }
}
