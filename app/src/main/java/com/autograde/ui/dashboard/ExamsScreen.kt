package com.autograde.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.autograde.data.model.OmrAssessment
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.ConfirmDialog
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.Hairline
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OverflowItem
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface as SurfaceColor
import com.autograde.ui.theme.auroraBackground
import kotlinx.coroutines.delay

/** Assessments tab: every assessment, newest first, plus a shortcut to create one. */
@Composable
fun ExamsScreen(
    listState: AssessmentListState,
    onOpenAssessment: (id: Int) -> Unit,
    onCreate: () -> Unit,
    onEditAssessment: (id: Int) -> Unit = {},
    onDeleteAssessment: (id: Int) -> Unit = {},
    onDeleteErrorShown: () -> Unit = {},
) {
    val all = remember(listState) { listState.omrItems.orEmpty() }
    // Held here, not per card, so the dialog outlives the row it names — the row
    // disappears the moment the delete succeeds.
    var pendingDelete by remember { mutableStateOf<OmrAssessment?>(null) }

    // A failed delete leaves its row in place, so the reason has to be visible;
    // it retires itself rather than needing a dismiss tap.
    LaunchedEffect(listState.deleteError) {
        if (listState.deleteError != null) {
            delay(3000)
            onDeleteErrorShown()
        }
    }

    // `ConfirmDialog` fires onDismiss before onConfirm, so the target is captured
    // here rather than read back out of the nullable state inside onConfirm.
    pendingDelete?.let { target ->
        ConfirmDialog(
            title = "Delete assessment?",
            body = "All scans and results for this assessment will be deleted. This can't be undone.",
            confirmLabel = "Delete",
            onConfirm = { onDeleteAssessment(target.id) },
            onDismiss = { pendingDelete = null },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            // Bottom padding keeps the last card clear of the FAB.
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(bottom = 6.dp)) {
                    Text(
                        "Assessments",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Ink,
                    )
                    Text(
                        when {
                            listState.items == null -> "Loading your assessments…"
                            all.isEmpty() -> "Create your first OMR assessment"
                            all.size == 1 -> "1 assessment"
                            else -> "${all.size} assessments"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                }
            }
            if (listState.deleteError != null) {
                item {
                    MessageBanner(message = listState.deleteError, isError = true)
                }
            }
            if (all.isEmpty()) {
                item {
                    ListPlaceholder(
                        listState,
                        emptyTitle = "No assessments yet",
                        emptyBody = "Tap New assessment to create one.",
                    )
                }
            }
            if (all.isNotEmpty()) {
                item(key = "assessment-list") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = CardShape,
                        color = SurfaceColor,
                        border = BorderStroke(1.dp, Line),
                    ) {
                        Column {
                            all.forEachIndexed { index, assessment ->
                                if (index > 0) {
                                    Hairline(Modifier.padding(horizontal = 16.dp))
                                }
                                AssessmentRow(
                                    assessment = assessment,
                                    onClick = { onOpenAssessment(assessment.id) },
                                    // The ViewModel drops a second delete while one is in flight; dimming
                                    // the menu here makes that visible instead of a dead tap.
                                    actionsEnabled = listState.deletingId == null,
                                    menuItems = listOf(
                                        OverflowItem("Edit", onClick = { onEditAssessment(assessment.id) }),
                                        OverflowItem(
                                            "Delete",
                                            destructive = true,
                                            onClick = { pendingDelete = assessment },
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onCreate,
            shape = FieldShape,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.padding(end = 6.dp).size(18.dp))
            Text(
                "New assessment",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
            )
        }
    }
}
