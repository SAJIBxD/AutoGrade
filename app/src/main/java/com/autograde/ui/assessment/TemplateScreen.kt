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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.autograde.BuildConfig
import com.autograde.R
import com.autograde.data.model.SheetTemplateDto
import com.autograde.data.model.StructureSummary
import com.autograde.ui.components.FieldLabel
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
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
    // Full-screen zoom viewer for the picked template image.
    var showPickedPreview by remember { mutableStateOf(false) }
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
                onSelect = onSelectExistingTemplate,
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
            shape = TemplateFieldShape,
            colors = templateFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (pickedImage != null) {
            val previewShape = RoundedCornerShape(12.dp)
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
                        contentDescription = "Template sample sheet",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                    )
                }
                Text(
                    "Tap the preview to view it full screen",
                    fontSize = 11.sp,
                    color = Muted,
                )
            }
        }

        if (creating) {
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color.White)
                    .border(1.dp, Line, shape)
                    .padding(14.dp),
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
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                    )
                    if (pickedImage != null) {
                        Text(
                            pickedImage.name,
                            fontSize = 12.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color.White)
                    .border(1.dp, Line, shape)
                    .clickable(onClick = onPickImage)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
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
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (pickedImage != null) "Tap to pick a different sheet" else "Photo or scan of a filled OMR sheet",
                        fontSize = 12.sp,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "Pick",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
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
    onSelect: (SheetTemplateDto) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            "Saved templates",
            if (templates.isEmpty()) "None yet" else "${templates.size} available",
        )
        templates.forEach { dto ->
            val selected = dto.id == selectedId
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected) AccentSoft.copy(alpha = 0.55f) else Color.White)
                    .border(1.dp, if (selected) Accent.copy(alpha = 0.5f) else Line, shape)
                    .clickable(onClick = { onSelect(dto) })
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TemplateThumbnail(imageUrl = dto.imageUrl)
                Column(Modifier.weight(1f)) {
                    Text(
                        dto.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        dto.structureSummary?.let { s ->
                            "${s.questions} Q · ${s.firstQuestionOptions} opt · #${dto.id}"
                        } ?: "#${dto.id}",
                        fontSize = 12.sp,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) Accent else Color.Transparent)
                        .border(1.5.dp, if (selected) Accent else Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Text("✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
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
    val shape = RoundedCornerShape(8.dp)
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
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, Line, shape)
            .padding(14.dp),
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
            Text("✓", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GreenText)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Selected · $name",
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
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        chips.forEach { label ->
                            Text(
                                label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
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
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(subtitle, fontSize = 12.sp, color = Muted)
    }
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
            onUploadTemplateImage = { _, _ -> },
            onLoadExistingTemplates = {},
        )
    }
}
