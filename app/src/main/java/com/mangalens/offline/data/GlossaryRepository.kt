package com.mangalens.offline.data

import android.content.Context
import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.text.GlossaryEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Persists fixed glossary & character lock entries locally in app storage (JSON).
 */
class GlossaryRepository(context: Context) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "glossary.json")

    private val _entries = MutableStateFlow(loadSync())
    val entries: StateFlow<List<GlossaryEntry>> = _entries.asStateFlow()

    private fun loadSync(): List<GlossaryEntry> {
        return runCatching {
            if (file.exists()) {
                json.decodeFromString<List<GlossaryEntry>>(file.readText())
            } else {
                GlossaryEngine.defaultEntries.also { saveSync(it) }
            }
        }.getOrElse { GlossaryEngine.defaultEntries }
    }

    private fun saveSync(list: List<GlossaryEntry>) {
        runCatching {
            file.writeText(json.encodeToString(list))
        }
    }

    suspend fun addEntry(
        sourceTerm: String,
        targetArabic: String,
        targetEnglish: String,
        category: String = "character",
        locked: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val trimmed = sourceTerm.trim()
        if (trimmed.isEmpty()) return@withContext
        val updated = _entries.value.toMutableList().apply {
            add(
                0,
                GlossaryEntry(
                    id = UUID.randomUUID().toString(),
                    sourceTerm = trimmed,
                    targetArabic = targetArabic.trim().ifEmpty { trimmed },
                    targetEnglish = targetEnglish.trim().ifEmpty { trimmed },
                    category = category,
                    locked = locked
                )
            )
        }
        _entries.value = updated
        saveSync(updated)
    }

    suspend fun toggleLock(id: String) = withContext(Dispatchers.IO) {
        val updated = _entries.value.map {
            if (it.id == id) it.copy(locked = !it.locked) else it
        }
        _entries.value = updated
        saveSync(updated)
    }

    suspend fun deleteEntry(id: String) = withContext(Dispatchers.IO) {
        val updated = _entries.value.filterNot { it.id == id }
        _entries.value = updated
        saveSync(updated)
    }

    suspend fun resetDefaults() = withContext(Dispatchers.IO) {
        _entries.value = GlossaryEngine.defaultEntries
        saveSync(GlossaryEngine.defaultEntries)
    }

    fun exportJson(): String = json.encodeToString(_entries.value)
}
