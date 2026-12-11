package com.autograde.ui.assessment

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.OutlineButton
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenBg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted

/**
 * OMR step 4 — "Assessment created" success screen. Shown right after the
 * teacher finishes the template step (whether they confirmed a new
 * template, picked an existing one, or skipped the template and chose to
 * configure it later).
 *
 * The screen lists the freshly-created assessment's metadata and offers
 * two ways forward:
 *
 *  - "Upload OMR sheets now" — jump into the answer-sheet collection
 *    screen so the teacher can start the evaluation flow right away.
 *  - "I'll do it later" — pop out of the whole OMR-flow nested graph; the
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
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Header block: mirrors OmrFlowScaffold's top region (20dp side gutters,
        // 12dp top, 14dp spacing) so this screen lines up with the OMR-flow
        // screens that use the scaffold.
        Column(
            Modifier
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppTopBar("Assessment created", onBack)
        }

        // Scrollable body — same 20dp side gutters as the scaffold.
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Success indicator — a green checkmark + a one-line confirmation
            // that the assessment is saved server-side.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GreenBg)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(GreenText.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GreenText)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Assessment saved",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                    )
                    Text(
                        "You can upload answer sheets now, or come back to them later.",
                        fontSize = 12.sp,
                        color = Muted,
                    )
                }
            }

            // Metadata card: name, subject/class, question count, total marks,
            // and the template selection (if any).
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Line, RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetadataRow(
                    label = "Assessment",
                    value = state.title.ifBlank { "Untitled" },
                    bold = true,
                )
                MetadataRow(
                    label = "Subject",
                    value = state.subject.ifBlank { "—" },
                )
                MetadataRow(
                    label = "Class",
                    value = state.className.ifBlank { "—" },
                )
                MetadataRow(
                    label = "Questions",
                    value = state.questionCount.toString(),
                )
                MetadataRow(
                    label = "Total marks",
                    value = state.totalMarks,
                )
                MetadataRow(
                    label = "Template",
                    value = state.selectedTemplateName
                        ?: "Not configured — you can set it up any time before evaluation.",
                    muted = state.selectedTemplateName == null,
                )
            }
        }

        // Fixed bottom bar — same look as OmrFlowScaffold's (divider + 20dp
        // horizontal padding, 12dp vertical).
        HorizontalDivider(color = Line)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                "Upload OMR sheets now",
                Modifier.fillMaxWidth(),
                onClick = onUploadNow,
            )
            OutlineButton(
                "I'll do it later",
                modifier = Modifier.fillMaxWidth(),
                onClick = onLater,
            )
        }
    }
}

/** One label/value line on the metadata card; [bold] renders the value heavier. */
@Composable
private fun MetadataRow(
    label: String,
    value: String,
    bold: Boolean = false,
    muted: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Muted,
            modifier = Modifier
                .width(96.dp)
                .padding(top = 1.dp),
            maxLines = 1,
        )
        Text(
            value,
            fontSize = if (bold) 15.sp else 14.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (muted) Muted else Ink,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
        )
    }
}
