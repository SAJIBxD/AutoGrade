package com.autograde.data.model

import com.google.gson.annotations.SerializedName
import com.autograde.ui.assessment.currentYearLabel

// ============================================================================
// DRF Backend DTOs — maps 1:1 with Django REST Framework serializers
// See: backend/app/serializers/*.py
// ============================================================================

/** DRF list envelope. Every /api/app/ viewset paginates with LimitOffsetPagination
 *  (PAGE_SIZE 50): `{"count":N,"next":"…offset=50…","previous":null,"results":[...]}`,
 *  driven by `limit`/`offset` query params. A list call with no `limit` returns 50 rows. */
data class PaginatedList<T>(
    @field:SerializedName("count") val count: Int = 0,
    @field:SerializedName("results") val results: List<T> = emptyList(),
)

// ---------- Exams ----------
data class ExamDto(
    val id: Int,
    val title: String,
    val subject: String? = null,
    @SerializedName("class_or_batch") val classOrBatch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    @SerializedName("exam_type") val examType: String = "MCQ",
    // `marks`/`mcq_mark` are DecimalFields. DRF's default COERCE_DECIMAL_TO_STRING
    // sends them as strings ("30.50"), which Gson parses into a Double but throws
    // on for an Int — so a fractional exam total must never be modelled as Int.
    val marks: Double = 100.0,
    @SerializedName("question_count") val questionCount: Int = 0,
    @SerializedName("mcq_mark") val mcqMark: Double = 1.0,
    @SerializedName("negative_marks") val negativeMarks: Double = 0.0,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
) {
    val displayClass: String get() = classOrBatch ?: ""

    companion object {
        /** `Exam.Type` in app/models/exams.py — the server stores it lowercased. */
        const val TYPE_MCQ = "mcq"
        const val TYPE_CQ = "cq"
    }
}

data class ExamCreateRequest(
    val title: String,
    val subject: String? = null,
    @SerializedName("class_or_batch") val classOrBatch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String = currentYearLabel(),
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    // This app is MCQ-only for now, so `exam_type` is omitted on purpose: the
    // server's `ChoiceField` defaults to `mcq` when the type is absent.
    //
    // `negative_marks` is an MCQ grading parameter (the marks deducted for each
    // wrong MCQ answer in `grading.py`); CQ exams must carry 0 and are the only
    // case where the field is absent. Since this app only creates MCQ exams, the
    // field is sent here — a nonzero value is a legitimate teacher choice on an
    // MCQ exam, not a CQ-only concern.
    //
    // Same as ExamDto.marks: a DecimalField, so a fractional total is legal and is
    // sent as a number here (DRF accepts either spelling).
    val marks: Double = 100.0,
    @SerializedName("question_count") val questionCount: Int = 20,
    @SerializedName("mcq_mark") val mcqMark: Double = 1.0,
    @SerializedName("negative_marks") val negativeMarks: Double = 0.0,
)

data class ExamPatchRequest(
    val title: String? = null,
    val subject: String? = null,
    @SerializedName("class_or_batch") val classOrBatch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    @SerializedName("exam_type") val examType: String? = null,
    val marks: Double? = null,
    @SerializedName("question_count") val questionCount: Int? = null,
    @SerializedName("mcq_mark") val mcqMark: Double? = null,
    @SerializedName("negative_marks") val negativeMarks: Double? = null,
)

// ---------- Answer Key ----------
// There is no separate question CRUD here on purpose. `/api/app/questions/` is
// routed, but a Question is a OneToOneField on Exam and its `options_count` /
// `allow_multiple` are inferred server-side when the answer key is saved
// (app/services/answers.py), so the app only ever reads them back through the
// sheet template's structure_summary below.
data class AnswerEntry(
    @SerializedName("question_number") val questionNumber: Int,
    @SerializedName("correct_options") val correctOptions: List<String>,
)

data class ExamAnswerSetRequest(
    val answers: List<AnswerEntry>,
)

data class SavedAnswer(
    val id: Int,
    val exam: Int,
    @SerializedName("question_number") val questionNumber: Int,
    @SerializedName("correct_options") val correctOptions: List<String>,
    val source: String? = null,
    @SerializedName("needs_review") val needsReview: Boolean = false,
)

data class AnswerConflict(
    @SerializedName("question_number") val questionNumber: Int,
    @SerializedName("existing_options") val existingOptions: List<String>,
    @SerializedName("extracted_options") val extractedOptions: List<String>,
)

data class ExamAnswersResponse(
    val exam: Int,
    val answers: List<SavedAnswer>,
)

data class AnswerImageExtractionRequest(
    @SerializedName("image_id") val imageId: Int,
)

data class AnswerExtractionResponse(
    val exam: Int,
    val source: String,
    @SerializedName("requires_review") val requiresReview: Boolean,
    val answers: List<SavedAnswer>,
    val conflicts: List<AnswerConflict> = emptyList(),
    @SerializedName("invalid_answers") val invalidAnswers: List<Any> = emptyList(),
    // The server also returns `unmatched_entries` (the question numbers it saw in the
    // photo but could not map to the exam, e.g. "Q35" when question_count is 30).
    // Gson drops it here, so `requiresReview` is the only signal available in-app:
    // extraction flags every answer needs_review when anything is unmatched, invalid
    // or in conflict, and "Review every flagged answer key before scanning" then
    // blocks the batch until the key is re-saved. Add a field here (Gson ignores
    // unknowns, so it would be safe) if the UI should say *why* review is needed.
)

// ---------- Sheet Templates ----------
/**
 * `structure_summary` as emitted by `SheetTemplateSerializer.get_structure_summary`
 * — exactly these keys, in this shape. `canvas` is `[width, height]` in the
 * server's own pixel space (1240x1754, A4 at ~150 dpi) and `grids` is the raw
 * region map; both are decoded so the wire format is documented, but nothing in
 * this app reads them.
 */
data class StructureSummary(
    val questions: Int = 0,
    // A per-question list of option counts (or [] when structure is missing),
    // not a single int.
    @SerializedName("options_per_question") val optionsPerQuestion: List<Int> = emptyList(),
    @SerializedName("numbering") val numbering: String? = null,
    @SerializedName("roll_digits") val rollDigits: Int = 0,
    @SerializedName("registration_digits") val registrationDigits: Int = 0,
    @SerializedName("canvas") val canvas: List<Int>? = null,
    @SerializedName("grids") val grids: Map<String, Any>? = null,
) {
    // Mirrors what the screen prints as "N opt": the first question's options,
    // falling back to a single option when the structure is empty.
    val firstQuestionOptions: Int
        get() = if (optionsPerQuestion.isEmpty()) 1 else optionsPerQuestion.first()

    // The serializer sends no `has_multiple_choice` flag. The server accepts a
    // bubble count of 2..10 per question, so "multiple choice" can only mean
    // some question has more than the 2 options a true/false question would have.
    val multipleChoice: Boolean
        get() = optionsPerQuestion.any { it > 2 }
}

data class SheetTemplateDto(
    val id: Int,
    val name: String,
    @SerializedName("image_id") val imageId: Int,
    /** Relative media path (`/media/...`), not an absolute URL. */
    @SerializedName("image_url") val imageUrl: String? = null,
    @SerializedName("structure_summary") val structureSummary: StructureSummary? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

/**
 * `SheetTemplateCreateSerializer` accepts only these two fields. A name is
 * required (max 255 chars, case-insensitively unique per teacher), there is no
 * `exam_id` field — the same call runs the OMR extraction and saves the row.
 */
data class SheetTemplateCreateRequest(
    val name: String,
    @SerializedName("image_id") val imageId: Int,
)

/**
 * PATCH /api/app/sheet-templates/{id}/ — currently only the name is sent.
 * The backend accepts `name`, `numbering` and `image_id`, and rejects renames
 * (409) once the template is referenced by a batch.
 */
data class SheetTemplatePatchRequest(
    val name: String,
)

// ImageUploadResponse is defined in Models.kt (api/file/image/)
// Use that one instead to avoid duplication

// ---------- Answer Sheet Batch ----------
data class ScanBatchDto(
    val id: Int,
    val exam: Int,
    // The server's `template` FK is nullable, so this can arrive as JSON null.
    // Gson folds that into 0, which is what the `template > 0` guards key off.
    val template: Int,
    val status: String = "pending",
    @SerializedName("total_sheets") val totalSheets: Int = 0,
    @SerializedName("processed_count") val processedCount: Int = 0,
    @SerializedName("flagged_count") val flaggedCount: Int = 0,
    @SerializedName("failed_count") val failedCount: Int = 0,
    // `image_ids` is write_only on the serializer: always null on a read. The
    // sheets themselves come from listAnswerSheets(batch = id) instead.
    @SerializedName("image_ids") val imageIds: List<Int>? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

data class ScanBatchCreateRequest(
    val exam: Int,
    val template: Int,
    @SerializedName("image_ids") val imageIds: List<Int>,
)

// ---------- Answer Sheets ----------
data class StudentAnswer(
    @SerializedName("question_number") val questionNumber: Int,
    @SerializedName("selected_options") val selectedOptions: List<String>,
    /** Mirrors the backend's per-answer needs_review flag. */
    @SerializedName("needs_review") val needsReview: Boolean = false,
    val source: String? = null,
)

/**
 * One entry in [AnswerSheetDto.reviewReasons]. The backend stores a list of
 * review-flag objects (e.g. `{"field":"duplicate_student"}`,
 * `{"field":"answer","question_number":4}`, `{"field":"student","read":{...}}`);
 * each carries a `field` name that the UI maps to human wording.
 */
data class ReviewReason(
    val field: String? = null,
    @SerializedName("question_number") val questionNumber: Int? = null,
    val detail: String? = null,
    val read: ReadIdentity? = null,
)

/** Identity values the backend read from the sheet (on the `student` reason). */
data class ReadIdentity(
    val roll: String? = null,
    val registration: String? = null,
    val confidence: Int? = null,
)

data class AnswerSheetDto(
    val id: Int,
    val batch: Int,
    val image: Int? = null,
    @SerializedName("image_url") val imageUrl: String? = null,
    val student: Int? = null,
    /** Nested review-flag objects; project the `field` names for the UI. */
    @SerializedName("review_reasons") val reviewReasons: List<ReviewReason> = emptyList(),
    @SerializedName("scanned_mcq_marks") val scannedMcqMarks: Double? = null,
    val status: String = "pending",
    @SerializedName("error_message") val errorMessage: String? = null,
    @SerializedName("processed_at") val processedAt: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
    val answers: List<StudentAnswer> = emptyList(),
    // Write-only on the serializer (it discards the sheet when true) and never
    // sent back, so this is always false on a read. A discarded sheet shows up
    // as status == "discarded" instead.
    val discard: Boolean = false,
) {
    /** The `field` names for display, e.g. `["duplicate_student"]`. */
    val reviewFieldNames: List<String> get() = reviewReasons.mapNotNull { it.field }
}

data class AnswerSheetPatchRequest(
    val student: Int? = null,
    @SerializedName("student_roll") val studentRoll: String? = null,
    val answers: List<StudentAnswer>? = null,
    val discard: Boolean? = null,
)

// ---------- Results ----------
data class ResultDto(
    val id: Int,
    val exam: Int,
    val student: Int,
    val sheet: Int? = null,
    @SerializedName("mcq_marks") val mcqMarks: Double = 0.0,
    @SerializedName("cq_marks") val cqMarks: Double = 0.0,
    @SerializedName("total_marks") val totalMarks: Double = 0.0,
    @SerializedName("is_overridden") val isOverridden: Boolean = false,
    val finalized: Boolean = false,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

// ---------- Students ----------
data class StudentDto(
    val id: Int,
    val name: String,
    @SerializedName("roll_no") val rollNo: String? = null,
    @SerializedName("registration_no") val registrationNo: String? = null,
    val email: String? = null,
    val grade: String? = null,
    @SerializedName("class_name") val className: String? = null,
    val section: String? = null,
    @SerializedName("academic_year") val academicYear: String? = null,
    val institution: String? = null,
    val status: String = "active",
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

/**
 * PATCH /api/app/students/{id}/ — nullable fields are omitted by Gson, so only
 * the details the teacher actually changed are sent. The server requires at
 * least one of roll_no / registration_no to remain non-empty.
 */
data class StudentPatchRequest(
    val name: String? = null,
    @SerializedName("roll_no") val rollNo: String? = null,
    @SerializedName("registration_no") val registrationNo: String? = null,
    @SerializedName("class_name") val className: String? = null,
    val section: String? = null,
)

