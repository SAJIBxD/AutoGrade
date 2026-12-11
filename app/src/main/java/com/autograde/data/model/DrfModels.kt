package com.autograde.data.model

import com.google.gson.annotations.SerializedName
import com.autograde.ui.assessment.currentYearLabel

// ============================================================================
// DRF Backend DTOs — maps 1:1 with Django REST Framework serializers
// See: backend/app/serializers/*.py
// ============================================================================

/** DRF PageNumberPagination list envelope: `{"count":N,"next":null,"previous":null,"results":[...]}`. */
data class PaginatedList<T>(
    @field:SerializedName("count") val count: Int = 0,
    @field:SerializedName("results") val results: List<T> = emptyList(),
)

// ---------- Exams ----------
data class ExamDto(
    val id: Int,
    val title: String,
    @SerializedName("title_entry") val titleEntry: String? = null,
    val subject: String? = null,
    val classOrBatch: String? = null,
    @SerializedName("class_or_batch") val class_or_batch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    @SerializedName("exam_type") val examType: String = "MCQ",
    val marks: Int = 100,
    @SerializedName("question_count") val questionCount: Int = 0,
    @SerializedName("mcq_mark") val mcqMark: Double = 1.0,
    @SerializedName("negative_marks") val negativeMarks: Double = 0.0,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
) {
    val displayClass: String get() = classOrBatch ?: class_or_batch ?: ""

    /**
     * The user-typed title portion for display.
     *
     * The backend composes [title] as `normalize(subject)-normalize(title_entry)-normalize(year)`.
     * If the API returns `title_entry` we use it directly; otherwise we reconstruct it by
     * stripping the normalized subject prefix and year suffix from the composite. Falls back
     * to the full [title] when reconstruction isn't possible.
     */
    val displayTitle: String
        get() {
            titleEntry?.takeIf { it.isNotBlank() }?.let { return it }
            // Reconstruct: strip "normalize(subject)-" prefix and "-normalize(year)" suffix.
            val normalizedPart = { s: String -> s.lowercase().split(Regex("\\s+")).joinToString("_") }
            val prefix = subject?.takeIf { it.isNotBlank() }?.let { normalizedPart(it) + "-" } ?: ""
            val suffix = examYear?.takeIf { it.isNotBlank() }?.let { "-" + normalizedPart(it) } ?: ""
            var middle = title
            if (middle.startsWith(prefix) && prefix.isNotEmpty()) middle = middle.removePrefix(prefix)
            if (middle.endsWith(suffix) && suffix.isNotEmpty()) middle = middle.removeSuffix(suffix)
            return middle.ifBlank { title }
        }
}

data class ExamCreateRequest(
    val title: String,
    val subject: String? = null,
    val classOrBatch: String? = null,
    @SerializedName("class_or_batch") val class_or_batch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String = currentYearLabel(),
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    @SerializedName("exam_type") val examType: String = "MCQ",
    val marks: Int = 100,
    @SerializedName("question_count") val questionCount: Int = 20,
    @SerializedName("mcq_mark") val mcqMark: Double = 1.0,
    @SerializedName("negative_marks") val negativeMarks: Double = 0.0,
)

data class ExamPatchRequest(
    val title: String? = null,
    val subject: String? = null,
    val classOrBatch: String? = null,
    @SerializedName("class_or_batch") val class_or_batch: String? = null,
    val section: String? = null,
    @SerializedName("exam_year") val examYear: String? = null,
    @SerializedName("exam_date") val examDate: String? = null,
    @SerializedName("exam_time") val examTime: String? = null,
    @SerializedName("exam_type") val examType: String? = null,
    val marks: Int? = null,
    @SerializedName("question_count") val questionCount: Int? = null,
    @SerializedName("mcq_mark") val mcqMark: Double? = null,
    @SerializedName("negative_marks") val negativeMarks: Double? = null,
)

// ---------- Questions ----------
data class QuestionDto(
    val id: Int,
    val exam: Int,
    @SerializedName("question_images") val questionImages: List<Int> = emptyList(),
    @SerializedName("question_image_urls") val questionImageUrls: List<String> = emptyList(),
    @SerializedName("options_count") val optionsCount: Int = 4,
    @SerializedName("allow_multiple") val allowMultiple: Boolean = false,
)

data class QuestionCreateRequest(
    val exam: Int,
    @SerializedName("question_images") val questionImages: List<Int> = emptyList(),
    @SerializedName("options_count") val optionsCount: Int = 4,
    @SerializedName("allow_multiple") val allowMultiple: Boolean = false,
)

data class QuestionPatchRequest(
    @SerializedName("question_images") val questionImages: List<Int>? = null,
    @SerializedName("options_count") val optionsCount: Int? = null,
    @SerializedName("allow_multiple") val allowMultiple: Boolean? = null,
)

// ---------- Answer Key ----------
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
)

// ---------- Sheet Templates ----------
data class StructureSummary(
    val questions: Int = 0,
    // The DRF serializer returns a per-question list of option counts (or []
    // when structure is missing), not a single int. The screen only needs the
    // count on the first question and whether any question exceeds two
    // options (i.e. "multiple choice").
    @SerializedName("options_per_question") val optionsPerQuestion: List<Int> = emptyList(),
    @SerializedName("numbering") val numbering: String? = null,
    @SerializedName("roll_digits") val rollDigits: Int = 0,
    @SerializedName("registration_digits") val registrationDigits: Int = 0,
    @SerializedName("canvas") val canvas: List<Int>? = null,
    @SerializedName("grids") val grids: Map<String, Any>? = null,
    val hasMultipleChoice: Boolean = false,
) {
    // Mirrors what the screen prints as "N opt": the first question's options,
    // falling back to a single option when the structure is empty.
    val firstQuestionOptions: Int
        get() = if (optionsPerQuestion.isEmpty()) 1 else optionsPerQuestion.first()
}

/**
 * Non-persisting OMR template preview (POST /api/app/sheet-templates/preview/).
 *
 * The backend runs the same image validation + extraction as template creation
 * and returns the detected grid digest plus an aligned reference PNG (base64),
 * without saving a `SheetTemplate` row. [compatible] reports whether the
 * detected question/option layout fits the exam supplied as `exam_id`
 * (always true when no exam was supplied). The teacher confirms the preview in
 * the UI before the template is actually created.
 */
data class TemplatePreviewDto(
    @SerializedName("structure_summary") val structureSummary: StructureSummary? = null,
    /** Base64-encoded aligned reference PNG of the detected sheet. */
    @SerializedName("reference_png") val referencePng: String? = null,
    @SerializedName("compatible") val compatible: Boolean = true,
)

data class SheetTemplateDto(
    val id: Int,
    val name: String,
    @SerializedName("image_id") val imageId: Int,
    @SerializedName("image_url") val imageUrl: String? = null,
    @SerializedName("structure_summary") val structureSummary: StructureSummary? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class SheetTemplateCreateRequest(
    val name: String?,
    @SerializedName("image_id") val imageId: Int,
    @SerializedName("exam_id") val examId: Int? = null,
)

/**
 * Request to create a sheet template from an uploaded image without providing
 * a name — the server generates one (e.g. "Auto from sheet 123"). Used when
 * the teacher chose "skip/auto-from-first-sheet" during assessment creation.
 */
data class SheetTemplateCreateFromImageRequest(
    @SerializedName("image_id") val imageId: Int,
    /** Optional custom name; if omitted server generates one. */
    val name: String? = null,
)

/** Request body for the non-persisting preview endpoint. [examId] is optional. */
data class SheetTemplatePreviewRequest(
    @SerializedName("image_id") val imageId: Int,
    @SerializedName("exam_id") val examId: Int? = null,
)

// ImageUploadResponse is defined in Models.kt (api/file/image/)
// Use that one instead to avoid duplication

// ---------- Answer Sheet Batch ----------
data class ScanBatchDto(
    val id: Int,
    val exam: Int,
    val template: Int,
    val status: String = "pending",
    @SerializedName("total_sheets") val totalSheets: Int = 0,
    @SerializedName("processed_count") val processedCount: Int = 0,
    @SerializedName("flagged_count") val flaggedCount: Int = 0,
    @SerializedName("failed_count") val failedCount: Int = 0,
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
    val discard: Boolean = false,
) {
    /** The `field` names for display, e.g. `["duplicate_student"]`. */
    val reviewFieldNames: List<String> get() = reviewReasons.mapNotNull { it.field }
}

data class AnswerSheetPatchRequest(
    val student: Int? = null,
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

data class StudentCreateRequest(
    val name: String,
    @SerializedName("roll_no") val rollNo: String? = null,
    val email: String? = null,
    val grade: String? = null,
    @SerializedName("class_name") val className: String? = null,
    val section: String? = null,
    @SerializedName("academic_year") val academicYear: String? = null,
    val institution: String? = null,
    val status: String = "active",
)