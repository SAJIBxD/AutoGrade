package com.autograde.ui.assessment

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.ProgressBar
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberBg
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Track
import com.autograde.util.newCameraCapture
import com.autograde.util.uriToFile
import java.io.File

/**
 * OMR step 2 — the answer key. Two ways in, same editor:
 *  - tap the bubbles for each question (Option A), or
 *  - photograph/upload a filled key sheet and let the server extract the
 *    answers into the same editor, then correct anything it got wrong (Option B).
 * Lives in the flow's ViewModel, so edits survive going back. Each question is
 * single-choice: tapping a different bubble replaces the current answer, and
 * tapping the selected bubble again clears it.
 */
@Composable
fun AnswerKeyScreen(
    state: AssessmentUiState,
    onBack: () -> Unit,
    onQuestionCount: (Int) -> Unit,
    onAnswer: (index: Int, option: String) -> Unit,
    onPickKeyImage: (File) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val total = state.questionCount
    val answered = state.answeredCount

    // Extraction in progress, keyed off the message the ViewModel sets: it
    // announces "Uploading answer sheet photo…" first, then "Extracting answer key…".
    val extracting = state.message == "Extracting answer key…" ||
        state.message == "Uploading answer sheet photo…"
    // The two failure prefixes both come through `message`; render them as a banner.
    val errorText = when {
        state.message?.startsWith("Extraction failed") == true -> state.message
        state.message?.startsWith("Upload failed") == true -> state.message
        else -> null
    }

    // The arithmetic `validate_exam_ready` applies at scan-batch time, computed
    // from the step-1 form this flow owns: `mcq_mark × question_count > marks`.
    // Shown above the questions so a count past the total is caught here, not
    // three steps later on "Start Evaluation".
    val overTotal = state.gradingOverTotal

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val file = uri?.let { context.uriToFile(it, "omr_key") }
        if (file != null) onPickKeyImage(file)
    }

    // Path of the photo the camera app is writing. Saveable, because the camera
    // can push this activity out of memory before it returns.
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val photo = pendingPhoto?.let(::File)
        pendingPhoto = null
        when {
            photo == null -> Unit
            saved && photo.length() > 0 -> onPickKeyImage(photo)
            else -> photo.delete()
        }
    }
    val takePhoto: () -> Unit = {
        val (file, uri) = context.newCameraCapture()
        pendingPhoto = file.absolutePath
        try {
            camera.launch(uri)
        } catch (_: ActivityNotFoundException) {
            pendingPhoto = null
            Toast.makeText(context, "No camera app found on this device", Toast.LENGTH_SHORT).show()
        }
    }

    OmrFlowScaffold(
        title = "Answer key",
        step = 2,
        onBack = onBack,
        modifier = modifier,
        bottomBar = {
            PrimaryButton(
                when {
                    state.savingKey -> "Saving…"
                    overTotal -> "Fix the marks first"
                    state.answerKeyComplete -> "Confirm answer key"
                    else -> "${total - answered} question${if (total - answered == 1) "" else "s"} left"
                },
                Modifier.fillMaxWidth(),
                enabled = state.answerKeyComplete && !state.savingKey && !overTotal,
                onClick = onConfirm,
            )
        },
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                // A hard cap, not a nudge: with `mcq_mark × question_count` past the
                // exam total, no key saved here can ever grade — the server's
                // `validate_exam_ready` rejects the batch — so the "Confirm answer key"
                // button stays disabled until the teacher fixes it. Both sides are on
                // the fix path: raise the total on step 1, or cut the count here.
                if (overTotal) {
                    GradingMismatchBanner(message = state.gradingMismatchMessage())
                }
                QuestionCountCard(
                    count = total,
                    answered = answered,
                    onChange = onQuestionCount,
                )
            }
            item {
                KeySourceCard(
                    extracting = extracting,
                    hasExam = state.evaluation.examId != null,
                    onPickImage = { imagePicker.launch("image/*") },
                    onTakePhoto = takePhoto,
                )
            }
            errorText?.let { message ->
                item {
                    MessageBanner(message = message, isError = true)
                }
            }
            itemsIndexed(state.answerKey, key = { i, _ -> i }) { index, selected ->
                QuestionRow(
                    number = index + 1,
                    selected = selected,
                    onSelect = { onAnswer(index, it) },
                )
            }
        }
    }
}

/**
 * The Option B entry: pick or shoot a filled key sheet and the extracted
 * answers land in the editor below. Extraction needs the assessment to exist
 * (the endpoint is exam-scoped), so it's offered only from this point in the
 * flow — which is always after Step 1 succeeded.
 */
@Composable
private fun KeySourceCard(
    extracting: Boolean,
    hasExam: Boolean,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Fill it automatically", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                "Upload or photograph a filled-in key sheet and we'll read the answers into the editor below.",
                fontSize = 12.sp,
                color = Muted,
            )
        }
        if (extracting) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
                Text("Reading the key sheet…", fontSize = 13.sp, color = Muted)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentSoft)
                        .clickable(enabled = hasExam, onClick = onPickImage)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Upload photo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentSoft)
                        .clickable(enabled = hasExam, onClick = onTakePhoto)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Take photo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent)
                }
            }
        }
    }
}

@Composable
private fun QuestionCountCard(count: Int, answered: Int, onChange: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Questions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("$answered of $count answered", fontSize = 12.sp, color = Muted)
            }
            StepperButton("−", enabled = count > MIN_QUESTIONS) { onChange(count - 1) }
            Text(
                "$count",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier.width(44.dp),
                textAlign = TextAlign.Center,
            )
            StepperButton("+", enabled = count < MAX_QUESTIONS) { onChange(count + 1) }
        }
        ProgressBar(if (count == 0) 0f else answered / count.toFloat())
    }
}

/**
 * Warning band above the question list. Amber rather than the red
 * [MessageBanner] uses, because nothing has gone wrong yet — the count simply
 * passes what the exam total can hold, and there is a fix on either side of it.
 */
@Composable
private fun GradingMismatchBanner(message: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AmberBg)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, fontSize = 13.sp, color = AmberText)
    }
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (enabled) AccentSoft else Track)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (enabled) Accent else Muted)
    }
}

@Composable
private fun QuestionRow(
    number: Int,
    selected: List<String>,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, if (selected.isEmpty()) Line else AccentSoft, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Q$number",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected.isEmpty()) Muted else Ink,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OMR_OPTIONS.forEach { opt ->
                val isSelected = opt in selected
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Accent else Color.White)
                        .border(1.5.dp, if (isSelected) Accent else Line, CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(opt) }
                        .semantics {
                            this.selected = isSelected
                            contentDescription = "Question $number, option $opt"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        opt,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color.White else Ink,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun AnswerKeyPreview() {
    AutoGradeTheme {
        AnswerKeyScreen(
            state = AssessmentUiState(answerKey = List(10) { i -> if (i < 6) listOf(OMR_OPTIONS[i % 4]) else emptyList() }),
            onBack = {}, onQuestionCount = {}, onAnswer = { _, _ -> },
            onPickKeyImage = {}, onConfirm = {},
        )
    }
}
