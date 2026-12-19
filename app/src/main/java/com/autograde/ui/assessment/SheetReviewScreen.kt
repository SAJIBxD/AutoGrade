package com.autograde.ui.assessment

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.autograde.BuildConfig
import com.autograde.data.model.OmrQuestion
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.auroraBackground
import com.autograde.ui.theme.GreenDeep
import com.autograde.ui.theme.GreenKey
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.RedDeep
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Track

/** Human wording for the pipeline's review flags. The backend emits these field
 *  names on `AnswerSheet.review_reasons` (backend/app/services/grading.py):
 *  `answer` (a per-question unclear mark, one object per unclear question_number),
 *  `many_blank_answers`, `roll`, `registration` (an unclear identity read),
 *  `layout_mismatch` (a `detail` message), `student_context` (the read roll/class/
 *  section doesn't match the exam), `duplicate_student`, and `student` (no matching
 *  student record). The OMR "faint/partial" per-question chip uses the same wording
 *  as `answer` so a banner and its questions read consistently. */
private val flagLabels = mapOf(
    "answer" to "Unclear mark",
    "ambiguous" to "Unclear mark",
    "multi_mark" to "Multiple marks",
    "low_confidence" to "Low confidence",
    "missing_bubbles" to "Missing bubbles",
    "not_detected" to "Question not found",
    "layout_mismatch" to "Layout mismatch",
    "many_blank_answers" to "Many blank answers",
    "roll" to "Roll not read",
    "registration" to "Registration not matched",
    "student_context" to "Student details not matched",
    "duplicate_student" to "Duplicate sheet for student",
    "student" to "No matching student",
)

/**
 * A context-aware message for a single flagged [OmrQuestion].
 *
 * The `answer` flag means "the OMR reader was not sure about this question".
 * What actually happened is one of:
 *  - the reader kept **multiple** bubbles (selectedOptions.size > 1) → name them,
 *    e.g. "Multiple options selected: C, D".
 *  - the reader kept **one** bubble with low confidence → "Faint or partial mark".
 *  - the reader kept **no** bubble (blank read) → "No option detected".
 *
 * Sheet-level flags that end up on a per-question chip are rare (only the
 * `answer` token should reach here); anything else falls back to [flagLabels].
 */
private fun questionFlagText(q: OmrQuestion): String? {
    val flags = q.flags.orEmpty()
    if (flags.isEmpty()) return null
    return flags.joinToString(" · ") { flag ->
        when {
            flag == "answer" && q.multi ->
                "Multiple options: " + (q.options?.mapNotNull { it.letter } ?: listOfNotNull(q.selected))
                    .distinct().sorted().joinToString(", ")
            flag == "answer" && (q.options?.isNotEmpty() == false) && !q.multi ->
                "No option detected"
            else -> flagLabels[flag] ?: flag
        }
    }
}

/**
 * One graded sheet. Flagged questions come first, so the teacher can confirm or
 * correct the answer; each fix rescores the sheet.
 *
 * A sheet that the pipeline parked in "needs_review" is finished by assigning a
 * matching student (the backend clears the flags and recomputes the marks) —
 * that is the [onAssign] / [onResolve] flow.
 */
@Composable
fun SheetReviewScreen(
    state: SheetReviewState,
    onBack: () -> Unit,
    onVerify: (question: Int, selected: String?) -> Unit,
    onAssign: (studentId: Int) -> Unit,
    onAssignRoll: (roll: String) -> Unit,
    onResolve: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val sheet = state.omrSheet
    val result = sheet?.result
    var showAll by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showPreview by rememberSaveable { mutableStateOf(false) }
    var rollInput by rememberSaveable { mutableStateOf("") }
    val questions = result?.perQuestion.orEmpty()

    // The sheet photo lives on the server (the local upload copy is gone once
    // review starts), and AnswerSheetDto.imageUrl is a relative /media/… path.
    // Rebuild an absolute URL Coil can fetch; pass it through untouched if the
    // backend ever hands back a full URL.
    val sheetImageModel = state.sheet?.imageUrl?.takeIf { it.isNotBlank() }?.let { raw ->
        if (raw.startsWith("http://") || raw.startsWith("https://")) raw
        else BuildConfig.BASE_URL.trimEnd('/') + (if (raw.startsWith("/")) raw else "/$raw")
    }
    /** A question that either failed a pipeline flag or was read as wrong: the
     *  two sets a teacher actually needs to look at. */
    val needsCheck = questions.filter {
        (it.flagged && !it.verified) || it.outcome == "wrong"
    }
    val flagged = needsCheck.filter { it.flagged && !it.verified }
    val visible = if (showAll) questions else needsCheck

    val isReview = state.sheet?.status == "needs_review"
    val hasStudent = state.student != null || state.sheet?.student != null
    val students = state.students.orEmpty()
    val pickable = students.filter { it.id != state.student?.id }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AppTopBar("Review sheet", onBack) }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SheetThumbnail(
                        model = sheetImageModel,
                        onClick = { showPreview = true },
                    )
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            when {
                                sheet == null -> if (state.error != null) "Couldn't load sheet" else "Loading…"
                                !sheet.rollNo.isNullOrBlank() -> "Roll ${sheet.rollNo}"
                                else -> sheet.fileName ?: "Sheet #${sheet.id}"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = if (sheet == null && state.error != null) RedText else Ink,
                        )
                        if (sheet == null && state.error != null) {
                            Text(state.error, style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        if (result != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${marks(result.total)} marks · ${pct(result.percentage)} · Grade ${result.grade ?: "–"}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Ink,
                            )
                            Text(
                                "${result.correct} correct · ${result.wrong} wrong · ${result.blank} blank" +
                                    if (flagged.isNotEmpty()) " · ${flagged.size} to check" else " · all checked",
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    }
                }
            }

            // ---- Review banner: why the pipeline flagged this sheet + who it is ----
            if (isReview) {
                item {
                    val reviewShape = CardShape
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(reviewShape)
                            .background(Surface)
                            .border(1.dp, Line, reviewShape)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AmberText),
                            )
                            Text("Needs review", style = MaterialTheme.typography.titleSmall, color = Ink)
                        }
                        // Render each reason as a precise line. The `answer` field
                        // carries the question_number, so say "Q13: Multiple options
                        // selected: C, D" instead of a bare "Faint or partial mark".
                        val reasons = state.sheet?.reviewReasons.orEmpty()
                        reasons.filter { it.field != null }.forEach { r ->
                            val flag = r.field!!
                            val label = when {
                                flag == "answer" && r.questionNumber != null ->
                                    "Q${r.questionNumber}: " + (flagLabels[flag] ?: flag)
                                flag == "layout_mismatch" && r.detail.isNullOrBlank().not() ->
                                    flagLabels[flag] ?: flag
                                // A detected roll only needs confirming; say so
                                // (with the value) instead of claiming unread.
                                // Fall back to the attached student's roll for
                                // sheets flagged before the backend sent `read`.
                                flag == "roll" &&
                                    !(r.read?.roll ?: state.student?.rollNo ?: sheet?.rollNo).isNullOrBlank() ->
                                    "Roll ${r.read?.roll ?: state.student?.rollNo ?: sheet?.rollNo} detected" +
                                        (r.read?.confidence?.let { " · $it%" } ?: "")
                                flag == "student" && !r.read?.roll.isNullOrBlank() ->
                                    "No student for roll ${r.read?.roll}"
                                else -> flagLabels[flag] ?: flag
                            }
                            Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        // Student line + assign picker
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Student", style = MaterialTheme.typography.bodySmall, color = Muted)
                            Text(
                                state.student?.let {
                                    it.name?.takeIf { n -> n.isNotBlank() }
                                        ?: it.rollNo?.let { rno -> "Roll $rno" }
                                        ?: "Not assigned"
                                } ?: "Not assigned",
                                style = MaterialTheme.typography.labelMedium,
                                color = Ink,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasStudent && !showPicker) {
                                SmallActionButton(if (students.isEmpty()) "Change" else "Reassign") {
                                    showPicker = true
                                }
                            }
                            if (!hasStudent) {
                                SmallActionButton("Assign") { showPicker = true }
                            }
                            if (hasStudent) {
                                SmallActionButton(
                                    label = if (state.resolving) "Resolving…" else "Resolve sheet",
                                    filled = true,
                                    enabled = !state.resolving,
                                    onClick = onResolve,
                                )
                            }
                        }
                        if (showPicker) {
                            Column(
                                Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "Assign student",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Muted,
                                )
                                if (pickable.isEmpty()) {
                                    Text(
                                        "No matching students. Enter a roll to create one.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pickable.forEach { s ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(FieldShape)
                                                    .background(Surface)
                                                    .border(1.dp, Line, FieldShape)
                                                    .clickable(enabled = !state.resolving) {
                                                        onAssign(s.id)
                                                        showPicker = false
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                            ) {
                                                Text(
                                                    s.name + (s.rollNo?.let { " · roll $it" } ?: ""),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = Ink,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    s.className?.let { it + (s.section?.let { sec -> " · $sec" } ?: "") } ?: "",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Muted,
                                                )
                                            }
                                        }
                                    }
                                }
                                // Manual roll correction: type the roll as written
                                // on the paper; backend finds-or-creates + resolves.
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    OutlinedTextField(
                                        value = rollInput,
                                        onValueChange = { v ->
                                            rollInput = v.filter { it.isDigit() }.take(6)
                                        },
                                        label = { Text("Roll number") },
                                        singleLine = true,
                                        shape = FieldShape,
                                        colors = reviewFieldColors(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SmallActionButton(
                                        label = "Assign",
                                        filled = true,
                                        enabled = !state.resolving && rollInput.isNotBlank(),
                                    ) {
                                        onAssignRoll(rollInput)
                                        showPicker = false
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (result != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (showAll) "Show review only" else "Show all ${questions.size} questions",
                            style = MaterialTheme.typography.labelLarge,
                            color = Accent,
                            modifier = Modifier
                                .clip(FieldShape)
                                .background(AccentSoft)
                                .clickable { showAll = !showAll }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnswerLegend(GreenKey, GreenText, "Key")
                            AnswerLegend(GreenDeep, Color.White, "Correct")
                            AnswerLegend(RedDeep, Color.White, "Wrong")
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item {
                        val shape = CardShape
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(Surface)
                                .border(1.dp, Line, shape)
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No answers need review.", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                items(visible, key = { it.q }) { q ->
                    QuestionCard(q, saving = state.saving == q.q, onVerify = { onVerify(q.q, it) })
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))

        if (showPreview && sheetImageModel != null) {
            SheetPreviewOverlay(model = sheetImageModel, onDismiss = { showPreview = false })
        }
    }
}

/** Actual sheet photo on the left of the header; tap to open the zoom preview. */
@Composable
private fun SheetThumbnail(model: Any?, onClick: () -> Unit) {
    val shape = FieldShape
    Box(
        modifier = Modifier
            .size(width = 68.dp, height = 88.dp)
            .clip(shape)
            .background(Bg)
            .border(1.dp, Line, shape)
            .then(if (model != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = "Answer sheet",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("No image", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

/** Small tonal/filled pill used for the review-card actions. */
@Composable
private fun SmallActionButton(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = FieldShape
    Box(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(
                when {
                    !enabled -> Track
                    filled -> Accent
                    else -> AccentSoft
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> Muted
                filled -> Color.White
                else -> Accent
            },
        )
    }
}

@Composable
private fun AnswerLegend(dot: Color, onDot: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(dot)
                .border(1.dp, if (dot == GreenKey) Line else dot, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (dot == GreenKey) {
                Box(
                    Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(onDot),
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun QuestionCard(q: OmrQuestion, saving: Boolean, onVerify: (String?) -> Unit) {
    // The colors tell the story the "Read: A · Key: B" line used to: the key's
    // option glows green, a stored wrong pick glows red, and a stored pick that
    // *is* the key glows deep green. Tapping a circle overwrites the stored
    // answer (null = blank), which rescores the sheet.
    val stored = q.selected.orEmpty()
    val key = q.expected
    val shape = CardShape
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface)
            .border(1.dp, Line, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            q.outcome?.let {
                Text(
                    when (it) { "correct" -> "✓"; "wrong" -> "✗"; else -> "—" },
                    style = MaterialTheme.typography.titleSmall,
                    color = when (it) { "correct" -> GreenText; "wrong" -> RedText; else -> Muted },
                )
            }
            Text("Q${q.q}", style = MaterialTheme.typography.titleSmall, color = Ink)
            if (q.flagged) StatusChip("Review")
            Spacer(Modifier.weight(1f))
            OMR_OPTIONS.forEach { opt ->
                val isSelected = opt in stored
                val isKey = key == opt
                val bg = when {
                    isSelected && isKey -> GreenDeep
                    isSelected -> RedDeep
                    isKey -> GreenKey
                    else -> Surface
                }
                val label = when {
                    isSelected && isKey -> Color.White
                    isKey -> GreenText
                    isSelected -> Color.White
                    else -> Ink
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .then(
                            if (isSelected || isKey) Modifier
                            else Modifier.border(1.dp, Line, CircleShape)
                        )
                        .semantics {
                            selected = isSelected
                            contentDescription = "Question ${q.q}, option $opt"
                        }
                        .clickable(enabled = !saving, role = Role.RadioButton) {
                            onVerify(opt)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        opt,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        color = label,
                    )
                }
            }

        }
        if (q.flagged) {
            questionFlagText(q)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = RedText)
            }
        }
    }
}

@Composable
private fun reviewFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Line,
    focusedContainerColor = Surface,
    unfocusedContainerColor = Surface,
    errorContainerColor = Surface,
    cursorColor = Accent,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
)

/**
 * Renders a handful of [QuestionCard]s covering the four states the review
 * screen shows, for quick visual checking in the IDE. No networking, no
 * state — every card gets a no-op [onVerify].
 */
@Composable
private fun PreviewQuestionCard(q: OmrQuestion) =
    QuestionCard(q, saving = false, onVerify = { })

@Preview(widthDp = 360, heightDp = 640, showSystemUi = false)
@Composable
private fun SheetReviewScreenPreview() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PreviewQuestionCard(
            OmrQuestion(q = 1, selected = "B", expected = "B", outcome = "correct"),
        )
        PreviewQuestionCard(
            OmrQuestion(q = 2, selected = "C", expected = "B", outcome = "wrong"),
        )
        PreviewQuestionCard(
            OmrQuestion(q = 3, selected = null, expected = "B", outcome = "blank"),
        )
        PreviewQuestionCard(
            OmrQuestion(
                q = 4,
                selected = "C",
                expected = "B",
                outcome = "wrong",
                flagged = true,
                flags = listOf("multi_mark"),
            ),
        )
    }
}
