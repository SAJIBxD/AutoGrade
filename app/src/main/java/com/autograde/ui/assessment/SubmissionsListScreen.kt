package com.autograde.ui.assessment

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.components.AppTopBar
import com.autograde.data.model.OmrSheet
import com.autograde.ui.assessment.counts
import com.autograde.ui.assessment.processing
import com.autograde.ui.assessment.sheets
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.auroraBackground
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Track

private enum class Filter(val label: String) { ALL("All"), GRADED("Graded"), REVIEW("Review") }

/**
 * Graded OMR sheets of one assessment, with a filter. Reached once evaluation
 * finishes (Back then returns to the dashboard) or from an assessment card.
 * Tapping a graded sheet opens its review.
 */
@Composable
fun SubmissionsListScreen(
    state: AssessmentDetailState,
    onBack: () -> Unit,
    onViewReport: () -> Unit,
    onOpenSheet: (sheetId: Int) -> Unit,
    onReprocess: () -> Unit,
    onMessageShown: () -> Unit,
    /** When non-null, tapping the button routes into the upload-to-existing workflow. */
    onUploadAnotherBatch: (() -> Unit)? = null,
    initialFilter: String = "All",
    modifier: Modifier = Modifier,
) {
    var filterIndex by rememberSaveable { mutableIntStateOf(Filter.entries.firstOrNull { it.label == initialFilter }?.ordinal ?: 0) }
    val filter = Filter.entries[filterIndex]
    val detail = state.detail
    val sheets = state.sheets

    // Needs attention: flagged answers, rejected photos, or still being read.
    val needsReview = remember(sheets) { sheets.filter { it.status != "processed" || it.needsReview } }
    val graded = remember(sheets) { sheets.filter { it.status == "processed" && !it.needsReview } }
    val visible = when (filter) {
        Filter.ALL -> sheets
        Filter.GRADED -> graded
        Filter.REVIEW -> needsReview
    }
    val counts = state.counts
    val rejected = counts?.rejected ?: 0

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppTopBar("Answer sheets", onBack)
            Column {
                Text(
                    detail?.title?.ifBlank { null } ?: if (detail == null) "Loading…" else "Untitled assessment",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        detail == null -> state.error ?: ""
                        state.processing -> "Grading ${counts?.processed ?: 0} of ${counts?.sheets ?: 0}"
                        else -> "${counts?.processed ?: 0} of ${counts?.sheets ?: 0} graded" +
                            if (rejected > 0) " · $rejected rejected" else ""
                    },
                    fontSize = 13.sp,
                    color = if (detail == null && state.error != null) RedText else Muted,
                )
            }
            FilterTabs(
                selected = filter,
                counts = mapOf(
                    Filter.ALL to sheets.size,
                    Filter.GRADED to graded.size,
                    Filter.REVIEW to needsReview.size,
                ),
                onSelect = { filterIndex = it.ordinal },
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (visible.isEmpty()) {
                item {
                    val emptyText = when {
                        detail == null -> ""
                        sheets.isEmpty() -> "No sheets yet"
                        filter == Filter.GRADED -> "No graded sheets"
                        filter == Filter.REVIEW -> "Nothing needs review"
                        else -> "No sheets"
                    }
                    if (emptyText.isNotBlank()) {
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(Color.White)
                                .border(1.dp, Line, shape)
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                emptyText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            items(visible, key = { it.id }) { sheet ->
                SubmissionRow(
                    sheet,
                    // Processed rows open the result view; flagged rows
                    // (needs_review) open the review flow where the teacher
                    // assigns/verifies and resolves the sheet.
                    onClick = if (sheet.status == "processed" || sheet.status == "needs_review") {
                        { onOpenSheet(sheet.id) }
                    } else {
                        null
                    },
                )
            }
        }

        HorizontalDivider(color = Line)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Upload another batch button: label depends on whether previous
            // submissions exist.
            onUploadAnotherBatch?.let {
                val hasPrevious = (counts?.processed ?: 0) > 0 || (counts?.sheets ?: 0) > 0
                OutlineButton(
                    if (hasPrevious) "Upload another batch" else "Upload sheets",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = it,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (rejected > 0 && !state.processing) {
                    OutlineButton("Retry rejected", Modifier.weight(1f), onClick = onReprocess)
                }
                PrimaryButton(
                    "View class report",
                    Modifier.weight(1f),
                    enabled = (counts?.processed ?: 0) > 0,
                    onClick = onViewReport,
                )
            }
        }
    }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 72.dp),
        )
    }
}

@Composable
private fun FilterTabs(
    selected: Filter,
    counts: Map<Filter, Int>,
    onSelect: (Filter) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, Line, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Filter.entries.forEach { f ->
            val isSelected = f == selected
            Text(
                "${f.label} ${counts[f] ?: 0}",
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isSelected) Color.White else Muted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) Accent else Color.Transparent)
                    .clickable { onSelect(f) }
                    .padding(vertical = 10.dp),
            )
        }
    }
}

/** The resolved label the mapper produced (roll, student name), else a fallback. */
private fun OmrSheet.displayName(): String =
    fileName?.takeIf { it.isNotBlank() } ?: "Sheet #$id"

@Composable
private fun SubmissionRow(sheet: OmrSheet, onClick: (() -> Unit)?) {
    val result = sheet.result
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (result != null) AccentSoft else Track),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                result?.grade ?: "–",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (result != null) Accent else Muted,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                sheet.displayName(),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when (sheet.status) {
                    "rejected" -> sheet.rejectReason?.ifBlank { null } ?: "Unreadable sheet"
                    "pending" -> "Queued"
                    else -> result?.let {
                        val marked = "${marks(it.total)} marks" +
                            if (it.needsReviewCount > 0) " · ${it.needsReviewCount} flagged" else ""
                        marked
                    } ?: ""
                },
                fontSize = 12.sp,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            sheet.status == "rejected" -> StatusChip("Rejected")
            sheet.status == "pending" -> StatusChip("Processing")
            sheet.needsReview -> StatusChip("Review")
            result != null -> Text(
                pct(result.percentage),
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = GreenText,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
@Composable
private fun SubmissionsListPreview() {
    AutoGradeTheme {
        SubmissionsListScreen(
            state = AssessmentDetailState(),
            onBack = {},
            onViewReport = {},
            onOpenSheet = {},
            onReprocess = {},
            onMessageShown = {},
        )
    }
}
