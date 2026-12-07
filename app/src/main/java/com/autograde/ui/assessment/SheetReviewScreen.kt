package com.autograde.ui.assessment

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autograde.data.model.OmrQuestion
import com.autograde.ui.components.AppTopBar
import com.autograde.ui.components.StatusChip
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText

/** Human wording for the pipeline's review flags. */
private val flagLabels = mapOf(
    "multi_mark" to "More than one bubble filled",
    "ambiguous" to "Faint or partial mark",
    "low_confidence" to "Low confidence",
    "missing_bubbles" to "Some bubbles not found",
    "not_detected" to "Question not found on the sheet",
)

/**
 * One graded sheet. Flagged questions come first with the scanned crop, so the
 * teacher can confirm or correct the answer; each fix rescores the sheet.
 */
@Composable
fun SheetReviewScreen(
    state: SheetReviewState,
    onBack: () -> Unit,
    onVerify: (question: Int, selected: String?) -> Unit,
    onMessageShown: () -> Unit,
) {
    val sheet = state.omrSheet
    val result = sheet?.result
    var showAll by rememberSaveable { mutableStateOf(false) }
    val questions = result?.perQuestion.orEmpty()
    val flagged = questions.filter { it.flagged && !it.verified }
    val visible = if (showAll) questions else questions.filter { it.flagged }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { AppTopBar("Review sheet", onBack) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when {
                            sheet == null -> state.error?.let { "Couldn't load: $it" } ?: "Loading…"
                            !sheet.rollNo.isNullOrBlank() -> "Roll ${sheet.rollNo}"
                            else -> sheet.fileName ?: "Sheet ${sheet.id}"
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (sheet == null && state.error != null) RedText else Ink,
                    )
                    if (result != null) {
                        Text(
                            "${marks(result.total)} marks · ${pct(result.percentage)} · Grade ${result.grade ?: "–"}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        Text(
                            "${result.correct} correct · ${result.wrong} wrong · ${result.blank} blank" +
                                if (flagged.isNotEmpty()) " · ${flagged.size} to check" else " · all checked",
                            fontSize = 13.sp,
                            color = Muted,
                        )
                    }
                }
            }
            if (result != null) {
                item {
                    Text(
                        if (showAll) "Show flagged only" else "Show all ${questions.size} questions",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showAll = !showAll }
                            .padding(vertical = 6.dp),
                    )
                }
                if (visible.isEmpty()) {
                    item {
                        Text(
                            "No flagged answers on this sheet.",
                            fontSize = 13.sp,
                            color = Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                }
                items(visible, key = { it.q }) { q ->
                    QuestionCard(q, saving = state.saving == q.q, onVerify = { onVerify(q.q, it) })
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun QuestionCard(q: OmrQuestion, saving: Boolean, onVerify: (String?) -> Unit) {
    val crop = remember(q.crop) { decodeDataUri(q.crop) }
    val letters = q.options?.map { it.letter }?.takeIf { it.isNotEmpty() } ?: OMR_OPTIONS
    val answer = q.effective
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Q${q.q}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                "Read: ${answer ?: "blank"}" + (q.expected?.let { " · Key: $it" } ?: ""),
                fontSize = 13.sp,
                color = Muted,
                modifier = Modifier.weight(1f),
            )
            when {
                q.verified -> StatusChip("Done")
                q.flagged -> StatusChip("Review")
            }
            q.outcome?.let {
                Text(
                    when (it) { "correct" -> "✓"; "wrong" -> "✗"; else -> "–" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (it) { "correct" -> GreenText; "wrong" -> RedText; else -> Muted },
                )
            }
        }
        if (q.flagged && !q.verified) {
            q.flags.orEmpty().mapNotNull { flagLabels[it] }.takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), fontSize = 12.sp, color = RedText)
            }
        }
        if (crop != null) {
            Image(
                crop,
                contentDescription = "Scanned question ${q.q}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 80.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (letters + listOf<String?>(null)).forEach { letter ->
                val selected = q.verified && answer == letter
                Text(
                    letter ?: "Blank",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) Color.White else Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(if (letter == null) 1.6f else 1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Accent else Bg)
                        .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(8.dp))
                        .clickable(enabled = !saving) { onVerify(letter) }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

/** "data:image/png;base64,..." -> bitmap, or null if absent or malformed. */
private fun decodeDataUri(uri: String?): ImageBitmap? {
    val data = uri?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        val bytes = Base64.decode(data, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}
