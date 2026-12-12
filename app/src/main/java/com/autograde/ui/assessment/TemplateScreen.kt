package com.autograde.ui.assessment

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.data.model.SheetTemplateDto
import com.autograde.data.model.StructureSummary
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.util.uriToFile
import java.io.File

/**
 * OMR step 3 — sheet template. Two paths:
 *
 *  1. Reuse an existing template — its layout was already validated. Selecting
 *     it lets the flow continue.
 *  2. Create one from a reference OMR sheet. Type a name, pick an image, and the
 *     ViewModel uploads the image then calls `POST /api/app/sheet-templates/`,
 *     which runs the server's whole OMR extraction and saves the template in
 *     that one call. There is no preview step to confirm: what the scanner
 *     detected is shown on the card afterwards, and the teacher re-scans with a
 *     different sheet if it isn't right.
 *
 * Leaving the step without a selection is also allowed ("Skip"): the assessment
 * is still created, and a template is auto-created from the first sheet when a
 * batch starts.
 *
 * Pure view: driven by [AssessmentUiState] and calling back up to the
 * ViewModel through plain function parameters, exactly like
 * [CreateAssessmentScreen] / [CollectSubmissionsScreen].
 *
 * - [onUploadTemplateImage] mirrors how `uploadQuestionImages` /
 *   `uploadSubmissions` use `FileRepository.uploadImage(file)`; the screen
 *   resolves a picked content:// uri to a cache file (like
 *   `CollectSubmissionsScreen` does with `context.uriToFile`) and hands it over.
 *   Progress lands in [AssessmentUiState.creatingTemplate], the saved row in
 *   [AssessmentUiState.createdTemplate].
 * - [onSelectExistingTemplate] wires to `AssessmentViewModel.setSelectedTemplate`.
 * - [onSkipTemplate] wires to `AssessmentViewModel.skipTemplate`.
 * - [onLoadExistingTemplates] triggers the caller to fetch `repo.listTemplates()`.
 */
@Composable
fun TemplateScreen(
    state: AssessmentUiState,
    existingTemplates: List<SheetTemplateDto> = emptyList(),
    onBack: () -> Unit,
    onDone: () -> Unit,
    onSkipTemplate: () -> Unit,
    onTemplateName: (String) -> Unit,
    onSelectExistingTemplate: (SheetTemplateDto) -> Unit,
    onUploadTemplateImage: (File, String) -> Unit,
    onLoadExistingTemplates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // The reference image the teacher picked, resolved to a cache copy.
    var pickedImage by remember { mutableStateOf<File?>(null) }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        // Mirror CollectSubmissionsScreen: copy the content:// uri into the
        // cache dir so it can be sent as a multipart body.
        val file = uri?.let { context.uriToFile(it, "omr_template") }
        pickedImage = file
        // Start the scan as soon as an image is picked — no separate "Scan"
        // step. The name in the field is used; blank means the ViewModel names
        // the template for this sheet, and picking another sheet re-runs it.
        file?.let { onUploadTemplateImage(it, state.selectedTemplateName ?: "") }
    }

    // A template can be continued once one is selected (existing or created).
    val canContinue = state.selectedTemplateId != null && state.selectedTemplateName != null

    LaunchedEffect(Unit) { onLoadExistingTemplates() }

    OmrFlowScaffold(
        title = "Sheet template",
        step = 3,
        onBack = onBack,
        modifier = modifier,
        subtitle = "Reuse a template you've already made, or create a new one from a reference OMR sheet.",
        bottomBar = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canContinue) {
                    PrimaryButton(
                        "Continue",
                        Modifier.fillMaxWidth(),
                        enabled = true,
                        onClick = onDone,
                    )
                } else {
                    // Skip is the secondary action, shown above the disabled
                    // primary button so the teacher can move on without
                    // selecting a template. Both share the same full-width
                    // button footprint so the bar reads as one block.
                    OutlineButton(
                        "Skip — auto detect template",
                        Modifier.fillMaxWidth(),
                        onClick = onSkipTemplate,
                    )
                    PrimaryButton(
                        "Pick a template to continue",
                        Modifier.fillMaxWidth(),
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            ExistingTemplatesSection(
                templates = existingTemplates,
                selectedId = state.selectedTemplateId,
                onSelect = onSelectExistingTemplate,
            )

            CreateTemplateSection(
                templateName = state.selectedTemplateName ?: "",
                pickedImage = pickedImage,
                creating = state.creatingTemplate,
                onTemplateName = onTemplateName,
                onPickImage = { imagePicker.launch("image/*") },
            )

            // Any message the ViewModel is still holding. Working indicators —
            // "Uploading reference sheet…", "Detecting the template…" — end with
            // an ellipsis and are already shown inline by the section above, so
            // they never become a banner. What's left is a failure or a
            // validation/blocker note, and [messageIsError] styles it.
            val message = state.message
            if (message != null && !message.endsWith("…")) {
                MessageBanner(message = message, isError = messageIsError(message))
            }

            if (canContinue) {
                // The freshly created row carries the structure; a reused
                // template carries it on its own list row instead.
                val selected = state.createdTemplate
                    ?: existingTemplates.firstOrNull { it.id == state.selectedTemplateId }
                SuccessCard(
                    name = state.selectedTemplateName ?: "Template",
                    structure = selected?.structureSummary,
                )
            }
        }
    }
}

// ============================================================================
// Create-template section
// ============================================================================

@Composable
private fun CreateTemplateSection(
    templateName: String,
    pickedImage: File?,
    creating: Boolean,
    onTemplateName: (String) -> Unit,
    onPickImage: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeader("Create a template", "Name it, then pick a reference OMR sheet to scan.")

        FieldLabel("Template name")
        OutlinedTextField(
            value = templateName,
            onValueChange = onTemplateName,
            singleLine = true,
            enabled = !creating,
            placeholder = { Text("e.g. OMR 40 — 4 options", color = Muted) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            shape = TemplateFieldShape,
            colors = templateFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        // Reference-image picker row.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, Line, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                pickedImage?.name ?: "No reference image picked yet",
                fontSize = 14.sp,
                color = if (pickedImage != null) Ink else Muted,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            PrimaryButton(
                if (creating) "Scanning…" else "Pick image",
                enabled = !creating,
                onClick = onPickImage,
            )
        }

        when {
            creating ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentSoft)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Accent,
                    )
                    Text(
                        "Detecting the template from your sheet… this can take a few seconds.",
                        fontSize = 13.sp,
                        color = Ink,
                    )
                }

            // Idle: the picker row above is the only affordance. Picking an
            // image runs the upload and the scan in one go — no separate
            // "Scan sheet" button, and no confirm step: the server saves the
            // template as soon as detection succeeds, and the card below shows
            // what it detected.
            else -> Unit
        }
    }
}

/**
 * Identity-region chips: how the sheet numbers its questions and how many digits
 * it reads for the roll and registration numbers. Those are the only detected
 * settings this app can still change (the patch route accepts `numbering`), and
 * they are what a misread sheet usually gets wrong.
 */
private fun StructureSummary.detectedChips(): List<String> {
    val chips = mutableListOf<String>()
    numbering?.takeIf { it.isNotBlank() }?.let { chips += "numbering: $it" }
    if (rollDigits > 0) chips += "roll $rollDigits"
    if (registrationDigits > 0) chips += "reg $registrationDigits"
    return chips
}

// ============================================================================
// Existing-templates section
// ============================================================================

@Composable
private fun ExistingTemplatesSection(
    templates: List<SheetTemplateDto>,
    selectedId: Int?,
    onSelect: (SheetTemplateDto) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            "Existing templates",
            if (templates.isEmpty()) "No templates yet — scan one above."
            else "${templates.size} available to reuse.",
        )
        if (templates.isEmpty()) {
            Text("Nothing here yet.", fontSize = 13.sp, color = Muted)
        } else {
            templates.forEach { dto ->
                val selected = dto.id == selectedId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) AccentSoft else Color.White)
                        .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(12.dp))
                        .clickable(onClick = { onSelect(dto) })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    dto.structureSummary?.let { s ->
                        Text(
                            "${s.questions} Q · ${s.firstQuestionOptions} opt · ${if (s.multipleChoice) "multi" else "single"}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Accent else Muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (selected) Color.White else Line)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            dto.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            maxLines = 1,
                        )
                        Text("Template #${dto.id}", fontSize = 12.sp, color = Muted)
                    }
                    if (selected) {
                        Text("✓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Accent)
                    }
                }
            }
        }
    }
}

// ============================================================================
// Success card
// ============================================================================

/**
 * What was selected, and — when the row carries a structure — what the scanner
 * detected in it. The server accepts 2..10 bubbles per question, so the options
 * wording says "each" only when every question has the same count.
 */
@Composable
private fun SuccessCard(
    name: String,
    structure: StructureSummary?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GreenBg)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("✓", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GreenText)
        Column(Modifier.weight(1f)) {
            Text(
                "Template selected: $name",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
            )
            structure?.let { s ->
                val counts = s.optionsPerQuestion
                val optionsText = when {
                    counts.isEmpty() -> ""
                    counts.distinct().size == 1 -> "${counts.first()} options each"
                    else -> "${counts.min()}–${counts.max()} options"
                }
                val summary = listOfNotNull(
                    if (s.questions > 0) "${s.questions} questions" else null,
                    optionsText.ifBlank { null },
                    if (s.multipleChoice) "multiple choice" else "single choice",
                ).joinToString(" · ")
                if (summary.isNotBlank()) {
                    Text(summary, fontSize = 12.sp, color = Muted)
                }
                val chips = s.detectedChips()
                if (chips.isNotEmpty()) {
                    Row(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        chips.forEach { label ->
                            Text(
                                label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GreenText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Shared bits
// ============================================================================

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(subtitle, fontSize = 12.sp, color = Muted)
    }
}

/**
 * Whether a leftover message should read as a failure. Everything the
 * ViewModel reports for this step on its own behalf is a failure; a blocker
 * such as "A sheet template is required…" is informational.
 */
private fun messageIsError(message: String): Boolean =
    message.startsWith("Failed to load templates") ||
        message.startsWith("Template name is too long") ||
        message.startsWith("We couldn't read that sheet") ||
        message.startsWith("You already have a template") ||
        message.startsWith("Template scanning is rate-limited") ||
        message.startsWith("The sheet scanner is unavailable") ||
        message.startsWith("Template creation failed") ||
        message.startsWith("Upload failed")

private val TemplateFieldShape = RoundedCornerShape(12.dp)

@Composable
private fun templateFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Line,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    errorContainerColor = Color.White,
    cursorColor = Accent,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
)

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun TemplateScreenPreview() {
    AutoGradeTheme {
        TemplateScreen(
            state = AssessmentUiState(
                selectedTemplateName = "OMR 40 — 4 options",
            ),
            existingTemplates = emptyList(),
            onBack = {},
            onDone = {},
            onSkipTemplate = {},
            onTemplateName = {},
            onSelectExistingTemplate = {},
            onUploadTemplateImage = { _, _ -> },
            onLoadExistingTemplates = {},
        )
    }
}
