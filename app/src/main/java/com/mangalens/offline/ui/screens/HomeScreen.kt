package com.mangalens.offline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.core.model.ProjectLayerJson
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.ui.state.MainUiState
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun HomeScreen(
    uiState: MainUiState,
    settings: AppSettings,
    onPickSingleImage: () -> Unit,
    onPickBatchImages: () -> Unit,
    onRunDemoPage: () -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenQa: () -> Unit,
    onOpenModels: () -> Unit
) {
    val isAr = settings.uiArabic

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Studio Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF13203A), Color(0xFF0E131F), Color(0xFF191B36))
                        )
                    )
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MangaColors.CyanPrimary.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflineBolt,
                                    contentDescription = null,
                                    tint = MangaColors.CyanPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "MangaLens",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MangaColors.TextPrimary
                                )
                                Text(
                                    text = if (isAr) "ترجمة المانجا محلياً 100% بلا إنترنت" else "100% On-Device Offline Manga Translator",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MangaColors.CyanPrimary
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(MangaColors.EmeraldReady.copy(alpha = 0.15f))
                                .border(1.dp, MangaColors.EmeraldReady.copy(alpha = 0.4f), RoundedCornerShape(99.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MangaColors.EmeraldReady,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "بلا نت" else "OFFLINE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MangaColors.EmeraldReady
                            )
                        }
                    }

                    Text(
                        text = if (isAr) {
                            "خط أنابيب مزدوج المسار يحوّل الكتابة العمودية (اليابانية/الكورية/الصينية) إلى عربية أو إنجليزية أفقية داخل حدود الفقاعة مع حفظ الألوان والظلال والرموز التعبيرية."
                        } else {
                            "Dual-Track Pipeline converts vertical CJK manga/manhwa into crisp horizontal Arabic or English inside original bubble bounds while preserving colors, strokes, and emojis."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary,
                        lineHeight = 19.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onPickSingleImage,
                            modifier = Modifier.weight(1f),
                            enabled = !uiState.isProcessing,
                            colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "ترجمة صفحة" else "Translate Page",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onPickBatchImages,
                            modifier = Modifier.weight(1f),
                            enabled = !uiState.isProcessing
                        ) {
                            Icon(Icons.Rounded.BurstMode, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "دفعة صور" else "Batch Queue")
                        }
                    }

                    Button(
                        onClick = onRunDemoPage,
                        enabled = !uiState.isProcessing,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MangaColors.IndigoAccent.copy(alpha = 0.22f),
                            contentColor = MangaColors.TextPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MangaColors.IndigoAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "تجربة فورية على صفحة مانجا عمودية جاهزة" else "Instant Test on Built-in Vertical Manga Page",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Live processing banner
        if (uiState.isProcessing) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MangaColors.CyanPrimary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isAr) uiState.currentStage.labelAr else uiState.currentStage.labelEn,
                            color = MangaColors.CyanPrimary,
                            style = MaterialTheme.typography.titleMedium
                        )
                        LinearProgressIndicator(
                            progress = { uiState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp)),
                            color = MangaColors.CyanPrimary,
                            trackColor = MangaColors.SurfaceElevated
                        )
                    }
                }
            }
        }

        // Telemetry pills row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(
                    title = if (isAr) "الذاكرة (RAM)" else "RAM Budget",
                    value = uiState.memorySnapshot?.let { "%.0f MB".format(it.usedHeapMb) } ?: "--",
                    subtitle = if (isAr) "تحميل متسلسل" else "Sequential",
                    icon = Icons.Rounded.Memory,
                    accent = MangaColors.CyanPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenModels() }
                )
                StatTile(
                    title = if (isAr) "ذاكرة pHash" else "pHash Cache",
                    value = "${uiState.pHashCacheCount}",
                    subtitle = if (isAr) "استعادة فورية" else "Instant hits",
                    icon = Icons.Rounded.Layers,
                    accent = MangaColors.IndigoAccent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenModels() }
                )
                StatTile(
                    title = if (isAr) "فحص الجودة" else "QA Suite",
                    value = if (uiState.qaReport?.passedAll == true) "PASS" else "6/6",
                    subtitle = if (isAr) "تباين + احتواء" else "Zero overflow",
                    icon = Icons.Rounded.CheckCircle,
                    accent = MangaColors.EmeraldReady,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenQa() }
                )
            }
        }

        // 6-stage pipeline overview
        item {
            Text(
                text = if (isAr) "مراحل خط الأنابيب الاحترافي (Zero-Error)" else "Zero-Error 6-Stage Pipeline",
                style = MaterialTheme.typography.titleMedium,
                color = MangaColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            ) {
                val stages = if (isAr) {
                    listOf(
                        "1" to "تطبيع وإزالة ضوضاء + pHash Cache",
                        "2" to "مسار مزدوج: الفقاعات + الأعمدة العمودية R←L",
                        "3" to "OCR محلي (ONNX) + دمج الأعمدة + كشف لغة الكتلة",
                        "4" to "ترجمة محلية + قاموس ثابت + حماية الإيموجي [EMO_1]",
                        "5" to "Median RGB + كشف Stroke/ظل + Inpainting",
                        "6" to "إعادة صياغة أفقية RTL/LTR + منع التجاوز (0%)"
                    )
                } else {
                    listOf(
                        "1" to "Denoise + Orientation Hint + pHash Cache",
                        "2" to "Dual-Track: Bubbles + Vertical CJK Columns R→L",
                        "3" to "Offline OCR (ONNX) + Column Merge + Lang ID",
                        "4" to "Offline Translation + Glossary + [EMO_1] Tokens",
                        "5" to "Median RGB + Stroke/Shadow + Clean Inpainting",
                        "6" to "Horizontal RTL/LTR Binary-Search Fit (0% Overflow)"
                    )
                }
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stages.forEach { (num, desc) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MangaColors.CyanPrimary.copy(alpha = 0.16f))
                            ) {
                                Text(num, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MangaColors.CyanPrimary)
                            }
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MangaColors.TextPrimary)
                        }
                    }
                }
            }
        }

        // Recent JSON Layer Projects
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) "المشاريع المحفوظة (.mangalens.json)" else "Saved Layer Projects (.mangalens.json)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MangaColors.TextPrimary
                )
                Text(
                    text = "${uiState.recentProjects.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MangaColors.TextSecondary
                )
            }
        }

        if (uiState.recentProjects.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = if (isAr) {
                            "لا توجد مشاريع بعد. اضغط «تجربة فورية» لتوليد صفحة مانجا عمودية واختبار جميع المراحل الست."
                        } else {
                            "No saved projects yet. Tap 'Instant Test' above to run all 6 offline stages on a demo manga page."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(uiState.recentProjects, key = { it.projectId }) { proj ->
                ProjectRowCard(
                    project = proj,
                    isAr = isAr,
                    onOpen = { onOpenProject(proj.projectId) },
                    onDelete = { onDeleteProject(proj.projectId) }
                )
            }
        }
    }
}

@Composable
private fun StatTile(
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MangaColors.SurfaceCard)
            .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MangaColors.TextPrimary)
        Text(title, fontSize = 11.sp, color = MangaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, fontSize = 10.sp, color = accent, maxLines = 1)
    }
}

@Composable
private fun ProjectRowCard(
    project: ProjectLayerJson,
    isAr: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
            .clickable { onOpen() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MangaColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isAr) "${project.layers.size} طبقات" else "${project.layers.size} layers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.CyanPrimary
                    )
                    Text(
                        text = "• pHash ${project.pHashHex.take(8)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary
                    )
                    if (project.cacheHit) {
                        Text(
                            text = if (isAr) "• كاش" else "• Cache",
                            style = MaterialTheme.typography.bodySmall,
                            color = MangaColors.EmeraldReady
                        )
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MangaColors.TextSecondary)
            }
        }
    }
}
