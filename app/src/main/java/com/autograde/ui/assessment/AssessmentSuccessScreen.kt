package com.autograde.ui.assessment

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.CardShape
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Track
import com.autograde.ui.theme.Surface as SurfaceColor
import com.autograde.ui.theme.auroraBackground

/**
 * OMR step 4 — "Assessment created" success screen. Shown right after the
 * teacher finishes the template step (whether they confirmed a new
 * template, picked an existing one, or skipped the template and chose to
 * configure it later).
 *
 * The screen lists the freshly-created assessment's metadata and offers
 * two ways forward:
 *
 *  - "Upload answer sheets" — jump into the answer-sheet collection
 *    screen so the teacher can start the evaluation flow right away.
 *  - "Not now" — pop out of the whole OMR-flow nested graph; the
 *    assessment is preserved server-side and the teacher returns to the
 *    list / detail screen where they can upload answer sheets any time.
 *
 * Pure view: driven by [AssessmentUiState] and calling back up to the
 * navigation layer through [onUploadNow] / [onLater].
 */
@Composable
fun AssessmentSuccessScreen(
    state: AssessmentUiState,
    onBack: () -> Unit,
    onUploadNow: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppTopBar("Assessment created", onBack)
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Success heading: one quiet green check, a clear title, a short next-step line.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GreenBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", style = MaterialTheme.typography.titleLarge, color = GreenText)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Assessment saved",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink,
                    )
                    Text(
                        "Add sheets now or come back later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }

            // Metadata card: hairline rows instead of a label/value grid.
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                color = SurfaceColor,
                border = BorderStroke(1.dp, Line),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    MetadataRow(
                        label = "Assessment",
                        value = state.title.ifBlank { "Untitled" },
                        emphasize = true,
                    )
                    RowDivider()
                    MetadataRow(
                        label = "Subject",
                        value = state.subject.ifBlank { "—" },
                    )
                    RowDivider()
                    MetadataRow(
                        label = "Class",
                        value = state.className.ifBlank { "—" },
                    )
                    RowDivider()
                    MetadataRow(
                        label = "Questions",
                        value = state.questionCount.toString(),
                    )
                    RowDivider()
                    MetadataRow(
                        label = "Total marks",
                        value = state.totalMarks,
                    )
                    RowDivider()
                    MetadataRow(
                        label = "Template",
                        value = state.selectedTemplateName ?: "Not set",
                        muted = state.selectedTemplateName == null,
                    )
                }
            }
        }

        HorizontalDivider(color = Track)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PrimaryButton(
                "Upload answer sheets",
                Modifier.fillMaxWidth(),
                onClick = onUploadNow,
            )
            OutlineButton(
                "Not now",
                modifier = Modifier.fillMaxWidth(),
                onClick = onLater,
            )
        }
    }
}

/** One label/value line on the metadata card; [emphasize] renders the value heavier. */
@Composable
private fun MetadataRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
    muted: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.width(92.dp),
            maxLines = 1,
        )
        Text(
            value,
            style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = if (muted) Muted else Ink,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = Track, thickness = 1.dp)
}
