package com.autograde.ui.dashboard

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.assessment.statusLabel
import com.autograde.ui.assessment.subtitleOf
import com.autograde.ui.components.ElCard
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Muted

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
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text("Results", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Text("Class reports from completed assessments.", fontSize = 14.sp, color = Muted)
            }
        }
        if (reports.isEmpty()) {
            item { ListPlaceholder(listState, empty = "Reports appear here once sheets are graded.") }
        }
        items(reports, key = { it.id }) { report ->
            val c = report.counts
            ElCard(Modifier.clickable { onOpenReport(report.id) }) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            report.title?.ifBlank { null } ?: "Untitled assessment",
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            fontSize = 15.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(subtitleOf(report.className, report.examDate), fontSize = 12.sp, color = Muted)
                    }
                    StatusChip(report.statusLabel())
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "${c?.processed ?: 0} graded" +
                        (c?.needsReview?.takeIf { it > 0 }?.let { " · $it need review" } ?: ""),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
            }
        }
    }
}
