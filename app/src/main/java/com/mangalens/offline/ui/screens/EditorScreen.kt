package com.mangalens.offline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.EmotionTone
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.style.ColorMath
import com.mangalens.offline.core.style.EmotionStyleAnalyzer
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.ui.components.SplitCompareSlider
import com.mangalens.offline.ui.state.EditorState
import com.mangalens.offline.ui.theme.MangaColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    editor: EditorState,
    settings: AppSettings,
    onSplitChange: (Float) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onToggleOverlays: () -> Unit,
    onUpdateLayer: (String, (BubbleLayer) -> BubbleLayer) -> Unit,
    onRetryLayer: (String) -> Unit,
    onShareImage: () -> Unit,
    onShareJson: () -> Unit,
    onRunDemoPage: () -> Unit
) {
    val isAr = settings.uiArabic
    val project = editor.project
    val orig = editor.originalBitmap
    val rend = editor.renderedBitmap

    if (project == null || orig == null || rend == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MangaColors.InkBg)
                .padding(24.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (isAr) "افتح صفحة مانجا أو شغّل الصفحة التجريبية" else "Open a manga page or launch the built-in demo",
                    style = MaterialTheme.typography.titleMedium,
                    color = MangaColors.TextPrimary
                )
                Button(
                    onClick = onRunDemoPage,
                    colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isAr) "تشغيل الصفحة التجريبية" else "Launch Demo Page")
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MangaColors.SurfaceCard)
                .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MangaColors.TextPrimary,
                    maxLines = 1
                )
                val activeLayers = project.layers.filter {
                    !it.isFailed && !it.hidden &&
                        it.displayText.isNotBlank() &&
                        !BubbleFilterAndMerger.isLegacyPlaceholder(it.displayText)
                }
                val failedLayers = project.layers.filter { it.isFailed }
                val countLabel = if (isAr) {
                    val failPart = if (failedLayers.isNotEmpty()) " • ${failedLayers.size} فشلت" else ""
                    "${activeLayers.size} طبقات$failPart • ${project.processingTimeMs}ms • اسحب المقارنة أو اضغط فقاعة للتعديل"
                } else {
                    val failPart = if (failedLayers.isNotEmpty()) " • ${failedLayers.size} failed" else ""
                    "${activeLayers.size} layers$failPart • ${project.processingTimeMs}ms • Drag slider or tap a bubble"
                }
                Text(
                    text = countLabel,
                    fontSize = 11.sp,
                    color = MangaColors.TextSecondary
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleOverlays) {
                    Icon(
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = null,
                        tint = if (editor.showOverlays) MangaColors.CyanPrimary else MangaColors.TextSecondary
                    )
                }
                IconButton(onClick = onShareJson) {
                    Icon(Icons.Rounded.DataObject, contentDescription = null, tint = MangaColors.IndigoAccent)
                }
                IconButton(onClick = onShareImage) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = MangaColors.EmeraldReady)
                }
            }
        }

        // Interactive Before/After Split Slider
        SplitCompareSlider(
            originalBitmap = orig,
            renderedBitmap = rend,
            layers = project.layers,
            selectedLayerId = editor.selectedLayerId,
            labelBefore = if (isAr) "الأصلي" else "Before",
            labelAfter = if (isAr) "المترجم" else "After",
            splitFraction = editor.splitFraction,
            onSplitChange = onSplitChange,
            onLayerTapped = { onSelectLayer(it.id) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        // Horizontal quick-select Layer chips (active translations + compact retry chips for failed boxes)
        val activeChips = project.layers.filter {
            !it.isFailed && it.displayText.isNotBlank() &&
                !BubbleFilterAndMerger.isLegacyPlaceholder(it.displayText)
        }
        val failedChips = project.layers.filter { it.isFailed }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            activeChips.forEachIndexed { idx, layer ->
                FilterChip(
                    selected = editor.selectedLayerId == layer.id,
                    onClick = { onSelectLayer(layer.id) },
                    label = {
                        val badge = when {
                            layer.isSfx -> "SFX"
                            layer.isFreeText -> "FREE"
                            else -> "#${idx + 1}"
                        }
                        Text(
                            text = "$badge • ${layer.displayText.take(14)}",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                )
            }
            failedChips.forEachIndexed { idx, layer ->
                FilterChip(
                    selected = editor.selectedLayerId == layer.id,
                    onClick = { onSelectLayer(layer.id) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MangaColors.RoseError
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = MangaColors.RoseError,
                        selectedContainerColor = MangaColors.RoseError.copy(alpha = 0.2f),
                        selectedLabelColor = MangaColors.RoseError
                    ),
                    label = {
                        Text(
                            text = if (isAr) "فشل #${idx + 1} • إعادة" else "Failed #${idx + 1} • Retry",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                )
            }
            if (activeChips.isEmpty() && failedChips.isEmpty()) {
                Text(
                    text = if (isAr) {
                        "لم يُكتشف نص قابل للعرض في هذه الصفحة (تم إخفاء الصناديق الفارغة أو غير النصية)."
                    } else {
                        "No displayable text regions found (empty/non-text boxes were filtered out)."
                    },
                    fontSize = 11.sp,
                    color = MangaColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }

    // Layer Inspector Bottom Sheet (instant edit without re-translating!)
    val selectedLayer = project.layers.firstOrNull { it.id == editor.selectedLayerId }
    if (selectedLayer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var textDraft by remember(selectedLayer.id) { mutableStateOf(selectedLayer.finalText) }
        var fontDraft by remember(selectedLayer.id) { mutableStateOf(selectedLayer.fontSizeSp) }

        ModalBottomSheet(
            onDismissRequest = { onSelectLayer(null) },
            sheetState = sheetState,
            containerColor = MangaColors.SurfaceCard
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "تعديل الطبقة دون إعادة الترجمة" else "Edit Layer (No Re-Translation)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MangaColors.TextPrimary
                        )
                        val toneLabel = if (isAr) selectedLayer.style.emotionTone.displayAr else selectedLayer.style.emotionTone.displayEn
                        Text(
                            text = "${selectedLayer.detectedSourceLang.code.uppercase()} • ${selectedLayer.style.backgroundType.name} • $toneLabel • ${"%.1f".format(selectedLayer.style.contrastRatio)}:1",
                            fontSize = 11.sp,
                            color = MangaColors.CyanPrimary
                        )
                    }
                    IconButton(onClick = {
                        onUpdateLayer(selectedLayer.id) { it.copy(hidden = !it.hidden) }
                    }) {
                        Icon(
                            imageVector = if (selectedLayer.hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = if (selectedLayer.hidden) MangaColors.AmberSfx else MangaColors.EmeraldReady
                        )
                    }
                }

                if (selectedLayer.isFailed) {
                    Surface(
                        color = MangaColors.RoseError.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MangaColors.RoseError.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MangaColors.RoseError,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = selectedLayer.errorReason
                                        ?: if (isAr) "فشل استخراج أو ترجمة النص (مخفي تلقائياً)" else "OCR/translation failed (auto-hidden)",
                                    fontSize = 12.sp,
                                    color = MangaColors.RoseError
                                )
                            }
                            OutlinedButton(
                                onClick = { onRetryLayer(selectedLayer.id) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MangaColors.CyanPrimary)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isAr) "إعادة المحاولة" else "Retry OCR & Translation")
                            }
                        }
                    }
                }

                Text(
                    text = (if (isAr) "النص الأصلي: " else "Original: ") + selectedLayer.originalText.ifBlank { if (isAr) "(فارغ)" else "(empty)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MangaColors.TextSecondary
                )

                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    label = { Text(if (isAr) "النص المترجم" else "Translated Text") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )

                // Font size slider
                Column {
                    Text(
                        text = (if (isAr) "حجم الخط: " else "Font Size: ") + "${fontDraft.toInt()} sp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MangaColors.TextPrimary
                    )
                    Slider(
                        value = fontDraft,
                        onValueChange = { fontDraft = it },
                        valueRange = 10f..68f
                    )
                }

                // Target direction toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isAr) "الاتجاه:" else "Direction:", color = MangaColors.TextSecondary, fontSize = 13.sp)
                    FilterChip(
                        selected = selectedLayer.targetLanguage == TargetLanguage.ARABIC,
                        onClick = { onUpdateLayer(selectedLayer.id) { it.copy(targetLanguage = TargetLanguage.ARABIC) } },
                        label = { Text("RTL العربية") }
                    )
                    FilterChip(
                        selected = selectedLayer.targetLanguage == TargetLanguage.ENGLISH,
                        onClick = { onUpdateLayer(selectedLayer.id) { it.copy(targetLanguage = TargetLanguage.ENGLISH) } },
                        label = { Text("LTR English") }
                    )
                }

                // Quick ink color swatches
                val inkSwatches = listOf(
                    0xFF0F172A.toInt(),
                    0xFFFFFFFF.toInt(),
                    0xFFE11D48.toInt(),
                    0xFFFACC15.toInt(),
                    0xFF0284C7.toInt()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isAr) "اللون:" else "Color:", color = MangaColors.TextSecondary, fontSize = 13.sp)
                    inkSwatches.forEach { colorInt ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(colorInt))
                                .border(
                                    width = if (selectedLayer.style.textColorArgb == colorInt) 2.5.dp else 1.dp,
                                    color = if (selectedLayer.style.textColorArgb == colorInt) MangaColors.CyanPrimary else MangaColors.Border,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onUpdateLayer(selectedLayer.id) {
                                        it.copy(style = it.style.copy(textColorArgb = colorInt))
                                    }
                                }
                        )
                    }
                }

                // Emotion tone selector (updates typeface, scale, stroke, and bubble border instantly)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isAr) "طابع المشاعر وتنسيق الخط:" else "Emotion Tone & Font Style:",
                        color = MangaColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EmotionTone.entries.forEach { tone ->
                            FilterChip(
                                selected = selectedLayer.style.emotionTone == tone,
                                onClick = {
                                    onUpdateLayer(selectedLayer.id) { layer ->
                                        val profile = EmotionStyleAnalyzer.profileFor(tone, layer.isFreeText)
                                        val updatedPalette = if (layer.style.isSyntheticBubble) {
                                            EmotionStyleAnalyzer.sampleAdaptiveBubbleColors(
                                                ringColors = listOf(layer.style.backgroundColorArgb),
                                                preferredInkColorArgb = layer.style.textColorArgb,
                                                tone = tone
                                            )
                                        } else null
                                        layer.copy(
                                            emotionTone = tone,
                                            style = layer.style.copy(
                                                emotionTone = tone,
                                                fontStylePreset = profile.preset,
                                                fontScaleMultiplier = profile.fontScaleMultiplier,
                                                letterSpacingEm = profile.letterSpacingEm,
                                                hasShadow = profile.preferDropShadow || layer.style.backgroundType == BackgroundType.RAW_ART_SFX,
                                                bubbleFillColorArgb = updatedPalette?.fillArgb ?: layer.style.bubbleFillColorArgb,
                                                bubbleBorderColorArgb = updatedPalette?.borderArgb ?: layer.style.bubbleBorderColorArgb,
                                                contrastRatio = updatedPalette?.contrastRatio ?: layer.style.contrastRatio
                                            )
                                        )
                                    }
                                },
                                label = { Text(if (isAr) tone.displayAr else tone.displayEn, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                // Adaptive semi-transparent bubble switch (especially for free vertical text)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isAr) "فقاعة تكيفية شبه شفافة (Color Sample)" else "Adaptive Translucent Bubble",
                        color = MangaColors.TextPrimary,
                        fontSize = 13.sp
                    )
                    Switch(
                        checked = selectedLayer.style.isSyntheticBubble,
                        onCheckedChange = { enabled ->
                            onUpdateLayer(selectedLayer.id) { layer ->
                                if (enabled) {
                                    val palette = EmotionStyleAnalyzer.sampleAdaptiveBubbleColors(
                                        ringColors = listOf(layer.style.backgroundColorArgb),
                                        preferredInkColorArgb = layer.style.textColorArgb,
                                        tone = layer.style.emotionTone
                                    )
                                    layer.copy(
                                        style = layer.style.copy(
                                            isSyntheticBubble = true,
                                            bubbleFillColorArgb = palette.fillArgb,
                                            bubbleBorderColorArgb = palette.borderArgb,
                                            textColorArgb = palette.recommendedTextColorArgb,
                                            strokeColorArgb = palette.recommendedStrokeColorArgb,
                                            contrastRatio = palette.contrastRatio
                                        )
                                    )
                                } else {
                                    val contrast = ColorMath.contrastRatio(layer.style.textColorArgb, layer.style.backgroundColorArgb)
                                    layer.copy(
                                        style = layer.style.copy(
                                            isSyntheticBubble = false,
                                            bubbleFillColorArgb = null,
                                            bubbleBorderColorArgb = null,
                                            contrastRatio = contrast
                                        )
                                    )
                                }
                            }
                        }
                    )
                }

                // Outline/Stroke switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isAr) "تفعيل الإطار الخارجي (Stroke)" else "Enable Stroke / Outline", color = MangaColors.TextPrimary)
                    Switch(
                        checked = selectedLayer.style.strokeColorArgb != null,
                        onCheckedChange = { enabled ->
                            onUpdateLayer(selectedLayer.id) {
                                it.copy(
                                    style = it.style.copy(
                                        strokeColorArgb = if (enabled) {
                                            if (it.style.textColorArgb == 0xFFFFFFFF.toInt()) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
                                        } else null,
                                        strokeWidthPx = if (enabled) 3.2f else 0f
                                    )
                                )
                            }
                        }
                    )
                }

                Button(
                    onClick = {
                        onUpdateLayer(selectedLayer.id) {
                            it.copy(finalText = textDraft, fontSizeSp = fontDraft)
                        }
                        onSelectLayer(null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
                ) {
                    Text(if (isAr) "تطبيق وحفظ طبقة JSON فوراً" else "Apply & Save JSON Layer", fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
