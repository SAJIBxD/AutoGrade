package com.autograde.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.assessment.statusLabel
import com.autograde.ui.assessment.subtitleOf
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.Hairline
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface as SurfaceColor
import com.autograde.ui.theme.Track
import com.autograde.ui.theme.auroraBackground

/** Results tab: class reports from finished assessments. */
@Composable
fun ReportsScreen(listState: AssessmentListState, onOpenReport: (id: Int) -> Unit) {
    // A report needs at least one graded sheet.
    val reports = remember(listState) {
        listState.omrItems.orEmpty().filter { (it.counts?.processed ?: 0) > 0 }
    }
    val totalGraded = remember(reports) { reports.sumOf { it.counts?.processed ?: 0 } }
    val totalReview = remember(reports) { reports.sumOf { it.counts?.needsReview ?: 0 } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text(
                    "Results",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Ink,
                )
                Spacer(Modifier.height(2.dp))
                Text("Graded class reports", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
        if (reports.isNotEmpty()) {
            item {
                ReportsSummary(graded = totalGraded, review = totalReview)
            }
        }
        if (reports.isEmpty()) {
            item {
                ListPlaceholder(
                    listState,
                    emptyTitle = "No reports yet",
                    emptyBody = "Reports appear after sheets are graded.",
                )
            }
        }
        if (reports.isNotEmpty()) {
            item(key = "report-list") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CardShape,
                    color = SurfaceColor,
                    border = BorderStroke(1.dp, Line),
                ) {
                    Column {
                        reports.forEachIndexed { index, report ->
                            if (index > 0) {
                                Hairline(Modifier.padding(horizontal = 16.dp))
                            }
                            val c = report.counts
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenReport(report.id) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        report.title?.ifBlank { null } ?: "Untitled assessment",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusChip(report.statusLabel())
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    subtitleOf(report.className, report.examDate),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        "${c?.processed ?: 0} graded",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Ink,
                                    )
                                    val review = c?.needsReview ?: 0
                                    if (review > 0) {
                                        Text(
                                            "$review to review",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsSummary(graded: Int, review: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = SurfaceColor,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            SummaryColumn(
                value = graded.toString(),
                label = "Graded sheets",
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Track),
            )
            SummaryColumn(
                value = review.toString(),
                label = "Needs review",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            color = Accent,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
        )
    }
}
