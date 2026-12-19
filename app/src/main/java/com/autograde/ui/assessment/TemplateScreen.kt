package com.autograde.ui.assessment

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.autograde.BuildConfig
import com.autograde.R
import com.autograde.data.model.SheetTemplateDto
import com.autograde.data.model.StructureSummary
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.ConfirmDialog
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.FieldShape
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.OverflowItem
import com.autograde.ui.components.OverflowMenu
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.components.SmallShape
import com.autograde.ui.components.TouchTarget
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.FieldCorner
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.Track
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
 * - [onDeleteTemplate] wires to `AssessmentViewModel.deleteTemplate` (after confirmation).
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
    onDeleteTemplate: (SheetTemplateDto) -> Unit,
    onUploadTemplateImage: (File, String) -> Unit,
    onLoadExistingTemplates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // The reference image the teacher picked, resolved to a cache copy.
    var pickedImage by remember { mutableStateOf<File?>(null) }
    // Full-screen zoom viewer for the picked template image.
    var showPickedPreview by remember { mutableStateOf(false) }
    // Template awaiting delete confirmation; held here so the dialog survives
    // the row disappearing once the server accepts.
    var pendingDelete by remember { mutableStateOf<SheetTemplateDto?>(null) }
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

    // A template can be continued once one is selected and has a name.
    val canContinue = state.selectedTemplateId != null && !state.selectedTemplateName.isNullOrBlank()

    LaunchedEffect(Unit) { onLoadExistingTemplates() }

    Box(Modifier.fillMaxSize()) {
    OmrFlowScaffold(
        title = "Sheet template",
        step = 3,
        onBack = onBack,
        modifier = modifier,
        subtitle = "Pick an existing template or scan a new one",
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
                    PrimaryButton(
                        "Select a template",
                        Modifier.fillMaxWidth(),
                        enabled = false,
                        onClick = {},
                    )
                    OutlineButton(
                        "Skip for now",
                        Modifier.fillMaxWidth(),
                        onClick = onSkipTemplate,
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
                deletingId = state.deletingTemplateId,
                onSelect = onSelectExistingTemplate,
                onDelete = { pendingDelete = it },
            )

            CreateTemplateSection(
                templateName = state.selectedTemplateName ?: "",
                pickedImage = pickedImage,
                creating = state.creatingTemplate,
                onTemplateName = onTemplateName,
                onPickImage = { imagePicker.launch("image/*") },
                onPreview = { showPickedPreview = true },
            )

            // Any message the ViewModel is still holding. Progress messages are
            // already shown inline by the section above, so they never become a
            // banner. What is left is a failure or a validation/blocker note.
            val message = state.message
            if (message != null && !message.progress) {
                MessageBanner(message = message.text, isError = message.isError)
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
        if (showPickedPreview && pickedImage != null) {
            SheetPreviewOverlay(model = pickedImage, onDismiss = { showPickedPreview = false })
        }
    }

    // `ConfirmDialog` fires onDismiss before onConfirm, so the target is
    // captured here rather than read back out of the nullable state.
    pendingDelete?.let { target ->
        ConfirmDialog(
            title = "Delete template?",
            body = "\"${target.name}\" will be removed from your saved templates. " +
                "Templates already used for grading can't be deleted.",
            confirmLabel = "Delete",
            onConfirm = { onDeleteTemplate(target) },
            onDismiss = { pendingDelete = null },
        )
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
    onPreview: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeader("New template", "Name it, then pick a sample OMR sheet")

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
            shape = FieldShape,
            colors = templateFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (pickedImage != null) {
            val previewShape = FieldCorner
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        contentDescription = "Template sample sheet",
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

        if (creating) {
            val shape = FieldShape
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Surface)
                    .border(1.dp, Line, shape)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Accent,
                )
                Column {
                    Text(
                        "Scanning sheet…",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                    )
                    if (pickedImage != null) {
                        Text(
                            pickedImage.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            val shape = FieldShape
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Surface)
                    .border(1.dp, Line, shape)
                    .clickable(onClick = onPickImage)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(SmallShape)
                        .background(if (pickedImage != null) AccentSoft else Track),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_upload),
                        contentDescription = null,
                        tint = if (pickedImage != null) Accent else Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        pickedImage?.name ?: "Choose a sheet image",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (pickedImage != null) "Tap to pick a different sheet" else "Photo or scan of a filled OMR sheet",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "Pick",
                    style = MaterialTheme.typography.labelLarge,
                    color = Accent,
                )
            }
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
    deletingId: Int?,
    onSelect: (SheetTemplateDto) -> Unit,
    onDelete: (SheetTemplateDto) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            "Saved templates",
            if (templates.isEmpty()) "None yet" else "${templates.size} available · tap a selected row to clear",
        )
        templates.forEach { dto ->
            val selected = dto.id == selectedId
            val shape = CardShape
            // The whole row is the tap target; selection is shown by the tinted
            // background and accent border (no radio/check control, since the
            // row toggles off on a second tap).
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected) AccentSoft else Surface)
                    .border(if (selected) 1.5.dp else 1.dp, if (selected) Accent else Line, shape)
                    .clickable(onClick = { onSelect(dto) })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TemplateThumbnail(imageUrl = dto.imageUrl)
                Column(Modifier.weight(1f)) {
                    Text(
                        dto.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        dto.structureSummary?.let { s ->
                            "${s.questions} Q · ${s.firstQuestionOptions} opt · #${dto.id}"
                        } ?: "#${dto.id}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (deletingId == dto.id) {
                    Box(Modifier.size(TouchTarget), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Accent,
                        )
                    }
                } else {
                    OverflowMenu(
                        items = listOf(
                            OverflowItem(
                                "Delete",
                                destructive = true,
                                onClick = { onDelete(dto) },
                            ),
                        ),
                        // The ViewModel drops a second delete while one is in
                        // flight; dimming the menu shows that instead of a dead tap.
                        enabled = deletingId == null,
                    )
                }
            }
        }
    }
}

/**
 * Small preview of the template's reference sheet on the left of a saved row.
 * [SheetTemplateDto.imageUrl] is a relative `/media/…` path; resolve it against
 * the API base (full URLs pass through untouched). Falls back to a neutral
 * placeholder tile when the row has no image or it can't load.
 */
@Composable
private fun TemplateThumbnail(imageUrl: String?) {
    val shape = SmallShape
    val url = absoluteImageUrl(imageUrl)
    Box(
        Modifier
            .size(width = 44.dp, height = 56.dp)
            .clip(shape)
            .background(Bg)
            .border(1.dp, Line, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = "Template sheet",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_tab_assessments),
                contentDescription = null,
                tint = Muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun absoluteImageUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.startsWith("http://") || value.startsWith("https://")) return value
    return BuildConfig.BASE_URL.trimEnd('/') + (if (value.startsWith("/")) value else "/$value")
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
    val shape = CardShape
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface)
            .border(1.dp, Line, shape)
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(GreenBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = GreenText, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Selected · $name",
                style = MaterialTheme.typography.titleSmall,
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
                    Text(summary, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                val chips = s.detectedChips()
                if (chips.isNotEmpty()) {
                    Row(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        chips.forEach { label ->
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Muted,
                                modifier = Modifier
                                    .clip(SmallShape)
                                    .background(Track)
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
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}


@Composable
private fun templateFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Line,
    focusedContainerColor = Surface,
    unfocusedContainerColor = Surface,
    errorContainerColor = Surface,
    cursorColor = Accent,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
)

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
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
            onDeleteTemplate = {},
            onUploadTemplateImage = { _, _ -> },
            onLoadExistingTemplates = {},
        )
    }
}
