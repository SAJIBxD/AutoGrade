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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Track
import com.autograde.ui.theme.RedText
import com.autograde.ui.components.PrimaryButton
import kotlinx.coroutines.delay

/** Stage labels shown before the first poll returns (mirrors backend pipeline.STAGES). */
private val fallbackStages = listOf(
    "Upload & scan",
    "Validation & preprocessing",
    "Registration",
    "Field detection",
    "Bubble recognition",
    "Ambiguity & confidence",
    "Answer matching & scoring",
    "Result generation",
    "Storage & analytics",
)

private data class StageRow(val label: String, val status: String, val detail: String?)

/**
 * OMR step 4 — server-side grading progress, polled from the job endpoint.
 * Back is disabled while the job runs; when it finishes the screen moves on
 * to the submissions list by itself. On failure it offers a retry.
 */
@Composable
fun ProcessingScreen(
    evaluation: EvaluationState,
    sheetCount: Int,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onDone: (assessmentId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val failed = evaluation.error != null
    // Leaving mid-run is pointless (the server keeps going); allow it only on failure.
    BackHandler(enabled = !failed) { }
    BackHandler(enabled = failed, onBack = onBack)

    val latestOnStart by rememberUpdatedState(onStart)
    LaunchedEffect(Unit) { latestOnStart() }

    val job = evaluation.job
    val total = job?.sheetsTotal?.takeIf { it > 0 } ?: sheetCount
    val stageCount = job?.stages?.size?.takeIf { it > 0 } ?: fallbackStages.size
    // Progress = finished stages, plus the share of sheets through the current one.
    val progress = when {
        job == null -> 0f
        job.status == "done" -> 1f
        else -> {
            val doneStages = job.stages.orEmpty().count { it.status == "done" }
            val running = job.stages.orEmpty().any { it.status == "running" }
            val within = if (running && total > 0) job.sheetsDone.toFloat() / total else 0f
            ((doneStages + within) / stageCount).coerceIn(0f, 0.99f)
        }
    }
    val animated by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(400),
        label = "progress",
    )

    val rows = job?.stages?.takeIf { it.isNotEmpty() }?.map {
        StageRow(it.name ?: "Stage ${it.index}", it.status ?: "pending", it.detail)
    } ?: fallbackStages.map { StageRow(it, "pending", null) }

    val latestOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(evaluation.done, evaluation.assessmentId) {
        val id = evaluation.assessmentId
        if (evaluation.done && id != null) {
            delay(600)
            latestOnDone(id)
        }
    }

    val headline = when {
        failed -> "Stopped"
        evaluation.done -> "Done"
        evaluation.submitting || job == null -> "Starting…"
        job.status == "queued" -> "Queued…"
        else -> "${job.sheetsDone} / $total sheets"
    }

    OmrFlowScaffold(
        title = "Evaluating sheets",
        step = 4,
        onBack = if (failed) onBack else null,
        modifier = modifier,
        bottomBar = {
            if (failed) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        evaluation.error ?: "",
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
            } else {
                Text(
                    "Grading runs on the server. Results open automatically when it finishes.",
                    fontSize = 13.sp,
                    color = Muted,
                    lineHeight = 18.sp,
                )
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

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { step ->
                    val done = step.status == "done"
                    val active = step.status == "running"
                    val error = step.status == "error"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AccentSoft else Color.White)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        done -> GreenText
                                        error -> RedText
                                        active -> Accent
                                        else -> Line
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (done || error) {
                                Text(
                                    if (done) "✓" else "!",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Text(
                            step.label,
                            fontSize = 14.sp,
                            fontWeight = if (done || active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (done || active) Ink else Muted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            when {
                                active && job != null -> "${job.sheetsDone}/$total"
                                done || error -> step.detail.orEmpty()
                                else -> ""
                            },
                            fontSize = 12.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                    }
                }
            }
        }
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
            onBack = {},
            onDone = {},
        )
    }
}
