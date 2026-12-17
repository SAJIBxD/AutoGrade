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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.autograde.R
import com.autograde.ui.assessment.UploadState
import com.autograde.ui.assessment.UploadedFile
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AccentSubtle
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
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.Track
import com.autograde.util.uriToFile
import java.io.File

// Shared shape / spacing tokens used across screens.
val CardShape = RoundedCornerShape(20.dp)
val FieldShape = RoundedCornerShape(14.dp)
val SmallShape = RoundedCornerShape(12.dp)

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
        modifier = modifier.height(54.dp),
        shape = FieldShape,
        contentPadding = PaddingValues(horizontal = 20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = Color.White,
            disabledContainerColor = Track,
            disabledContentColor = Muted,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
    ) {
        Text(
            text,
            color = if (enabled) Color.White else Muted,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
        )
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(54.dp),
        shape = FieldShape,
        contentPadding = PaddingValues(horizontal = 20.dp),
        border = BorderStroke(1.dp, Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Surface, contentColor = Ink),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

@Composable
fun ElCard(
    modifier: Modifier = Modifier,
    container: Color = Surface,
    border: Color = Line,
    padding: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = container,
        border = BorderStroke(1.dp, border),
        shadowElevation = 0.dp,
    ) {
        Column(Modifier.padding(padding.dp), content = content)
    }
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
        trackColor = Track,
    )
}

@Composable
fun RoundIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Surface),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = Ink,
            containerColor = Surface,
        ),
    ) {
        Icon(icon, contentDescription = desc, tint = Ink, modifier = Modifier.size(22.dp))
    }
}

/** Back arrow + title, the header used by every pushed screen. */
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
            letterSpacing = (-0.2).sp,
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
        "completed", "done", "ready", "graded" -> GreenBg to GreenText
        "processing", "uploading", "scanning", "pending" -> BlueBg to BlueText
        "review", "needs review", "reviewing" -> AmberBg to AmberText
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
        color = Muted,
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
            .clip(SmallShape)
            .background(if (isError) RedBg else GreenBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (isError) Icons.Filled.Warning else Icons.Filled.Info,
            contentDescription = null,
            tint = if (isError) RedText else GreenText,
            modifier = Modifier.size(18.dp),
        )
        Text(
            message,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = if (isError) RedText else GreenText,
        )
    }
}

/** Warning band for non-fatal notices (e.g. grading total mismatch). */
@Composable
fun WarningBanner(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(SmallShape)
            .background(AmberBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = AmberText,
            modifier = Modifier.size(18.dp),
        )
        Text(
            message,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = AmberText,
        )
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
            .clip(RoundedCornerShape(16.dp))
            .background(Surface)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .then(if (onPreview != null) Modifier.clickable(onClick = onPreview) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            previewUri != null -> AsyncImage(
                model = previewUri,
                contentDescription = file.localName,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentSoft),
                contentScale = ContentScale.Crop,
            )
            file.state == UploadState.UPLOADING -> Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(AccentSubtle),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
            }
            file.state == UploadState.ERROR -> Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(AmberBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Warning, null, tint = AmberText, modifier = Modifier.size(22.dp))
            }
            else -> Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(GreenBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = GreenText, modifier = Modifier.size(22.dp))
            }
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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        if (onRemove != null && file.state != UploadState.UPLOADING) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Overflow menu anchored to a three-dot button — the per-row "…" on a list card
 * and the one in a screen's top bar. [items] are (label, destructive, action)
 * triples; a destructive item is drawn in [RedText] so "Delete" never reads like
 * the item above it.
 */
@Composable
fun OverflowMenu(
    items: List<OverflowItem>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = "More options",
                tint = if (enabled) Muted else Track,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Surface),
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            item.label,
                            color = if (item.destructive) RedText else Ink,
                            fontWeight = if (item.destructive) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        item.onClick()
                    },
                )
            }
        }
    }
}

/** One entry of an [OverflowMenu]. [destructive] tints it as a removal action. */
data class OverflowItem(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
)

/**
 * Destructive confirmation. [confirmLabel] names the action ("Delete") rather
 * than saying "OK", so the button alone says what is about to happen.
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(body, fontSize = 14.sp, lineHeight = 20.sp, color = Muted) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = RedText, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Accent) }
        },
        containerColor = Surface,
    )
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
            .clip(CardShape)
            .background(Surface)
            .border(BorderStroke(1.dp, Line), CardShape)
            .padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_upload), null, tint = Accent, modifier = Modifier.size(26.dp))
        }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(subtitle, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = { launcher.launch(accept) },
            shape = SmallShape,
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
            .background(Color.Black.copy(alpha = 0.94f))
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
                .zIndex(2f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
        }
    }
}
