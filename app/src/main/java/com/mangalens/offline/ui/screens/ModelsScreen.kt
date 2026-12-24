package com.mangalens.offline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.pipeline.ModelSlot
import com.mangalens.offline.pipeline.ModelSlotStatus
import com.mangalens.offline.ui.state.MainUiState
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun ModelsScreen(
    uiState: MainUiState,
    modelStatuses: List<ModelSlotStatus>,
    settings: AppSettings,
    onImportModel: (ModelSlot) -> Unit,
    onRemoveModel: (ModelSlot) -> Unit,
    onReleaseRam: () -> Unit,
    onClearPHashCache: () -> Unit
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
                text = if (isAr) "إدارة النماذج المحلية (ONNX) والذاكرة" else "Offline ONNX Models & Memory",
                style = MaterialTheme.typography.headlineSmall,
                color = MangaColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isAr) {
                    "التطبيق يعمل فوراً بالمحرك المحلي المدمج. يمكنك استيراد حزم ONNX المكمّمة (INT8/FP16) من ذاكرة هاتفك لتفعيل التحميل المتسلسل الآمن للذاكرة."
                } else {
                    "Works immediately offline with the built-in deterministic engine. Optionally import quantized INT8/FP16 ONNX models from device storage for sequential lazy loading."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MangaColors.TextSecondary
            )
        }

        // Memory + Cache status card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val mem = uiState.memorySnapshot
                    if (mem != null) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (isAr) "استهلاك Heap الحالي" else "Current Heap Usage", color = MangaColors.TextSecondary, fontSize = 12.sp)
                            Text("%.1f / %.0f MB".format(mem.usedHeapMb, mem.maxHeapMb), color = MangaColors.CyanPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        LinearProgressIndicator(
                            progress = { mem.usageRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp)),
                            color = if (mem.isLowMemory) MangaColors.AmberSfx else MangaColors.EmeraldReady,
                            trackColor = MangaColors.SurfaceElevated
                        )
                    }
                    Text(
                        text = if (isAr) {
                            "ذاكرة pHash: ${uiState.pHashCacheCount} صفحة | حجم التخزين: ${"%.2f".format(uiState.cacheSizeMb)} MB"
                        } else {
                            "pHash Cache: ${uiState.pHashCacheCount} pages | Storage: ${"%.2f".format(uiState.cacheSizeMb)} MB"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onReleaseRam, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "تفريغ RAM" else "Free RAM")
                        }
                        OutlinedButton(onClick = onClearPHashCache, modifier = Modifier.weight(1f)) {
                            Text(if (isAr) "مسح pHash" else "Clear pHash")
                        }
                    }
                }
            }
        }

        items(modelStatuses, key = { it.slot.name }) { status ->
            val slot = status.slot
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (status.installed) MangaColors.EmeraldReady.copy(alpha = 0.5f) else MangaColors.Border,
                        RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isAr) slot.titleAr else slot.titleEn, style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary)
                            Text("${slot.formatTag} • ${slot.estSizeMb} • ${slot.fileName}", fontSize = 11.sp, color = MangaColors.CyanPrimary)
                        }
                        if (status.installed) {
                            Icon(Icons.Rounded.Verified, contentDescription = null, tint = MangaColors.EmeraldReady)
                        }
                    }
                    Text(if (isAr) slot.descAr else slot.descEn, style = MaterialTheme.typography.bodySmall, color = MangaColors.TextSecondary)

                    if (status.installed) {
                        Text(
                            text = if (isAr) {
                                "مثبّت محلياً (${"%.1f".format(status.fileSizeMb)} MB) • SHA256: ${status.sha256Short ?: "-"}"
                            } else {
                                "Installed (${"%.1f".format(status.fileSizeMb)} MB) • SHA256: ${status.sha256Short ?: "-"}"
                            },
                            fontSize = 11.sp,
                            color = MangaColors.EmeraldReady
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { onImportModel(slot) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MangaColors.SurfaceElevated, contentColor = MangaColors.TextPrimary)
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (status.installed) {
                                    if (isAr) "تحديث ملف .onnx" else "Replace .onnx"
                                } else {
                                    if (isAr) "استيراد .onnx محلياً" else "Import Local .onnx"
                                }
                            )
                        }
                        if (status.installed) {
                            IconButton(onClick = { onRemoveModel(slot) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MangaColors.RoseError)
                            }
                        }
                    }
                }
            }
        }
    }
}
