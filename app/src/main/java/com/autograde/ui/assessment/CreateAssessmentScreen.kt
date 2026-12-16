package com.autograde.ui.assessment

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.R
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted

private val subjects = listOf("Operating System", "DBMS", "Discrete Math", "Data Structures")
private val classes = listOf("BSc 1st Year", "BSc 2nd Year", "BSc 3rd Year", "BSc Final Year")

/** OMR step 1 — exam details. */
@Composable
fun CreateAssessmentScreen(
    state: AssessmentUiState,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onTitle: (String) -> Unit,
    onSubject: (String) -> Unit,
    onClass: (String) -> Unit,
    onDate: (String) -> Unit,
    onExamYear: (String) -> Unit,
    onMarks: (String) -> Unit,
    onMessage: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Leaving step 1 ends the flow and discards it, so confirm if there's work to lose.
    var confirmDiscard by remember { mutableStateOf(false) }
    val requestBack = { if (state.hasProgress) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.hasProgress) { confirmDiscard = true }

    var pickingDate by remember { mutableStateOf(false) }

    OmrFlowScaffold(
        title = "New assessment",
        step = 1,
        onBack = requestBack,
        modifier = modifier,
        subtitle = "Exam details",
        bottomBar = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val continueEnabled = state.detailsValid && !state.creatingExam
                PrimaryButton(
                    "Continue",
                    Modifier.fillMaxWidth(),
                    enabled = continueEnabled,
                    onClick = onNext,
                )
            }
        },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // createExam failures come through as the raw API message; show it
            // near the form so "Continue" being disabled isn't the only signal.
            if (!state.creatingExam && state.message != null && state.evaluation.examId == null &&
                state.message != "Exam created"
            ) {
                MessageBanner(message = state.message, isError = true)
            }
            Labeled("Title") {
                OutlinedTextField(
                    value = state.title,
                    onValueChange = onTitle,
                    singleLine = true,
                    placeholder = { Text("e.g. Midterm — OS", color = Muted) },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    shape = FieldShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Labeled("Subject") {
                SubjectField(state.subject, subjects, onSubject, "e.g. Operating System")
            }
            Labeled("Class / batch") {
                SubjectField(state.className, classes, onClass, "e.g. BSc 3rd Year")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Labeled("Exam date", Modifier.weight(1f)) {
                    PickerField(state.examDate, onClick = { pickingDate = true })
                }
                Labeled("Exam year", Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = state.examYear,
                        onValueChange = onExamYear,
                        singleLine = true,
                        isError = state.examYear.trim().isEmpty(),
                        placeholder = { Text("e.g. 2026", color = Muted) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        shape = FieldShape,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Labeled("Total marks") {
                OutlinedTextField(
                    value = state.totalMarks,
                    onValueChange = onMarks,
                    singleLine = true,
                    // Decimal, matching detailsValid: `marks` is a DecimalField, so
                    // "30.5" is a perfectly valid total and must not read as an error.
                    isError = (state.totalMarks.toDoubleOrNull() ?: 0.0) <= 0.0,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    shape = FieldShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

        }
    }

    if (pickingDate) {
        ExamDatePicker(
            onPicked = { onDate(utcDateLabel(it)) },
            onDismiss = { pickingDate = false },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard assessment?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Your changes will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard", color = MaterialErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = Accent, fontWeight = FontWeight.SemiBold) }
            },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
        )
    }
}

private val FieldShape = RoundedCornerShape(12.dp)
private val MaterialErrorRed = Color(0xFFB3261E)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Line,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    errorContainerColor = Color.White,
    cursorColor = Accent,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
)

@Composable
private fun Labeled(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier) {
        FieldLabel(label)
        content()
    }
}

/** Looks like a text field, behaves like a button. */
@Composable
private fun PickerField(value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(FieldShape)
            .background(Color.White)
            .border(1.dp, Line, FieldShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value,
            fontSize = 16.sp,
            color = Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = Muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Free-text entry with a list of known values offered as a dropdown of
 * suggestions. The user types any value freely (including one not in the
 * list); tapping the field's ▾ opens the known list to pick from. Used for
 * Subject and Class / batch.
 */
@Composable
private fun SubjectField(
    value: String,
    suggestions: List<String>,
    onSubject: (String) -> Unit,
    placeholder: String,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = onSubject,
            singleLine = true,
            placeholder = { Text(placeholder, color = Muted) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            // Tapping the ▾ opens the known-subject suggestions.
            trailingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = "Suggestions",
                    tint = Muted,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { expanded = true },
                )
            },
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        // Tap the ▾ to reveal the known subjects as suggestions; picking one
        // fills the field with that value. The typed value is never cleared.
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Color.White),
        ) {
            suggestions.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option,
                            color = if (option == value) Accent else Ink,
                            fontWeight = if (option == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSubject(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamDatePicker(onPicked: (Long) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberDatePickerState()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let(onPicked)
                    onDismiss()
                },
                enabled = pickerState.selectedDateMillis != null,
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(pickerState)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun CreateAssessmentPreview() {
    AutoGradeTheme {
        CreateAssessmentScreen(
            state = AssessmentUiState(title = "Midterm — Operating System"),
            onBack = {}, onNext = {},
            onTitle = {}, onSubject = {}, onClass = {}, onDate = {}, onExamYear = {}, onMarks = {},
            onMessage = {},
        )
    }
}

