package com.autograde.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.autograde.data.model.OmrAssessment
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.metaLine
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.assessment.statusLabel
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.ConfirmDialog
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OverflowItem
import com.autograde.ui.components.OverflowMenu
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentDark
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface
import java.util.Calendar
import kotlinx.coroutines.delay

private data class Stat(val value: String, val label: String)

/**
 * Headline counts. These are summed over the one page the list screen holds
 * (`LIST_LIMIT` exams, each with its batches), not over the whole account — so
 * past that cap they read low. A true total needs an aggregate the server does
 * not expose, so the numbers are deliberately scoped to "what you can see here".
 */
private fun statsOfFromState(state: AssessmentListState): List<Stat> {
    val known = state.items != null
    fun v(n: Int) = if (known) n.toString() else "–"
    val list = state.omrItems.orEmpty()
    return listOf(
        Stat(v(list.size), "Assessments"),
        Stat(v(list.sumOf { it.counts?.processed ?: 0 }), "Graded"),
        Stat(v(list.sumOf { it.counts?.needsReview ?: 0 }), "Review"),
    )
}

private const val RECENT_COUNT = 3

/** Home tab: start a new OMR assessment, glance at stats, reopen recent work. */
@Composable
fun DashboardScreen(
    firstName: String? = null,
    avatarInitials: String = "?",
    avatarUrl: String? = null,
    listState: AssessmentListState = AssessmentListState(),
    onStartMarking: () -> Unit = {},
    onOpenAssessment: (id: Int) -> Unit = {},
    onSeeAll: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onEditAssessment: (id: Int) -> Unit = {},
    onDeleteAssessment: (id: Int) -> Unit = {},
    onDeleteErrorShown: () -> Unit = {},
) {
    val greeting = remember { greetingForNow() }
    val stats = remember(listState) { statsOfFromState(listState) }
    val recent = remember(listState) { listState.omrItems.orEmpty().take(RECENT_COUNT) }
    var pendingDelete by remember { mutableStateOf<OmrAssessment?>(null) }

    // A failed delete leaves its row in place, so the reason has to be visible.
    LaunchedEffect(listState.deleteError) {
        if (listState.deleteError != null) {
            delay(6000)
            onDeleteErrorShown()
        }
    }

    pendingDelete?.let { target ->
        ConfirmDialog(
            title = "Delete assessment?",
            body = "All scans and results for this assessment will be deleted. This can't be undone.",
            confirmLabel = "Delete",
            onConfirm = { onDeleteAssessment(target.id) },
            onDismiss = { pendingDelete = null },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        firstName?.takeIf { it.isNotBlank() } ?: "Welcome back",
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Ink,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                UserAvatar(initials = avatarInitials, imageUrl = avatarUrl, onClick = onOpenProfile)
            }
        }

        item {
            Spacer(Modifier.height(2.dp))
            StartMarkingCard(onStartMarking)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                stats.forEach { stat ->
                    ElStatCard(stat, Modifier.weight(1f))
                }
            }
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Recent assessments",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "See all",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onSeeAll)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        if (listState.deleteError != null) {
            item {
                MessageBanner(message = listState.deleteError, isError = true)
            }
        }

        if (recent.isEmpty()) {
            item {
                ListPlaceholder(
                    listState,
                    emptyTitle = "No assessments yet",
                    emptyBody = "Tap Start marking to create one.",
                )
            }
        }
        items(recent, key = { it.id }) { assessment ->
            AssessmentCard(
                assessment = assessment,
                onClick = { onOpenAssessment(assessment.id) },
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

@Composable
private fun ElStatCard(stat: Stat, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = Surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(stat.value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(
                stat.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StartMarkingCard(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Brush.linearGradient(listOf(Accent, AccentDark)))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Start marking", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text(
                "Create an OMR assessment",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.82f),
            )
        }
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

/** One assessment summary card; shared by Home and the Assessments tab. */
@Composable
fun AssessmentCard(
    assessment: OmrAssessment,
    onClick: () -> Unit,
    /** Per-card overflow ("…") actions, e.g. Edit / Delete. Null hides the button. */
    menuItems: List<OverflowItem>? = null,
    /** False while a row action is in flight; greys the "…" so it reads as disabled. */
    actionsEnabled: Boolean = true,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = CardShape,
        color = Surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    assessment.title?.ifBlank { null } ?: "Untitled assessment",
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(assessment.statusLabel())
                if (menuItems != null) {
                    OverflowMenu(menuItems, enabled = actionsEnabled)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                assessment.metaLine(),
                fontSize = 12.sp,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Loading / error / empty state for a list that has no rows to show. */
@Composable
fun ListPlaceholder(
    state: AssessmentListState,
    empty: String = "",
    emptyTitle: String = empty,
    emptyBody: String? = null,
) {
    val error = state.error
    if (error == null && state.items == null) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Accent,
            )
            Text("Loading…", fontSize = 13.sp, color = Muted)
        }
        return
    }
    if (error != null) {
        ListErrorCard(title = "Couldn't load", body = error)
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Surface)
            .border(1.dp, Line, CardShape)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            emptyTitle.ifBlank { "Nothing here yet" },
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
        )
        if (!emptyBody.isNullOrBlank()) {
            Text(
                emptyBody,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ListErrorCard(title: String, body: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Surface)
            .border(1.dp, Line, CardShape)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Warning, null, tint = Accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(body, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun UserAvatar(
    imageUrl: String? = null,
    initials: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = AccentSoft,
    contentColor: Color = Accent,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        color = backgroundColor,
        contentColor = contentColor,
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "Profile",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(initials, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

private fun greetingForNow(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun DashboardScreenPreview() {
    AutoGradeTheme {
        DashboardScreen(firstName = "Rakib", avatarInitials = "R")
    }
}
