package com.mangalens.offline.core.model

import java.io.File
import java.security.MessageDigest

/**
 * Represents a single downloadable artifact belonging to an ONNX model slot.
 * Some models (such as MangaOCR FP16 and NLLB-200 Mobile) consist of multiple files
 * (encoder, decoder, external weights, tokenizer) downloaded together as one tap.
 */
data class ModelArtifact(
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String,
    val isPrimaryOnnx: Boolean = false
)

/**
 * Per-model ONNX Runtime tuning parameters balanced for mobile accuracy, speed, and RAM.
 */
data class ModelOptimizationConfig(
    val precision: String,
    val intraOpThreads: Int,
    val interOpThreads: Int = 1,
    val optLevel: String = "ALL_OPT",
    val executionMode: String = "SEQUENTIAL",
    val memoryPatternOptimization: Boolean = true,
    val cpuArenaAllocator: Boolean = true,
    val setDenormalAsZero: Boolean = true,
    val inputResolutionPx: Int? = null,
    val notesAr: String,
    val notesEn: String
)

enum class DownloadPhase {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    INSTALLING,
    COMPLETED,
    CANCELLED,
    ERROR
}

data class DownloadProgress(
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 1,
    val currentFileName: String = "",
    val errorMessage: String? = null
) {
    val isActive: Boolean
        get() = phase == DownloadPhase.DOWNLOADING ||
            phase == DownloadPhase.VERIFYING ||
            phase == DownloadPhase.INSTALLING

    val fraction: Float
        get() = if (totalBytes > 0L) {
            (bytesDownloaded.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else 0f

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class ArtifactVerificationResult(
    val valid: Boolean,
    val actualSizeBytes: Long,
    val actualSha256: String?,
    val reason: String? = null
)

/**
 * Pure-Kotlin helpers for validating direct model URLs, computing full SHA-256 checksums,
 * verifying file integrity, and calculating multi-file download progress.
 */
object ModelDownloadValidator {

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isValidSha256Hex(hash: String): Boolean = SHA256_REGEX.matches(hash.trim())

    fun isAllowedDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && !trimmed.contains(" ")
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyArtifactFile(
        file: File,
        expectedSizeBytes: Long,
        expectedSha256: String
    ): ArtifactVerificationResult {
        if (!file.exists() || !file.isFile) {
            return ArtifactVerificationResult(false, 0L, null, "File missing: ${file.name}")
        }
        val actualSize = file.length()
        if (actualSize <= 0L) {
            return ArtifactVerificationResult(false, actualSize, null, "File is empty: ${file.name}")
        }
        if (expectedSizeBytes > 0L && actualSize != expectedSizeBytes) {
            return ArtifactVerificationResult(
                valid = false,
                actualSizeBytes = actualSize,
                actualSha256 = null,
                reason = "Size mismatch for ${file.name}: expected $expectedSizeBytes bytes, got $actualSize"
            )
        }
        val actualSha = computeFileSha256(file)
        if (expectedSha256.isNotBlank() && isValidSha256Hex(expectedSha256)) {
            if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                return ArtifactVerificationResult(
                    valid = false,
                    actualSizeBytes = actualSize,
                    actualSha256 = actualSha,
                    reason = "SHA-256 checksum mismatch for ${file.name}"
                )
            }
        }
        return ArtifactVerificationResult(
            valid = true,
            actualSizeBytes = actualSize,
            actualSha256 = actualSha
        )
    }

    fun computeCombinedProgress(
        completedFilesBytes: Long,
        currentFileDownloaded: Long,
        totalExpectedBytes: Long,
        currentFileIndex: Int,
        totalFiles: Int,
        currentFileName: String,
        phase: DownloadPhase
    ): DownloadProgress {
        val totalDone = (completedFilesBytes + currentFileDownloaded).coerceAtLeast(0L)
        val clampedDone = if (totalExpectedBytes > 0L) totalDone.coerceAtMost(totalExpectedBytes) else totalDone
        return DownloadProgress(
            phase = phase,
            bytesDownloaded = clampedDone,
            totalBytes = totalExpectedBytes,
            currentFileIndex = currentFileIndex,
            totalFiles = totalFiles,
            currentFileName = currentFileName
        )
    }

    fun formatBytesMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 100.0) "%.0f MB".format(mb) else "%.1f MB".format(mb)
    }
}
