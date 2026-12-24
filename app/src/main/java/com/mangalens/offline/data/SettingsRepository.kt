package com.mangalens.offline.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mangalens.offline.core.model.TargetLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "mangalens_settings")

data class AppSettings(
    val targetLanguage: TargetLanguage = TargetLanguage.ARABIC,
    val uiArabic: Boolean = true,
    val enableArabicDiacritics: Boolean = false,
    val enableSmartBubbleExpand: Boolean = true,
    val enableAutoStrokeContrast: Boolean = true,
    val enablePHashCache: Boolean = true,
    val enableDenoise: Boolean = true,
    val exportFormat: ExportFormat = ExportFormat.PNG
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val UI_ARABIC = booleanPreferencesKey("ui_arabic")
        val DIACRITICS = booleanPreferencesKey("enable_diacritics")
        val SMART_EXPAND = booleanPreferencesKey("smart_bubble_expand")
        val AUTO_STROKE = booleanPreferencesKey("auto_stroke_contrast")
        val PHASH_CACHE = booleanPreferencesKey("enable_phash_cache")
        val DENOISE = booleanPreferencesKey("enable_denoise")
        val EXPORT_FMT = stringPreferencesKey("export_format")
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        AppSettings(
            targetLanguage = prefs[Keys.TARGET_LANG]?.let { code ->
                TargetLanguage.entries.firstOrNull { it.code == code }
            } ?: TargetLanguage.ARABIC,
            uiArabic = prefs[Keys.UI_ARABIC] ?: true,
            enableArabicDiacritics = prefs[Keys.DIACRITICS] ?: false,
            enableSmartBubbleExpand = prefs[Keys.SMART_EXPAND] ?: true,
            enableAutoStrokeContrast = prefs[Keys.AUTO_STROKE] ?: true,
            enablePHashCache = prefs[Keys.PHASH_CACHE] ?: true,
            enableDenoise = prefs[Keys.DENOISE] ?: true,
            exportFormat = prefs[Keys.EXPORT_FMT]?.let { name ->
                ExportFormat.entries.firstOrNull { it.name == name }
            } ?: ExportFormat.PNG
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { prefs ->
            val current = AppSettings(
                targetLanguage = prefs[Keys.TARGET_LANG]?.let { code ->
                    TargetLanguage.entries.firstOrNull { it.code == code }
                } ?: TargetLanguage.ARABIC,
                uiArabic = prefs[Keys.UI_ARABIC] ?: true,
                enableArabicDiacritics = prefs[Keys.DIACRITICS] ?: false,
                enableSmartBubbleExpand = prefs[Keys.SMART_EXPAND] ?: true,
                enableAutoStrokeContrast = prefs[Keys.AUTO_STROKE] ?: true,
                enablePHashCache = prefs[Keys.PHASH_CACHE] ?: true,
                enableDenoise = prefs[Keys.DENOISE] ?: true,
                exportFormat = prefs[Keys.EXPORT_FMT]?.let { name ->
                    ExportFormat.entries.firstOrNull { it.name == name }
                } ?: ExportFormat.PNG
            )
            val next = transform(current)
            prefs[Keys.TARGET_LANG] = next.targetLanguage.code
            prefs[Keys.UI_ARABIC] = next.uiArabic
            prefs[Keys.DIACRITICS] = next.enableArabicDiacritics
            prefs[Keys.SMART_EXPAND] = next.enableSmartBubbleExpand
            prefs[Keys.AUTO_STROKE] = next.enableAutoStrokeContrast
            prefs[Keys.PHASH_CACHE] = next.enablePHashCache
            prefs[Keys.DENOISE] = next.enableDenoise
            prefs[Keys.EXPORT_FMT] = next.exportFormat.name
        }
    }
}
