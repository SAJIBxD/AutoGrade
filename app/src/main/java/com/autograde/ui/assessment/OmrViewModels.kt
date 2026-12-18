package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.AppRepository
import com.autograde.data.model.*
import com.autograde.util.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Rows per request. The backend paginates every /api/app/ list at 50, so a screen that
 *  wants the whole set has to ask for more than that — the default is a silent 50-row cap. */
private const val LIST_LIMIT = 500

// ============================================================================
// Assessment List (Dashboard/Exams tab)
// ============================================================================

data class AssessmentListState(
    val loading: Boolean = false,
    /** null until the first successful load. */
    val items: List<ExamDto>? = null,
    /** All batches per exam id; the backend returns none for an exam without uploads. */
    val batchesByExam: Map<Int, List<ScanBatchDto>>? = null,
    val error: String? = null,
    val message: String? = null,
    /** Id of the exam whose DELETE is in flight, if any. */
    val deletingId: Int? = null,
    /** Last delete failure, shown once and cleared via [AssessmentListViewModel.consumeDeleteError]. */
    val deleteError: String? = null,
)

class AssessmentListViewModel(private val repo: AppRepository) : ViewModel() {
    private val _state = MutableStateFlow(AssessmentListState())
    val state: StateFlow<AssessmentListState> = _state
    private var loadJob: Job? = null

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, message = null) }
            when (val r = repo.listExams(limit = LIST_LIMIT)) {
                is ApiResult.Ok -> {
                    // One call for every batch, grouped here. Asking per exam was one
                    // extra round-trip for each exam on the list.
                    val batchesByExam = (repo.listBatches(limit = LIST_LIMIT) as? ApiResult.Ok)
                        ?.value?.groupBy { it.exam }
                    _state.update { it.copy(loading = false, items = r.value, batchesByExam = batchesByExam) }
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun consumeDeleteError() = _state.update { it.copy(deleteError = null) }

    /**
     * Delete an exam. The server cascades to everything hung off it — answer key,
     * batches, sheets, results — so this is destructive and the UI confirms first.
     *
     * The row is dropped from the in-memory list as soon as the server accepts,
     * rather than going through [refresh]: a refresh would flip `loading` back on
     * and repaint the whole list under the snackbar. [onDeleted] fires after the
     * row is gone so the caller can navigate away.
     */
    fun deleteExam(examId: Int, onDeleted: () -> Unit = {}) {
        if (_state.value.deletingId != null) return
        viewModelScope.launch {
            _state.update { it.copy(deletingId = examId, deleteError = null) }
            when (val r = repo.deleteExam(examId)) {
                is ApiResult.Ok -> {
                    _state.update { s ->
                        s.copy(
                            // The row can already be gone if two deletes raced; removing
                            // an absent id is a no-op rather than an error.
                            items = s.items?.filterNot { it.id == examId },
                            batchesByExam = s.batchesByExam?.minus(examId),
                            deletingId = null,
                        )
                    }
                    onDeleted()
                }
                is ApiResult.Err -> _state.update { it.copy(deletingId = null, deleteError = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

}

// ============================================================================
// Assessment Detail: Sheets + Analytics
// ============================================================================

/** Batch statuses the server's `retry-failed` accepts: a finished batch with failures in it. */
private val RETRYABLE_BATCH_STATUSES = setOf("failed", "done_with_errors")

data class AssessmentDetailState(
    val loading: Boolean = false,
    val exam: ExamDto? = null,
    val batches: List<ScanBatchDto>? = null,
    /** Per-student results for this exam; drives the analytics on the class report. */
    val results: List<ResultDto>? = null,
    /** Roster used to label the topper on the class report. */
    val students: List<StudentDto>? = null,
    /** Individual graded sheets for this exam's active batch; drives the submissions list. */
    val answerSheets: List<AnswerSheetDto>? = null,
    /** The exam's answer key (questionNumber -> correct options), for per-question difficulty. */
    val key: Map<Int, List<String>>? = null,
    val error: String? = null,
    val message: String? = null,
    val exporting: Boolean = false,
    /** CSV ready to hand to the share sheet; cleared by [AssessmentDetailViewModel.consumeExport]. */
    val exportCsv: String? = null,
) {
    val hasActiveBatch: Boolean get() = batches?.any { it.status == "processing" || it.status == "pending" } ?: false
}

class AssessmentDetailViewModel(
    private val repo: AppRepository,
    private val pollIntervalMs: Long = 2_000L,
) : ViewModel() {
    private val _state = MutableStateFlow(AssessmentDetailState())
    val state: StateFlow<AssessmentDetailState> = _state
    private var loadJob: Job? = null
    private var examId: Int? = null

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun load(examId: Int) {
        if (this.examId == examId && loadJob?.isActive == true) return
        this.examId = examId
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            while (true) {
                if (!fetch(examId)) break
                val s = _state.value
                // A finished batch can still be settling: keep refreshing while any
                // sheet in it is still "pending" (grading in flight). Otherwise
                // done/failed/needs_review are terminal states and the data is
                // final — stop polling.
                if (!s.hasActiveBatch || !s.sheetsLoading) break
                delay(pollIntervalMs)
            }
        }
    }

    fun export() {
        val examId = this.examId ?: return
        if (_state.value.exporting) return
        viewModelScope.launch {
            _state.update { it.copy(exporting = true) }
            when (val r = repo.listResults(examId = examId, limit = LIST_LIMIT)) {
                is ApiResult.Ok -> {
                    val students = (repo.listStudents(limit = LIST_LIMIT) as? ApiResult.Ok)?.value ?: emptyList()
                    val csv = resultsToCsv(r.value, students)
                    _state.update { it.copy(exporting = false, exportCsv = csv) }
                }
                is ApiResult.Err -> _state.update { it.copy(exporting = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun consumeExport() = _state.update { it.copy(exportCsv = null) }

    /** Re-run grading on the failed sheets of every batch that has failures.
     *  The server only accepts this on a batch it already finished. */
    fun retryFailed() {
        val retryable = _state.value.batches.orEmpty().filter { it.status in RETRYABLE_BATCH_STATUSES }
        if (retryable.isEmpty()) return
        viewModelScope.launch {
            val results = coroutineScope {
                retryable.map { async { repo.retryFailedBatch(it.id) } }.map { it.await() }
            }
            val failure = results.firstNotNullOfOrNull { (it as? ApiResult.Err)?.message }
            _state.update {
                it.copy(message = failure ?: "Re-grading rejected sheets…")
            }
            loadJob?.cancel()
            examId?.let { load(it) }
        }
    }

    private suspend fun fetch(examId: Int): Boolean {
        val examResult = repo.getExam(examId)
        val batchesResult = repo.listBatches(examId = examId, limit = LIST_LIMIT)

        if (examResult is ApiResult.Err) {
            _state.update { it.copy(loading = false, error = examResult.message) }
            return false
        }

        val exam = (examResult as? ApiResult.Ok)?.value
        val batches = (batchesResult as? ApiResult.Ok)?.value

        // Results and roster feed the class report; every batch's sheets feed
        // the submissions list. Fetching all batches keeps earlier uploads
        // visible after a new batch is added.
        val results = if (examId != 0) repo.listResults(examId = examId, limit = LIST_LIMIT) else ApiResult.Loading
        val students = repo.listStudents(limit = LIST_LIMIT)
        val allAnswerSheets = if (batches.isNullOrEmpty()) {
            ApiResult.Ok(emptyList())
        } else {
            // Fetch sheets for every batch in parallel and combine the results.
            // A failure on any one batch does not abort the others.
            coroutineScope {
                val sheetResults = batches.map { batch ->
                    async { repo.listAnswerSheets(batchId = batch.id, limit = LIST_LIMIT) }
                }
                val combined = sheetResults
                    .map { it.await() }
                    .flatMap { (it as? ApiResult.Ok)?.value ?: emptyList() }
                ApiResult.Ok(combined)
            }
        }

        // The exam's answer key lets the class report compute per-question
        // difficulty (how many students missed each question).
        val examKey = examId
            .takeIf { it != 0 }
            ?.let { (repo.getExamAnswers(it) as? ApiResult.Ok)?.value?.answers?.associate { a -> a.questionNumber to a.correctOptions } }

        _state.update {
            it.copy(
                loading = false,
                exam = exam,
                batches = batches,
                results = (results as? ApiResult.Ok)?.value,
                students = (students as? ApiResult.Ok)?.value,
                answerSheets = (allAnswerSheets as? ApiResult.Ok)?.value,
                key = examKey,
                error = (batchesResult as? ApiResult.Err)?.message,
            )
        }
        return true
    }

    private fun resultsToCsv(results: List<ResultDto>, students: List<StudentDto>): String {
        val byId = students.associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine(CSV_COLUMNS.joinToString(","))
        results.forEach { r ->
            val s = byId[r.student]
            sb.appendLine(
                listOf(
                    r.student.toString(),
                    s?.name.orEmpty(),
                    s?.rollNo.orEmpty(),
                    r.mcqMarks.toString(),
                    r.cqMarks.toString(),
                    r.totalMarks.toString(),
                    r.finalized.toString(),
                ).joinToString(",") { csvField(it) },
            )
        }
        return sb.toString()
    }

    private val CSV_COLUMNS =
        listOf("Student ID", "Student Name", "Roll No", "MCQ Marks", "CQ Marks", "Total Marks", "Finalized")

    /** A student name containing a comma or quote must not shift the columns. */
    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}

// ============================================================================
// Sheet Review: Teacher review of flagged answers
// ============================================================================

data class SheetReviewState(
    val loading: Boolean = false,
    val sheet: AnswerSheetDto? = null,
    /** The exam's answer key: correct option(s) per question number. Null until loaded. */
    val key: Map<Int, List<String>>? = null,
    /** Marks awarded for each correct answer (drives per-question marks). */
    val mcqMark: Double? = null,
    /** Negative-marks deduction applied to a wrong single-choice answer. */
    val negativeMarks: Double? = null,
    /** Total marks of the exam (Exam.marks) — the denominator for the score %. */
    val examMarks: Double? = null,
    /** Student currently assigned to the sheet (name + roll for display). */
    val student: StudentDto? = null,
    /** Candidate students that match this exam's context, for the assign picker. */
    val students: List<StudentDto>? = null,
    /** Whether the assign/resolve PATCH is in flight. */
    val resolving: Boolean = false,
    /** Question currently being saved, to disable its buttons. */
    val saving: Int? = null,
    val error: String? = null,
    val message: String? = null,
)

class SheetReviewViewModel(private val repo: AppRepository) : ViewModel() {
    private val _state = MutableStateFlow(SheetReviewState())
    val state: StateFlow<SheetReviewState> = _state

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun load(sheetId: Int) {
        if (_state.value.sheet?.id == sheetId) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repo.getAnswerSheet(sheetId)) {
                is ApiResult.Ok -> {
                    val sheet = r.value
                    // Publish the sheet as soon as it arrives so the review page
                    // renders immediately (thumbnail, score, question cards) instead
                    // of waiting on the supporting lookups below.
                    _state.update { it.copy(loading = false, sheet = sheet) }

                    // The sheet payload has no per-question outcome, so fetch the
                    // exam's answer key and marks (via the sheet's batch -> exam),
                    // plus student/candidates for review sheets. These run in
                    // parallel so the remaining sections fill in quickly.
                    coroutineScope {
                        val batchDeferred = async { repo.getBatch(sheet.batch) }
                        val assignedDeferred = sheet.student?.let { id -> async { repo.getStudent(id) } }
                        val examId = (batchDeferred.await() as? ApiResult.Ok)?.value?.exam
                        val answersDeferred = examId?.let { id -> async { repo.getExamAnswers(id) } }
                        val marksDeferred = examId?.let { id -> async { repo.getExam(id) } }
                        val key = (answersDeferred?.await() as? ApiResult.Ok)
                            ?.value?.answers?.associate { a -> a.questionNumber to a.correctOptions }
                        val marks = (marksDeferred?.await() as? ApiResult.Ok)?.value
                        val assigned = (assignedDeferred?.await() as? ApiResult.Ok)?.value
                        val candidates = marks?.let {
                            (repo.listStudents(
                                className = it.displayClass,
                                section = it.section,
                                academicYear = it.examYear,
                                limit = LIST_LIMIT,
                            ) as? ApiResult.Ok)?.value
                        } ?: emptyList()
                        _state.update {
                            // Don't clobber a sheet that was reassigned or patched
                            // while the supporting data was loading.
                            if (it.sheet?.id != sheet.id) it
                            else it.copy(
                                key = key,
                                mcqMark = marks?.mcqMark,
                                negativeMarks = marks?.negativeMarks,
                                examMarks = marks?.marks,
                                student = assigned ?: it.student,
                                students = candidates,
                            )
                        }
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Confirm (or correct) question [q]'s answer; null = the student left it blank. */
    fun verify(q: Int, selected: List<String>) {
        val sheet = _state.value.sheet ?: return
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = q) }
            val currentAnswers = mutableMapOf<Int, StudentAnswer>()
            sheet.answers.forEach { currentAnswers[it.questionNumber] = it }
            currentAnswers[q] = StudentAnswer(q, selected)
            val request = AnswerSheetPatchRequest(answers = currentAnswers.values.toList())
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update { it.copy(saving = null, sheet = r.value) }
                is ApiResult.Err -> _state.update { it.copy(saving = null, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Resolve a review sheet that already has a student: the backend recomputes
     *  marks, clears every review flag and flips the status to PROCESSED. */
    fun resolve() {
        val sheet = _state.value.sheet ?: return
        if (sheet.student == null || _state.value.resolving) return
        viewModelScope.launch {
            _state.update { it.copy(resolving = true) }
            val request = AnswerSheetPatchRequest(student = sheet.student)
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update {
                    it.copy(resolving = false, sheet = r.value, message = "Sheet resolved")
                }
                is ApiResult.Err -> _state.update { it.copy(resolving = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Correct the roll manually: the backend finds-or-creates the student
     *  for this exam with that roll, assigns it and resolves the sheet. */
    fun assignStudentByRoll(roll: String) {
        val sheet = _state.value.sheet ?: return
        if (_state.value.resolving || roll.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(resolving = true) }
            val request = AnswerSheetPatchRequest(studentRoll = roll)
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update {
                    val resolved = r.value.status != "needs_review"
                    it.copy(
                        resolving = false,
                        sheet = r.value,
                        student = (repo.getStudent(r.value.student ?: -1) as? ApiResult.Ok)?.value,
                        message = if (resolved) "Sheet resolved" else "Student assigned",
                    )
                }
                is ApiResult.Err -> _state.update { it.copy(resolving = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Assign a student to this sheet. For a sheet that needs review the backend
     *  auto-resolves it (clears flags, recomputes marks, flips to PROCESSED). */
    fun assignStudent(studentId: Int) {
        val sheet = _state.value.sheet ?: return
        if (_state.value.resolving) return
        viewModelScope.launch {
            _state.update { it.copy(resolving = true) }
            val request = AnswerSheetPatchRequest(student = studentId)
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update {
                    val resolved = r.value.status != "needs_review"
                    it.copy(
                        resolving = false,
                        sheet = r.value,
                        student = (repo.getStudent(r.value.student ?: studentId) as? ApiResult.Ok)?.value,
                        message = if (resolved) "Sheet resolved" else "Student assigned",
                    )
                }
                is ApiResult.Err -> _state.update { it.copy(resolving = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }
}

// ============================================================================
// Results ViewModel
// ============================================================================

data class ResultsState(
    val loading: Boolean = false,
    val results: List<ResultDto>? = null,
    val students: List<StudentDto>? = null,
    val answerSheets: List<AnswerSheetDto>? = null,
    /** The exam's answer key (questionNumber -> correct options). */
    val key: Map<Int, List<String>>? = null,
    /** Maximum possible marks for the exam; used as the denominator for percentage analytics. */
    val examMarks: Double? = null,
    val error: String? = null,
    val message: String? = null,
)

class ResultsViewModel(private val repo: AppRepository) : ViewModel() {
    private val _state = MutableStateFlow(ResultsState())
    val state: StateFlow<ResultsState> = _state
    private var loadJob: Job? = null

    fun load(examId: Int) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val exam = (repo.getExam(examId) as? ApiResult.Ok)?.value
            val results = repo.listResults(examId = examId, limit = LIST_LIMIT)
            val students = repo.listStudents(limit = LIST_LIMIT)
            val batches = repo.listBatches(examId = examId, limit = LIST_LIMIT)
            val allBatches = (batches as? ApiResult.Ok)?.value ?: emptyList()
            // Fetch sheets for every batch so the class report aggregates all uploads.
            val allSheets = if (allBatches.isEmpty()) emptyList()
            else coroutineScope {
                allBatches.map { batch ->
                    async { (repo.listAnswerSheets(batchId = batch.id, limit = LIST_LIMIT) as? ApiResult.Ok)?.value ?: emptyList() }
                }.map { it.await() }.flatten()
            }
            val key = (repo.getExamAnswers(examId) as? ApiResult.Ok)
                ?.value?.answers?.associate { a -> a.questionNumber to a.correctOptions }

            if (results is ApiResult.Err) {
                _state.update { it.copy(loading = false, error = results.message) }
                return@launch
            }

            _state.update {
                it.copy(
                    loading = false,
                    results = (results as? ApiResult.Ok)?.value,
                    students = (students as? ApiResult.Ok)?.value,
                    answerSheets = allSheets,
                    key = key,
                    examMarks = exam?.marks,
                    error = (students as? ApiResult.Err)?.message,
                )
            }
        }
    }
}