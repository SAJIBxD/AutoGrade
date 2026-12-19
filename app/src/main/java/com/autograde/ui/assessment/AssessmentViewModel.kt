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
    val subject: String = "",
    val className: String = "",
    val examYear: String = currentYearLabel(),
    val examDate: String = todayLabel(),
    val examTime: String = "",
    val totalMarks: String = "30",
    val mcqMark: String = "1.0",
    val negativeMarks: String = "0.0",
    val examType: String = "MCQ",
    val questionCount: Int = DEFAULT_QUESTIONS,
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
    /**
     * True between picking a reference sheet and `POST /api/app/sheet-templates/`
     * returning. That one call uploads nothing by itself: it runs the server's
     * full image validation + OMR extraction and saves the template, so there is
     * no separate preview step to wait for.
     */
    val creatingTemplate: Boolean = false,
    /** Id of the saved template whose DELETE is in flight, if any. */
    val deletingTemplateId: Int? = null,
    // --- flow ---
    val evaluation: EvaluationState = EvaluationState(),
    val message: UiMessage? = null,
    /** True between tapping Continue on the details form and the exam API returning. */
    val creatingExam: Boolean = false,
    /** True between tapping Confirm on the answer key and the save API returning. */
    val savingKey: Boolean = false,
    /**
     * True once this flow has written the key to the server. [saveAnswerKey] uses
     * it to tell a first save from a re-confirm, and [ensureExam] to decide whether
     * the form must mirror what the server has stored (it must, once a key exists:
     * `ExamSerializer.update` 400s on a changed `question_count`, and the key screen's
     * Confirm sends the count every time).
     */
    val keySaved: Boolean = false,
    /** True between tapping Start Evaluation and the batch API returning. */
    val creatingBatch: Boolean = false,
) {
    /**
     * Step 1 is complete once there's a title, subject, class/batch, a year and
     * a positive mark total. Decimal, not Int: `Exam.marks` is a DecimalField,
     * and the field accepts "30.5".
     */
    val detailsValid: Boolean
        get() = title.isNotBlank() &&
            subject.isNotBlank() &&
            className.isNotBlank() &&
            examYear.trim().isNotBlank() &&
            (totalMarks.toDoubleOrNull() ?: 0.0) > 0

    /** Step 2 complete when all questions have answers. */
    val answerKeyComplete: Boolean
        get() = answerKey.isNotEmpty() && answerKey.all { it.isNotEmpty() }

    private val totalMarksValue: Double get() = totalMarks.toDoubleOrNull() ?: 0.0
    private val mcqMarkValue: Double get() = mcqMark.toDoubleOrNull() ?: 1.0

    /** Marks a fully-correct sheet would earn: [mcqMark] × [questionCount]. */
    val keyTotalMarks: Double get() = mcqMarkValue * questionCount

    /**
     * True when the key on this screen can never grade out to the exam total:
     * `mcq_mark × question_count > marks`. That is exactly the arithmetic
     * `validate_exam_ready` (app/services/grading.py) rejects when the scan
     * batch is created — "The answer key is worth X marks … but the exam total
     * is Y" — so surface it here, two steps earlier, where the count is still
     * on screen and the total is one back-navigation away. The server enforces
     * the same rule from the other side at `POST /api/app/exams/`, 400ing when
     * `marks / mcq_mark` leaves a remainder and no `question_count` was sent;
     * the app always sends a count, so only this direction can be violated.
     *
     * Read only from the create flow (the answer-key screen and
     * [saveAnswerKey]), where these three fields came off the step-1 form. On
     * the "upload another batch" path [initializeUploadContext] loads no exam,
     * so there they are still the defaults above and comparing them would warn
     * about numbers nothing ever read.
     */
    val gradingOverTotal: Boolean get() = keyTotalMarks > totalMarksValue

    /** The largest question count that still grades out to [totalMarks] at [mcqMark]. */
    val maxQuestionCountForTotal: Int
        get() = (totalMarksValue / mcqMarkValue).toInt().coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)

    /**
     * [gradingOverTotal] in words. Both sides are a real fix — raise the exam
     * total, or cut the question count — so say which numbers are involved and
     * what each one has to reach, rather than just blocking the step.
     */
    fun gradingMismatchMessage(): String =
        "Worth ${marks(keyTotalMarks)} marks, but total is ${marks(totalMarksValue)}. " +
            "Use ${maxQuestionCountForTotal} question" +
            (if (maxQuestionCountForTotal == 1) "" else "s") + " or raise the total."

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
 *    `uploadTemplateImage` (POST /api/file/image/ → POST /api/app/sheet-templates/,
 *    which runs the OMR extraction and saves the template in that one call)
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
    private var renameTemplateJob: Job? = null
    val state: StateFlow<AssessmentUiState> = _state

    fun consumeMessage() = _state.update { it.copy(message = null) }

    // -------------------------------------------------------------------------
    // Form fields (Step 1: Exam Details)
    // -------------------------------------------------------------------------

    fun onTitle(v: String) = _state.update { it.copy(title = v) }
    fun onSubject(v: String) = _state.update { it.copy(subject = v) }
    fun onClass(v: String) = _state.update { it.copy(className = v) }
    fun onExamYear(v: String) = _state.update { it.copy(examYear = v) }
    fun onDate(v: String) = _state.update { it.copy(examDate = v) }
    fun onExamTime(v: String) = _state.update { it.copy(examTime = v.filter { c -> c == ':' || c.isDigit() }) }
    /** Total marks drive the default question count: total ÷ mcqMark (e.g. 50 marks at 1 each → 50 questions). */
    fun onMarks(v: String) = _state.update { s ->
        val marks = v.filter { it.isDigit() || it == '.' }
        val mcq = s.mcqMark.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
        val total = marks.toDoubleOrNull()
        if (total == null || total <= 0) return@update s.copy(totalMarks = marks)
        val n = (total / mcq).toInt().coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)
        s.copy(
            totalMarks = marks,
            questionCount = n,
            answerKey = List(n) { i -> s.answerKey.getOrNull(i) ?: emptyList() },
        )
    }
    fun onMcqMark(v: String) = _state.update { it.copy(mcqMark = v.filter { it.isDigit() || it == '.' }) }
    fun onNegativeMarks(v: String) = _state.update { it.copy(negativeMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onQuestionCount(v: Int) = _state.update { s ->
        val n = v.coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)
        s.copy(
            questionCount = n,
            answerKey = List(n) { i -> s.answerKey.getOrNull(i) ?: emptyList() },
        )
    }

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
                    _state.update { it.copy(message = UiMessage.error("Upload failed")) }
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
            _state.update { it.copy(message = UiMessage.progress("Reading key…")) }
            when (val r = appRepo.extractExamAnswers(examId, imageId)) {
                is ApiResult.Ok -> {
                    val extracted = r.value.answers.associate { it.questionNumber to it.correctOptions }
                    val updatedKey = _state.value.answerKey.mapIndexed { i, _ ->
                        extracted[i + 1] ?: emptyList()
                    }
                    _state.update {
                        it.copy(
                            answerKey = updatedKey,
                            message = UiMessage.info(if (r.value.requiresReview) "Review flagged answers" else "Answer key extracted")
                        )
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(message = UiMessage.error("Couldn't extract answers")) }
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
            _state.update { it.copy(message = UiMessage.error("Save details first")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(message = UiMessage.progress("Uploading photo…")) }
            val imageId = when (val result = fileRepo.uploadImage(file)) {
                is ApiResult.Ok -> result.value.id
                is ApiResult.Err -> {
                    _state.update { it.copy(message = UiMessage.error("Upload failed. ${result.message}")) }
                    null
                }
                ApiResult.Loading -> null
            }
            if (imageId == null) {
                _state.update { it.copy(message = UiMessage.error("Upload failed. Try again.")) }
                return@launch
            }
            extractAnswerKey(imageId, examId)
        }
    }

    // -------------------------------------------------------------------------
    // Step 4: Sheet Templates
    // -------------------------------------------------------------------------

    fun onTemplateName(name: String) {
        _state.update { it.copy(selectedTemplateName = name) }
        scheduleTemplateRename()
    }

    /** Last name the server confirmed for [templateId], if known locally. */
    private fun knownTemplateName(templateId: Int): String? {
        val s = _state.value
        return s.createdTemplate?.takeIf { it.id == templateId }?.name
            ?: s.existingTemplates.firstOrNull { it.id == templateId }?.name
    }

    /**
     * Renames the selected template on the server once the teacher pauses
     * typing. A template is created the moment its image is picked (often under
     * an auto-generated name, since the single create call also runs OMR
     * extraction), so later edits in the name field have to be PATCHed back
     * instead of only living in [AssessmentUiState.selectedTemplateName].
     */
    private fun scheduleTemplateRename() {
        renameTemplateJob?.cancel()
        val s = _state.value
        val templateId = s.selectedTemplateId ?: return
        if (s.creatingTemplate) return
        val desired = s.selectedTemplateName.orEmpty().trim()
        if (desired.isEmpty() || desired.length > MAX_TEMPLATE_NAME) return
        val current = knownTemplateName(templateId)
        if (current != null && current == desired) return
        renameTemplateJob = viewModelScope.launch {
            delay(TEMPLATE_RENAME_DEBOUNCE_MS)
            val latest = _state.value
            if (latest.selectedTemplateId != templateId || latest.creatingTemplate) return@launch
            if (latest.selectedTemplateName.orEmpty().trim() != desired) return@launch
            val fallback = knownTemplateName(templateId) ?: current
            when (val r = appRepo.patchTemplate(templateId, SheetTemplatePatchRequest(name = desired))) {
                is ApiResult.Ok -> {
                    val updated = r.value
                    _state.update { st ->
                        st.copy(
                            // Leave the field exactly as typed so the cursor never jumps
                            // (the server trims whitespace from names).
                            createdTemplate = if (st.createdTemplate?.id == templateId) updated else st.createdTemplate,
                            existingTemplates = st.existingTemplates.map { if (it.id == templateId) updated else it },
                            message = if (st.selectedTemplateName.orEmpty().trim() == desired) null else st.message,
                        )
                    }
                    persistTemplate()
                }
                is ApiResult.Err -> {
                    val msg = when {
                        r.code == 409 -> "This template is already used for grading and can't be renamed."
                        r.code == 400 && r.message.contains("already exists", ignoreCase = true) ->
                            "A template with that name already exists."
                        else -> "Couldn't rename the template. Try again."
                    }
                    _state.update { st ->
                        val fieldMatches = st.selectedTemplateName.orEmpty().trim() == desired
                        st.copy(
                            // Put the server-confirmed name back so the field matches what's saved.
                            selectedTemplateName = if (fieldMatches && fallback != null) fallback else st.selectedTemplateName,
                            message = if (fieldMatches) UiMessage.error(msg) else st.message,
                        )
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun setMessage(msg: UiMessage?) = _state.update {
        it.copy(message = msg)
    }

    /**
     * Select a saved template, or unselect it when it is already the selected
     * one (tapping the selected row twice toggles it off). Unselecting cancels
     * any pending rename and forgets the persisted per-exam choice so the next
     * visit starts with nothing selected.
     */
    fun setSelectedTemplate(template: SheetTemplateDto) {
        val current = _state.value
        if (current.selectedTemplateId == template.id) {
            renameTemplateJob?.cancel()
            _state.update {
                it.copy(
                    selectedTemplateId = null,
                    selectedTemplateName = null,
                    createdTemplate = it.createdTemplate?.takeUnless { row -> row.id == template.id },
                    needsTemplateSelection = true,
                    message = null,
                )
            }
            val examId = current.evaluation.examId
            if (examId != null) {
                viewModelScope.launch { templateStore?.clear(examId) }
            }
            return
        }
        _state.update {
            it.copy(
                selectedTemplateId = template.id,
                selectedTemplateName = template.name,
                needsTemplateSelection = false,
                message = null,
            )
        }
        persistTemplate()
    }

    /**
     * Delete a saved template from the library. DELETE /api/app/sheet-templates/{id}/
     * refuses templates already attached to a batch (409), so the row is only
     * dropped once the server accepts. If it happened to be the selected one,
     * the selection is cleared too and the persisted per-exam choice forgotten
     * so a later "Upload Another Batch" doesn't restore a deleted id.
     */
    fun deleteTemplate(template: SheetTemplateDto) {
        if (_state.value.deletingTemplateId != null) return
        viewModelScope.launch {
            _state.update { it.copy(deletingTemplateId = template.id, message = null) }
            when (val r = appRepo.deleteTemplate(template.id)) {
                is ApiResult.Ok -> {
                    val s = _state.value
                    val wasSelected = s.selectedTemplateId == template.id
                    if (wasSelected) renameTemplateJob?.cancel()
                    _state.update {
                        it.copy(
                            existingTemplates = it.existingTemplates.filterNot { row -> row.id == template.id },
                            createdTemplate = it.createdTemplate?.takeUnless { row -> row.id == template.id },
                            selectedTemplateId = if (wasSelected) null else it.selectedTemplateId,
                            selectedTemplateName = if (wasSelected) null else it.selectedTemplateName,
                            needsTemplateSelection = wasSelected || it.needsTemplateSelection,
                            deletingTemplateId = null,
                            message = if (wasSelected) null else it.message,
                        )
                    }
                    if (wasSelected) {
                        s.evaluation.examId?.let { examId ->
                            viewModelScope.launch { templateStore?.clear(examId) }
                        }
                    }
                }
                is ApiResult.Err -> {
                    val msg = if (r.code == 409) {
                        "This template is in use and can't be deleted."
                    } else {
                        "Couldn't delete the template. Try again."
                    }
                    _state.update {
                        it.copy(deletingTemplateId = null, message = UiMessage.error(msg))
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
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

    /**
     * Create a template from a reference image already stored on the server.
     *
     * POST /api/app/sheet-templates/ is the only create route the backend has: it
     * validates the image, runs the whole OMR extraction and saves the
     * [SheetTemplateDto] in this single call. There is no separate preview
     * endpoint, so detection and saving are one step — hence the busy flag the
     * screen shows while it runs.
     *
     * Returns null and leaves an actionable message on the state: 400 (a name
     * this teacher already used — names are unique per user — or an image the
     * server won't accept as a sheet), 422 (extraction failed / grid mismatch),
     * 502 or 503 (AI provider unavailable), 429 (throttled).
     */
    private suspend fun createTemplate(name: String, imageId: Int): SheetTemplateDto? =
        when (val r = appRepo.createTemplate(SheetTemplateCreateRequest(name = name, imageId = imageId))) {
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
                // Persist here rather than at each call site: every template this
                // class creates — manual or auto-detected — is the one the next
                // batch of this exam should reuse.
                persistTemplate()
                r.value
            }
            is ApiResult.Err -> {
                _state.update { it.copy(message = UiMessage.error(templateErrorMessage(r.code, r.message))) }
                null
            }
            ApiResult.Loading -> null
        }

    /**
     * Turns the create endpoint's status codes into something a teacher acts on.
     * 400 is a field error, an image the server won't accept as a sheet, or a
     * name that teacher already used (names are unique per user); 422 is
     * extraction failure or a grid that doesn't match; 429 is the throttled
     * `sheet_template` scope; 502/503 mean the AI provider is unreachable.
     */
    private fun templateErrorMessage(code: Int?, message: String): String = when {
        code == 400 && message.contains("name already exists", ignoreCase = true) ->
            "A template with that name already exists."
        code == 422 -> "Couldn't read that sheet. Try a clearer photo."
        code == 429 -> "Too many scans. Try again shortly."
        code == 502 || code == 503 -> "Scanner unavailable. Try again later."
        else -> "Template creation failed."
    }

    /**
     * Fallback name when the teacher left the field blank. Kept stable for a
     * given sheet so a retry doesn't mint near-duplicates; a collision still
     * surfaces through [templateErrorMessage].
     */
    private fun autoTemplateName(examId: Int?, imageId: Int) = "Auto sheet ${examId ?: 0}-$imageId"

    /** Load existing templates for reuse in the template step. */
    fun loadExistingTemplates() {
        viewModelScope.launch {
            // An explicit limit, because a list call with no `limit` is capped at
            // the server's PAGE_SIZE (50) and the teacher would silently lose the
            // older templates they might want to reuse.
            when (val r = appRepo.listTemplates(limit = TEMPLATE_LIST_LIMIT)) {
                is ApiResult.Ok -> _state.update { it.copy(existingTemplates = r.value) }
                is ApiResult.Err -> _state.update { it.copy(message = UiMessage.error("Failed to load templates.")) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Upload a reference OMR sheet and save it as this exam's template.
     *
     * Two round-trips, in order, because the create endpoint takes an image id
     * rather than the file itself:
     *   1. POST /api/file/image/            → the image row id
     *   2. POST /api/app/sheet-templates/   → validate + extract + save
     *
     * There is no third "preview" call: the server runs the full OMR extraction
     * inside the create call and returns the detected structure, which the
     * screen shows once it lands. [creatingTemplate] covers both calls so the
     * teacher can't fire the picker twice while the scanner is working.
     */
    fun uploadTemplateImage(file: File, name: String) {
        val s = _state.value
        if (s.creatingTemplate) return
        val requested = name.trim().ifBlank { s.selectedTemplateName.orEmpty().trim() }
        if (requested.length > MAX_TEMPLATE_NAME) {
            _state.update { it.copy(message = UiMessage.error("Template name too long (max $MAX_TEMPLATE_NAME).")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(creatingTemplate = true, createdTemplate = null, message = UiMessage.progress("Uploading…")) }
            when (val result = fileRepo.uploadImage(file)) {
                is ApiResult.Ok -> {
                    val imageId = result.value.id
                    if (imageId == null) {
                        _state.update {
                            it.copy(creatingTemplate = false, message = UiMessage.error("Upload failed. Try again."))
                        }
                        return@launch
                    }
                    createTemplate(
                        name = requested.ifBlank { autoTemplateName(s.evaluation.examId, imageId) },
                        imageId = imageId,
                    )
                    _state.update { it.copy(creatingTemplate = false) }
                }
                is ApiResult.Err -> _state.update {
                    it.copy(creatingTemplate = false, message = UiMessage.error("Upload failed. ${result.message}"))
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * "Configure the template later": leave the template step without selecting
     * or creating one. The assessment is still created/kept and sheets can be
     * uploaded at any time; a template is then auto-created from the first
     * uploaded sheet when a batch starts (see [startEvaluation] /
     * [createBatchAndPoll]).
     */
    fun skipTemplate() = _state.update {
        it.copy(
            selectedTemplateId = null,
            selectedTemplateName = null,
            createdTemplate = null,
            needsTemplateSelection = true,
        )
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
                    _state.update { it.copy(message = UiMessage.error("Upload failed")) }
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
            val exam = ensureExam()
            _state.update {
                it.copy(
                    creatingExam = false,
                    // Keep only failure messages; a success banner belongs to no
                    // screen and would otherwise leak into the next step.
                    message = if (exam != null) null else it.message,
                )
            }
            onResult(exam != null)
        }
    }

    /**
     * Makes sure the flow's exam exists and returns it, creating it when needed.
     *
     * On re-entry (back navigation, recomposition) the stored id is verified
     * with a GET. When the key has already been saved ([AssessmentUiState.keySaved]),
     * the step-1 form fields are then mirrored onto the server values: [saveAnswerKey]
     * sends `question_count` on every Confirm and `ExamSerializer.update` 400s on a
     * changed count once answers exist ("Question count cannot change after answers
     * have been entered."), so a count the teacher set after the first save cannot be
     * honored. Resync [AssessmentUiState.questionCount] onto the stored value here —
     * the field the answers freeze — so the key screen's stepper and [saveAnswerKey]
     * both agree with the server instead of firing a PATCH the server rejects, and
     * truncating any slots past the real count (which could not be saved anyway).
     *
     * `marks`/`mcq_mark` are left untouched: they are not frozen by the stored key
     * (only by an existing scan batch), they belong to the Details step, and this
     * screen must not silently rewrite them. The [initializeUploadContext] path loads
     * no exam at all, so it never reaches this mirror.
     */
    private suspend fun ensureExam(): ExamDto? {
        val s = _state.value
        s.evaluation.examId?.let { id ->
            when (val r = appRepo.getExam(id)) {
                is ApiResult.Ok -> {
                    val exam = r.value
                    if (s.keySaved && exam.questionCount != s.questionCount) {
                        _state.update { it.copy(
                            questionCount = exam.questionCount,
                            answerKey = List(exam.questionCount) { i -> it.answerKey.getOrNull(i) ?: emptyList() },
                        ) }
                    }
                    return exam
                }
                is ApiResult.Err -> return null
                ApiResult.Loading -> Unit
            }
        }
        // MCQ-only scope: the type is not sent (the server defaults to `mcq`).
        // `negative_marks` is a legitimate MCQ field (deduction per wrong
        // answer) and is sent at create time so a teacher can pick a nonzero
        // value; it defaults to 0.0 when the state field is blank.
        val request = ExamCreateRequest(
            title = s.title.trim().ifBlank { "Untitled Exam" },
            subject = s.subject.trim(),
            classOrBatch = s.className.trim(),
            examYear = s.examYear.trim().ifBlank { currentYearLabel() },
            examDate = toIsoDate(s.examDate),
            examTime = s.examTime.ifBlank { null },
            marks = s.totalMarks.toDoubleOrNull() ?: 100.0,
            questionCount = s.questionCount,
            mcqMark = s.mcqMark.toDoubleOrNull() ?: 1.0,
            negativeMarks = s.negativeMarks.toDoubleOrNull() ?: 0.0,
        )
        return when (val r = appRepo.createExam(request)) {
            is ApiResult.Ok -> {
                _state.update { it.copy(evaluation = it.evaluation.copy(examId = r.value.id)) }
                r.value
            }
            is ApiResult.Err -> { _state.update { it.copy(message = UiMessage.error(r.message)) }; null }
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
            _state.update { it.copy(message = UiMessage.error("Save details first")) }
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
                _state.update { it.copy(savingKey = false, message = UiMessage.error("Set at least one answer")) }
                onResult(false)
                return@launch
            }
            // The arithmetic `validate_exam_ready` applies at scan-batch time:
            // `mcq_mark × question_count > marks`. When no scan batch exists yet
            // the exam's identity fields are unlocked, so a teacher can fix a
            // doomed total here by cutting the question count back — the
            // [AnswerKeyScreen] banner is the live view of that arithmetic, and
            // `saveAnswerKey` backstops it. Once any batch exists the total is
            // frozen, so the only way out is to fix it on the Details step; the
            // banner is informational there.
            if (s.gradingOverTotal && s.evaluation.batchId != null) {
                _state.update { it.copy(savingKey = false, message = UiMessage.error(s.gradingMismatchMessage())) }
                onResult(false)
                return@launch
            }
            // Sync the count onto the exam when it differs from what the server has.
            // A first save (or the teacher's very first confirmation) is the only
            // moment the PATCH may carry the count at all: `ExamSerializer.update`
            // 400s on a changed `question_count` once answers exist ("Question count
            // cannot change after answers have been entered."). So on a re-confirm
            // (the key is already saved) the count is sent through the key POST,
            // which `ExamAnswerSetSerializer` validates against the frozen count —
            // a changed count there lands on "One or more answers exceed the exam
            // question_count" rather than a raw PATCH sentence.
            val wantCount = s.questionCount
            val sync = when {
                !s.keySaved -> when (val p = appRepo.patchExam(examId, ExamPatchRequest(questionCount = wantCount))) {
                    is ApiResult.Ok -> true
                    is ApiResult.Err -> {
                        _state.update { it.copy(message = UiMessage.error("Couldn't update question count")) }
                        false
                    }
                    ApiResult.Loading -> false
                }
                else -> true // the key POST below carries the count
            }
            if (!sync) { _state.update { it.copy(savingKey = false) }; onResult(false); return@launch }
            val ok = when (val r = appRepo.setExamAnswers(examId, ExamAnswerSetRequest(answers))) {
                is ApiResult.Ok -> true
                is ApiResult.Err -> {
                    _state.update { it.copy(message = UiMessage.error("Couldn't save answer key")) }
                    false
                }
                ApiResult.Loading -> false
            }
            _state.update {
                it.copy(
                    savingKey = false,
                    keySaved = ok,
                    // Only the successful path may flip the count on re-entry; a failed
                    // re-confirm leaves it so [ensureExam] resyncs next time.
                    message = if (ok) null else it.message,
                )
            }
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
        val templateId = s.selectedTemplateId
        if (examId == null) {
            _state.update { it.copy(message = UiMessage.error("Complete previous steps")) }
            onResult(false)
            return
        }
        val imageIds = s.sheetImageIds
        if (imageIds.isEmpty()) {
            _state.update { it.copy(message = UiMessage.error("Add at least one sheet")) }
            onResult(false)
            return
        }

        // No template selected: detect one from the first uploaded sheet. This is
        // the auto path the "Skip — auto detect template" button leads to, and the
        // only one on the upload flow, where no template screen is shown.
        if (templateId == null) {
            viewModelScope.launch {
                val imageId = imageIds.firstOrNull() ?: run {
                    _state.update { it.copy(message = UiMessage.error("Add at least one sheet")) }
                    onResult(false)
                    return@launch
                }
                _state.update { it.copy(message = UiMessage.progress("Detecting template…")) }
                val created = createTemplate(autoTemplateName(examId, imageId), imageId)
                if (created == null) {
                    // createTemplate already left the reason on the state.
                    onResult(false)
                    return@launch
                }
                createBatchAndPoll(examId, created.id, imageIds, onResult)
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
            _state.update { it.copy(creatingBatch = true, message = UiMessage.progress("Starting…")) }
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
                // The upload path only runs for an exam that already has a template
                // and therefore an answer key. Mark it so [saveAnswerKey] and
                // [ensureExam] treat any later count change as frozen, not new.
                keySaved = true,
            )
        }
        // Load the exam's existing batches to pre-select the template. When one
        // is found, the collect step can start evaluation directly. When no
        // batch has a template, fall back to the locally persisted selection
        // (saved when the teacher last picked or created a template for this
        // exam); only if that is also missing does the collect step route to
        // the template screen.
        viewModelScope.launch {
            // `limit = 1` here used to assume the server returns newest-first.
            // ScanBatch has no Meta.ordering and the viewset sets none, so the
            // row a one-item page hands back is whichever the DB happens to
            // yield — often the exam's FIRST batch. Pull a page and take the
            // newest batch that actually has a template.
            when (val r = appRepo.listBatches(examId = examId, limit = BATCH_LIST_LIMIT)) {
                is ApiResult.Ok -> {
                    val templateId = r.value
                        .filter { it.template > 0 }
                        .maxByOrNull { it.id }
                        ?.template
                    if (templateId != null) {
                        _state.update {
                            it.copy(
                                selectedTemplateId = templateId,
                                // The batch payload carries the id only; the name
                                // stays whatever was last shown, and startEvaluation
                                // needs just the id.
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
            is ApiResult.Err -> { _state.update { it.copy(message = UiMessage.error(r.message)) }; null }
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
                                message = UiMessage.info(if (batch.status == "done") "Grading complete" else "Finished with issues")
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
                                message = UiMessage.error(r.message),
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
        when (val r = appRepo.listAnswerSheets(
            batchId,
            status = "needs_review",
            limit = FLAGGED_SHEET_LIST_LIMIT,
        )) {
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
            _state.update { it.copy(message = UiMessage.progress("Retrying…")) }
            when (val r = appRepo.retryFailedBatch(batchId)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = UiMessage.info("Retry started")) }
                    pollBatch(batchId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = UiMessage.error(r.message)) }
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
                        if (it.id == id) it.copy(state = UploadState.ERROR, error = "File missing — add it again") else it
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
                _state.update { it.copy(message = UiMessage.error("Upload failed")) }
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

        /** `SheetTemplate.name` is `max_length=255` on the server. */
        const val MAX_TEMPLATE_NAME = 255
        const val TEMPLATE_RENAME_DEBOUNCE_MS = 450L

        // Page sizes for the list endpoints. Every /api/app/ list uses DRF's
        // LimitOffsetPagination with PAGE_SIZE 50 and no max_limit, so a request
        // that sends no `limit` is silently cut at 50 rows.
        const val TEMPLATE_LIST_LIMIT = 200
        const val BATCH_LIST_LIMIT = 200
        const val FLAGGED_SHEET_LIST_LIMIT = 500

        private val TERMINAL_BATCH_STATUSES = setOf("done", "failed", "done_with_errors")
    }
}