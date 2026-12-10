package com.autograde.data.model

import com.google.gson.annotations.SerializedName

// DTOs for /api/omr/ — see backend/docs/OMR.md. Every field is nullable or
// defaulted so a missing key in a response can't crash Gson-built objects.

data class OmrCounts(
    val sheets: Int = 0,
    val processed: Int = 0,
    val rejected: Int = 0,
    val pending: Int = 0,
    @SerializedName("needs_review") val needsReview: Int = 0,
)

/** One row of GET assessments/. */
data class OmrAssessment(
    val id: Int,
    val title: String? = null,
    val subject: String? = null,
    @SerializedName("class_name") val className: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("assessment_type") val assessmentType: String? = null,
    /** "processing" | "completed" | "failed" */
    val status: String? = null,
    @SerializedName("question_count") val questionCount: Int = 0,
    @SerializedName("created_at") val createdAt: String? = null,
    val counts: OmrCounts? = null,
    @SerializedName("total_marks") val totalMarks: Int = 0,
    @SerializedName("template_configured") val templateConfigured: Boolean = false,
    @SerializedName("batch_count") val batchCount: Int = 0,
)

data class OmrCreateRequest(
    val title: String,
    val subject: String,
    @SerializedName("class_name") val className: String,
    @SerializedName("exam_date") val examDate: String,
    @SerializedName("assessment_type") val assessmentType: String,
    @SerializedName("answer_key") val answerKey: Map<String, String>,
    @SerializedName("correct_marks") val correctMarks: Int = 1,
    @SerializedName("wrong_marks") val wrongMarks: Int = 0,
    @SerializedName("blank_marks") val blankMarks: Int = 0,
    @SerializedName("file_ids") val fileIds: List<Int>,
)

data class OmrCreateResponse(
    @SerializedName("assessment_id") val assessmentId: Int,
    @SerializedName("job_id") val jobId: Int,
    @SerializedName("sheets_queued") val sheetsQueued: Int = 0,
    val duplicates: Int = 0,
    @SerializedName("missing_file_ids") val missingFileIds: List<Int>? = null,
)

data class OmrJobStage(
    val index: Int = 0,
    val name: String? = null,
    /** "pending" | "running" | "done" | "error" */
    val status: String? = null,
    val ms: Double? = null,
    val detail: String? = null,
)

data class OmrJobSummary(
    val processed: Int = 0,
    val rejected: Int = 0,
    @SerializedName("needs_review") val needsReview: Int = 0,
    val average: Double? = null,
)

data class OmrJob(
    val id: Int,
    @SerializedName("assessment_id") val assessmentId: Int,
    /** "queued" | "running" | "done" | "error" */
    val status: String? = null,
    @SerializedName("stage_index") val stageIndex: Int = 0,
    @SerializedName("stage_name") val stageName: String? = null,
    val stages: List<OmrJobStage>? = null,
    @SerializedName("sheets_total") val sheetsTotal: Int = 0,
    @SerializedName("sheets_done") val sheetsDone: Int = 0,
    val error: String? = null,
    val summary: OmrJobSummary? = null,
) {
    val finished: Boolean get() = status == "done" || status == "error"
}

data class OmrResultSummary(
    val total: Double = 0.0,
    val correct: Int = 0,
    val wrong: Int = 0,
    val blank: Int = 0,
    @SerializedName("scored_questions") val scoredQuestions: Int = 0,
    val percentage: Double = 0.0,
    val grade: String? = null,
    @SerializedName("needs_review_count") val needsReviewCount: Int = 0,
    val verified: Boolean = false,
    // Present only on GET sheets/{id}/
    @SerializedName("per_question") val perQuestion: List<OmrQuestion>? = null,
)

data class OmrOption(
    val letter: String,
    val ratio: Double = 0.0,
    val state: String? = null,
)

data class OmrQuestion(
    val q: Int,
    val options: List<OmrOption>? = null,
    val selected: String? = null,
    val multi: Boolean = false,
    val confidence: Double? = null,
    val flags: List<String>? = null,
    val flagged: Boolean = false,
    /** data:image/png;base64,... crop of the question row, or null. */
    val crop: String? = null,
    val expected: String? = null,
    /** "correct" | "wrong" | "blank" | null (unkeyed) */
    val outcome: String? = null,
    val marks: Double? = null,
    val verified: Boolean = false,
    @SerializedName("verified_selected") val verifiedSelected: String? = null,
) {
    /** The answer that counts: the teacher's pick once verified. */
    val effective: String? get() = if (verified) verifiedSelected else selected
}

data class OmrSheet(
    val id: Int,
    @SerializedName("file_id") val fileId: Int? = null,
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("roll_no") val rollNo: String? = null,
    /** "high" | "low" | "none" */
    @SerializedName("roll_confidence") val rollConfidence: String? = null,
    /** "pending" | "processed" | "rejected" */
    val status: String? = null,
    @SerializedName("reject_reason") val rejectReason: String? = null,
    val result: OmrResultSummary? = null,
    @SerializedName("image_url") val imageUrl: String? = null,
) {
    /** A graded sheet whose answers are flagged for a teacher, or one the pipeline
     *  parked in "needs_review" — either way it wants the teacher's eyes. */
    val needsReview: Boolean
        get() = status == "needs_review" ||
            (status == "processed" && (result?.needsReviewCount ?: 0) > 0)
}

/** GET assessments/{id}/ */
data class OmrAssessmentDetail(
    val id: Int,
    val title: String? = null,
    val subject: String? = null,
    @SerializedName("class_name") val className: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    val status: String? = null,
    @SerializedName("question_count") val questionCount: Int = 0,
    val counts: OmrCounts? = null,
    @SerializedName("correct_marks") val correctMarks: Int = 1,
    @SerializedName("latest_job") val latestJob: OmrJob? = null,
    val sheets: List<OmrSheet> = emptyList(),
)

data class OmrTopper(
    @SerializedName("sheet_id") val sheetId: Int,
    @SerializedName("roll_no") val rollNo: String? = null,
    val percentage: Double = 0.0,
    val grade: String? = null,
)

data class OmrQuestionStat(
    val q: Int,
    val expected: String? = null,
    val correct: Int = 0,
    val wrong: Int = 0,
    val blank: Int = 0,
    /** % of graded students who did not get it right. */
    val difficulty: Double = 0.0,
)

data class OmrHistogramBucket(val bucket: String, val count: Int = 0)

data class OmrAnalytics(
    val sheets: Int = 0,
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

data class OmrVerifyRequest(
    @SerializedName("question_no") val questionNo: Int,
    val selected: String?,
)

data class OmrReprocessRequest(
    @SerializedName("include_processed") val includeProcessed: Boolean = false,
)

data class OmrReprocessResponse(
    @SerializedName("job_id") val jobId: Int? = null,
)
