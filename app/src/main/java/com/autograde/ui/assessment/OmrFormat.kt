package com.autograde.ui.assessment

import com.autograde.data.model.OmrAssessment
import java.util.Locale

/** Chip text for an assessment row; matches [com.autograde.ui.components.StatusChip]'s colours. */
fun OmrAssessment.statusLabel(): String = when (status) {
    "processing" -> "Processing"
    "failed" -> "Failed"
    else -> if ((counts?.needsReview ?: 0) > 0) "Review" else "Completed"
}

/** "BSc 3rd Year · 24 of 30 graded" */
fun OmrAssessment.metaLine(): String {
    val c = counts
    val progress = when {
        c == null || c.sheets == 0 -> "No sheets"
        status == "processing" -> "${c.processed} of ${c.sheets} graded"
        c.rejected > 0 -> "${c.processed} graded · ${c.rejected} rejected"
        else -> "${c.processed} sheet${if (c.processed == 1) "" else "s"} graded"
    }
    return listOf(className, progress).filterNot { it.isNullOrBlank() }.joinToString(" · ")
}

/** "BSc 3rd Year · Nov 6, 2026" */
fun subtitleOf(className: String?, examDate: String?): String =
    listOf(className, examDate).filterNot { it.isNullOrBlank() }.joinToString(" · ")

/** 83.6 -> "83.6%", 90.0 -> "90%" */
fun pct(value: Double): String =
    if (value % 1.0 == 0.0) "${value.toInt()}%" else String.format(Locale.US, "%.1f%%", value)

/** Marks without a pointless ".0". */
fun marks(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
