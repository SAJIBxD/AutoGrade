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
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import com.autograde.ui.theme.RedBg
import com.autograde.ui.theme.RedText

private val subjects = listOf("Operating System", "DBMS", "Discrete Math", "Data Structures")
private val classes = listOf("BSc 1st Year", "BSc 2nd Year", "BSc 3rd Year", "BSc Final Year")

/** OMR step — edit an existing exam. Mirrors [CreateAssessmentScreen] but loads
 * from an [ExamEditViewModel] and saves via its [ExamEditViewModel.save]. */
@Composable
fun EditExamScreen(
    viewModel: ExamEditViewModel,
    onBack: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    BackHandler(enabled = true) { confirmDiscard = true }
    val requestBack: () -> Unit = {
        val st = viewModel.state.value
        if (!st.loading && st.message?.startsWith("Saving") != true) {
            confirmDiscard = true
        }
    }

    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    var expandedSubject by remember { mutableStateOf(false) }
    var expandedClass by remember { mutableStateOf(false) }

    val state = viewModel.state.value

    OmrFlowScaffold(
        title = "Edit assessment",
        step = 1,
        onBack = requestBack,
        modifier = modifier,
        bottomBar = {
            PrimaryButton(
                when {
                    state.loading -> "Loading…"
                    state.message?.startsWith("Saving") == true -> "Saving…"
                    else -> "Save changes"
                },
                Modifier.fillMaxWidth(),
                enabled = !state.loading && state.message?.startsWith("Saving") != true,
                onClick = { viewModel.save(onSave) },
            )
        },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Load failures and save rejections both land on `message`; without this
            // the form just looks prefilled-with-blanks or silently unchanged.
            if (!state.loading && state.message != null && !state.message.startsWith("Saving")) {
                MessageBanner(message = state.message, isError = !state.message.startsWith("Exam updated"))
            }
            if (state.error != null) {
                MessageBanner(message = state.error, isError = true)
            }
            Labeled("Title") {
                OutlinedTextField(
                    value = state.title,
                    onValueChange = { viewModel.onTitle(it) },
                    singleLine = true,
                    enabled = !state.loading,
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
                DropdownField(
                    value = state.subject,
                    options = subjects,
                    onPick = { viewModel.onSubject(it) },
                    expanded = expandedSubject,
                    onExpandedChange = { expandedSubject = it },
                    enabled = !state.loading && !state.isLocked,
                )
            }
            Labeled("Class / batch") {
                DropdownField(
                    value = state.className,
                    options = classes,
                    onPick = { viewModel.onClass(it) },
                    expanded = expandedClass,
                    onExpandedChange = { expandedClass = it },
                    enabled = !state.loading && !state.isLocked,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Labeled("Exam date", Modifier.weight(1f)) {
                    PickerField(state.examDate, onClick = { pickingDate = true }, enabled = !state.loading)
                }
                Labeled("Exam year", Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = state.examYear,
                        onValueChange = { viewModel.onExamYear(it) },
                        singleLine = true,
                        enabled = !state.loading && !state.isLocked,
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

            Labeled("Exam time") {
                PickerField(state.examTime, onClick = { pickingTime = true }, enabled = !state.loading)
            }

            Labeled("Total marks") {
                OutlinedTextField(
                    value = state.totalMarks,
                    onValueChange = { viewModel.onMarks(it) },
                    singleLine = true,
                    enabled = !state.loading && !state.isLocked,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    shape = FieldShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Labeled("MCQ mark") {
                OutlinedTextField(
                    value = state.mcqMark,
                    onValueChange = { viewModel.onMcqMark(it) },
                    singleLine = true,
                    enabled = !state.loading && !state.isLocked,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    shape = FieldShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // `Exam.negative_marks` exists only on MCQ exams (a CheckConstraint in
            // app/models/exams.py, and ExamSerializer rejects it for any other type),
            // so a CQ exam shows no field for it rather than one that can't be saved.
            if (state.isMcq) {
                Labeled("Negative marks") {
                    OutlinedTextField(
                        value = state.negativeMarks,
                        onValueChange = { viewModel.onNegativeMarks(it) },
                        singleLine = true,
                        enabled = !state.loading && !state.isLocked,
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

            // Lock notice banner
            if (state.isLocked) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RedBg)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Some fields are locked after grading starts.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RedText,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (pickingDate) {
        ExamDatePicker(
            onPicked = { viewModel.onDate(ExamEditViewModel.utcToDisplay(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it)))) },
            onDismiss = { pickingDate = false },
        )
    }

    if (pickingTime) {
        ExamTimePicker(
            onPicked = { viewModel.onExamTime(it) },
            onDismiss = { pickingTime = false },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your changes will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard", color = MaterialErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = Accent) }
            },
            containerColor = Color.White,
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
private fun PickerField(value: String, onClick: () -> Unit, enabled: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(FieldShape)
            .background(if (enabled) Color.White else Line)
            .border(1.dp, Line, FieldShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value,
            fontSize = 16.sp,
            color = if (enabled) Ink else Muted,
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

@Composable
private fun DropdownField(
    value: String,
    options: List<String>,
    onPick: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Box {
        PickerField(value, onClick = { if (enabled) onExpandedChange(true) }, enabled = enabled)
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.background(Color.White),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option,
                            color = if (option == value) Accent else Ink,
                            fontWeight = if (option == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onPick(option)
                        onExpandedChange(false)
                    },
                    enabled = enabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamTimePicker(onPicked: (String) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberTimePickerState()
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp)) {
            TimePicker(pickerState)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = {
                    onPicked("%02d:%02d".format(pickerState.hour, pickerState.minute))
                    onDismiss()
                }) { Text("OK") }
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
private fun EditExamPreview() {
    AutoGradeTheme {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val vm = androidx.compose.runtime.remember {
            ExamEditViewModel(
                repo = com.autograde.data.AppRepository(
                    com.autograde.network.RetrofitProvider.createRetrofit(
                        com.autograde.data.local.TokenStore(ctx)
                    ).create(com.autograde.network.AppApi::class.java)
                ),
                examId = 1
            )
        }
        EditExamScreen(vm, onBack = {}, onSave = {})
    }
}