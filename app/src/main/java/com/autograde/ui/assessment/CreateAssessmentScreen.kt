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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.autograde.R
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.DialogCancelButton
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.DialogDestructiveButton
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface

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
    onMessage: (UiMessage?) -> Unit,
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
        subtitle = "Basics, schedule and total marks",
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
            val message = state.message
            if (!state.creatingExam && message != null && !message.progress && state.evaluation.examId == null) {
                MessageBanner(message = message.text, isError = message.isError)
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
            title = { Text("Discard assessment?", style = MaterialTheme.typography.titleMedium) },
            text = { Text("Your changes will be lost.", style = MaterialTheme.typography.bodyMedium, color = Muted) },
            confirmButton = {
                DialogDestructiveButton(label = "Discard", onClick = {
                    confirmDiscard = false
                    onBack()
                })
            },
            dismissButton = {
                DialogCancelButton(label = "Keep editing", onClick = { confirmDiscard = false })
            },
            containerColor = Surface,
            shape = CardShape,
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Line,
    focusedContainerColor = Surface,
    unfocusedContainerColor = Surface,
    errorContainerColor = Surface,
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
            .background(Surface)
            .border(1.dp, Line, FieldShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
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
            modifier = Modifier.background(Surface),
        ) {
            suggestions.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option,
                            style = if (option == value) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                            color = if (option == value) Accent else Ink,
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

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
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

