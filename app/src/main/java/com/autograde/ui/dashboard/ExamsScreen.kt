package com.autograde.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.Ink

/** Assessments tab: every assessment, newest first, plus a shortcut to create one. */
@Composable
fun ExamsScreen(
    listState: AssessmentListState,
    onOpenAssessment: (id: Int) -> Unit,
    onCreate: () -> Unit,
) {
    val all = remember(listState) { listState.omrItems.orEmpty() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding(),
    ) {
        LazyColumn(
            // Bottom padding keeps the last card clear of the FAB.
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Assessments",
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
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
            items(all, key = { it.id }) { assessment ->
                AssessmentCard(
                    assessment = assessment,
                    onClick = { onOpenAssessment(assessment.id) },
                )
            }
        }

        ExtendedFloatingActionButton(
            onClick = onCreate,
            containerColor = Accent,
            contentColor = Color.White,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                defaultElevation = 2.dp,
                pressedElevation = 1.dp,
                focusedElevation = 2.dp,
                hoveredElevation = 2.dp,
            ),
            icon = { Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White) },
            text = {
                Text(
                    "New assessment",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
        )
    }
}
