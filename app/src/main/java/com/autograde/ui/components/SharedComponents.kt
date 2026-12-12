package com.autograde.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import coil.compose.AsyncImage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.autograde.ui.assessment.UploadState
import com.autograde.ui.assessment.UploadedFile
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberBg
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.BlueBg
import com.autograde.ui.theme.BlueText
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedBg
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Track
import com.autograde.util.uriToFile
import java.io.File

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Accent)
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFC5CEC8)),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Ink)
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

@Composable
fun ElCard(
    modifier: Modifier = Modifier,
    container: Color = Color.White,
    border: Color = Line,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
fun ProgressBar(progress: Float) {
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp)),
        color = Accent,
        trackColor = Track
    )
}

@Composable
fun RoundIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .background(Track, CircleShape)
    ) { Icon(icon, contentDescription = desc, tint = Ink) }
}

/** Back arrow + centred title, the header used by every pushed screen. */
@Composable
fun AppTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Text(
            title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) trailing() else Spacer(Modifier.size(44.dp))
    }
}

/** Small pill used for Completed / Processing / Review states. */
@Composable
fun StatusChip(text: String, modifier: Modifier = Modifier) {
    val (bg, fg) = when (text.lowercase()) {
        "completed", "done", "ready" -> GreenBg to GreenText
        "processing", "uploading", "scanning" -> BlueBg to BlueText
        "review", "needs review" -> AmberBg to AmberText
        "failed", "rejected", "error" -> RedBg to RedText
        else -> AmberBg to AmberText
    }
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Section label above form fields. */
@Composable
fun FieldLabel(text: String, required: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text + if (required) " *" else "",
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = Ink,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

/**
 * Inline result banner for step operations — success in green, failure in red.
 * Callers pass [isError] explicitly; step screens that only have the ViewModel
 * `message` sniff its failure prefixes.
 */
@Composable
fun MessageBanner(message: String, isError: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isError) RedBg else GreenBg)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, fontSize = 13.sp, color = if (isError) RedText else GreenText)
    }
}

/**
 * One row in an uploaded-file list: thumbnail + name + size + state.
 * When [previewUri] is supplied the file shows an image thumbnail and the row
 * becomes tappable (via [onPreview]) to open a larger view. Shows a spinner
 * while uploading, an error line on failure, and an optional remove
 * affordance once the file is on the server.
 */
@Composable
fun UploadedFileRow(
    file: UploadedFile,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    previewUri: Uri? = null,
    onPreview: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .then(if (onPreview != null) Modifier.clickable(onClick = onPreview) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            previewUri != null -> AsyncImage(
                model = previewUri,
                contentDescription = file.localName,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AccentSoft),
                contentScale = ContentScale.Crop,
            )
            file.state == UploadState.UPLOADING -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Accent,
            )
            file.state == UploadState.ERROR -> Text("!", fontWeight = FontWeight.Bold, color = AmberText)
            else -> Text("✓", fontWeight = FontWeight.Bold, color = GreenText)
        }
        Column(Modifier.weight(1f)) {
            Text(
                file.localName,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when (file.state) {
                    UploadState.UPLOADING -> "Uploading…"
                    UploadState.ERROR -> file.error ?: "Upload failed"
                    else -> "${file.displaySize} · uploaded"
                },
                fontSize = 12.sp,
                color = if (file.state == UploadState.ERROR) AmberText else Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRetry != null && file.state == UploadState.ERROR) {
            Text(
                "Retry",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        if (onRemove != null && file.state != UploadState.UPLOADING) {
            Text(
                "✕",
                fontSize = 16.sp,
                color = Muted,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .padding(8.dp),
            )
        }
    }
}

/**
 * Dashed "choose file" drop zone. Opens the system document picker and hands
 * the resolved cache copy to [onPicked]; [accept] is the MIME filter.
 */
@Composable
fun FilePickerBox(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accept: String = "*/*",
    buttonLabel: String = "Choose File",
    onPicked: (File) -> Unit,
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            context.uriToFile(uri)?.let(onPicked)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(
                BorderStroke(2.dp, Line),
                RoundedCornerShape(16.dp),
            )
            .padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(com.autograde.ui.theme.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text("↑", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Accent)
        }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(subtitle, fontSize = 12.sp, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = { launcher.launch(accept) },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
        ) { Text(buttonLabel, fontWeight = FontWeight.SemiBold) }
    }
}

/**
 * Fullscreen, zoomable image preview. Tap the close button to dismiss;
 * pinch to zoom and drag to pan.
 *
 * [model] is passed straight to [AsyncImage], so it can be a local [Uri]
 * (from a cache file), a String URL, or a `RequestBuilder` — whichever the
 * caller has on hand for the sheet image.
 */
@Composable
fun SheetPreviewOverlay(model: Any?, onDismiss: () -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
            .zIndex(1f),
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                )
                .pointerInput(Unit) {
                    val minZoom = 0.5f
                    val maxZoom = 4f
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(minZoom, maxZoom)
                        val appliedZoom = newScale / scale
                        scale = newScale
                        if (appliedZoom != 1f) {
                            // Zoom around the center of the layout
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            offset = Offset(
                                cx - (cx - offset.x) * appliedZoom,
                                cy - (cy - offset.y) * appliedZoom,
                            )
                        }
                        offset = offset + pan
                    }
                },
        )

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .zIndex(2f),
        ) {
            Text("✕", fontSize = 22.sp, color = Color.White)
        }
    }
}
