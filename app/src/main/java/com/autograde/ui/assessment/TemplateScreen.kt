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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.data.model.SheetTemplateDto
import com.autograde.data.model.StructureSummary
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedBg
import com.autograde.ui.theme.RedText
import com.autograde.util.uriToFile
import java.io.File

/**
 * OMR step 3 — sheet template. Pick an existing template to reuse, or create a
 * new one from a reference OMR sheet image (a single synchronous create call;
 * the screen shows one spinner for it, no multi-stage progress UI).
 *
 * Pure view: driven by [AssessmentUiState] and calling back up to the
 * ViewModel through plain function parameters, exactly like
 * [CreateAssessmentScreen] / [CollectSubmissionsScreen]. It does not hold a
 * ViewModel reference.
 *
 * - [onCreateTemplate] wires to `AssessmentViewModel.createTemplate(name, imageId)`.
 *   The caller performs the reference-image upload first (via
 *   [onUploadTemplateImage]) and passes the returned server image id here.
 *   Creating auto-selects the new template, so `selectedTemplateId` is set on
 *   success and [createdTemplate] carries its [StructureSummary] for the
 *   success card.
 * - [onSelectExistingTemplate] wires to `AssessmentViewModel.setSelectedTemplate`.
 * - [onUploadTemplateImage] mirrors how `uploadQuestionImages` /
 *   `uploadSubmissions` use `FileRepository.uploadImage(file)`; the screen
 *   resolves a picked content:// uri to a cache file (like
 *   `CollectSubmissionsScreen` does with `context.uriToFile`) and hands it to
 *   this callback. On success the caller sets a "Creating template…" message,
 *   which is what drives the spinner in [TemplateScreen].
 * - [onLoadExistingTemplates] triggers the caller to fetch `repo.listTemplates()`.
 */
@Composable
fun TemplateScreen(
    state: AssessmentUiState,
    existingTemplates: List<SheetTemplateDto> = emptyList(),
    onBack: () -> Unit,
    onDone: () -> Unit,
    onTemplateName: (String) -> Unit,
    onCreateTemplate: (name: String, imageId: Int) -> Unit,
    onSelectExistingTemplate: (SheetTemplateDto) -> Unit,
    onUploadTemplateImage: (File, String, (name: String, imageId: Int) -> Unit) -> Unit,
    onLoadExistingTemplates: () -> Unit,
    onMessage: (String?) -> Unit,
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
    }

    // The ViewModel drives these two flags via state.message:
    //  - "Creating template…" while the synchronous create call is in flight.
    //  - "Template creation failed…" on its error branch.
    val creating = state.message?.startsWith("Creating template") == true
    val failed = state.message?.startsWith("Template creation failed") == true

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
            PrimaryButton(
                when {
                    canContinue -> "Continue"
                    else -> "Pick a template to continue"
                },
                Modifier.fillMaxWidth(),
                enabled = canContinue,
                onClick = onDone,
            )
        },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            CreateTemplateSection(
                templateName = state.selectedTemplateName ?: "",
                pickedImage = pickedImage,
                creating = creating,
                failed = failed,
                onTemplateName = onTemplateName,
                onPickImage = { imagePicker.launch("image/*") },
                onUploadTemplateImage = { file, name, create -> onUploadTemplateImage(file, name, create) },
                onCreateTemplate = onCreateTemplate,
                onMessage = onMessage,
            )

            // Only this step's own messages: template-creation status is
            // handled above (spinner / failed row / success card). Transient
            // messages from earlier steps — e.g. "Answer key saved" — must
            // not resurface here.
            val templateStepMessage = when {
                state.message?.startsWith("Template creation failed") == true -> state.message
                state.message?.startsWith("Failed to load templates") == true -> state.message
                state.message?.startsWith("Upload failed") == true -> state.message
                else -> null
            }
            if (templateStepMessage != null && !creating) {
                MessageBanner(templateStepMessage)
            }

            if (canContinue) {
                SuccessCard(
                    name = state.selectedTemplateName ?: "Template",
                    structure = state.createdTemplate?.structureSummary,
                    templateId = state.selectedTemplateId,
                )
            }

            ExistingTemplatesSection(
                templates = existingTemplates,
                selectedId = state.selectedTemplateId,
                onSelect = onSelectExistingTemplate,
            )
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
    failed: Boolean,
    onTemplateName: (String) -> Unit,
    onPickImage: () -> Unit,
    onUploadTemplateImage: (File, String, (name: String, imageId: Int) -> Unit) -> Unit,
    onCreateTemplate: (name: String, imageId: Int) -> Unit,
    onMessage: (String?) -> Unit,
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
            PrimaryButton("Choose image", enabled = !creating, onClick = onPickImage)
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
                        "Creating template… this can take a few seconds.",
                        fontSize = 13.sp,
                        color = Ink,
                    )
                }

            failed ->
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
                        "Try a different reference image",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RedText,
                        modifier = Modifier.weight(1f),
                    )
                }

            else ->
                PrimaryButton(
                    "Upload & create",
                    Modifier.fillMaxWidth(),
                    enabled = pickedImage != null && templateName.isNotBlank(),
                    onClick = {
                        pickedImage?.let { file -> onUploadTemplateImage(file, templateName) { _, _ -> } }
                    },
                )
        }
    }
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
            if (templates.isEmpty()) "No templates yet — create one above."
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
                            "${s.questions} Q · ${s.firstQuestionOptions} opt · ${if (s.hasMultipleChoice) "multi" else "single"}",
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

@Composable
private fun SuccessCard(
    name: String,
    structure: StructureSummary?,
    templateId: Int?,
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
                Text(
                    "${s.questions} questions · ${s.firstQuestionOptions} options each · " +
                        "${if (s.hasMultipleChoice) "multiple choice" else "single choice"}",
                    fontSize = 12.sp,
                    color = Muted,
                )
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

@Composable
private fun MessageBanner(message: String) {
    val isError = message.startsWith("Template creation failed") ||
        message.startsWith("Extraction failed") ||
        message.startsWith("Upload failed")
    com.autograde.ui.components.MessageBanner(message = message, isError = isError)
}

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
            onTemplateName = {},
            onCreateTemplate = { _, _ -> },
            onSelectExistingTemplate = {},
            onUploadTemplateImage = { _, _, _ -> },
            onLoadExistingTemplates = {},
            onMessage = {},
        )
    }
}
