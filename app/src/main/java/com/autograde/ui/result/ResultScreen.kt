package com.autograde.ui.result

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.autograde.data.model.OmrAnalytics
import com.autograde.data.model.OmrTopper
import com.autograde.ui.assessment.AssessmentDetailState
import com.autograde.ui.assessment.analytics
import com.autograde.ui.assessment.detail
import com.autograde.ui.assessment.marks
import com.autograde.ui.assessment.pct
import com.autograde.ui.assessment.processing
import com.autograde.ui.assessment.subtitleOf
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.Track
import com.autograde.ui.theme.auroraBackground
import java.io.File

private data class SummaryMetric(val label: String, val value: String)

/** Grades in display order; anything else the server sends goes last. */
private val gradeOrder = listOf("A+", "A", "A-", "B", "C", "D", "F")

/**
 * Class report for an assessment: summary strip, score distribution, grade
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
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppTopBar("Class report", onBack)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (detail == null) "Loading…" else title,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Ink,
                        letterSpacing = (-0.4).sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitleOf(detail?.className, detail?.examDate),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Muted,
                    )
                }
                if (detail != null) {
                    StatusChip(
                        if (state.processing) "Processing" else "Completed",
                        Modifier.padding(top = 4.dp),
                    )
                }
            }

            when {
                state.error != null && analytics == null -> ErrorCard(state.error)
                analytics == null -> LoadingCard()
                else -> {
                    Report(analytics)
                    PrimaryButton(
                        if (state.exporting) "Preparing CSV…" else "Export CSV",
                        Modifier.fillMaxWidth(),
                        enabled = !state.exporting && analytics.graded > 0,
                        onClick = onExport,
                    )
                }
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
private fun LoadingCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Accent,
            )
            Text("Loading report…", fontSize = 13.sp, color = Muted)
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "Couldn't load report",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = RedText,
            )
            Text(message, fontSize = 13.sp, lineHeight = 18.sp, color = Muted)
        }
    }
}

@Composable
private fun Report(a: OmrAnalytics) {
    SummaryCard(a)

    if (a.graded == 0) {
        ReportCard("No results yet") {
            Text(
                "Grade sheets to see this report.",
                fontSize = 13.sp,
                color = Muted,
            )
        }
        return
    }

    ReportCard("Score distribution") {
        ScoreChart(a.scoreHistogram.map { it.bucket to it.count })
    }

    if (a.gradeDistribution.isNotEmpty()) {
        ReportCard("Grades") {
            val grades = remember(a.gradeDistribution) {
                a.gradeDistribution.entries
                    .sortedBy { entry ->
                        gradeOrder.indexOf(entry.key).let { i ->
                            if (i < 0) gradeOrder.size else i
                        }
                    }
                    .map { it.key to it.value }
            }
            GradeBars(grades)
        }
    }

    if (a.questionDifficulty.isNotEmpty()) {
        ReportCard("Question performance") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                a.questionDifficulty.forEach { q ->
                    val attempted = q.correct + q.wrong + q.blank
                    val score = if (attempted > 0) q.correct.toFloat() / attempted else 0f
                    QuestionRow(q.q, score)
                }
            }
        }
    }
}

/** Headline numbers on one hairline-bordered card: key stats, range, topper. */
@Composable
private fun SummaryCard(a: OmrAnalytics) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                MetricColumn(SummaryMetric("Average", marks(a.average)), Modifier.weight(1f))
                VerticalRule()
                MetricColumn(SummaryMetric("Pass rate", pct(a.passRate)), Modifier.weight(1f))
                VerticalRule()
                MetricColumn(SummaryMetric("Graded", a.graded.toString()), Modifier.weight(1f))
            }
            HorizontalDivider(color = Line, thickness = 1.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                MetricColumn(SummaryMetric("Highest", marks(a.highest)), Modifier.weight(1f))
                VerticalRule()
                MetricColumn(SummaryMetric("Lowest", marks(a.lowest)), Modifier.weight(1f))
            }
            HorizontalDivider(color = Line, thickness = 1.dp)
            TopperRow(a.topper)
        }
    }
}

@Composable
private fun VerticalRule() {
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Line),
    )
}

@Composable
private fun MetricColumn(metric: SummaryMetric, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            metric.value,
            fontSize = 24.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Accent,
            letterSpacing = (-0.3).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            metric.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun TopperRow(topper: OmrTopper?) {
    val value = topper?.let { t ->
        listOfNotNull(
            t.rollNo?.takeIf { r -> r.isNotBlank() }?.let { r -> "Roll $r" },
            t.percentage.takeIf { p -> p > 0.0 }?.let { p -> pct(p) },
            t.grade?.takeIf { g -> g.isNotBlank() },
        ).joinToString(" · ").ifBlank { null }
    } ?: "–"
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Topper",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Muted,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 1,
        )
    }
}

/** Compact column chart for the score histogram. */
@Composable
private fun ScoreChart(bars: List<Pair<String, Int>>) {
    val maxCount = bars.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(112.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEach { (_, count) ->
                val barHeight = (78f * count / maxCount)
                    .coerceAtLeast(if (count > 0) 4f else 2f)
                    .dp
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        if (count > 0) count.toString() else "",
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (count > 0) Accent else Track),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = Line, thickness = 1.dp)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            bars.forEach { (label, _) ->
                Text(
                    label,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    letterSpacing = (-0.2).sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Grade distribution as labelled horizontal bars. */
@Composable
private fun GradeBars(grades: List<Pair<String, Int>>) {
    val maxCount = grades.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        grades.forEach { (grade, count) ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    grade,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.width(30.dp),
                )
                ProgressTrack(
                    fraction = count.toFloat() / maxCount,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    count.toString(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Muted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(26.dp),
                )
            }
        }
    }
}

@Composable
private fun QuestionRow(question: Int, score: Float) {
    val color = when {
        score >= 0.75f -> Accent
        score >= 0.4f -> AmberText
        else -> RedText
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Q$question",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            modifier = Modifier.width(36.dp),
        )
        ProgressTrack(
            fraction = score,
            modifier = Modifier.weight(1f),
            color = color,
        )
        Text(
            "${(score * 100).toInt()}%",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp),
        )
    }
}

@Composable
private fun ProgressTrack(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = Accent,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .height(8.dp)
            .clip(shape)
            .background(Track),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(shape)
                .background(color),
        )
    }
}

@Composable
private fun ReportCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                letterSpacing = (-0.2).sp,
            )
            content()
        }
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

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
@Composable
private fun ResultScreenPreview() {
    AutoGradeTheme {
        ResultScreen(state = AssessmentDetailState())
    }
}
