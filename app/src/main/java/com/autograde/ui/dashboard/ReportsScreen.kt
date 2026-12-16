package com.autograde.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.assessment.statusLabel
import com.autograde.ui.assessment.subtitleOf
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface

/** Results tab: class reports from finished assessments. */
@Composable
fun ReportsScreen(listState: AssessmentListState, onOpenReport: (id: Int) -> Unit) {
    // A report needs at least one graded sheet.
    val reports = remember(listState) {
        listState.omrItems.orEmpty().filter { (it.counts?.processed ?: 0) > 0 }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text(
                    "Results",
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                    letterSpacing = (-0.4).sp,
                )
                Spacer(Modifier.height(2.dp))
                Text("Graded class reports", fontSize = 14.sp, color = Muted)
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
        items(reports, key = { it.id }) { report ->
            val c = report.counts
            Surface(
                modifier = Modifier.fillMaxWidth().clip(CardShape).clickable { onOpenReport(report.id) },
                shape = CardShape,
                color = Surface,
                border = BorderStroke(1.dp, Line),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                report.title?.ifBlank { null } ?: "Untitled assessment",
                                fontWeight = FontWeight.SemiBold,
                                color = Ink,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                subtitleOf(report.className, report.examDate),
                                fontSize = 12.sp,
                                color = Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusChip(report.statusLabel())
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${c?.processed ?: 0} graded",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        val review = c?.needsReview ?: 0
                        if (review > 0) {
                            Text("·", color = Muted)
                            Text(
                                "$review to review",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentSoft)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
