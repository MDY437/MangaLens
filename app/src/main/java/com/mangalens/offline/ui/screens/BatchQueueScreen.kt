package com.mangalens.offline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import com.mangalens.offline.ui.state.BatchItemStatus
import com.mangalens.offline.ui.state.BatchQueueItem
import com.mangalens.offline.ui.state.MainUiState
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun BatchQueueScreen(
    uiState: MainUiState,
    settings: AppSettings,
    onPickBatchImages: () -> Unit,
    onEnqueueDemoBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onClearFinished: () -> Unit,
    onOpenProject: (String) -> Unit
) {
    val isAr = settings.uiArabic
    val queue = uiState.batchQueue
    val hasActive = queue.any { it.status == BatchItemStatus.PROCESSING || it.status == BatchItemStatus.QUEUED }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isAr) "معالجة دفعات صفحات المانجا" else "Manga Batch Processing Queue",
                style = MaterialTheme.typography.headlineSmall,
                color = MangaColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isAr) {
                    "معالجة تسلسلية آمنة للذاكرة مع شريط تقدم وإمكانية الإلغاء الفوري وحفظ .mangalens.json لكل صفحة."
                } else {
                    "Memory-safe sequential processing with live progress, instant cancel, and per-page .mangalens.json export."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MangaColors.TextSecondary
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPickBatchImages,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "إضافة صور" else "Add Pages", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onEnqueueDemoBatch,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "دفعة تجريبية (3)" else "Demo Batch (3)")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (hasActive) {
                    OutlinedButton(onClick = onCancelBatch, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, tint = MangaColors.RoseError)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إلغاء الدفعة" else "Cancel", color = MangaColors.RoseError)
                    }
                }
                if (queue.any { it.status == BatchItemStatus.DONE || it.status == BatchItemStatus.CANCELLED || it.status == BatchItemStatus.ERROR }) {
                    OutlinedButton(onClick = onClearFinished, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "تنظيف المكتمل" else "Clear Done")
                    }
                }
            }
        }

        // Live Memory Meter
        uiState.memorySnapshot?.let { mem ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (isAr) "مراقب الذاكرة الحي" else "Live RAM Budget", fontSize = 12.sp, color = MangaColors.TextSecondary)
                            Text("%.1f / %.0f MB".format(mem.usedHeapMb, mem.maxHeapMb), fontSize = 12.sp, color = MangaColors.CyanPrimary, fontWeight = FontWeight.Bold)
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
                }
            }
        }

        if (queue.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = if (isAr) "قائمة الانتظار فارغة. اختر صوراً أو اضغط «دفعة تجريبية (3)»." else "Queue is empty. Select pages or tap 'Demo Batch (3)'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(queue, key = { it.id }) { item ->
                BatchItemCard(item = item, isAr = isAr, onOpen = {
                    item.projectId?.let(onOpenProject)
                })
            }
        }
    }
}

@Composable
private fun BatchItemCard(item: BatchQueueItem, isAr: Boolean, onOpen: () -> Unit) {
    val accent = when (item.status) {
        BatchItemStatus.DONE -> MangaColors.EmeraldReady
        BatchItemStatus.PROCESSING -> MangaColors.CyanPrimary
        BatchItemStatus.ERROR -> MangaColors.RoseError
        BatchItemStatus.CANCELLED -> MangaColors.AmberSfx
        BatchItemStatus.QUEUED -> MangaColors.TextSecondary
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
            .clickable(enabled = item.projectId != null) { onOpen() }
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary, modifier = Modifier.weight(1f))
                if (item.status == BatchItemStatus.DONE) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent)
                } else {
                    Text(item.status.name, fontSize = 11.sp, color = accent, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                text = if (isAr) item.stage.labelAr else item.stage.labelEn,
                style = MaterialTheme.typography.bodySmall,
                color = accent
            )
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = accent,
                trackColor = MangaColors.SurfaceElevated
            )
            item.errorMessage?.let {
                Text(it, fontSize = 11.sp, color = MangaColors.RoseError)
            }
        }
    }
}
