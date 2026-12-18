package com.autograde.ui.assessment

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.R
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.components.SheetPreviewOverlay
import com.autograde.ui.components.UploadedFileRow
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.util.newCameraCapture
import com.autograde.util.uriToFile
import java.io.File

/** Answer sheets are photographed or uploaded images (the image endpoint). */
private val SHEET_MIME_TYPES = arrayOf("image/*")

/**
 * OMR step 4 — collect student answer sheets by taking photos or uploading
 * images. Each sheet uploads individually; failed rows can be retried or
 * removed. "Start Evaluation" is only offered once every added sheet is on
 * the server, so repeated taps can't duplicate the batch.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectSubmissionsScreen(
    state: AssessmentUiState,
    onBack: () -> Unit,
    onUpload: (List<File>) -> Unit,
    onRemove: (id: Long) -> Unit,
    onRetry: (id: Long) -> Unit,
    onStartEvaluation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val multiPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val files = uris.mapNotNull { context.uriToFile(it, "omr_submission") }
        if (files.isNotEmpty()) onUpload(files)
    }

    // Path of the photo the camera app is writing. Saveable, because the camera
    // can push this activity out of memory before it returns.
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val photo = pendingPhoto?.let(::File)
        pendingPhoto = null
        when {
            photo == null -> Unit
            saved && photo.length() > 0 -> onUpload(listOf(photo))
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

    val ready = state.uploadedSubmissions
    val failed = state.failedSubmissions.size
    var previewUri by remember { mutableStateOf<Uri?>(null) }
    OmrFlowScaffold(
        title = "Answer sheets",
        step = 5,
        onBack = onBack,
        modifier = modifier,
        subtitle = "Add filled OMR sheets",
        bottomBar = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (failed > 0) {
                    MessageBanner(
                        message = "$failed sheet${if (failed == 1) "" else "s"} failed to upload",
                        isError = true,
                    )
                }
                cameraError?.let { MessageBanner(message = it, isError = true) }
                state.message?.takeIf { !it.progress }?.let { msg ->
                    MessageBanner(message = msg.text, isError = msg.isError)
                }
                PrimaryButton(
                    when {
                        state.creatingBatch -> "Evaluating…"
                        state.uploadsInFlight -> "Uploading $ready/${state.submissions.size}…"
                        ready > 0 && ready == state.submissions.size ->
                            "Start evaluation · $ready sheet${if (ready == 1) "" else "s"}"
                        ready > 0 -> "Uploading $ready/${state.submissions.size}…"
                        else -> "Add sheets"
                    },
                    Modifier.fillMaxWidth(),
                    enabled = state.allSheetsUploaded && !state.uploadsInFlight && !state.creatingBatch,
                    onClick = onStartEvaluation,
                )
            }
        },
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SourceCard(
                        iconRes = R.drawable.ic_camera,
                        title = "Camera",
                        subtitle = "One sheet per photo",
                        onClick = takePhoto,
                        modifier = Modifier.weight(1f),
                    )
                    SourceCard(
                        iconRes = R.drawable.ic_upload,
                        title = "Upload",
                        subtitle = "Pick images",
                        onClick = { multiPicker.launch(SHEET_MIME_TYPES) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (state.submissions.isEmpty()) {
                item {
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Color.White)
                            .border(1.dp, Line, shape)
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "No sheets yet",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        Text(
                            "Take a photo or pick images to add answer sheets.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = Muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                item {
                    Text(
                        "$ready of ${state.submissions.size} uploaded",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Muted,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                items(state.submissions, key = { it.id }) { file ->
                    val preview = file.localPath?.let { path ->
                        val f = File(path)
                        if (f.exists()) Uri.fromFile(f) else null
                    }
                    UploadedFileRow(
                        file,
                        modifier = Modifier.animateItemPlacement(),
                        onRemove = { onRemove(file.id) },
                        onRetry = { onRetry(file.id) },
                        previewUri = preview,
                        onPreview = if (preview != null) { { previewUri = preview } } else null,
                    )
                }
            }
        }
    }

    // Fullscreen zoomable preview overlay
    previewUri?.let { uri ->
        SheetPreviewOverlay(model = uri, onDismiss = { previewUri = null })
    }
}

@Composable
private fun SourceCard(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(iconRes), contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
        }
        Column {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(subtitle, fontSize = 12.sp, color = Muted)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
@Composable
private fun CollectSubmissionsPreview() {
    AutoGradeTheme {
        CollectSubmissionsScreen(
            state = AssessmentUiState(
                submissions = listOf(
                    UploadedFile("sheet_001.jpg", "1.8 MB", UploadState.DONE, 31, id = 1),
                    UploadedFile("sheet_002.jpg", "1.6 MB", UploadState.UPLOADING, id = 2),
                    UploadedFile("sheet_003.jpg", "1.4 MB", UploadState.ERROR, error = "timed out", id = 3),
                ),
            ),
            onBack = {}, onUpload = {}, onRemove = {}, onRetry = {}, onStartEvaluation = {},
        )
    }
}
