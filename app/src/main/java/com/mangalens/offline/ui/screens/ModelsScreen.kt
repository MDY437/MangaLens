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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.core.model.DownloadPhase
import com.mangalens.offline.core.model.DownloadProgress
import com.mangalens.offline.core.model.ModelDownloadValidator
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.pipeline.ModelSlot
import com.mangalens.offline.pipeline.ModelSlotStatus
import com.mangalens.offline.ui.state.MainUiState
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun ModelsScreen(
    uiState: MainUiState,
    modelStatuses: List<ModelSlotStatus>,
    downloadStates: Map<ModelSlot, DownloadProgress>,
    settings: AppSettings,
    onDownloadModel: (ModelSlot) -> Unit,
    onCancelDownload: (ModelSlot) -> Unit,
    onImportModel: (ModelSlot) -> Unit,
    onRemoveModel: (ModelSlot) -> Unit,
    onReleaseRam: () -> Unit,
    onClearPHashCache: () -> Unit
) {
    val isAr = settings.uiArabic
    val uriHandler = LocalUriHandler.current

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
                    "اضغط «تحميل» مرة واحدة لتنزيل أي نموذج وتثبيته تلقائياً مع التحقق الكامل من SHA-256، وإعدادات محسّنة لأفضل توازن بين الدقة والسرعة على هاتفك. كما يتوفر الاستيراد اليدوي كخيار إضافي."
                } else {
                    "Tap Download once to fetch, verify (SHA-256 + size + ORT smoke check), and install any ONNX model pack with balanced mobile settings. Local SAF import remains available as a fallback."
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
            val dl = downloadStates[slot] ?: DownloadProgress()
            val isDownloading = dl.isActive
            val opt = slot.optimization
            val totalFiles = slot.artifacts.size

            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        when {
                            isDownloading -> MangaColors.CyanPrimary.copy(alpha = 0.7f)
                            dl.phase == DownloadPhase.ERROR -> MangaColors.RoseError.copy(alpha = 0.6f)
                            status.installed -> MangaColors.EmeraldReady.copy(alpha = 0.55f)
                            else -> MangaColors.Border
                        },
                        RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) slot.titleAr else slot.titleEn,
                                style = MaterialTheme.typography.titleMedium,
                                color = MangaColors.TextPrimary
                            )
                            Text(
                                text = "${slot.formatTag} • ${slot.estSizeMb}" +
                                    if (totalFiles > 1) {
                                        if (isAr) " • $totalFiles ملفات" else " • $totalFiles files"
                                    } else " • ${slot.fileName}",
                                fontSize = 11.sp,
                                color = MangaColors.CyanPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isAr) {
                                    "رابط تحميل مباشر HTTPS • تحقق تلقائي SHA-256"
                                } else {
                                    "Direct HTTPS link • Auto SHA-256 & ORT verify"
                                },
                                fontSize = 10.sp,
                                color = MangaColors.TextSecondary.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { runCatching { uriHandler.openUri(slot.sourcePageUrl) } },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.OpenInNew,
                                    contentDescription = if (isAr) "فتح رابط النموذج" else "Open model link",
                                    tint = MangaColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (status.installed) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = MangaColors.EmeraldReady,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isAr) slot.descAr else slot.descEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary
                    )

                    // Optimization profile badge
                    Surface(
                        color = MangaColors.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MangaColors.IndigoAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isAr) opt.notesAr else opt.notesEn,
                                fontSize = 11.sp,
                                color = MangaColors.TextPrimary.copy(alpha = 0.88f),
                                lineHeight = 15.sp
                            )
                        }
                    }

                    // Installed + Verified status line
                    if (status.installed) {
                        Text(
                            text = if (isAr) {
                                val badge = if (status.integrityVerified) "مُتحقّق SHA-256 ✓" else "مثبّت يدوياً"
                                "$badge • ${"%.1f".format(status.fileSizeMb)} MB • ${status.sha256Short ?: "-"}"
                            } else {
                                val badge = if (status.integrityVerified) "Verified SHA-256 ✓" else "Installed"
                                "$badge • ${"%.1f".format(status.fileSizeMb)} MB • ${status.sha256Short ?: "-"}"
                            },
                            fontSize = 11.sp,
                            color = MangaColors.EmeraldReady,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Direct Download Progress UI
                    if (isDownloading) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val phaseLabel = when (dl.phase) {
                                DownloadPhase.DOWNLOADING -> if (isAr) {
                                    val fileTag = if (dl.totalFiles > 1) " (${dl.currentFileIndex}/${dl.totalFiles})" else ""
                                    "جاري التحميل$fileTag... ${dl.percent}%"
                                } else {
                                    val fileTag = if (dl.totalFiles > 1) " (${dl.currentFileIndex}/${dl.totalFiles})" else ""
                                    "Downloading$fileTag... ${dl.percent}%"
                                }
                                DownloadPhase.VERIFYING -> if (isAr) "جاري التحقق من سلامة SHA-256..." else "Verifying SHA-256 integrity..."
                                DownloadPhase.INSTALLING -> if (isAr) "جاري التثبيت وفحص ONNX Runtime..." else "Installing & running ORT smoke check..."
                                else -> ""
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = phaseLabel,
                                    fontSize = 12.sp,
                                    color = MangaColors.CyanPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${ModelDownloadValidator.formatBytesMb(dl.bytesDownloaded)} / ${ModelDownloadValidator.formatBytesMb(dl.totalBytes)}",
                                    fontSize = 11.sp,
                                    color = MangaColors.TextSecondary
                                )
                            }

                            if (dl.phase == DownloadPhase.DOWNLOADING) {
                                LinearProgressIndicator(
                                    progress = { dl.fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(99.dp)),
                                    color = MangaColors.CyanPrimary,
                                    trackColor = MangaColors.SurfaceElevated
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(99.dp)),
                                    color = MangaColors.EmeraldReady,
                                    trackColor = MangaColors.SurfaceElevated
                                )
                            }

                            if (dl.currentFileName.isNotBlank()) {
                                Text(
                                    text = dl.currentFileName,
                                    fontSize = 10.sp,
                                    color = MangaColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { onCancelDownload(slot) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MangaColors.RoseError)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isAr) "إلغاء التحميل" else "Cancel Download")
                            }
                        }
                    } else {
                        // Error or Cancelled notice
                        if (dl.phase == DownloadPhase.ERROR && !dl.errorMessage.isNullOrBlank()) {
                            Text(
                                text = (if (isAr) "خطأ: " else "Error: ") + dl.errorMessage,
                                fontSize = 11.sp,
                                color = MangaColors.RoseError
                            )
                        } else if (dl.phase == DownloadPhase.CANCELLED) {
                            Text(
                                text = if (isAr) "تم إلغاء التحميل وحذف الملفات المؤقتة." else "Download cancelled and temp files cleaned.",
                                fontSize = 11.sp,
                                color = MangaColors.AmberSfx
                            )
                        }

                        // Action buttons: Primary One-Tap Download + Secondary Manual Import + Delete
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onDownloadModel(slot) },
                                modifier = Modifier.weight(1.25f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (status.installed) MangaColors.IndigoAccent else MangaColors.CyanPrimary,
                                    contentColor = MangaColors.InkBg
                                )
                            ) {
                                Icon(
                                    imageVector = when {
                                        dl.phase == DownloadPhase.ERROR || dl.phase == DownloadPhase.CANCELLED -> Icons.Rounded.Refresh
                                        else -> Icons.Rounded.Download
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        dl.phase == DownloadPhase.ERROR || dl.phase == DownloadPhase.CANCELLED ->
                                            if (isAr) "إعادة التحميل" else "Retry"
                                        status.installed ->
                                            if (isAr) "إعادة تثبيت" else "Re-download"
                                        else ->
                                            if (isAr) "تحميل" else "Download"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            OutlinedButton(
                                onClick = { onImportModel(slot) },
                                modifier = Modifier.weight(0.95f)
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "استيراد" else "Import",
                                    fontSize = 12.sp,
                                    maxLines = 1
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
}
