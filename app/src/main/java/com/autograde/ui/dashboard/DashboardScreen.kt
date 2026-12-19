package com.autograde.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.autograde.data.model.OmrAssessment
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.metaLine
import com.autograde.ui.assessment.omrItems
import com.autograde.ui.assessment.statusLabel
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.ConfirmDialog
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.Hairline
import com.autograde.ui.components.SmallShape
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OverflowItem
import com.autograde.ui.components.OverflowMenu
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface as SurfaceColor
import com.autograde.ui.theme.Track
import com.autograde.ui.theme.auroraBackground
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

@Composable
private fun StatColumn(
    stat: Stat,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            stat.value,
            style = MaterialTheme.typography.headlineSmall,
            color = Accent,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            stat.label,
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One quiet analytics strip: three counts separated by hairline dividers. */
@Composable
private fun StatsStrip(stats: List<Stat>) {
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
            StatColumn(stats[0], Modifier.weight(1f))
            StatDivider()
            StatColumn(stats[1], Modifier.weight(1f))
            StatDivider()
            StatColumn(stats[2], Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatDivider() {
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Track),
    )
}

/** Quiet intro card: one headline, one supporting line, one solid action. */
/** Quiet intro card: one headline, one supporting line, one solid action. */
@Composable
private fun DashboardHero(onStartMarking: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = SurfaceColor,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                "New assessment",
                style = MaterialTheme.typography.labelLarge,
                color = Accent,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Grade a class in minutes",
                style = MaterialTheme.typography.headlineSmall,
                color = Ink,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Scan OMR sheets, auto-mark answers, and see results instantly.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier
                    .clip(FieldShape)
                    .background(Accent)
                    .clickable(onClick = onStartMarking)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "Start marking",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                )
            }
        }
    }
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
            delay(3000)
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
            .auroraBackground()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, style = MaterialTheme.typography.labelMedium, color = Muted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        firstName?.takeIf { it.isNotBlank() } ?: "Welcome back",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                UserAvatar(initials = avatarInitials, imageUrl = avatarUrl, onClick = onOpenProfile)
            }
        }

        item {
            DashboardHero(onStartMarking = onStartMarking)
        }

        item {
            StatsStrip(stats)
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Recent assessments",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        recent.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "See all",
                    style = MaterialTheme.typography.labelMedium,
                    color = Accent,
                    modifier = Modifier
                        .clip(SmallShape)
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
        } else {
            item(key = "recent-list") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CardShape,
                    color = SurfaceColor,
                    border = BorderStroke(1.dp, Line),
                ) {
                    Column {
                        recent.forEachIndexed { index, assessment ->
                            if (index > 0) {
                                Hairline(Modifier.padding(horizontal = 16.dp))
                            }
                            AssessmentRow(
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
            }
        }
    }
}

/** One assessment summary row inside a list card; shared by Home and the Assessments tab. */
@Composable
fun AssessmentRow(
    assessment: OmrAssessment,
    onClick: () -> Unit,
    /** Per-row overflow ("…") actions, e.g. Edit / Delete. Null hides the button. */
    menuItems: List<OverflowItem>? = null,
    /** False while a row action is in flight; greys the "…" so it reads as disabled. */
    actionsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                assessment.title?.ifBlank { null } ?: "Untitled assessment",
                style = MaterialTheme.typography.titleSmall,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(assessment.statusLabel())
                Spacer(Modifier.width(4.dp))
                Text(
                    assessment.metaLine(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (menuItems != null) {
            OverflowMenu(menuItems, enabled = actionsEnabled)
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * One assessment summary card. Kept for callers that show a single assessment
 * outside a list; lists use [AssessmentRow] separated by hairlines.
 */
@Composable
fun AssessmentCard(
    assessment: OmrAssessment,
    onClick: () -> Unit,
    menuItems: List<OverflowItem>? = null,
    actionsEnabled: Boolean = true,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = SurfaceColor,
        border = BorderStroke(1.dp, Line),
    ) {
        AssessmentRow(
            assessment = assessment,
            onClick = onClick,
            menuItems = menuItems,
            actionsEnabled = actionsEnabled,
        )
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
            Text("Loading…", style = MaterialTheme.typography.bodySmall, color = Muted)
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
            .background(SurfaceColor)
            .border(1.dp, Line, CardShape)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            emptyTitle.ifBlank { "Nothing here yet" },
            style = MaterialTheme.typography.titleSmall,
            color = Ink,
        )
        if (!emptyBody.isNullOrBlank()) {
            Text(
                emptyBody,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ListErrorCard(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceColor)
            .border(1.dp, Line, CardShape)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
        Spacer(Modifier.height(2.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
        border = BorderStroke(1.dp, Line),
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "Profile",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else if (initials.isBlank() || initials == "?") {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = "Profile",
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(initials, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

private fun greetingForNow(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
@Composable
private fun DashboardScreenPreview() {
    AutoGradeTheme {
        DashboardScreen(firstName = "Rakib", avatarInitials = "R")
    }
}
