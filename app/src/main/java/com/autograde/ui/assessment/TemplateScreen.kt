package com.autograde.ui.assessment

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.data.model.SheetTemplateDto
import com.autograde.data.model.StructureSummary
import com.autograde.data.model.TemplatePreviewDto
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
import com.autograde.ui.theme.RedText
import com.autograde.util.uriToFile
import java.io.File

/**
 * OMR step 3 — sheet template. Three paths, in order of preference:
 *
 *  1. Pick an existing template — its layout was validated earlier; selecting
 *     it auto-selects it and lets the flow continue.
 *  2. Create a new one from a reference OMR sheet. Pick an image, then the
 *     ViewModel uploads it and calls the non-persisting preview endpoint so
 *     the teacher sees the detected grid (question count, option count, roll
 *     & registration digits, numbering, the aligned reference PNG) before
 *     confirming. Confirming persists a [SheetTemplateDto] and selects it;
 *     "Re-scan" discards the preview and lets the teacher pick a different
 *     image.
 *  3. "Configure later" — leave the template step without a selection. The
 *     assessment is still created; the template can be configured any time
 *     before a batch is started.
 *
 * Pure view: driven by [AssessmentUiState] and calling back up to the
 * ViewModel through plain function parameters, exactly like
 * [CreateAssessmentScreen] / [CollectSubmissionsScreen].
 *
 * - [onUploadTemplateImage] mirrors how `uploadQuestionImages` /
 *   `uploadSubmissions` use `FileRepository.uploadImage(file)`; the screen
 *   resolves a picked content:// uri to a cache file (like
 *   `CollectSubmissionsScreen` does with `context.uriToFile`) and hands it to
 *   this callback. The caller uploads the image and triggers the preview
 *   endpoint; the resulting [TemplatePreviewDto] arrives via
 *   [AssessmentUiState.templatePreview] and [AssessmentUiState.previewingTemplate].
 * - [onConfirmTemplate] wires to `AssessmentViewModel.confirmTemplatePreview`.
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
    onConfirmTemplate: (String) -> Unit,
    onClearPreview: () -> Unit,
    onLoadExistingTemplates: () -> Unit,
    onMessage: (String?) -> Unit,
    /**
     * Optional: when non-null, the screen shows a "Use the sheet you just
     * uploaded" row that triggers auto-creation of a template from the first
     * uploaded sheet. Set on the OMR-upload path only — the create-then-evaluate
     * flow has no sheets uploaded yet at the template step.
     */
    onAutoCreateTemplate: (() -> Unit)? = null,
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
        // Start scanning as soon as an image is picked — no separate "Scan"
        // step. Use the current template name; the teacher can rename later
        // via the "Re-scan" path if they want a different label.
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
                previewing = state.previewingTemplate,
                preview = state.templatePreview,
                onTemplateName = onTemplateName,
                onPickImage = { imagePicker.launch("image/*") },
                onUploadTemplateImage = { file, name -> onUploadTemplateImage(file, name) },
                onConfirmTemplate = onConfirmTemplate,
                onClearPreview = onClearPreview,
            )

            // Upload-only affordance: use the first sheet the teacher just
            // uploaded as the reference and auto-create a template. Hidden on
            // the create-flow template step (no sheets are uploaded yet there).
            if (onAutoCreateTemplate != null && state.sheetImageIds.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentSoft)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "Use the sheet you just uploaded",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        Text(
                            "Auto-scan the first sheet to draft a template you can rename or replace.",
                            fontSize = 12.sp,
                            color = Muted,
                        )
                    }
                    PrimaryButton(
                        "Auto-create",
                        modifier = Modifier.padding(start = 12.dp),
                        enabled = !state.creatingBatch,
                        onClick = onAutoCreateTemplate,
                    )
                }
            }

            // Only this step's own messages: template-creation status is
            // handled above (spinner / failed row / success card). Transient
            // messages from earlier steps — e.g. "Answer key saved" — must
            // not resurface here.
            val templateStepMessage = when {
                state.message?.startsWith("Template creation failed") == true -> state.message
                state.message?.startsWith("Template preview failed") == true -> state.message
                state.message?.startsWith("Failed to load templates") == true -> state.message
                state.message?.startsWith("Upload failed") == true -> state.message
                // Catch-all: show any other persistent message (e.g. "A sheet
                // template is required…" from the OMR-upload flow) so the
                // teacher knows why they can't proceed.
                state.message?.endsWith("…") == false -> state.message
                else -> null
            }
            if (templateStepMessage != null) {
                MessageBanner(templateStepMessage)
            }

            if (canContinue) {
                SuccessCard(
                    name = state.selectedTemplateName ?: "Template",
                    structure = state.createdTemplate?.structureSummary,
                    templateId = state.selectedTemplateId,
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
    previewing: Boolean,
    preview: TemplatePreviewDto?,
    onTemplateName: (String) -> Unit,
    onPickImage: () -> Unit,
    onUploadTemplateImage: (File, String) -> Unit,
    onConfirmTemplate: (String) -> Unit,
    onClearPreview: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeader("Create a template", "Name it, then pick a reference OMR sheet to scan.")

        FieldLabel("Template name")
        OutlinedTextField(
            value = templateName,
            onValueChange = onTemplateName,
            singleLine = true,
            enabled = !previewing,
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
                if (previewing) "Scanning…" else "Pick image",
                enabled = !previewing,
                onClick = onPickImage,
            )
        }

        when {
            previewing ->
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
                        "Scanning your sheet… this can take a few seconds.",
                        fontSize = 13.sp,
                        color = Ink,
                    )
                }

            preview != null ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TemplatePreviewCard(preview)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            "Confirm & save",
                            Modifier.weight(1f),
                            enabled = templateName.isNotBlank(),
                            onClick = { onConfirmTemplate(templateName) },
                        )
                        OutlineButton(
                            "Re-scan",
                            modifier = Modifier.weight(1f),
                            onClick = onClearPreview,
                        )
                    }
                }

            // Idle: the picker row above is the only affordance. Picking an
            // image auto-starts the scan — no separate "Scan sheet" button.
            else -> Unit
        }
    }
}

/**
 * The teacher's confirmation view for a freshly scanned reference sheet: the
 * aligned PNG plus a row of detected-structure chips. [preview.compatible]
 * reflects whether the detected layout matches the current exam's settings.
 */
@Composable
private fun TemplatePreviewCard(preview: TemplatePreviewDto) {
    val structure = preview.structureSummary

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Detected from your reference sheet",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Muted,
        )

        val bitmap = remember(preview.referencePng) {
            decodeReferencePng(preview.referencePng)
        }
        bitmap?.let { bmp ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Line, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Aligned OMR reference sheet",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
            }
        }

        structure?.let { s ->
            val chips = s.detectedChips()
            if (chips.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { label ->
                        Text(
                            label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(GreenBg)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            val compatibleNote = when {
                !preview.compatible -> "Detected layout does not match this exam — verify before confirming."
                else -> "Detected layout matches this exam's settings."
            }
            Text(
                compatibleNote,
                fontSize = 12.sp,
                color = if (preview.compatible) GreenText else RedText,
            )
        }
    }
}

/** Compact chip labels for the teacher: question count, option count, roll/registration digits. */
private fun StructureSummary.detectedChips(): List<String> {
    val chips = mutableListOf<String>()
    if (questions > 0) chips += "$questions Q"
    val opts = firstQuestionOptions
    if (opts > 0) chips += "$opts opt"
    if (rollDigits > 0) chips += "roll $rollDigits"
    if (registrationDigits > 0) chips += "reg $registrationDigits"
    return chips
}

/** "data:image/png;base64,..." -> bitmap, or null if absent or malformed. */
private fun decodeReferencePng(uri: String?): ImageBitmap? {
    val data = uri?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        val bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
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
        message.startsWith("Template preview failed") ||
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
            onSkipTemplate = {},
            onTemplateName = {},
            onSelectExistingTemplate = {},
            onUploadTemplateImage = { _, _ -> },
            onConfirmTemplate = {},
            onClearPreview = {},
            onLoadExistingTemplates = {},
            onMessage = {},
        )
    }
}
