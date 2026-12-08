package com.autograde.ui.assessment

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.components.PrimaryButton
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Track
import kotlinx.coroutines.delay

/**
 * OMR step 5 — server-side grading progress, polled from the batch endpoint.
 * The backend only reports overall counters (total / processed / flagged /
 * failed) and a status string, so this screen shows exactly those — no
 * invented pipeline stages. Back is disabled while the batch runs; when it
 * finishes with flagged sheets the screen offers review, and on a clean "done"
 * it moves on to the results by itself.
 */
@Composable
fun ProcessingScreen(
    evaluation: EvaluationState,
    sheetCount: Int,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onReview: (sheetId: Int) -> Unit,
    onBack: () -> Unit,
    onDone: (assessmentId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val batch = evaluation.batch
    val total = batch?.totalSheets?.takeIf { it > 0 } ?: sheetCount
    val processed = batch?.processedCount ?: 0
    val flaggedCount = batch?.flaggedCount ?: 0
    val failedCount = batch?.failedCount ?: 0
    val failed = evaluation.hasError
    val cleanDone = evaluation.done
    // A flagged sheet parks its batch as a plain "done" (no failed sheets), so
    // the review affordance must key off the flagged count, not just the
    // done_with_errors batch status.
    val needsReview = evaluation.doneWithErrors || flaggedCount > 0
    // Leaving mid-run is pointless (the server keeps going); allow it only on failure.
    BackHandler(enabled = !failed) { }
    BackHandler(enabled = failed, onBack = onBack)

    val latestOnStart by rememberUpdatedState(onStart)
    LaunchedEffect(Unit) { latestOnStart() }

    // The batch endpoint only reports a total and a processed count, so the ring
    // reflects how many sheets have made it through the whole pipeline.
    val sheetProgress = if (total > 0) (processed.toFloat() / total).coerceIn(0f, 1f) else 0f
    val progress = when {
        cleanDone || failed -> 1f
        else -> sheetProgress.coerceAtMost(0.99f)
    }
    val animated by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(400),
        label = "progress",
    )

    // Auto-advance only on a clean finish with nothing flagged; flagged or
    // errored batches stop here so the teacher can review before results.
    val latestOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(cleanDone, flaggedCount, evaluation.examId) {
        val id = evaluation.examId
        if (cleanDone && flaggedCount == 0 && id != null) {
            delay(600)
            latestOnDone(id)
        }
    }

    val headline = when {
        failed -> "Stopped"
        cleanDone -> "Done"
        needsReview -> "Done with flags"
        evaluation.stalled -> "Paused"
        evaluation.submitting || batch == null -> "Starting…"
        else -> "$processed / $total sheets"
    }

    val firstFlaggedSheet = evaluation.flaggedSheetIds.firstOrNull()

    OmrFlowScaffold(
        title = "Evaluating sheets",
        step = 5,
        onBack = if (failed) onBack else null,
        modifier = modifier,
        bottomBar = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    needsReview -> {
                        Text(
                            "$flaggedCount sheet${if (flaggedCount == 1) "" else "s"} need review",
                            fontSize = 13.sp,
                            color = RedText,
                            lineHeight = 18.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(
                                "Review now",
                                Modifier.weight(1f),
                                enabled = firstFlaggedSheet != null,
                                onClick = { firstFlaggedSheet?.let(onReview) },
                            )
                            PrimaryButton(
                                "View results",
                                Modifier.weight(1f),
                                enabled = evaluation.examId != null,
                                onClick = { onDone(evaluation.examId ?: 0) },
                            )
                        }
                    }
                    failed -> {
                        Text(
                            evaluation.error ?: "Some sheets could not be graded",
                            fontSize = 13.sp,
                            color = RedText,
                            lineHeight = 18.sp,
                        )
                        PrimaryButton(
                            if (evaluation.submitting) "Retrying…" else "Try again",
                            Modifier.fillMaxWidth(),
                            enabled = !evaluation.submitting,
                            onClick = onRetry,
                        )
                    }
                    evaluation.stalled -> {
                        Text(
                            "Connection to the server was lost mid-run. The batch keeps going on the server — resume polling or try again.",
                            fontSize = 13.sp,
                            color = Muted,
                            lineHeight = 18.sp,
                        )
                        PrimaryButton(
                            "Resume",
                            Modifier.fillMaxWidth(),
                            onClick = onStart,
                        )
                    }
                    else -> {
                        Text(
                            "Grading runs on the server. Results open automatically when it finishes.",
                            fontSize = 13.sp,
                            color = Muted,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        },
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 14.dp.toPx()
                        val inset = stroke / 2
                        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                        drawArc(
                            Track, 0f, 360f, false,
                            Offset(inset, inset), arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                        drawArc(
                            Accent, -90f, 360f * animated, false,
                            Offset(inset, inset), arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${(animated * 100).toInt()}%",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Ink,
                        )
                        Text(headline, fontSize = 13.sp, color = Muted)
                    }
                }
            }

            // Only the counters the batch endpoint actually reports.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CounterTile("Total", total, Modifier.weight(1f))
                CounterTile("Processed", processed, Modifier.weight(1f))
                CounterTile("Flagged", flaggedCount, Modifier.weight(1f))
                CounterTile("Failed", failedCount, Modifier.weight(1f))
            }

            if ((cleanDone || needsReview) && flaggedCount == 0 && failedCount == 0) {
                Text(
                    "All sheets graded — results are ready.",
                    fontSize = 13.sp,
                    color = GreenText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** A real counter from the batch DTO — label + value. */
@Composable
private fun CounterTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value.toString(),
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = when (label) {
                "Flagged" -> if (value > 0) RedText else Muted
                "Failed" -> if (value > 0) RedText else Muted
                else -> Ink
            },
        )
        Text(label, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
@Composable
private fun ProcessingPreview() {
    AutoGradeTheme {
        ProcessingScreen(
            evaluation = EvaluationState(),
            sheetCount = 60,
            onStart = {},
            onRetry = {},
            onReview = {},
            onBack = {},
            onDone = {},
        )
    }
}
