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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.autograde.R
import com.autograde.ui.assessment.UploadState
import com.autograde.ui.assessment.UploadedFile
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberBg
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.CardCorner
import com.autograde.ui.theme.FieldCorner
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedBg
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Surface as SurfaceColor
import com.autograde.ui.theme.TileCorner
import com.autograde.ui.theme.Track
import com.autograde.util.uriToFile
import java.io.File

// Shared shape tokens used across screens (aliases of the theme's corner scale).
val CardShape = CardCorner
val FieldShape = FieldCorner
val SmallShape = TileCorner

/** Height of a full-width primary or outline button. */
val ButtonHeight = 52.dp

/** Comfortable minimum touch target for icon-only controls. */
val TouchTarget = 48.dp

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(ButtonHeight),
        shape = FieldCorner,
        contentPadding = PaddingValues(horizontal = 20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = Color.White,
            disabledContainerColor = Track,
            disabledContentColor = Muted,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(text, style = MaterialTheme.typography.titleSmall, color = Color.White)
        }
    }
}

@Composable
fun OutlineButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(ButtonHeight),
        shape = FieldCorner,
        contentPadding = PaddingValues(horizontal = 20.dp),
        border = BorderStroke(1.dp, Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SurfaceColor,
            contentColor = Ink,
            disabledContainerColor = Track,
            disabledContentColor = Muted,
        ),
    ) { Text(text, style = MaterialTheme.typography.titleSmall) }
}

/** White card with a hairline border. The one card style in the app. */
@Composable
fun ElCard(
    modifier: Modifier = Modifier,
    container: Color = SurfaceColor,
    border: Color = Line,
    padding: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = CardCorner,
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
            .height(6.dp)
            .clip(RoundedCornerShape(50)),
        color = Accent,
        trackColor = Track,
    )
}

@Composable
fun RoundIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(TouchTarget)
            .clip(CircleShape)
            .border(1.dp, Line, CircleShape),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = Ink,
            containerColor = SurfaceColor,
        ),
    ) {
        Icon(icon, contentDescription = desc, tint = Ink, modifier = Modifier.size(20.dp))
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = Ink,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) trailing() else Spacer(Modifier.size(TouchTarget))
    }
}

/**
 * Quiet status marker: a small colored dot and a muted label. Only the dot
 * carries the state's colour; the label stays neutral so a list never turns
 * into a row of coloured badges.
 */
@Composable
fun StatusChip(text: String, modifier: Modifier = Modifier) {
    val dot = when (text.lowercase()) {
        "completed", "done", "ready", "graded" -> GreenText
        "processing", "uploading", "scanning", "pending" -> Accent
        "review", "needs review", "reviewing" -> AmberText
        "details incomplete", "needs completion", "incomplete" -> AmberText
        "failed", "rejected", "error" -> RedText
        else -> Muted
    }
    Row(
        modifier = modifier.padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            maxLines = 1,
        )
    }
}

/** Section label above form fields. */
@Composable
fun FieldLabel(text: String, required: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text + if (required) " *" else "",
        style = MaterialTheme.typography.labelMedium,
        color = Muted,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

/** Quiet section heading used above groups of rows and cards. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = Ink,
        modifier = modifier,
    )
}

/** Thin hairline divider between rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Track),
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
            .clip(FieldCorner)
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
            style = MaterialTheme.typography.bodySmall,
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
            .clip(FieldCorner)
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
            style = MaterialTheme.typography.bodySmall,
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
            .clip(FieldCorner)
            .background(SurfaceColor)
            .border(1.dp, Line, FieldCorner)
            .then(if (onPreview != null) Modifier.clickable(onClick = onPreview) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val thumb = Modifier
            .size(48.dp)
            .clip(TileCorner)
        when {
            previewUri != null -> AsyncImage(
                model = previewUri,
                contentDescription = file.localName,
                modifier = thumb.background(Track),
                contentScale = ContentScale.Crop,
            )
            file.state == UploadState.UPLOADING -> Box(
                thumb.background(AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
            }
            file.state == UploadState.ERROR -> Box(
                thumb.background(AmberBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Warning, null, tint = AmberText, modifier = Modifier.size(20.dp))
            }
            else -> Box(
                thumb.background(GreenBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = GreenText, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                file.localName,
                style = MaterialTheme.typography.titleSmall,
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
                style = MaterialTheme.typography.labelSmall,
                color = if (file.state == UploadState.ERROR) AmberText else Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRetry != null && file.state == UploadState.ERROR) {
            Text(
                "Retry",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Accent,
                modifier = Modifier
                    .clip(TileCorner)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        if (onRemove != null && file.state != UploadState.UPLOADING) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(TouchTarget),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Overflow menu anchored to a three-dot button — the per-row "…" on a list row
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
            modifier = Modifier.size(TouchTarget),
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
            modifier = Modifier.background(SurfaceColor),
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (item.destructive) RedText else Ink,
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

// Dialog action buttons. Keep every confirm/cancel/discard dialog on these so
// the colors and weights match across screens.

/** Dismissing action, e.g. "Cancel". */
@Composable
fun DialogCancelButton(label: String = "Cancel", onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Muted)
    }
}

/** Action that throws away work, e.g. "Discard". */
@Composable
fun DialogDestructiveButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = RedText)
    }
}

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
        shape = CardCorner,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, color = Ink) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = Muted) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, style = MaterialTheme.typography.labelLarge, color = RedText)
            }
        },
        dismissButton = {
            DialogCancelButton(onClick = onDismiss)
        },
        containerColor = SurfaceColor,
    )
}

/**
 * "Choose file" drop zone. Opens the system document picker and hands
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
            .clip(CardCorner)
            .background(SurfaceColor)
            .border(BorderStroke(1.dp, Line), CardCorner)
            .padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(FieldCorner)
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_upload), null, tint = Accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { launcher.launch(accept) },
            shape = FieldCorner,
            contentPadding = PaddingValues(horizontal = 20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White, disabledContainerColor = Track),
        ) { Text(buttonLabel, style = MaterialTheme.typography.titleSmall, color = Color.White) }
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
