package com.autograde.ui.result

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.autograde.data.model.OmrAnalytics
import com.autograde.ui.assessment.AssessmentDetailState
import com.autograde.ui.assessment.analytics
import com.autograde.ui.assessment.detail
import com.autograde.ui.assessment.marks
import com.autograde.ui.assessment.pct
import com.autograde.ui.assessment.processing
import com.autograde.ui.assessment.subtitleOf
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberBg
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.auroraBackground
import com.autograde.ui.theme.BlueBg
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText
import java.io.File

private data class Summary(val value: String, val label: String, val tint: Color)

/** Grades in display order; anything else the server sends goes last. */
private val gradeOrder = listOf("A+", "A", "A-", "B", "C", "D", "F")

/**
 * Class report for an assessment: summary tiles, score distribution, grade
 * breakdown and per-question difficulty, all from the analytics endpoint.
 */
@Composable
fun ResultScreen(
    state: AssessmentDetailState,
    onBack: () -> Unit = {},
    onExport: () -> Unit = {},
    onExportShown: () -> Unit = {},
    onMessageShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val detail = state.detail
    val analytics = state.analytics
    val title = detail?.title?.ifBlank { null } ?: "Untitled assessment"

    LaunchedEffect(state.exportCsv) {
        val csv = state.exportCsv ?: return@LaunchedEffect
        onExportShown()
        shareCsv(context, title, csv)
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .auroraBackground()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppTopBar("Class report", onBack)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (detail == null) "Loading…" else title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        lineHeight = 22.sp,
                    )
                    Text(subtitleOf(detail?.className, detail?.examDate), fontSize = 13.sp, color = Muted)
                }
                if (detail != null) {
                    StatusChip(if (state.processing) "Processing" else "Completed")
                }
            }

            if (state.error != null && analytics == null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Couldn't load report", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RedText)
                    Text(state.error, fontSize = 12.sp, color = Muted)
                }
            }

            if (analytics != null) {
                Report(analytics)
                PrimaryButton(
                    if (state.exporting) "Preparing CSV…" else "Export CSV",
                    Modifier.fillMaxWidth(),
                    enabled = !state.exporting && analytics.graded > 0,
                    onClick = onExport,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun Report(a: OmrAnalytics) {
    val summaries = listOf(
        Summary(marks(a.average), "Average", AccentSoft),
        Summary(pct(a.passRate), "Pass rate", BlueBg),
        Summary("${a.graded}", "Graded", AccentSoft),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        summaries.forEach { s -> SummaryTile(s, Modifier.weight(1f)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryTile(Summary(marks(a.highest), "Highest", GreenBg), Modifier.weight(1f))
        SummaryTile(Summary(marks(a.lowest), "Lowest", AmberBg), Modifier.weight(1f))
        SummaryTile(
            Summary(
                a.topper?.let {
                    val gradeStr = it.grade?.let { g -> " · $g" } ?: ""
                    if (it.rollNo.isNullOrBlank()) gradeStr.removePrefix(" · ") ?: "–" else "Roll ${it.rollNo}$gradeStr"
                } ?: "–",
                "Topper",
                AccentSoft,
            ),
            Modifier.weight(1f),
        )
    }

    if (a.graded == 0) {
        CardShell("No results yet") {
            Text(
                "Grade sheets to see this report.",
                fontSize = 13.sp,
                color = Muted,
            )
        }
        return
    }

    CardShell("Score distribution") {
        BarChart(a.scoreHistogram.map { it.bucket to it.count })
    }

    if (a.gradeDistribution.isNotEmpty()) {
        CardShell("Grades") {
            val grades = remember(a.gradeDistribution) {
                a.gradeDistribution.entries
                    .sortedBy { gradeOrder.indexOf(it.key).let { i -> if (i < 0) gradeOrder.size else i } }
                    .map { it.key to it.value }
            }
            BarChart(grades)
        }
    }

    if (a.questionDifficulty.isNotEmpty()) {
        CardShell("Question performance") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                a.questionDifficulty.forEach { q ->
                    val attempted = q.correct + q.wrong + q.blank
                    val score = if (attempted > 0) q.correct.toFloat() / attempted else 0f
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Q${q.q}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            modifier = Modifier.width(36.dp),
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Line),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(score)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Accent),
                            )
                        }
                        Text(
                            "${(score * 100).toInt()}%",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier.width(40.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(s: Summary, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(s.tint)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            s.value,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text(s.label, fontSize = 11.sp, color = Muted)
    }
}

@Composable
private fun BarChart(bars: List<Pair<String, Int>>) {
    val maxCount = bars.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Row(
        Modifier
            .fillMaxWidth()
            .height(150.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { (label, count) ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text("$count", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        // A sliver even for zero, so empty buckets still read as bars.
                        .height((100f * count / maxCount).coerceAtLeast(2f).dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (count > 0) Accent else Line),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    label,
                    fontSize = 9.sp,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    letterSpacing = (-0.2).sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CardShell(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        content()
    }
}

/** Write the CSV to cache and open the share sheet (Drive, email, Sheets…). */
private fun shareCsv(context: Context, title: String, csv: String) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safe = title.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "report" }.take(60)
    val file = File(dir, "$safe.csv").apply { writeText(csv) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "$title — results")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Export results"))
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun ResultScreenPreview() {
    AutoGradeTheme {
        ResultScreen(state = AssessmentDetailState())
    }
}
