package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.AppRepository
import com.autograde.data.FileRepository
import com.autograde.data.local.TemplateStore
import com.autograde.data.model.*
import com.autograde.util.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

const val DEFAULT_QUESTIONS = 30
const val MIN_QUESTIONS = 1
const val MAX_QUESTIONS = 500

/** Answer choices on the bubble sheet. */
val OMR_OPTIONS = listOf("A", "B", "C", "D")

private fun dateFormat() = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

fun todayLabel(): String = dateFormat().format(Date())

/** The current year, as a pre-fill for the exam-year field. */
fun currentYearLabel(): String =
    java.util.Calendar.getInstance().get(java.util.Calendar.YEAR).toString()

/** Formats a UTC-midnight date from the Material date picker. */
fun utcDateLabel(millis: Long): String =
    dateFormat().apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

/**
 * Converts the human-readable [todayLabel] / [utcDateLabel] value back into the
 * ISO `YYYY-MM-DD` form the backend `DateField` requires. Falls back to today if
 * the label can't be parsed (e.g. it was edited by hand into a non-matching form).
 */
fun toIsoDate(label: String): String {
    val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val parsed =
        // The picker uses the UTC label; the default is local. Try the plain format first.
        (SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).parse(label)
            ?: try {
                dateFormat()
                    .apply { isLenient = false; timeZone = TimeZone.getTimeZone("UTC") }
                    .parse(label)
            } catch (e: Exception) {
                null
            })
    return iso.format(parsed ?: Date())
}

/** Lifecycle of one file the teacher picked, from tap to stored-on-server. */
enum class UploadState { IDLE, UPLOADING, DONE, ERROR }

data class UploadedFile(
    val localName: String,
    val displaySize: String,
    val state: UploadState = UploadState.UPLOADING,
    val serverId: Int? = null,
    val serverPath: String? = null,
    val error: String? = null,
    /** Absolute path of the picked copy in cache, kept so a failed upload can be retried. */
    val localPath: String? = null,
    /** Stable row id within this flow (list positions shift as rows are removed). */
    val id: Long = 0L,
)

/** Server-side grading of the submitted batch. */
data class EvaluationState(
    val submitting: Boolean = false,
    val examId: Int? = null,
    val batchId: Int? = null,
    val batch: ScanBatchDto? = null,
    /** Set when the request or the batch failed; the screen offers a retry. */
    val error: String? = null,
    /** Files the server couldn't find or had already graded in this batch. */
    val skipped: Int = 0,
    /** Ids of sheets the server flagged for review, loaded once the batch ends. */
    val flaggedSheetIds: List<Int> = emptyList(),
) {
    val done: Boolean get() = batch?.status == "done"
    val processing: Boolean get() = batch?.status == "processing"
    val doneWithErrors: Boolean get() = batch?.status == "done_with_errors"
    val hasError: Boolean get() = batch?.status == "failed" || batch?.status == "done_with_errors"

    /** The poll loop gave up while the batch was still running (network trouble). */
    val stalled: Boolean
        get() = error != null && batch != null && !done && !hasError
}

data class AssessmentUiState(
    // --- form ---
    val title: String = "",
    val subject: String = "Operating System",
    val className: String = "BSc 3rd Year",
    val section: String = "",
    val examYear: String = currentYearLabel(),
    val examDate: String = todayLabel(),
    val examTime: String = "",
    val totalMarks: String = "30",
    val mcqMark: String = "1.0",
    val negativeMarks: String = "0.0",
    val examType: String = "MCQ",
    val questionCount: Int = DEFAULT_QUESTIONS,
    val optionsCount: Int = 4,
    val allowMultiple: Boolean = false,
    // --- files ---
    val questionImages: List<UploadedFile> = emptyList(),
    val submissions: List<UploadedFile> = emptyList(),
    // --- answer key: one slot per question, null = not set yet ---
    val answerKey: List<List<String>> = List(DEFAULT_QUESTIONS) { emptyList() },
    // --- template ---
    val selectedTemplateId: Int? = null,
    val selectedTemplateName: String? = null,
    /**
     * True when a template was NOT pre-selected on entry (the "Upload another
     * batch" path on an exam that was created with "configure later", or where
     * the batch lookup failed). When set, the Collect screen routes the teacher
     * to the Template screen before allowing "Start Evaluation". Cleared as
     * soon as [selectedTemplateId] is set by any selection / creation action.
     */
    val needsTemplateSelection: Boolean = false,
    val createdTemplate: SheetTemplateDto? = null,
    val existingTemplates: List<SheetTemplateDto> = emptyList(),
    /** In-flight non-persisting preview of a freshly uploaded reference image. */
    val templatePreview: TemplatePreviewDto? = null,
    /** Server-side id of the reference image backing [templatePreview]. */
    val previewImageId: Int? = null,
    /** True between tapping "Preview template" and the preview API returning. */
    val previewingTemplate: Boolean = false,
    // --- flow ---
    val evaluation: EvaluationState = EvaluationState(),
    val message: String? = null,
    /** True between tapping Continue on the details form and the exam API returning. */
    val creatingExam: Boolean = false,
    /** True between tapping Confirm on the answer key and the save API returning. */
    val savingKey: Boolean = false,
    /** True between tapping Start Evaluation and the batch API returning. */
    val creatingBatch: Boolean = false,
) {
    /** Step 1 is complete once there's a title, a year and a positive mark total. */
    val detailsValid: Boolean
        get() = title.isNotBlank() && examYear.trim().isNotBlank() && (totalMarks.toIntOrNull() ?: 0) > 0

    /** Step 2 complete when all questions have answers. */
    val answerKeyComplete: Boolean
        get() = answerKey.isNotEmpty() && answerKey.all { it.isNotEmpty() }

    /** Anything the teacher would lose by leaving the flow. */
    val hasProgress: Boolean
        get() = title.isNotBlank() || questionImages.isNotEmpty() || submissions.isNotEmpty() || answerKey.any { it.isNotEmpty() }

    /** How many question images are safely stored server-side. */
    val uploadedQuestions: Int
        get() = questionImages.count { it.state == UploadState.DONE }

    /** How many submissions are safely stored server-side. */
    val uploadedSubmissions: Int
        get() = submissions.count { it.state == UploadState.DONE }

    /** How many answer key entries are filled in. */
    val answeredCount: Int
        get() = answerKey.count { it.isNotEmpty() }

    /** How many sheets are uploaded (for display). */
    val sheetCount: Int
        get() = uploadedSubmissions

    val uploadsInFlight: Boolean
        get() = questionImages.any { it.state == UploadState.UPLOADING }
            || submissions.any { it.state == UploadState.UPLOADING }

    /** Sheets that failed to upload and can be retried. */
    val failedSubmissions: List<UploadedFile>
        get() = submissions.filter { it.state == UploadState.ERROR }

    /** True when every sheet row finished uploading successfully. */
    val allSheetsUploaded: Boolean
        get() = submissions.isNotEmpty() && uploadedSubmissions == submissions.size

    /** Server-side image ids for the finished uploads, in listed order. */
    val sheetImageIds: List<Int>
        get() = submissions.filter { it.state == UploadState.DONE }.mapNotNull { it.serverId }
}

/**
 * Owns the OMR assessment workflow, one backend operation per screen:
 *
 * 1. Create Assessment → `createExam` (POST /api/app/exams/)
 * 2. Answer Key → manual entry or `extractAnswerKey`
 *    (POST /api/file/image/ → POST /api/app/exams/{id}/answers/extract/),
 *    saved with `saveAnswerKey` (POST /api/app/exams/{id}/answers/)
 * 3. Template → select existing (GET /api/app/sheet-templates/) or
 *    `uploadTemplateImage` (POST /api/file/image/ → POST /api/app/exams/{id}/sheet-templates/)
 * 4. Collect Submissions → `uploadSubmissions` (POST /api/file/image/ per sheet),
 *    then `startEvaluation` (POST /api/app/answer-sheet-batch/)
 * 5. Processing → `pollBatch` (GET /api/app/answer-sheet-batch/{id}/)
 * 6. Review flagged sheets → existing Sheet Review screen
 * 7. Results → existing Results screen
 *
 * Each operation reports success through its [onResult] callback; screens
 * navigate forward only when it returns true. All ids (exam, template, image,
 * batch) live in [AssessmentUiState] and survive back navigation within the flow.
 */
class AssessmentViewModel(
    private val fileRepo: FileRepository,
    private val appRepo: AppRepository,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
    private val templateStore: TemplateStore? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(AssessmentUiState())
    private var nextId = 0L
    private var pollJob: Job? = null
    val state: StateFlow<AssessmentUiState> = _state

    fun consumeMessage() = _state.update { it.copy(message = null) }

    // -------------------------------------------------------------------------
    // Form fields (Step 1: Exam Details)
    // -------------------------------------------------------------------------

    fun onTitle(v: String) = _state.update { it.copy(title = v) }
    fun onSubject(v: String) = _state.update { it.copy(subject = v) }
    fun onClass(v: String) = _state.update { it.copy(className = v) }
    fun onSection(v: String) = _state.update { it.copy(section = v) }
    fun onExamYear(v: String) = _state.update { it.copy(examYear = v) }
    fun onDate(v: String) = _state.update { it.copy(examDate = v) }
    fun onExamTime(v: String) = _state.update { it.copy(examTime = v.filter { c -> c == ':' || c.isDigit() }) }
    fun onMarks(v: String) = _state.update { it.copy(totalMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onMcqMark(v: String) = _state.update { it.copy(mcqMark = v.filter { it.isDigit() || it == '.' }) }
    fun onNegativeMarks(v: String) = _state.update { it.copy(negativeMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onExamType(v: String) = _state.update { it.copy(examType = v) }
    fun onQuestionCount(v: Int) = _state.update { s ->
        val n = v.coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)
        s.copy(
            questionCount = n,
            answerKey = List(n) { i -> s.answerKey.getOrNull(i) ?: emptyList() },
        )
    }
    fun onOptionsCount(v: Int) = _state.update { it.copy(optionsCount = v.coerceIn(2, 6)) }
    fun onAllowMultiple(v: Boolean) = _state.update { it.copy(allowMultiple = v) }

    // -------------------------------------------------------------------------
    // Step 2: Question Images
    // -------------------------------------------------------------------------

    /** Upload question paper images to api/file/image/ */
    fun uploadQuestionImages(files: List<File>) {
        files.forEach { file ->
            val pending = UploadedFile(
                localName = file.name,
                displaySize = com.autograde.util.humanSize(file.length()),
                localPath = file.absolutePath,
                id = nextId++,
            )
            _state.update { it.copy(questionImages = it.questionImages + pending) }
            viewModelScope.launch {
                val done = when (val result = fileRepo.uploadImage(file)) {
                    is ApiResult.Ok -> pending.copy(
                        state = UploadState.DONE,
                        serverId = result.value.id,
                        serverPath = result.value.imagePath,
                    )
                    is ApiResult.Err -> pending.copy(state = UploadState.ERROR, error = result.message)
                    ApiResult.Loading -> pending
                }
                val stillListed = _state.value.questionImages.any { it.id == pending.id }
                if (!stillListed) {
                    done.serverId?.let { fileRepo.deleteImage(it) }
                    return@launch
                }
                _state.update { s ->
                    s.copy(questionImages = s.questionImages.map { if (it.id == pending.id) done else it })
                }
                if (done.state == UploadState.ERROR) {
                    _state.update { it.copy(message = "Upload failed: ${done.error}") }
                }
            }
        }
    }

    fun removeQuestionImage(id: Long) {
        val target = _state.value.questionImages.firstOrNull { it.id == id } ?: return
        _state.update { s -> s.copy(questionImages = s.questionImages.filterNot { it.id == id }) }
        target.serverId?.let { serverId -> viewModelScope.launch { fileRepo.deleteImage(serverId) } }
    }

    // -------------------------------------------------------------------------
    // Step 3: Answer Key
    // -------------------------------------------------------------------------

    /** Set question [index]'s answers; tapping selected clears it. */
    fun setAnswer(index: Int, option: String) = _state.update { s ->
        if (index !in s.answerKey.indices) return@update s
        val list = s.answerKey.toMutableList()
        // Single-choice MCQs: tapping replaces the current answer; tapping the
        // selected bubble again clears it.
        list[index] = if (s.answerKey[index].singleOrNull() == option) emptyList() else listOf(option)
        s.copy(answerKey = list)
    }

    /** Extract answer key from uploaded image via /api/app/exams/{id}/answers/extract/ */
    fun extractAnswerKey(imageId: Int, examId: Int) {
        viewModelScope.launch {
            _state.update { it.copy(message = "Extracting answer key…") }
            when (val r = appRepo.extractExamAnswers(examId, imageId)) {
                is ApiResult.Ok -> {
                    val extracted = r.value.answers.associate { it.questionNumber to it.correctOptions }
                    val updatedKey = _state.value.answerKey.mapIndexed { i, _ ->
                        extracted[i + 1] ?: emptyList()
                    }
                    _state.update {
                        it.copy(
                            answerKey = updatedKey,
                            message = if (r.value.requiresReview) "Answers extracted — review conflicts" else "Answer key extracted"
                        )
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(message = "Extraction failed: ${r.message}") }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Option B of the answer key: upload a photo of a filled key sheet, then run
     * extraction on it. Needs the assessment to exist first (extraction is
     * exam-scoped), so it is only offered once [EvaluationState.examId] is set.
     */
    fun extractAnswerKeyFromPhoto(file: File) {
        val examId = _state.value.evaluation.examId
        if (examId == null) {
            _state.update { it.copy(message = "Create the assessment first") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(message = "Uploading answer sheet photo…") }
            val imageId = when (val result = fileRepo.uploadImage(file)) {
                is ApiResult.Ok -> result.value.id
                is ApiResult.Err -> {
                    _state.update { it.copy(message = "Upload failed: ${result.message}") }
                    null
                }
                ApiResult.Loading -> null
            }
            if (imageId == null) {
                _state.update { it.copy(message = "Upload failed: no image id returned") }
                return@launch
            }
            extractAnswerKey(imageId, examId)
        }
    }

    // -------------------------------------------------------------------------
    // Step 4: Sheet Templates
    // -------------------------------------------------------------------------

    fun onTemplateName(name: String) = _state.update {
        it.copy(selectedTemplateName = name)
    }

    fun setMessage(msg: String?) = _state.update {
        it.copy(message = msg)
    }

    fun setSelectedTemplate(template: SheetTemplateDto) {
        _state.update {
            it.copy(
                selectedTemplateId = template.id,
                selectedTemplateName = template.name,
                needsTemplateSelection = false,
            )
        }
        persistTemplate()
    }

    fun clearSelectedTemplate() = _state.update {
        it.copy(selectedTemplateId = null, selectedTemplateName = null)
    }

    /**
     * Persists the current template selection to disk so it survives an app
     * restart when the teacher re-enters the "Upload Another Batch" path.
     */
    private fun persistTemplate() {
        val s = _state.value
        val examId = s.evaluation.examId
        val templateId = s.selectedTemplateId
        if (examId == null || templateId == null) return
        val store = templateStore ?: return
        viewModelScope.launch {
            store.save(examId, templateId, s.selectedTemplateName)
        }
    }

    /**
     * Loads the persisted template selection for [examId] and restores it in
     * state so `needsTemplateSelection` is cleared. Falls back to
     * `needsTemplateSelection = true` when no persisted value exists.
     */
    private suspend fun restoreTemplate(examId: Int) {
        val store = templateStore ?: run {
            _state.update { it.copy(needsTemplateSelection = true) }
            return
        }
        val restored = store.load(examId)
        if (restored == null) {
            _state.update { it.copy(needsTemplateSelection = true) }
        } else {
            _state.update {
                it.copy(
                    selectedTemplateId = restored.first,
                    selectedTemplateName = restored.second,
                    needsTemplateSelection = false,
                )
            }
        }
    }

    /** Create new template from uploaded image via the collection endpoint. */
    fun createTemplate(name: String, imageId: Int) {
        val examId = _state.value.evaluation.examId
        viewModelScope.launch {
            when (val r = appRepo.createTemplateForExam(SheetTemplateCreateRequest(name = name, imageId = imageId, examId = examId))) {
                is ApiResult.Ok -> {
                _state.update {
                    it.copy(
                        selectedTemplateId = r.value.id,
                        selectedTemplateName = r.value.name,
                        createdTemplate = r.value,
                        needsTemplateSelection = false,
                        // Drop the in-flight "Creating template…" indicator; the
                        // green "Template selected" card replaces it.
                        message = null,
                    )
                }
                persistTemplate()
            }
                is ApiResult.Err -> _state.update { it.copy(message = "Template creation failed: ${r.message}") }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Load existing templates for reuse in the template step. */
    fun loadExistingTemplates() {
        viewModelScope.launch {
            when (val r = appRepo.listTemplates()) {
                is ApiResult.Ok -> _state.update { it.copy(existingTemplates = r.value) }
                is ApiResult.Err -> _state.update { it.copy(message = "Failed to load templates: ${r.message}") }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Upload a reference OMR sheet image and run the non-persisting preview.
     *
     * Unlike the old create-on-upload path, this does NOT save a template: it
     * extracts the grid, stores it in [AssessmentUiState.templatePreview] and
     * lets the teacher verify the detected question grid / option count / roll
     * & registration fields against the aligned PNG before confirming.
     */
    fun uploadTemplateImage(file: File, name: String) {
        viewModelScope.launch {
            _state.update { it.copy(message = "Uploading template image…") }
            when (val result = fileRepo.uploadImage(file)) {
                is ApiResult.Ok -> {
                    val imageId = result.value.id
                    if (imageId == null) {
                        _state.update { it.copy(message = "Upload failed: no image id returned") }
                        return@launch
                    }
                    _state.update { s ->
                        s.copy(
                            previewImageId = imageId,
                            selectedTemplateName = s.selectedTemplateName ?: name,
                        )
                    }
                    previewTemplate(imageId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = "Upload failed: ${result.message}") }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Run the server's template extraction against an uploaded reference image
     * (POST /api/app/sheet-templates/preview/) and stash the result for the
     * teacher to verify. When an exam exists the request carries it so the
     * response's `compatible` flag reflects that exam's question/option counts.
     *
     * The preview route is not part of the current backend; when it answers
     * 404 or 405 (method not allowed) we fall back to
     * [createTemplateFromPreviewImage], which creates the template directly
     * (the create endpoint runs the same extraction) so the flow still works.
     */
    fun previewTemplate(imageId: Int) {
        if (_state.value.previewingTemplate) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    previewingTemplate = true,
                    templatePreview = null,
                    message = "Generating template preview…",
                )
            }
            val examId = _state.value.evaluation.examId
            when (val r = appRepo.previewSheetTemplate(imageId, examId)) {
                is ApiResult.Ok -> {
                    _state.update {
                        it.copy(
                            previewImageId = imageId,
                            templatePreview = r.value,
                            previewingTemplate = false,
                            message = "Template detected — please review",
                        )
                    }
                }
                is ApiResult.Err -> {
                    // A missing preview route surfaces as 404 on some servers and
                    // 405 (method not allowed) on others — both mean "no preview
                    // here, fall back to creating the template directly."
                    if (r.code == 404 || r.code == 405) {
                        createTemplateFromPreviewImage(imageId, examId)
                    } else {
                        _state.update {
                            it.copy(
                                previewingTemplate = false,
                                templatePreview = null,
                                message = "Template preview failed: ${r.message}",
                            )
                        }
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Fallback for backends that don't expose the non-persisting preview route
     * (HTTP 404 or 405 from `POST /api/app/sheet-templates/preview/`): create
     * the template straight from the uploaded reference image and select it,
     * mirroring [confirmTemplatePreview]'s success handling. The teacher skips
     * the pre-save review of the detected grid — the structure summary still
     * shows in the success card — and the name comes from what they typed,
     * with the same generated fallback [autoCreateTemplateFromFirstSheet]
     * uses. Requires the exam row to exist, since template creation is
     * exam-scoped; without it there is no valid endpoint to call.
     */
    private fun createTemplateFromPreviewImage(imageId: Int, examId: Int?) {
        // The collection create endpoint works with or without an exam; the
        // exam id (when present) is carried in the body for later association.
        // So we no longer require the exam row to exist before creating the
        // template from the uploaded reference image.
        viewModelScope.launch {
            _state.update { it.copy(message = "Preview unavailable on this server — creating template from the reference sheet…") }
            val name = _state.value.selectedTemplateName?.takeIf { it.isNotBlank() }
                ?: "Auto sheet ${examId ?: 0}-$imageId"
            when (val r = appRepo.createTemplateForExam(SheetTemplateCreateRequest(
                name = name,
                imageId = imageId,
                examId = examId,
            ))) {                is ApiResult.Ok -> {
                    _state.update {
                        it.copy(
                            selectedTemplateId = r.value.id,
                            selectedTemplateName = r.value.name,
                            createdTemplate = r.value,
                            needsTemplateSelection = false,
                            templatePreview = null,
                            previewImageId = null,
                            previewingTemplate = false,
                            message = null,
                        )
                    }
                    persistTemplate()
                }
                is ApiResult.Err -> _state.update {
                    it.copy(
                        previewingTemplate = false,
                        templatePreview = null,
                        message = "Template creation failed: ${r.message}",
                    )
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Teacher confirmed the preview: persist the template from the already-
     * uploaded reference image, then select it so the flow can continue.
     * Works with or without an exam row; the exam id (when present) is carried
     * in the request body for later association.
     */
    fun confirmTemplatePreview(name: String) {
        val imageId = _state.value.previewImageId
        val preview = _state.value.templatePreview
        val examId = _state.value.evaluation.examId
        if (imageId == null || preview == null) {
            _state.update { it.copy(message = "No template preview to confirm") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(message = "Saving template…") }
            when (val r = appRepo.createTemplateForExam(SheetTemplateCreateRequest(name = name, imageId = imageId, examId = examId))) {
                is ApiResult.Ok -> {
                    _state.update {
                        it.copy(
                            selectedTemplateId = r.value.id,
                            selectedTemplateName = r.value.name,
                            createdTemplate = r.value,
                            needsTemplateSelection = false,
                            templatePreview = null,
                            previewingTemplate = false,
                            message = null,
                        )
                    }
                    persistTemplate()
                }
                is ApiResult.Err -> _state.update { it.copy(message = "Template creation failed: ${r.message}") }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Discard the in-flight preview (teacher re-chooses a different image). */
    fun clearTemplatePreview() = _state.update {
        it.copy(templatePreview = null, previewImageId = null, previewingTemplate = false)
    }

    /**
     * "Configure the template later": leave the template step without selecting
     * or creating one. The assessment is still created/kept and sheets can be
     * uploaded at any time; the template is configured when a batch is started.
     */
    fun skipTemplate() = _state.update {
        it.copy(templatePreview = null, previewImageId = null, previewingTemplate = false)
    }

    /**
     * Auto-create a template from the first uploaded sheet, select it, and start
     * the batch. This is the template step's own "auto from first sheet" action
     * — the only place the app is allowed to trigger auto-creation.
     * [startEvaluation] never auto-creates on its own; it only reports a missing
     * template so the teacher can pick one in the template step.
     *
     * Uses the standard sheet-template create endpoint
     * (POST /api/app/sheet-templates/), which accepts an optional
     * [SheetTemplateCreateRequest.examId] for validation against the exam.
     */
    fun autoCreateTemplateFromFirstSheet() {
        val s = _state.value
        if (s.creatingBatch) return
        val imageId = s.sheetImageIds.firstOrNull()
        if (imageId == null) {
            _state.update { it.copy(message = "Upload at least one answer sheet before auto-creating a template") }
            return
        }
        val examId = s.evaluation.examId
            ?: run {
                _state.update {
                    it.copy(message = "Create the exam first — the template must be attached to it")
                }
                return
            }
        // The backend create endpoint currently requires a non-empty name, so
        // generate one from the exam and image ids. This matches the user's
        // suggestion: auto-create behaves like manually picking the first
        // sheet — the teacher can rename or replace the template afterwards.
        val autoName = "Auto sheet $examId-${imageId}"
        viewModelScope.launch {
            _state.update { it.copy(creatingBatch = true, message = "Creating template from first sheet…") }
            when (val r = appRepo.createTemplateForExam(SheetTemplateCreateRequest(
                name = autoName,
                imageId = imageId,
                examId = examId,
            ))) {
                is ApiResult.Ok -> {
                    val created = r.value
                    _state.update {
                        it.copy(
                            selectedTemplateId = created.id,
                            selectedTemplateName = created.name,
                            needsTemplateSelection = false,
                            creatingBatch = false,
                        )
                    }
                    // Auto-created templates are session-scoped and are NOT
                    // persisted to TemplateStore — the next batch re-creates
                    // from its first sheet.
                    createBatchAndPoll(examId, created.id, s.sheetImageIds, onResult = {})
                }
                is ApiResult.Err -> _state.update {
                    it.copy(creatingBatch = false, message = "Auto-template creation failed: ${r.message}")
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    // -------------------------------------------------------------------------
    // Step 5: Student Answer Sheets
    // -------------------------------------------------------------------------

    /** Upload student answer sheets to api/file/image/ (field="image", max 5MB) */
    fun uploadSubmissions(files: List<File>) {
        files.forEach { file ->
            val pending = UploadedFile(
                localName = file.name,
                displaySize = com.autograde.util.humanSize(file.length()),
                localPath = file.absolutePath,
                id = nextId++,
            )
            _state.update { it.copy(submissions = it.submissions + pending) }
            viewModelScope.launch {
                val done = when (val result = fileRepo.uploadImage(file)) {
                    is ApiResult.Ok -> pending.copy(
                        state = UploadState.DONE,
                        serverId = result.value.id,
                        serverPath = result.value.imagePath,
                    )
                    is ApiResult.Err -> pending.copy(state = UploadState.ERROR, error = result.message)
                    ApiResult.Loading -> pending
                }
                val stillListed = _state.value.submissions.any { it.id == pending.id }
                if (!stillListed) {
                    done.serverId?.let { fileRepo.deleteImage(it) }
                    return@launch
                }
                _state.update { s ->
                    s.copy(submissions = s.submissions.map { if (it.id == pending.id) done else it })
                }
                if (done.state == UploadState.ERROR) {
                    _state.update { it.copy(message = "Upload failed: ${done.error}") }
                }
            }
        }
    }

    fun removeSubmission(id: Long) {
        val target = _state.value.submissions.firstOrNull { it.id == id } ?: return
        _state.update { s -> s.copy(submissions = s.submissions.filterNot { it.id == id }) }
        target.serverId?.let { serverId -> viewModelScope.launch { fileRepo.deleteImage(serverId) } }
    }

    // -------------------------------------------------------------------------
    // Step 1: Create Assessment
    // -------------------------------------------------------------------------

    /**
     * Creates the exam (POST /api/app/exams/). Idempotent: when an exam id is
     * already stored (back navigation / re-entry) it is verified with a GET and
     * reused instead of spawning a duplicate. Calls [onResult](true) only after
     * the exam exists server-side.
     */
    fun createExam(onResult: (Boolean) -> Unit) {
        if (_state.value.creatingExam) return
        viewModelScope.launch {
            _state.update { it.copy(creatingExam = true) }
            val exam = createExamInternal()
            _state.update {
                it.copy(
                    creatingExam = false,
                    // createExamInternal already surfaced a raw API error; only
                    // stamp the success note when we actually have an exam.
                    message = if (exam != null) "Exam created" else it.message,
                )
            }
            onResult(exam != null)
        }
    }

    private suspend fun createExamInternal(): ExamDto? {
        val s = _state.value
        // Idempotent: re-entry (back navigation, recomposition) must not spawn a
        // second exam. Reuse the stored id after verifying it still exists.
        s.evaluation.examId?.let { id ->
            when (val r = appRepo.getExam(id)) {
                is ApiResult.Ok -> return r.value
                is ApiResult.Err -> return null
                ApiResult.Loading -> Unit
            }
        }
        val request = ExamCreateRequest(
            title = s.title.trim().ifBlank { "Untitled Exam" },
            subject = s.subject.trim(),
            classOrBatch = s.className.trim(),
            class_or_batch = s.className.trim(),
            section = s.section.trim().ifEmpty { null },
            examYear = s.examYear.trim().ifBlank { currentYearLabel() },
            examDate = toIsoDate(s.examDate),
            examTime = s.examTime.ifBlank { null },
            examType = s.examType.lowercase(),
            marks = s.totalMarks.toIntOrNull() ?: 100,
            questionCount = s.questionCount,
            mcqMark = s.mcqMark.toDoubleOrNull() ?: 1.0,
            negativeMarks = s.negativeMarks.toDoubleOrNull() ?: 0.0,
        )
        return when (val r = appRepo.createExam(request)) {
            is ApiResult.Ok -> {
                _state.update { it.copy(evaluation = it.evaluation.copy(examId = r.value.id)) }
                r.value
            }
            is ApiResult.Err -> { _state.update { it.copy(message = r.message) }; null }
            ApiResult.Loading -> null
        }
    }

    // -------------------------------------------------------------------------
    // Step 2: Answer Key
    // -------------------------------------------------------------------------

    /** Saves the answer key (POST /api/app/exams/{id}/answers/); [onResult] gates navigation. */
    fun saveAnswerKey(onResult: (Boolean) -> Unit) {
        val examId = _state.value.evaluation.examId
        if (examId == null) {
            _state.update { it.copy(message = "Create the assessment first") }
            onResult(false)
            return
        }
        if (_state.value.savingKey) return
        viewModelScope.launch {
            _state.update { it.copy(savingKey = true) }
            val s = _state.value
            val answers = s.answerKey.withIndex()
                .mapNotNull { (i, opts) ->
                    if (opts.isEmpty()) null else AnswerEntry(i + 1, opts)
                }
            if (answers.isEmpty()) {
                _state.update { it.copy(savingKey = false, message = "Set at least one answer") }
                onResult(false)
                return@launch
            }
            // The exam was created with the question count set on step 1. If the
            // teacher changed it on this screen, sync the count onto the exam so
            // answers beyond the old value aren't rejected by the backend. This is
            // allowed while no scan batch exists (a fresh exam has none).
            val wantCount = s.questionCount
            val sync = when (val p = appRepo.patchExam(examId, ExamPatchRequest(questionCount = wantCount))) {
                is ApiResult.Ok -> true
                is ApiResult.Err -> {
                    _state.update { it.copy(message = "Couldn't update question count: ${p.message}") }
                    false
                }
                ApiResult.Loading -> false
            }
            if (!sync) { _state.update { it.copy(savingKey = false) }; onResult(false); return@launch }
            val ok = when (val r = appRepo.setExamAnswers(examId, ExamAnswerSetRequest(answers))) {
                is ApiResult.Ok -> true
                is ApiResult.Err -> {
                    _state.update { it.copy(message = "Couldn't save the answer key: ${r.message}") }
                    false
                }
                ApiResult.Loading -> false
            }
            _state.update { it.copy(savingKey = false, message = if (ok) "Answer key saved" else null) }
            onResult(ok)
        }
    }

    // -------------------------------------------------------------------------
    // Step 4: Collect Submissions → Start Evaluation
    // -------------------------------------------------------------------------

    /**
     * Creates the scan batch (POST /api/app/answer-sheet-batch/) from the stored
     * exam, template and uploaded-sheet image ids, then starts polling. Guards
     * against duplicate batches from repeated taps or recomposition: while a
     * batch is being created the call is ignored; once one exists it is reused.
     *
     * If no template is selected (teacher chose "skip/auto-from-first-sheet" during
     * assessment creation), this will auto-create a template from the first
     * uploaded sheet before creating the batch.
     */
    fun startEvaluation(onResult: (Boolean) -> Unit) {
        val s = _state.value
        if (s.creatingBatch) return
        s.evaluation.batchId?.let {
            onResult(true)
            return
        }
        val examId = s.evaluation.examId
        var templateId = s.selectedTemplateId
        if (examId == null) {
            _state.update { it.copy(message = "Complete the earlier steps first") }
            onResult(false)
            return
        }
        val imageIds = s.sheetImageIds
        if (imageIds.isEmpty()) {
            _state.update { it.copy(message = "Upload at least one answer sheet") }
            onResult(false)
            return
        }

        // No template selected: auto-create from the first uploaded sheet.
        // This is the only path that may trigger auto-creation on the upload
        // flow — the template screen is not shown for OMR_UPLOAD.
        if (templateId == null) {
            viewModelScope.launch {
                val imageId = s.sheetImageIds.firstOrNull()
                if (imageId == null) {
                    _state.update { it.copy(message = "Upload at least one answer sheet") }
                    onResult(false)
                    return@launch
                }
                val autoName = "Auto sheet $examId-$imageId"
                when (val r = appRepo.createTemplateForExam(SheetTemplateCreateRequest(
                    name = autoName,
                    imageId = imageId,
                    examId = examId,
                ))) {
                    is ApiResult.Ok -> {
                        _state.update {
                            it.copy(
                                selectedTemplateId = r.value.id,
                                selectedTemplateName = r.value.name,
                                needsTemplateSelection = false,
                                creatingBatch = false,
                                message = null,
                            )
                        }
                        // Auto-created templates are NOT persisted — they are
                        // session-scoped. The next "upload another batch" will
                        // auto-create again from that batch's first sheet.
                        createBatchAndPoll(examId, r.value.id, s.sheetImageIds, onResult)
                    }
                    is ApiResult.Err -> {
                        _state.update { it.copy(message = "Auto-template creation failed: ${r.message}") }
                        onResult(false)
                    }
                    ApiResult.Loading -> Unit
                }
            }
            return
        }
        createBatchAndPoll(examId, templateId, imageIds, onResult)
    }

    /** Internal: create batch and start polling. */
    private fun createBatchAndPoll(
        examId: Int,
        templateId: Int,
        imageIds: List<Int>,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(creatingBatch = true, message = "Creating scan batch…") }
            val batch = createBatch(examId, templateId, imageIds)
            _state.update { it.copy(creatingBatch = false) }
            if (batch == null) {
                onResult(false)
                return@launch
            }
            onResult(true)
            pollBatch(batch.id)
        }
    }

    /**
     * Initializes the upload context when the teacher wants to add a new batch
     * to an EXISTING assessment (rather than creating a new one from scratch).
     * Sets [examId] and clears any batch/template from a previous session so
     * [startEvaluation] can target this exam.
     *
     * Also fetches the exam's existing batches: if one already has a template,
     * that template is pre-selected so new sheets reuse it instead of
     * auto-creating a new one.
     */
    fun initializeUploadContext(examId: Int) {
        _state.update {
            it.copy(
                evaluation = it.evaluation.copy(examId = examId, batchId = null, batch = null),
                // Reset batch state so the collect step can start fresh.
                submissions = emptyList(),
            )
        }
        // Load the exam's existing batches to pre-select the template. When one
        // is found, the collect step can start evaluation directly. When no
        // batch has a template, fall back to the locally persisted selection
        // (saved when the teacher last picked or created a template for this
        // exam); only if that is also missing does the collect step route to
        // the template screen.
        viewModelScope.launch {
            when (val r = appRepo.listBatches(examId = examId, limit = 1)) {
                is ApiResult.Ok -> {
                    val first = r.value.firstOrNull()
                    if (first != null && first.template > 0) {
                        _state.update {
                            it.copy(
                                selectedTemplateId = first.template,
                                // We don't have the template name from the batch;
                                // startEvaluation only needs the id. The name
                                // will show a generic label if null.
                                selectedTemplateName = it.selectedTemplateName,
                                needsTemplateSelection = false,
                            )
                        }
                    } else {
                        // No batch template — try the locally persisted one.
                        restoreTemplate(examId)
                    }
                }
                is ApiResult.Err -> {
                    // API failed — still try the locally persisted one.
                    restoreTemplate(examId)
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Resumes polling an already-created batch (Processing screen re-entry,
     * back navigation). No-op when there is no batch, a poll loop is already
     * running, or the batch has reached a terminal state.
     */
    fun resumePolling() {
        val evaluation = _state.value.evaluation
        val batchId = evaluation.batchId ?: return
        if (pollJob?.isActive == true) return
        val status = evaluation.batch?.status
        if (status in TERMINAL_BATCH_STATUSES && !evaluation.stalled) return
        pollJob = viewModelScope.launch { pollBatch(batchId) }
    }

    private suspend fun createBatch(examId: Int, templateId: Int, imageIds: List<Int>): ScanBatchDto? {
        val request = ScanBatchCreateRequest(exam = examId, template = templateId, imageIds = imageIds)
        return when (val r = appRepo.createBatch(request)) {
            is ApiResult.Ok -> {
                _state.update { it.copy(evaluation = it.evaluation.copy(batchId = r.value.id)) }
                r.value
            }
            is ApiResult.Err -> { _state.update { it.copy(message = r.message) }; null }
            ApiResult.Loading -> null
        }
    }

    private suspend fun pollBatch(batchId: Int) {
        _state.update { it.copy(evaluation = _state.value.evaluation.copy(batchId = batchId)) }
        var failures = 0
        while (true) {
            when (val r = appRepo.getBatch(batchId)) {
                is ApiResult.Ok -> {
                    failures = 0
                    val batch = r.value
                    _state.update {
                        it.copy(evaluation = it.evaluation.copy(batch = batch, error = null))
                    }
                    if (batch.status in TERMINAL_BATCH_STATUSES) {
                        loadFlaggedSheetIds(batchId)
                        _state.update {
                            it.copy(
                                message = if (batch.status == "done") "Scanning complete!"
                                else "Scanning finished with issues"
                            )
                        }
                        return
                    }
                }
                is ApiResult.Err -> {
                    if (++failures >= MAX_POLL_FAILURES || r.code in 400..499) {
                        _state.update {
                            it.copy(
                                evaluation = it.evaluation.copy(error = r.message),
                                message = r.message,
                            )
                        }
                        return
                    }
                }
                ApiResult.Loading -> Unit
            }
            delay(pollIntervalMs)
        }
    }

    /**
     * Fetches the ids of sheets the server flagged for review (GET
     * /api/app/answer-sheets/?batch=…&status=needs_review) so the Processing
     * screen can send the teacher straight to the first flagged sheet. Best
     * effort: on failure the list stays empty and review is still reachable
     * from the submissions list.
     */
    private suspend fun loadFlaggedSheetIds(batchId: Int) {
        when (val r = appRepo.listAnswerSheets(batchId, status = "needs_review")) {
            is ApiResult.Ok -> {
                val ids = r.value.map { it.id }
                _state.update { it.copy(evaluation = it.evaluation.copy(flaggedSheetIds = ids)) }
            }
            is ApiResult.Err -> Unit
            ApiResult.Loading -> Unit
        }
    }

    /** Retry failed sheets in the batch. */
    fun retryFailed() {
        val batchId = _state.value.evaluation.batchId ?: return
        viewModelScope.launch {
            _state.update { it.copy(message = "Retrying failed sheets…") }
            when (val r = appRepo.retryFailedBatch(batchId)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Retry queued") }
                    pollBatch(batchId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Re-upload one failed sheet, by row id. */
    fun retrySubmission(id: Long) {
        val target = _state.value.submissions.firstOrNull { it.id == id } ?: return
        if (target.state != UploadState.ERROR) return
        _state.update { s ->
            s.copy(submissions = s.submissions.map {
                if (it.id == id) it.copy(state = UploadState.UPLOADING, error = null) else it
            })
        }
        viewModelScope.launch {
            val file = target.localPath?.let { File(it) }
            if (file == null || !file.exists()) {
                _state.update { s ->
                    s.copy(submissions = s.submissions.map {
                        if (it.id == id) it.copy(state = UploadState.ERROR, error = "Original file is gone — remove and re-add the sheet") else it
                    })
                }
                return@launch
            }
            val done = when (val result = fileRepo.uploadImage(file)) {
                is ApiResult.Ok -> target.copy(
                    state = UploadState.DONE,
                    serverId = result.value.id,
                    serverPath = result.value.imagePath,
                    error = null,
                )
                is ApiResult.Err -> target.copy(state = UploadState.ERROR, error = result.message)
                ApiResult.Loading -> target
            }
            _state.update { s ->
                s.copy(submissions = s.submissions.map { if (it.id == id) done else it })
            }
            if (done.state == UploadState.ERROR) {
                _state.update { it.copy(message = "Upload failed: ${done.error}") }
            }
        }
    }

    fun reset() {
        pollJob?.cancel()
        _state.value = AssessmentUiState()
    }

    companion object {
        const val POLL_INTERVAL_MS = 1_000L
        const val MAX_POLL_FAILURES = 5
        private val TERMINAL_BATCH_STATUSES = setOf("done", "failed", "done_with_errors")
    }
}