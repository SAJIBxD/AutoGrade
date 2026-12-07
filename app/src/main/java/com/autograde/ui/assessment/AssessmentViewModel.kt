package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.AppRepository
import com.autograde.data.FileRepository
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

const val DEFAULT_QUESTIONS = 20
const val MIN_QUESTIONS = 1
const val MAX_QUESTIONS = 100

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
) {
    val done: Boolean get() = batch?.status == "done"
    val processing: Boolean get() = batch?.status == "processing"
    val doneWithErrors: Boolean get() = batch?.status == "done_with_errors"
    val hasError: Boolean get() = batch?.status == "failed" || batch?.status == "done_with_errors"
}

/** Step in the 8-step assessment creation flow. */
enum class AssessmentStep(
    val title: String,
    val description: String,
) {
    DETAILS("Exam Details", "Title, subject, class, marks"),
    QUESTIONS("Questions", "Upload question images, set options"),
    ANSWER_KEY("Answer Key", "Set correct answers or extract from photo"),
    TEMPLATE("Sheet Template", "Select or create bubble sheet template"),
    UPLOAD_SHEETS("Student Sheets", "Upload answer sheet images"),
    CREATE_BATCH("Create Batch", "Submit sheets for scanning"),
    PROCESSING("Processing", "Scanning and grading sheets"),
    RESULTS("Results", "View results and student reports"),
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
    val totalMarks: String = "100",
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
    val createdTemplate: SheetTemplateDto? = null,
    val existingTemplates: List<SheetTemplateDto> = emptyList(),
    // --- flow ---
    val currentStep: AssessmentStep = AssessmentStep.DETAILS,
    val evaluation: EvaluationState = EvaluationState(),
    val message: String? = null,
) {
    /** Step 1 is complete once there's a title, a year and a positive mark total. */
    val detailsValid: Boolean
        get() = title.isNotBlank() && examYear.trim().isNotBlank() && (totalMarks.toIntOrNull() ?: 0) > 0

    /** Step 2 complete when questions uploaded or question count set. */
    val questionsValid: Boolean
        get() = questionCount > 0

    /** Step 3 complete when all questions have answers. */
    val answerKeyComplete: Boolean
        get() = answerKey.isNotEmpty() && answerKey.all { it.isNotEmpty() }

    /** Step 4 complete when template selected. */
    val templateValid: Boolean
        get() = selectedTemplateId != null

    /** Step 5 complete when at least one sheet uploaded. */
    val sheetsValid: Boolean
        get() = uploadedSubmissions > 0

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

    /** Can move to next step? */
    fun canProceed(step: AssessmentStep): Boolean = when (step) {
        AssessmentStep.DETAILS -> detailsValid
        AssessmentStep.QUESTIONS -> questionsValid
        AssessmentStep.ANSWER_KEY -> answerKeyComplete
        AssessmentStep.TEMPLATE -> templateValid
        AssessmentStep.UPLOAD_SHEETS -> sheetsValid
        AssessmentStep.CREATE_BATCH -> uploadedSubmissions > 0 && selectedTemplateId != null
        AssessmentStep.PROCESSING -> true // auto-advances when batch completes
        AssessmentStep.RESULTS -> true
    }
}

/**
 * Owns the full 8-step DRF assessment creation flow:
 * 1. Create Exam (POST /api/app/exams/)
 * 2. Upload Questions + Images (POST /api/file/image/ → POST /api/app/questions/)
 * 3. Set/Extract Answer Key (POST /api/app/exams/{id}/answers/ or /extract/)
 * 4. Get/Create Sheet Template (GET/POST /api/app/sheet-templates/)
 * 5. Upload Student Sheets (POST /api/file/image/ with field "image")
 * 6. Create Batch (POST /api/app/answer-sheet-batch/)
 * 7. Poll Batch Status & Flagged Sheets (GET /api/app/answer-sheet-batch/{id}/)
 * 8. Results & Student Reports (GET /api/app/results/?exam={id})
 */
class AssessmentViewModel(
    private val fileRepo: FileRepository,
    private val appRepo: AppRepository,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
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
        val current = list[index]
        list[index] = if (option in current) current - option else current + option
        s.copy(answerKey = list)
    }

    /** Clear all answers for a question. */
    fun clearAnswer(index: Int) = _state.update { s ->
        if (index !in s.answerKey.indices) return@update s
        val list = s.answerKey.toMutableList()
        list[index] = emptyList()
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

    // -------------------------------------------------------------------------
    // Step 4: Sheet Templates
    // -------------------------------------------------------------------------

    fun onTemplateName(name: String) = _state.update {
        it.copy(selectedTemplateName = name)
    }

    fun setMessage(msg: String?) = _state.update {
        it.copy(message = msg)
    }

    fun setSelectedTemplate(template: SheetTemplateDto) = _state.update {
        it.copy(selectedTemplateId = template.id, selectedTemplateName = template.name)
    }

    fun clearSelectedTemplate() = _state.update {
        it.copy(selectedTemplateId = null, selectedTemplateName = null)
    }

    /** Create new template from uploaded image via /api/app/sheet-templates/ */
    fun createTemplate(name: String, imageId: Int) {
        viewModelScope.launch {
            when (val r = appRepo.createTemplate(SheetTemplateCreateRequest(name, imageId))) {
                is ApiResult.Ok -> {
                    _state.update {
                        it.copy(
                            selectedTemplateId = r.value.id,
                            selectedTemplateName = r.value.name,
                            createdTemplate = r.value,
                        )
                    }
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

    /** Upload a reference OMR sheet image, then create the template from it. */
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
                    _state.update { it.copy(message = "Creating template…") }
                    createTemplate(name, imageId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = "Upload failed: ${result.message}") }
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
    // Navigation
    // -------------------------------------------------------------------------

    fun goToStep(step: AssessmentStep) {
        _state.update { it.copy(currentStep = step) }
    }

    fun nextStep() {
        val current = _state.value.currentStep
        val steps = AssessmentStep.values()
        val idx = steps.indexOf(current)
        if (idx + 1 < steps.size) {
            _state.update { it.copy(currentStep = steps[idx + 1]) }
        }
    }

    fun prevStep() {
        val current = _state.value.currentStep
        val steps = AssessmentStep.values()
        val idx = steps.indexOf(current)
        if (idx > 0) {
            _state.update { it.copy(currentStep = steps[idx - 1]) }
        }
    }

    // -------------------------------------------------------------------------
    // Full Flow Execution (Steps 1-8)
    // -------------------------------------------------------------------------

    /**
     * Execute the complete 8-step flow:
     * 1. Create Exam
     * 2. Create Questions with uploaded images
     * 3. Set Answer Key
     * 4. (Template already selected)
     * 5. (Sheets already uploaded)
     * 6. Create Batch
     * 7. Poll Batch
     * 8. Navigate to Results
     */
    fun executeFullFlow() {
        if (pollJob?.isActive == true) return
        // If the exam already exists, jump straight to the batch stage instead of
        // re-running question/answer creation (which the flow re-fires on each
        // ProcessingScreen compose). A fresh empty exam can't be batched, so we
        // must reuse the one with questions.
        if (_state.value.evaluation.examId != null) {
            startBatchStage()
            return
        }
        pollJob = viewModelScope.launch {
            _state.update { it.copy(currentStep = AssessmentStep.QUESTIONS) }

            // Step 1: Create Exam
            val exam = createExam() ?: return@launch
            _state.update { it.copy(currentStep = AssessmentStep.QUESTIONS, message = "Exam created") }

            // The OMR answer-key screen only tracks a question count and the
            // bubble choices — it does not upload question-paper images. The
            // backend `setExamAnswers` endpoint creates the exam's single
            // question-paper row on its own (via `ensure_exam_question`), so
            // there is no `createQuestions` step to run here.

            // Step 3: Set Answer Key
            val answerKeySet = setAnswerKey(exam.id)
            if (!answerKeySet) return@launch
            _state.update { it.copy(currentStep = AssessmentStep.TEMPLATE, message = "Answer key set") }

            // Step 4: Template already selected
            val templateId = _state.value.selectedTemplateId ?: return@launch
            _state.update { it.copy(currentStep = AssessmentStep.UPLOAD_SHEETS, message = "Template selected") }

            // Step 5: Sheets already uploaded
            val sheetImageIds = _state.value.submissions
                .filter { it.state == UploadState.DONE }
                .mapNotNull { it.serverId }
            if (sheetImageIds.isEmpty()) {
                _state.update { it.copy(message = "Upload at least one answer sheet") }
                return@launch
            }
            _state.update { it.copy(currentStep = AssessmentStep.CREATE_BATCH, message = "Sheets uploaded") }

            // Step 6: Create Batch
            val batch = createBatch(exam.id, templateId, sheetImageIds) ?: return@launch
            _state.update { it.copy(currentStep = AssessmentStep.PROCESSING, message = "Batch created, scanning…") }

            // Step 7: Poll Batch
            pollBatch(batch.id)

            // Step 8: Results handled by UI navigation
        }
    }

    /**
     * Resume the flow at the batch stage for an exam we already created. This is
     * the path [executeFullFlow] takes when an exam id is present — the questions
     * and answer key were set on the first pass, so re-creating the exam or the
     * questions would only spawn a duplicate empty exam that can't be batched.
     */
    private fun startBatchStage() {
        pollJob = viewModelScope.launch {
            val examId = _state.value.evaluation.examId ?: return@launch
            val templateId = _state.value.selectedTemplateId
            if (templateId == null) {
                _state.update { it.copy(message = "Select a sheet template") }
                return@launch
            }
            val sheetImageIds = _state.value.submissions
                .filter { it.state == UploadState.DONE }
                .mapNotNull { it.serverId }
            if (sheetImageIds.isEmpty()) {
                _state.update { it.copy(message = "Upload at least one answer sheet") }
                return@launch
            }
            _state.update { it.copy(currentStep = AssessmentStep.CREATE_BATCH, message = "Resuming scan") }
            val batch = createBatch(examId, templateId, sheetImageIds) ?: return@launch
            _state.update { it.copy(currentStep = AssessmentStep.PROCESSING, message = "Batch created, scanning…") }
            pollBatch(batch.id)
        }
    }

    private suspend fun createExam(): ExamDto? {
        val s = _state.value
        // Idempotent: the flow can re-enter (e.g. ProcessingScreen refires onStart
        // on each compose). Reuse the exam we already created instead of spawning
        // a fresh empty one on every pass — a batch needs questions, and a brand-new
        // exam has none, so it can never be graded.
        s.evaluation.examId?.let { id ->
            when (val r = appRepo.getExam(id)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Reusing exam ${id}") }
                    return r.value
                }
                is ApiResult.Err -> {
                    _state.update { it.copy(message = r.message) }
                    return null
                }
                ApiResult.Loading -> Unit
            }
        }
        _state.update { it.copy(message = "Creating exam…") }
        val request = ExamCreateRequest(
            title = s.title.trim().ifBlank { "Untitled Exam" },
            subject = s.subject.trim(),
            classOrBatch = s.className.trim(),
            class_or_batch = s.className.trim(),
            section = s.section.trim().ifEmpty { null },
            examYear = s.examYear.trim(),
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


    private suspend fun setAnswerKey(examId: Int): Boolean {
        _state.update { it.copy(message = "Setting answer key…") }
        val answers = _state.value.answerKey.withIndex()
            .mapNotNull { (i, opts) ->
                if (opts.isEmpty()) null else AnswerEntry(i + 1, opts)
            }
        if (answers.isEmpty()) {
            _state.update { it.copy(message = "Set at least one answer") }
            return false
        }
        val request = ExamAnswerSetRequest(answers)
        return when (val r = appRepo.setExamAnswers(examId, request)) {
            is ApiResult.Ok -> true
            is ApiResult.Err -> { _state.update { it.copy(message = r.message) }; false }
            ApiResult.Loading -> false
        }
    }

    private suspend fun createBatch(examId: Int, templateId: Int, imageIds: List<Int>): ScanBatchDto? {
        _state.update { it.copy(message = "Creating scan batch…") }
        val request = ScanBatchCreateRequest(exam = examId, template = templateId, imageIds = imageIds)
        return when (val r = appRepo.createBatch(request)) {
            is ApiResult.Ok -> r.value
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
                        it.copy(
                            evaluation = it.evaluation.copy(batch = batch),
                            currentStep = if (batch.status == "done" || batch.status == "failed" || batch.status == "done_with_errors") {
                                AssessmentStep.RESULTS
                            } else {
                                AssessmentStep.PROCESSING
                            },
                        )
                    }
                    if (batch.status == "done" || batch.status == "failed" || batch.status == "done_with_errors") {
                        if (batch.status == "done") {
                            _state.update { it.copy(message = "Scanning complete!") }
                        } else {
                            _state.update { it.copy(message = "Scanning finished with issues") }
                        }
                        return
                    }
                }
                is ApiResult.Err -> {
                    if (++failures >= MAX_POLL_FAILURES || r.code in 400..499) {
                        _state.update { it.copy(message = r.message, currentStep = AssessmentStep.RESULTS) }
                        return
                    }
                }
                ApiResult.Loading -> Unit
            }
            delay(pollIntervalMs)
        }
    }

    /** Retry failed sheets in the batch. */
    fun retryFailed() {
        val batchId = _state.value.evaluation.batchId ?: return
        viewModelScope.launch {
            _state.update { it.copy(message = "Retrying failed sheets…") }
            when (val r = appRepo.retryFailedBatch(batchId)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Retry queued", currentStep = AssessmentStep.PROCESSING) }
                    pollBatch(batchId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
                ApiResult.Loading -> Unit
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
    }
}