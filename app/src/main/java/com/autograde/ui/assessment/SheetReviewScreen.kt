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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.autograde.BuildConfig
import com.autograde.data.model.AnswerSheetDto
import com.autograde.data.model.OmrQuestion
import com.autograde.data.model.OmrResultSummary
import com.autograde.data.model.ReadIdentity
import com.autograde.data.model.ReviewReason
import com.autograde.data.model.StudentAnswer
import com.autograde.data.model.StudentDto
import com.autograde.data.model.StudentPatchRequest
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.DialogCancelButton
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.Hairline
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.components.SmallShape
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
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
import com.autograde.ui.theme.ReviewBorder
import com.autograde.ui.theme.Track as TrackColor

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
 * One graded sheet. Questions that need checking come first, so the teacher
 * can confirm or correct the answer; each fix rescores the sheet.
 *
 * The matched student's details can be corrected inline through the Edit
 * details dialog; assigning a different student or resolving the sheet is not
 * part of this screen.
 */
@Composable
fun SheetReviewScreen(
    state: SheetReviewState,
    onBack: () -> Unit,
    onVerify: (question: Int, selected: String?) -> Unit,
    onSaveStudent: (request: StudentPatchRequest, onSaved: () -> Unit) -> Unit,
    onClearStudentError: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val sheet = state.omrSheet
    val result = sheet?.result
    var showAll by rememberSaveable { mutableStateOf(false) }
    var showPreview by rememberSaveable { mutableStateOf(false) }
    var editingStudent by rememberSaveable { mutableStateOf(false) }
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
    // A teacher confirming flagged reads sees only those first; showing every
    // question answers "is the rest of the sheet read correctly?".
    val visible = if (showAll) questions else needsCheck

    val assigned = state.student
    val isReview = state.sheet?.status == "needs_review"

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
            // ---- Sheet card: the sheet photo next to who it belongs to and the
            // score. A sheet waiting on the teacher is told apart by its amber
            // outline and a single quiet "Needs review" line at the bottom; the
            // questions that need checking are listed below, so the card does
            // not repeat them. ----
            item {
                val summaryShape = CardShape
                val outline = if (isReview) ReviewBorder else Line
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(summaryShape)
                        .background(Surface)
                        .border(1.dp, outline, summaryShape)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (sheet == null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (state.error != null) "Couldn't load sheet" else "Loading…",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (state.error != null) RedText else Ink,
                            )
                            if (state.error != null) {
                                Text(state.error, style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                        }
                    } else {
                        // Identity row first (photo, then student details), with
                        // the score underneath. Three side-by-side columns leave
                        // the score no width on a phone.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            SheetThumbnail(
                                model = sheetImageModel,
                                onClick = { showPreview = true },
                            )
                            StudentBlock(
                                student = assigned,
                                modifier = Modifier.weight(1f),
                                onEdit = {
                                    onClearStudentError()
                                    editingStudent = true
                                },
                            )
                        }
                        if (result != null) {
                            ScoreBlock(result)
                        }
                        if (isReview) {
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
                                Text(
                                    "Needs review",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AmberText,
                                )
                            }
                        }
                    }
                }
            }

            if (result != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            if (showAll) "Show review only" else "Show all ${questions.size} questions",
                            style = MaterialTheme.typography.labelLarge,
                            color = Accent,
                            modifier = Modifier
                                .clip(FieldShape)
                                .clickable(role = Role.Button) { showAll = !showAll }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        // Legends get their own line: beside the toggle they
                        // need ~340dp and clip "Wrong" on 360dp screens.
                        Row(
                            modifier = Modifier.padding(start = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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

    // A sheet with a student attached can have its details corrected through
    // the dialog; dismiss it once the PATCH succeeds.
    val editedStudent = state.student
    if (editingStudent && editedStudent != null) {
        EditStudentDialog(
            student = editedStudent,
            saving = state.updatingStudent,
            error = state.studentError,
            onDismiss = {
                if (!state.updatingStudent) {
                    onClearStudentError()
                    editingStudent = false
                }
            },
            onSave = { request ->
                onSaveStudent(request) { editingStudent = false }
            },
        )
    }
}

private fun studentDisplayName(student: StudentDto): String =
    student.name.takeIf { it.isNotBlank() } ?: "Unnamed student"

private fun studentClassLine(student: StudentDto): String? =
    listOfNotNull(
        student.className?.takeIf { it.isNotBlank() },
        student.section?.takeIf { it.isNotBlank() }?.let { "Section $it" },
    ).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/**
 * Who the sheet belongs to: the name as the heading (with the one action that
 * changes it on the right), then the identifying numbers as short muted lines
 * under it. No section caption and no label/value columns — the details read as
 * one small block, so a long name would rather wrap a line than get cut.
 */
@Composable
private fun StudentBlock(
    student: StudentDto?,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (student == null) {
            Text(
                "Not assigned",
                style = MaterialTheme.typography.titleMedium,
                color = Muted,
            )
            return@Column
        }
        // Both the name and the Edit target start at the row top so the name's
        // top edge lines up with the photo beside the student block.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                studentDisplayName(student),
                style = MaterialTheme.typography.titleLarge,
                color = Ink,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            // Compact target; the label sits at its top so it lines up with the
            // name. (Below the 48dp recommendation, so the card stays compact.)
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(SmallShape)
                    .clickable(role = Role.Button, onClick = onEdit),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    "Edit",
                    style = MaterialTheme.typography.labelLarge,
                    color = Accent,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (student.status == "needs_completion") {
            // The only sign that the student details still need filling in;
            // Edit is the way to do it. Same amber dot as every status chip.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AmberText),
                )
                Text(
                    "Details incomplete",
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberText,
                )
            }
        }

        val details = listOfNotNull(
            student.rollNo?.takeIf { it.isNotBlank() }?.let { "Roll $it" },
            student.registrationNo?.takeIf { it.isNotBlank() }?.let { "Reg $it" },
            studentClassLine(student),
        )
        if (details.isNotEmpty()) {
            Column(
                Modifier.padding(top = if (student.status == "needs_completion") 6.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                details.forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
            }
        }
    }
}

/**
 * The score for the sheet, set off from the student details above by a hairline.
 * The marks are the one key figure and carry the accent with their percentage
 * right beside them; the answer counts stay neutral underneath.
 */
@Composable
private fun ScoreBlock(result: OmrResultSummary) {
    Hairline(Modifier.padding(top = 2.dp))
    Column(
        Modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                marks(result.total),
                style = MaterialTheme.typography.headlineMedium,
                color = Accent,
            )
            Text(
                " marks",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                pct(result.percentage),
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                modifier = Modifier.padding(bottom = 5.dp),
            )
        }
        val counts = listOfNotNull(
            "${result.correct} correct",
            "${result.wrong} wrong",
            result.blank.takeIf { it > 0 }?.let { "$it blank" },
            "Grade ${result.grade ?: "–"}",
        )
        Text(
            counts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}

/**
 * Manual correction of the student attached to the sheet. Backed by
 * `PATCH /api/app/students/{id}/`; the dialog stays open while saving and keeps
 * server validation errors inline (e.g. duplicate roll number) so the teacher
 * doesn't retype everything.
 */
@Composable
private fun EditStudentDialog(
    student: StudentDto,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (StudentPatchRequest) -> Unit,
) {
    var name by remember(student.id) { mutableStateOf(student.name) }
    var rollNo by remember(student.id) { mutableStateOf(student.rollNo.orEmpty()) }
    var registrationNo by remember(student.id) { mutableStateOf(student.registrationNo.orEmpty()) }
    var className by remember(student.id) { mutableStateOf(student.className.orEmpty()) }
    var section by remember(student.id) { mutableStateOf(student.section.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = CardShape,
        containerColor = Surface,
        // AlertDialog defaults to 6dp tonal elevation, which tints the pure
        // white Surface lavender from the indigo primary. Keep it flat like
        // every other card in the app.
        tonalElevation = 0.dp,
        title = {
            Text(
                "Edit student details",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "At least a roll number or registration number is required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                StudentEditField("Student name", name, !saving) {
                    localError = null
                    name = it
                }
                StudentEditField("Roll number", rollNo, !saving) {
                    localError = null
                    rollNo = it
                }
                StudentEditField("Registration number", registrationNo, !saving) {
                    localError = null
                    registrationNo = it
                }
                StudentEditField("Class", className, !saving) {
                    localError = null
                    className = it
                }
                StudentEditField("Section", section, !saving) {
                    localError = null
                    section = it
                }
                val shownError = localError ?: error
                if (shownError != null) {
                    Text(
                        shownError,
                        style = MaterialTheme.typography.bodySmall,
                        color = RedText,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    if (rollNo.isBlank() && registrationNo.isBlank()) {
                        localError = "Enter a roll number or registration number."
                    } else {
                        localError = null
                        onSave(
                            StudentPatchRequest(
                                name = name.trim(),
                                rollNo = rollNo.trim(),
                                registrationNo = registrationNo.trim(),
                                className = className.trim(),
                                section = section.trim(),
                            ),
                        )
                    }
                },
            ) {
                Text(
                    if (saving) "Saving…" else "Save",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (saving) Muted else Accent,
                )
            }
        },
        dismissButton = {
            DialogCancelButton(label = "Cancel", onClick = onDismiss)
        },
    )
}

@Composable
private fun StudentEditField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        shape = FieldShape,
        colors = reviewFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Answer-sheet photo inside the summary card; tap to open the zoom preview. */
@Composable
private fun SheetThumbnail(model: Any?, onClick: () -> Unit) {
    val shape = SmallShape
    Box(
        modifier = Modifier
            .size(width = 84.dp, height = 112.dp)
            .clip(shape)
            .background(TrackColor)
            .border(1.dp, Line, shape)
            .then(
                if (model != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = "Answer sheet photo. Tap to view full screen.",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("No image", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun AnswerLegend(dot: Color, onDot: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(dot)
                .border(
                    1.dp,
                    if (dot == GreenKey) GreenText.copy(alpha = 0.45f) else dot,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (dot == GreenKey) {
                Box(
                    Modifier
                        .size(6.dp)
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            // Keep the Review chip on the explanation line: in the header row
            // it pushed the four option circles past the card edge on 360dp
            // screens.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusChip("Review")
                questionFlagText(q)?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = RedText)
                }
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

// ============================================================================
// Full-screen previews of SheetReviewScreen (Design / Android Studio preview)
// ============================================================================

private val previewStudents = listOf(
    StudentDto(
        id = 1,
        name = "",
        rollNo = "12",
        registrationNo = "2026123456",
        className = "Class 10",
        section = "A",
        status = "needs_completion",
    ),
    StudentDto(
        id = 2,
        name = "Nusrat Jahan",
        rollNo = "13",
        registrationNo = "2026123457",
        className = "Class 10",
        section = "A",
    ),
)

private val previewKey = mapOf(
    1 to listOf("B"),
    2 to listOf("B"),
    3 to listOf("C"),
    4 to listOf("B"),
    5 to listOf("A"),
)

/** Sheet parked in needs_review: unnamed scanned student, flagged multi-mark. */
private fun previewNeedsReviewState() = SheetReviewState(
    sheet = AnswerSheetDto(
        id = 101,
        batch = 1,
        student = 1,
        status = "needs_review",
        reviewReasons = listOf(
            ReviewReason(field = "answer", questionNumber = 2),
            ReviewReason(field = "roll", read = ReadIdentity(roll = "12", confidence = 96)),
        ),
        answers = listOf(
            StudentAnswer(questionNumber = 1, selectedOptions = listOf("B")),
            StudentAnswer(questionNumber = 2, selectedOptions = listOf("C", "D"), needsReview = true),
            StudentAnswer(questionNumber = 3, selectedOptions = emptyList()),
            StudentAnswer(questionNumber = 4, selectedOptions = listOf("D")),
            StudentAnswer(questionNumber = 5, selectedOptions = listOf("A")),
        ),
    ),
    key = previewKey,
    mcqMark = 2.0,
    negativeMarks = 0.0,
    examMarks = 10.0,
    student = previewStudents[0],
)

/** Already-graded sheet: named student, score lines, Edit details, no banner. */
private fun previewProcessedState() = SheetReviewState(
    sheet = AnswerSheetDto(
        id = 102,
        batch = 1,
        student = 2,
        status = "processed",
        answers = listOf(
            StudentAnswer(questionNumber = 1, selectedOptions = listOf("B")),
            StudentAnswer(questionNumber = 2, selectedOptions = listOf("C")),
            StudentAnswer(questionNumber = 3, selectedOptions = emptyList()),
            StudentAnswer(questionNumber = 4, selectedOptions = listOf("D")),
            StudentAnswer(questionNumber = 5, selectedOptions = listOf("A")),
        ),
    ),
    key = previewKey,
    mcqMark = 2.0,
    negativeMarks = 0.0,
    examMarks = 10.0,
    student = previewStudents[1],
)

@Composable
private fun PreviewSheetReviewScreen(state: SheetReviewState) {
    SheetReviewScreen(
        state = state,
        onBack = { },
        onVerify = { _, _ -> },
        onSaveStudent = { _, _ -> },
        onClearStudentError = { },
        onMessageShown = { },
    )
}

@Preview(
    name = "Review sheet — needs review",
    widthDp = 360,
    heightDp = 800,
    showBackground = true,
    backgroundColor = 0xFFFAFAFB,
)
@Composable
private fun SheetReviewNeedsReviewPreview() {
    PreviewSheetReviewScreen(previewNeedsReviewState())
}

@Preview(
    name = "Review sheet — processed",
    widthDp = 360,
    heightDp = 800,
    showBackground = true,
    backgroundColor = 0xFFFAFAFB,
)
@Composable
private fun SheetReviewProcessedPreview() {
    PreviewSheetReviewScreen(previewProcessedState())
}
