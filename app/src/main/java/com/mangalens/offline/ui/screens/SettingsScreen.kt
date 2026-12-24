package com.mangalens.offline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.data.ExportFormat
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit
) {
    val isAr = settings.uiArabic

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isAr) "إعدادات خط الأنابيب والتطبيق" else "Pipeline & App Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = MangaColors.TextPrimary
            )
        }

        // UI & Target Language Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (isAr) "لغة الترجمة الافتراضية" else "Default Translation Target", style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TargetLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.targetLanguage == lang,
                                onClick = { onUpdate { it.copy(targetLanguage = lang) } },
                                label = { Text(if (isAr) lang.displayAr else lang.displayEn) }
                            )
                        }
                    }

                    Text(if (isAr) "لغة واجهة التطبيق" else "App UI Language", style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.uiArabic,
                            onClick = { onUpdate { it.copy(uiArabic = true) } },
                            label = { Text("العربية (RTL)") }
                        )
                        FilterChip(
                            selected = !settings.uiArabic,
                            onClick = { onUpdate { it.copy(uiArabic = false) } },
                            label = { Text("English (LTR)") }
                        )
                    }

                    Text(if (isAr) "صيغة تصدير الصورة" else "Image Export Format", style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = settings.exportFormat == fmt,
                                onClick = { onUpdate { it.copy(exportFormat = fmt) } },
                                label = { Text(fmt.name) }
                            )
                        }
                    }
                }
            }
        }

        // Pipeline Toggles
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleRow(
                        title = if (isAr) "تشكيل عربي خفيف عند الحاجة" else "Optional Light Arabic Diacritics",
                        checked = settings.enableArabicDiacritics,
                        onCheckedChange = { v -> onUpdate { it.copy(enableArabicDiacritics = v) } }
                    )
                    ToggleRow(
                        title = if (isAr) "توسيع ذكي داخل الفقاعة البيضاء فقط (Smart Bubble Expand)" else "Smart Bubble Expand (Inside Solid Bubbles Only)",
                        checked = settings.enableSmartBubbleExpand,
                        onCheckedChange = { v -> onUpdate { it.copy(enableSmartBubbleExpand = v) } }
                    )
                    ToggleRow(
                        title = if (isAr) "إطار خارجي تلقائي لضمان التباين (Auto Stroke)" else "Auto Stroke Outline for Contrast",
                        checked = settings.enableAutoStrokeContrast,
                        onCheckedChange = { v -> onUpdate { it.copy(enableAutoStrokeContrast = v) } }
                    )
                    ToggleRow(
                        title = if (isAr) "إزالة الضوضاء مع حفظ حدة الكانجي والهانغول" else "Edge-Preserving Bilateral Denoise",
                        checked = settings.enableDenoise,
                        onCheckedChange = { v -> onUpdate { it.copy(enableDenoise = v) } }
                    )
                    ToggleRow(
                        title = if (isAr) "ذاكرة تخزين مؤقت pHash للوحات المتكررة" else "Local pHash Panel Cache",
                        checked = settings.enablePHashCache,
                        onCheckedChange = { v -> onUpdate { it.copy(enablePHashCache = v) } }
                    )
                }
            }
        }

        // Offline privacy pledge
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.EmeraldReady.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isAr) "ضمان الخصوصية 100% محلي" else "100% Offline Privacy Guarantee",
                        style = MaterialTheme.typography.titleMedium,
                        color = MangaColors.EmeraldReady
                    )
                    Text(
                        text = if (isAr) {
                            "هذا التطبيق لا يحتوي على إذن الإنترنت (INTERNET Permission) في AndroidManifest.xml. جميع الصور والترجمات والنماذج تبقى على جهازك فقط بلا حدود أو اشتراكات."
                        } else {
                            "This APK deliberately omits android.permission.INTERNET in AndroidManifest.xml. All images, translations, and models stay 100% on-device with zero limits or subscriptions."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = MangaColors.TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
