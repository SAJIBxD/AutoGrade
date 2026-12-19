package com.autograde.ui.assessment

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.autograde.R
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.ProgressBar
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.components.WarningBanner
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.FieldCorner
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.Track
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

    // Extraction in progress, set by the ViewModel as a progress message.
    val extracting = state.message?.progress == true
    // Camera-launch failures stay on this screen; ViewModel failures come through `message`.
    var cameraError by remember { mutableStateOf<String?>(null) }
    val errorText = cameraError ?: state.message?.takeIf { it.isError }?.text
    // Most recent key sheet picked on this screen, kept only to show its preview
    // in the card (tap opens the full-screen zoomable view).
    var pickedKey by remember { mutableStateOf<File?>(null) }
    var showKeyPreview by remember { mutableStateOf(false) }

    // The arithmetic `validate_exam_ready` applies at scan-batch time, computed
    // from the step-1 form this flow owns: `mcq_mark × question_count > marks`.
    // Shown above the questions so a count past the total is caught here, not
    // three steps later on "Start Evaluation".
    val overTotal = state.gradingOverTotal

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val file = uri?.let { context.uriToFile(it, "omr_key") }
        if (file != null) {
            pickedKey = file
            onPickKeyImage(file)
        }
    }

    // Path of the photo the camera app is writing. Saveable, because the camera
    // can push this activity out of memory before it returns.
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val photo = pendingPhoto?.let(::File)
        pendingPhoto = null
        when {
            photo == null -> Unit
            saved && photo.length() > 0 -> {
                pickedKey = photo
                onPickKeyImage(photo)
            }
            else -> photo.delete()
        }
    }
    val takePhoto: () -> Unit = {
        cameraError = null
        val (file, uri) = context.newCameraCapture()
        pendingPhoto = file.absolutePath
        try {
            camera.launch(uri)
        } catch (_: ActivityNotFoundException) {
            pendingPhoto = null
            cameraError = "No camera app found on this device"
        }
    }

    Box(Modifier.fillMaxSize()) {
    OmrFlowScaffold(
        title = "Answer key",
        step = 2,
        onBack = onBack,
        modifier = modifier,
        bottomBar = {
            PrimaryButton(
                when {
                    state.savingKey -> "Saving…"
                    overTotal -> "Fix marks first"
                    state.answerKeyComplete -> "Save & continue"
                    else -> "${total - answered} left"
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
                    WarningBanner(message = state.gradingMismatchMessage())
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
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
                    pickedImage = pickedKey,
                    onPreview = { showKeyPreview = true },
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
        if (showKeyPreview && pickedKey != null) {
            SheetPreviewOverlay(model = pickedKey, onDismiss = { showKeyPreview = false })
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
    pickedImage: File?,
    onPreview: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
) {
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
        Column {
            Text("Auto-fill from a key sheet", style = MaterialTheme.typography.titleSmall, color = Ink)
            Text(
                "Upload or take a photo",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
            )
        }
        if (pickedImage != null) {
            val previewShape = FieldCorner
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(previewShape)
                        .background(Bg)
                        .border(1.dp, Line, previewShape)
                        .clickable(onClick = onPreview),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = pickedImage,
                        contentDescription = "Key sheet photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                    )
                }
                Text(
                    "Tap the preview to view it full screen",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                )
            }
        }
        if (extracting) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
                Text("Reading key sheet…", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SourceAction(
                    iconRes = R.drawable.ic_upload,
                    label = "Upload photo",
                    enabled = hasExam,
                    onClick = onPickImage,
                    modifier = Modifier.weight(1f),
                )
                SourceAction(
                    iconRes = R.drawable.ic_camera,
                    label = "Take photo",
                    enabled = hasExam,
                    onClick = onTakePhoto,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SourceAction(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(FieldShape)
            .background(if (enabled) AccentSoft else Track)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (enabled) Accent else Muted,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) Accent else Muted,
        )
    }
}

@Composable
private fun QuestionCountCard(count: Int, answered: Int, onChange: (Int) -> Unit) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Questions", style = MaterialTheme.typography.titleSmall, color = Ink)
                Text("$answered of $count answered", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            StepperButton("−", enabled = count > MIN_QUESTIONS) { onChange(count - 1) }
            Text(
                "$count",
                style = MaterialTheme.typography.titleLarge,
                color = Accent,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.Center,
            )
            StepperButton("+", enabled = count < MAX_QUESTIONS) { onChange(count + 1) }
        }
        ProgressBar(if (count == 0) 0f else answered / count.toFloat())
    }
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (enabled) AccentSoft else Track)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = if (enabled) Accent else Muted)
    }
}

@Composable
private fun QuestionRow(
    number: Int,
    selected: List<String>,
    onSelect: (String) -> Unit,
) {
    val answered = selected.isNotEmpty()
    val shape = FieldShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface)
            .border(1.dp, if (answered) Accent.copy(alpha = 0.4f) else Line, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Q$number",
            style = MaterialTheme.typography.labelLarge,
            color = if (answered) Ink else Muted,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OMR_OPTIONS.forEach { opt ->
                val isSelected = opt in selected
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Accent else Surface)
                        .border(1.dp, if (isSelected) Accent else Line, CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(opt) }
                        .semantics {
                            this.selected = isSelected
                            contentDescription = "Question $number, option $opt"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        opt,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) Color.White else Ink,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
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
