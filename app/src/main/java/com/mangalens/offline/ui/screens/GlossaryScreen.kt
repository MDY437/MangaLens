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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun GlossaryScreen(
    entries: List<GlossaryEntry>,
    settings: AppSettings,
    onAdd: (source: String, ar: String, en: String, category: String) -> Unit,
    onToggleLock: (String) -> Unit,
    onDelete: (String) -> Unit,
    onResetDefaults: () -> Unit
) {
    val isAr = settings.uiArabic
    var source by remember { mutableStateOf("") }
    var targetAr by remember { mutableStateOf("") }
    var targetEn by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "قاموس المصطلحات وقفل الشخصيات" else "Glossary & Character Lock",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MangaColors.TextPrimary
                    )
                    Text(
                        text = if (isAr) "تثبيت أسماء الشخصيات والألقاب والتقنيات قبل الترجمة وبعدها" else "Locks names, honorifics (Senpai, Guild), and skill terms pre/post translation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MangaColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = onResetDefaults) {
                    Icon(Icons.Rounded.Restore, contentDescription = null)
                }
            }
        }

        // Add new glossary card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = source,
                        onValueChange = { source = it },
                        label = { Text(if (isAr) "المصطلح الأصلي (مثال: 先輩 / Guild)" else "Source term (e.g. 先輩 / Guild)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = targetAr,
                            onValueChange = { targetAr = it },
                            label = { Text(if (isAr) "العربية" else "Arabic") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = targetEn,
                            onValueChange = { targetEn = it },
                            label = { Text(if (isAr) "الإنجليزية" else "English") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            if (source.isNotBlank()) {
                                onAdd(source, targetAr, targetEn, "character")
                                source = ""; targetAr = ""; targetEn = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إضافة وقفل المصطلح" else "Add & Lock Term", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(entries, key = { it.id }) { entry ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.sourceTerm, style = MaterialTheme.typography.titleMedium, color = MangaColors.TextPrimary)
                        Text(
                            text = "AR: ${entry.targetArabic}  •  EN: ${entry.targetEnglish}",
                            fontSize = 12.sp,
                            color = MangaColors.CyanPrimary
                        )
                        Text(entry.category.uppercase(), fontSize = 10.sp, color = MangaColors.TextSecondary)
                    }
                    IconButton(onClick = { onToggleLock(entry.id) }) {
                        Icon(
                            imageVector = if (entry.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = if (entry.locked) MangaColors.EmeraldReady else MangaColors.TextSecondary
                        )
                    }
                    IconButton(onClick = { onDelete(entry.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MangaColors.TextSecondary)
                    }
                }
            }
        }
    }
}
