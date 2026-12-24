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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.ui.state.MainUiState
import com.mangalens.offline.ui.theme.MangaColors

@Composable
fun QaDiagnosticsScreen(
    uiState: MainUiState,
    settings: AppSettings,
    onRunQa: () -> Unit
) {
    val isAr = settings.uiArabic
    val report = uiState.qaReport

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaColors.InkBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isAr) "خطة التحقق والجودة الآلية (QA)" else "Automated QA Verification Suite",
                style = MaterialTheme.typography.headlineSmall,
                color = MangaColors.TextPrimary
            )
            Text(
                text = if (isAr) {
                    "تختبر نسبة التجاوز خارج الفقاعات (0%)، تباين الألوان على 100 عينة، واستقرار الذاكرة على 50 صفحة متتالية."
                } else {
                    "Verifies 0% overflow outside closed bubbles, WCAG contrast on 100 samples, and memory stability across 50 consecutive pages."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MangaColors.TextSecondary
            )
        }

        item {
            Button(
                onClick = onRunQa,
                enabled = !uiState.isRunningQa,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MangaColors.CyanPrimary)
            ) {
                if (uiState.isRunningQa) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MangaColors.InkBg)
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.isRunningQa) {
                        if (isAr) "جارٍ فحص 50 صفحة و100 عينة..." else "Running 50-page & 100-sample QA..."
                    } else {
                        if (isAr) "تشغيل فحص الجودة الشامل الآن" else "Run Full QA Checklist Now"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (report != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.5.dp,
                            if (report.passedAll) MangaColors.EmeraldReady else MangaColors.AmberSfx,
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (report.passedAll) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (report.passedAll) MangaColors.EmeraldReady else MangaColors.AmberSfx,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = if (report.passedAll) {
                                    if (isAr) "اجتاز جميع اختبارات الجودة بنجاح" else "All QA Checks Passed"
                                } else {
                                    if (isAr) "تحتاج بعض المعايير إلى مراجعة" else "Review Needed"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MangaColors.TextPrimary
                            )
                            Text(
                                text = "${report.samplesChecked} contrast samples • ${report.pagesStressTested} stress pages",
                                fontSize = 12.sp,
                                color = MangaColors.TextSecondary
                            )
                        }
                    }
                }
            }

            items(report.items, key = { it.id }) { check ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MangaColors.SurfaceCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MangaColors.Border, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isAr) check.titleAr else check.titleEn,
                                style = MaterialTheme.typography.titleMedium,
                                color = MangaColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = check.metricValue,
                                fontWeight = FontWeight.Bold,
                                color = if (check.passed) MangaColors.EmeraldReady else MangaColors.RoseError
                            )
                        }
                        Text(
                            text = if (isAr) check.detailAr else check.detailEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MangaColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
