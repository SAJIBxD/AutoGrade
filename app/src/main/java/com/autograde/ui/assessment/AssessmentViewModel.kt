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

const val DEFAULT_QUESTIONS = 30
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
    val createdTemplate: SheetTemplateDto? = null,
    val existingTemplates: List<SheetTemplateDto> = emptyList(),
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
 *    `uploadTemplateImage` (POST /api/file/image/ → POST /api/app/sheet-templates/)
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
            val answers = _state.value.answerKey.withIndex()
                .mapNotNull { (i, opts) ->
                    if (opts.isEmpty()) null else AnswerEntry(i + 1, opts)
                }
            if (answers.isEmpty()) {
                _state.update { it.copy(savingKey = false, message = "Set at least one answer") }
                onResult(false)
                return@launch
            }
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
     */
    fun startEvaluation(onResult: (Boolean) -> Unit) {
        val s = _state.value
        if (s.creatingBatch) return
        s.evaluation.batchId?.let {
            onResult(true)
            return
        }
        val examId = s.evaluation.examId
        val templateId = s.selectedTemplateId
        if (examId == null || templateId == null) {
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