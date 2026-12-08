package com.autograde.ui.assessment

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.data.model.OmrQuestion
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText

/** Human wording for the pipeline's review flags. The backend emits these field
 *  names on `AnswerSheet.review_reasons` (backend/app/services/grading.py):
 *  `answer` (a per-question unclear mark, one object per unclear question_number),
 *  `many_blank_answers`, `roll`, `registration` (an unclear identity read),
 *  `layout_mismatch` (a `detail` message), `student_context` (the read roll/class/
 *  section doesn't match the exam), `duplicate_student`, and `student` (no matching
 *  student record). The OMR "faint/partial" per-question chip uses the same wording
 *  as `answer` so a banner and its questions read consistently. */
private val flagLabels = mapOf(
    "answer" to "Faint or partial mark on an answer",
    "ambiguous" to "Faint or partial mark",
    "multi_mark" to "More than one bubble filled",
    "low_confidence" to "Low confidence",
    "missing_bubbles" to "Some bubbles not found",
    "not_detected" to "Question not found on the sheet",
    "layout_mismatch" to "Sheet layout does not match the exam",
    "many_blank_answers" to "Too many blank answers",
    "roll" to "Could not read the roll number",
    "registration" to "Could not match the registration number",
    "student_context" to "Failed to extract student context (roll / class / section)",
    "duplicate_student" to "A second sheet for this student already exists",
    "student" to "No matching student found",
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
                "Multiple options selected: " + (q.options?.mapNotNull { it.letter } ?: listOfNotNull(q.selected))
                    .distinct().sorted().joinToString(", ")
            flag == "answer" && (q.options?.isNotEmpty() == false) && !q.multi ->
                "No option detected — mark too faint to read"
            else -> flagLabels[flag] ?: flag
        }
    }
}

/**
 * One graded sheet. Flagged questions come first with the scanned crop, so the
 * teacher can confirm or correct the answer; each fix rescores the sheet.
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
    onResolve: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val sheet = state.omrSheet
    val result = sheet?.result
    var showAll by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val questions = result?.perQuestion.orEmpty()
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
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { AppTopBar("Review sheet", onBack) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when {
                            sheet == null -> state.error?.let { "Couldn't load: $it" } ?: "Loading…"
                            !sheet.rollNo.isNullOrBlank() -> "Roll ${sheet.rollNo}"
                            else -> sheet.fileName ?: "Sheet ${sheet.id}"
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (sheet == null && state.error != null) RedText else Ink,
                    )
                    if (result != null) {
                        Text(
                            "${marks(result.total)} marks · ${pct(result.percentage)} · Grade ${result.grade ?: "–"}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        Text(
                            "${result.correct} correct · ${result.wrong} wrong · ${result.blank} blank" +
                                if (flagged.isNotEmpty()) " · ${flagged.size} to check" else " · all checked",
                            fontSize = 13.sp,
                            color = Muted,
                        )
                    }
                }
            }

            // ---- Review banner: why the pipeline flagged this sheet + who it is ----
            if (isReview) {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFFF3E6))
                            .border(1.dp, Color(0xFFFFC46B).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Needs review", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8A5A00))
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
                                else -> flagLabels[flag] ?: flag
                            }
                            Text(label, fontSize = 12.sp, color = Color(0xFF8A5A00))
                        }
                        // Student line + assign picker
                        Text(
                            "Student: " + (state.student?.let { it.name } ?: "not assigned"),
                            fontSize = 13.sp,
                            color = Ink,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (hasStudent && !showPicker) {
                                Text(
                                    if (students.isEmpty()) "Change" else "Reassign",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showPicker = true }
                                        .padding(vertical = 4.dp),
                                )
                            }
                            if (!hasStudent) {
                                Text(
                                    "Assign",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showPicker = true }
                                        .padding(vertical = 4.dp),
                                )
                            }
                            if (hasStudent) {
                                Text(
                                    "Resolve sheet",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Accent)
                                        .clickable(enabled = !state.resolving) { onResolve() }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (showPicker) {
                            Text("Match a student", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                            if (pickable.isEmpty()) {
                                Text(
                                    "No matching students for this exam. Add one or reassign from the student list.",
                                    fontSize = 12.sp,
                                    color = Muted,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    pickable.forEach { s ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Bg)
                                                .clickable(enabled = !state.resolving) {
                                                    onAssign(s.id)
                                                    showPicker = false
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                        ) {
                                            Text(
                                                s.name + (s.rollNo?.let { " · roll $it" } ?: ""),
                                                fontSize = 13.sp,
                                                color = Ink,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                s.className?.let { it + (s.section?.let { sec -> " · $sec" } ?: "") } ?: "",
                                                fontSize = 12.sp,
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

            if (result != null) {
                item {
                    Text(
                        if (showAll) "Show flagged only" else "Show all ${questions.size} questions",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showAll = !showAll }
                            .padding(vertical = 6.dp),
                    )
                }
                if (visible.isEmpty()) {
                    item {
                        Text(
                            "No flagged answers on this sheet.",
                            fontSize = 13.sp,
                            color = Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                }
                items(visible, key = { it.q }) { q ->
                    QuestionCard(q, saving = state.saving == q.q, onVerify = { onVerify(q.q, it) })
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun QuestionCard(q: OmrQuestion, saving: Boolean, onVerify: (String?) -> Unit) {
    val crop = remember(q.crop) { decodeDataUri(q.crop) }
    val letters = q.options?.map { it.letter }?.takeIf { it.isNotEmpty() } ?: OMR_OPTIONS
    val answer = q.effective
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Q${q.q}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                "Read: ${answer ?: "blank"}" + (q.expected?.let { " · Key: $it" } ?: ""),
                fontSize = 13.sp,
                color = Muted,
                modifier = Modifier.weight(1f),
            )
            when {
                q.verified -> StatusChip("Done")
                q.flagged -> StatusChip("Review")
            }
            q.outcome?.let {
                Text(
                    when (it) { "correct" -> "✓"; "wrong" -> "✗"; else -> "–" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (it) { "correct" -> GreenText; "wrong" -> RedText; else -> Muted },
                )
            }
        }
        if (q.flagged && !q.verified) {
            questionFlagText(q)?.let {
                Text(it, fontSize = 12.sp, color = RedText)
            }
        }
        if (crop != null) {
            Image(
                crop,
                contentDescription = "Scanned question ${q.q}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 80.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (letters + listOf<String?>(null)).forEach { letter ->
                val selected = q.verified && answer == letter
                Text(
                    letter ?: "Blank",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) Color.White else Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(if (letter == null) 1.6f else 1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Accent else Bg)
                        .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(8.dp))
                        .clickable(enabled = !saving) { onVerify(letter) }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

/** "data:image/png;base64,..." -> bitmap, or null if absent or malformed. */
private fun decodeDataUri(uri: String?): ImageBitmap? {
    val data = uri?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        val bytes = Base64.decode(data, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}
