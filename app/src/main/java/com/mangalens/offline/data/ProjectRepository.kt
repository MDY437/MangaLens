package com.mangalens.offline.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.mangalens.offline.core.cache.PHashEngine
import com.mangalens.offline.core.model.ProjectLayerJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
data class PHashCacheEntry(
    val pHashHex: String,
    val projectId: String,
    val title: String,
    val savedAtMs: Long = System.currentTimeMillis()
)

enum class ExportFormat(val ext: String, val label: String) {
    PNG("png", "PNG (Lossless)"),
    WEBP("webp", "WEBP (Compact)"),
    JPEG("jpg", "JPEG (Fast)")
}

/**
 * Persists:
 * 1. Sidecar `.mangalens.json` project layer files (enables editing text/font/color without re-translating)
 * 2. Exported rendered images (PNG / WEBP / JPEG) + original copies for Split Slider inspection
 * 3. Persistent 64-bit pHash local cache for instant panel/bubble hits
 */
class ProjectRepository(context: Context) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    val projectsDir: File = File(context.filesDir, "projects").apply { mkdirs() }
    val exportsDir: File = File(context.filesDir, "exports").apply { mkdirs() }
    private val cacheFile: File = File(context.filesDir, "phash_cache.json")

    private var cacheEntries: MutableList<PHashCacheEntry> = loadCacheSync()

    private fun loadCacheSync(): MutableList<PHashCacheEntry> = runCatching {
        if (cacheFile.exists()) {
            json.decodeFromString<List<PHashCacheEntry>>(cacheFile.readText()).toMutableList()
        } else mutableListOf()
    }.getOrElse { mutableListOf() }

    private fun saveCacheSync() {
        runCatching {
            cacheFile.writeText(json.encodeToString(cacheEntries))
        }
    }

    suspend fun findCachedByPHash(pHashHex: String, maxHamming: Int = 4): ProjectLayerJson? =
        withContext(Dispatchers.IO) {
            val targetHash = PHashEngine.fromHex(pHashHex) ?: return@withContext null
            val match = cacheEntries.firstOrNull { entry ->
                val h = PHashEngine.fromHex(entry.pHashHex) ?: return@firstOrNull false
                PHashEngine.isMatch(targetHash, h, maxHamming)
            } ?: return@withContext null
            loadProject(match.projectId)
        }

    suspend fun saveProject(
        project: ProjectLayerJson,
        originalBitmap: Bitmap? = null,
        renderedBitmap: Bitmap? = null,
        exportFormat: ExportFormat = ExportFormat.PNG
    ): ProjectLayerJson = withContext(Dispatchers.IO) {
        val originalFile = File(projectsDir, "${project.projectId}_orig.png")
        val exportedFile = File(exportsDir, "${project.projectId}.${exportFormat.ext}")
        val jsonFile = File(projectsDir, "${project.projectId}.mangalens.json")

        if (originalBitmap != null && !originalBitmap.isRecycled) {
            FileOutputStream(originalFile).use { out ->
                originalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }

        val updatedProject = if (renderedBitmap != null && !renderedBitmap.isRecycled) {
            val compressFormat = when (exportFormat) {
                ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
                ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
            val quality = if (exportFormat == ExportFormat.PNG) 100 else 92
            FileOutputStream(exportedFile).use { out ->
                renderedBitmap.compress(compressFormat, quality, out)
            }
            project.copy(
                exportedImagePath = exportedFile.absolutePath,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        } else {
            project.copy(updatedAtEpochMs = System.currentTimeMillis())
        }

        jsonFile.writeText(json.encodeToString(updatedProject))

        // Update pHash cache index
        cacheEntries.removeAll { it.projectId == updatedProject.projectId }
        cacheEntries.add(
            0,
            PHashCacheEntry(
                pHashHex = updatedProject.pHashHex,
                projectId = updatedProject.projectId,
                title = updatedProject.title
            )
        )
        if (cacheEntries.size > 200) {
            cacheEntries = cacheEntries.take(200).toMutableList()
        }
        saveCacheSync()

        updatedProject
    }

    suspend fun loadProject(projectId: String): ProjectLayerJson? = withContext(Dispatchers.IO) {
        val file = File(projectsDir, "$projectId.mangalens.json")
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<ProjectLayerJson>(file.readText()) }.getOrNull()
    }

    fun getOriginalImageFile(projectId: String): File =
        File(projectsDir, "${projectId}_orig.png")

    fun getProjectJsonFile(projectId: String): File =
        File(projectsDir, "$projectId.mangalens.json")

    suspend fun listProjects(): List<ProjectLayerJson> = withContext(Dispatchers.IO) {
        val files = projectsDir.listFiles { _, name -> name.endsWith(".mangalens.json") }
            ?: return@withContext emptyList()
        files.mapNotNull { file ->
            runCatching { json.decodeFromString<ProjectLayerJson>(file.readText()) }.getOrNull()
        }.sortedByDescending { it.updatedAtEpochMs }
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        File(projectsDir, "$projectId.mangalens.json").delete()
        File(projectsDir, "${projectId}_orig.png").delete()
        ExportFormat.entries.forEach { fmt ->
            File(exportsDir, "$projectId.${fmt.ext}").delete()
        }
        cacheEntries.removeAll { it.projectId == projectId }
        saveCacheSync()
    }

    fun getCacheCount(): Int = cacheEntries.size

    fun getCacheSizeBytes(): Long {
        val projectBytes = projectsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val exportBytes = exportsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return projectBytes + exportBytes
    }

    suspend fun clearPHashCache() = withContext(Dispatchers.IO) {
        cacheEntries.clear()
        saveCacheSync()
    }
}
