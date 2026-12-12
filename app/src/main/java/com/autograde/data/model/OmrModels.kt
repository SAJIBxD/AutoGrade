package com.autograde.data.model

import com.google.gson.annotations.SerializedName

/**
 * UI state models the screens render. Nothing here is a response body: the app talks
 * to /api/app/ only (see [com.autograde.network.AppApi]), and
 * [com.autograde.ui.assessment.DrfToUiMappers] builds these from those DTOs.
 * Only fields a screen actually reads are kept — a field no screen reads is a bug
 * waiting to be mistaken for server data.
 */

data class OmrCounts(
    val sheets: Int = 0,
    val processed: Int = 0,
    /** Sheets that failed, plus sheets the teacher discarded. */
    val rejected: Int = 0,
    @SerializedName("needs_review") val needsReview: Int = 0,
)

/** One assessment card, built from [ExamDto] plus that exam's upload batches. */
data class OmrAssessment(
    val id: Int,
    val title: String? = null,
    @SerializedName("class_name") val className: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    /** "processing" | "completed" | "failed" */
    val status: String? = null,
    val counts: OmrCounts? = null,
    /** How many upload batches this exam has. 0 while the batches are unknown. */
    @SerializedName("batch_count") val batchCount: Int = 0,
)

/** The header the submissions and result screens show. Sheet rows come from `state.sheets`. */
data class OmrAssessmentDetail(
    val id: Int,
    val title: String? = null,
    @SerializedName("class_name") val className: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
)

/**
 * Tallies for one sheet. The server sends no per-sheet summary — the mapper counts these
 * out of the sheet's student answers.
 */
data class OmrResultSummary(
    val total: Double = 0.0,
    val correct: Int = 0,
    val wrong: Int = 0,
    val blank: Int = 0,
    val percentage: Double = 0.0,
    val grade: String? = null,
    @SerializedName("needs_review_count") val needsReviewCount: Int = 0,
    val perQuestion: List<OmrQuestion>? = null,
)

/** One bubble the scanner filled on a flagged question. */
data class OmrOption(
    val letter: String,
)

/**
 * One question row of the review screen: the exam's answer key joined to that sheet's
 * answer for the same question number.
 */
data class OmrQuestion(
    val q: Int,
    val options: List<OmrOption>? = null,
    /** What the scan read. */
    val selected: String? = null,
    val multi: Boolean = false,
    /** Why this question needs the teacher. */
    val flags: List<String>? = null,
    val flagged: Boolean = false,
    /** The key's answer, when the exam is keyed. */
    val expected: String? = null,
    /** "correct" | "wrong" | "blank" | null (unkeyed) */
    val outcome: String? = null,
    val verified: Boolean = false,
    /** The teacher's confirmed choice, kept separate so the scan read is never lost. */
    @SerializedName("verified_selected") val verifiedSelected: String? = null,
) {
    /** The answer that counts: the teacher's pick once verified. */
    val effective: String? get() = if (verified) verifiedSelected else selected
}

/** One answer sheet row. */
data class OmrSheet(
    val id: Int,
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("roll_no") val rollNo: String? = null,
    /**
     * "pending" | "processed" | "needs_review" | "rejected". The first three are the server's
     * own statuses; "rejected" is the UI's label for both failed sheets and sheets the teacher
     * discarded.
     */
    val status: String? = null,
    /** Why the sheet was rejected, from the server's error_message. */
    val rejectReason: String? = null,
    val result: OmrResultSummary? = null,
) {
    /** A graded sheet whose answers are flagged for a teacher, or one the pipeline
     *  parked in "needs_review" — either way it wants the teacher's eyes. */
    val needsReview: Boolean
        get() = status == "needs_review" ||
            (status == "processed" && (result?.needsReviewCount ?: 0) > 0)
}

/** The best result of an exam. */
data class OmrTopper(
    @SerializedName("roll_no") val rollNo: String? = null,
    val percentage: Double = 0.0,
    val grade: String? = null,
)

/** One row of the question-difficulty table. */
data class OmrQuestionStat(
    val q: Int,
    val correct: Int = 0,
    val wrong: Int = 0,
    val blank: Int = 0,
)

data class OmrHistogramBucket(val bucket: String, val count: Int = 0)

/** Exam-wide analytics, aggregated client-side from the results list. */
data class OmrAnalytics(
    val graded: Int = 0,
    val average: Double = 0.0,
    val highest: Double = 0.0,
    val lowest: Double = 0.0,
    @SerializedName("pass_rate") val passRate: Double = 0.0,
    val topper: OmrTopper? = null,
    @SerializedName("question_difficulty") val questionDifficulty: List<OmrQuestionStat> = emptyList(),
    @SerializedName("grade_distribution") val gradeDistribution: Map<String, Int> = emptyMap(),
    @SerializedName("score_histogram") val scoreHistogram: List<OmrHistogramBucket> = emptyList(),
)
