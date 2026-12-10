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

// ============================================================================
// Assessment List (Dashboard/Exams tab)
// ============================================================================

data class AssessmentListState(
    val loading: Boolean = false,
    /** null until the first successful load. */
    val items: List<ExamDto>? = null,
    /** Latest (first) batch per exam id, when the exam has at least one batch. */
    val latestBatchByExam: Map<Int, ScanBatchDto>? = null,
    val error: String? = null,
    val message: String? = null,
)

class AssessmentListViewModel(private val repo: AppRepository) : ViewModel() {
    private val _state = MutableStateFlow(AssessmentListState())
    val state: StateFlow<AssessmentListState> = _state
    private var loadJob: Job? = null

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, message = null) }
            when (val r = repo.listExams(pageSize = 1000)) {
                is ApiResult.Ok -> {
                    val latestByExam = mutableMapOf<Int, ScanBatchDto>()
                    r.value.forEach { exam ->
                        // A failure for one exam must not abort the whole list;
                        // treat failed/empty results as "no batch".
                        when (val b = repo.listBatches(examId = exam.id)) {
                            is ApiResult.Ok ->
                                b.value.firstOrNull()?.let { latestByExam[exam.id] = it }
                            is ApiResult.Err -> Unit
                            ApiResult.Loading -> Unit
                        }
                    }
                    _state.update { it.copy(loading = false, items = r.value, latestBatchByExam = latestByExam) }
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Delete exam [id]; refetch the list on success or failure so it reflects the outcome. */
    fun deleteExam(id: Int) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            when (val r = repo.deleteExam(id)) {
                is ApiResult.Ok -> refresh()
                is ApiResult.Err -> {
                    _state.update { it.copy(message = r.message) }
                    refresh()
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Delete batch [id]; refetch the list on success or failure so it reflects the outcome. */
    fun deleteBatch(id: Int) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            when (val r = repo.deleteBatch(id)) {
                is ApiResult.Ok -> refresh()
                is ApiResult.Err -> {
                    _state.update { it.copy(message = r.message) }
                    refresh()
                }
                ApiResult.Loading -> Unit
            }
        }
    }
}

// ============================================================================
// Assessment Detail: Sheets + Analytics
// ============================================================================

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
            // TODO: Implement CSV export via results endpoint
            when (val r = repo.listResults(examId = examId)) {
                is ApiResult.Ok -> {
                    val students = (repo.listStudents() as? ApiResult.Ok)?.value ?: emptyList()
                    val csv = resultsToCsv(r.value, students)
                    _state.update { it.copy(exporting = false, exportCsv = csv) }
                }
                is ApiResult.Err -> _state.update { it.copy(exporting = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun consumeExport() = _state.update { it.copy(exportCsv = null) }

    /** Re-run grading on rejected/pending sheets in the latest batch. */
    fun retryFailed() {
        val batch = _state.value.batches?.firstOrNull() ?: return
        if (batch.status !in setOf("failed", "done_with_errors")) return
        viewModelScope.launch {
            when (val r = repo.retryFailedBatch(batch.id)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Re-grading rejected sheets…") }
                    loadJob?.cancel()
                    examId?.let { load(it) }
                }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    private suspend fun fetch(examId: Int): Boolean {
        val examResult = repo.getExam(examId)
        val batchesResult = repo.listBatches(examId = examId)

        if (examResult is ApiResult.Err) {
            _state.update { it.copy(loading = false, error = examResult.message) }
            return false
        }

        val exam = (examResult as? ApiResult.Ok)?.value
        val batches = (batchesResult as? ApiResult.Ok)?.value

        // Results and roster feed the class report; every batch's sheets feed
        // the submissions list. Fetching all batches keeps earlier uploads
        // visible after a new batch is added.
        val results = if (examId != 0) repo.listResults(examId = examId) else ApiResult.Loading
        val students = repo.listStudents()
        val allAnswerSheets = if (batches.isNullOrEmpty()) {
            ApiResult.Ok(emptyList())
        } else {
            // Fetch sheets for every batch in parallel and combine the results.
            // A failure on any one batch does not abort the others.
            coroutineScope {
                val sheetResults = batches.map { batch ->
                    async { repo.listAnswerSheets(batchId = batch.id) }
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
        sb.appendLine("Student ID,Student Name,Roll No,MCQ Marks,CQ Marks,Total Marks,Finalized")
        results.forEach { r ->
            val s = byId[r.student]
            sb.appendLine(
                listOf(r.student, s?.name.orEmpty(), s?.rollNo.orEmpty(), r.mcqMarks, r.cqMarks, r.totalMarks, r.finalized)
                    .joinToString(","),
            )
        }
        return sb.toString()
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
                    // The sheet payload has no per-question outcome, so fetch the
                    // exam's answer key and marks (via the sheet's batch -> exam)
                    // to show which answers are right / wrong / blank.
                    val examId = (repo.getBatch(sheet.batch) as? ApiResult.Ok)?.value?.exam
                    val key = examId?.let {
                        (repo.getExamAnswers(it) as? ApiResult.Ok)
                            ?.value?.answers?.associate { a -> a.questionNumber to a.correctOptions }
                    }
                    val marks = examId?.let { (repo.getExam(it) as? ApiResult.Ok)?.value }

                    // For a sheet that needs review we can assign a matching
                    // student; fetch the current student and the candidates whose
                    // context (class + year + section) matches the exam.
                    val assigned = sheet.student?.let { (repo.getStudent(it) as? ApiResult.Ok)?.value }
                    val candidates = marks?.let {
                        (repo.listStudents(
                            className = it.displayClass,
                            section = it.section,
                            academicYear = it.examYear,
                        ) as? ApiResult.Ok)?.value
                    } ?: emptyList()

                    _state.update {
                        it.copy(
                            loading = false,
                            sheet = sheet,
                            key = key,
                            mcqMark = marks?.mcqMark,
                            negativeMarks = marks?.negativeMarks,
                            examMarks = marks?.marks?.toDouble(),
                            student = assigned,
                            students = candidates,
                        )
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

    /** Discard/undiscard this sheet. */
    fun setDiscard(discard: Boolean) {
        val sheet = _state.value.sheet ?: return
        viewModelScope.launch {
            val request = AnswerSheetPatchRequest(discard = discard)
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update { it.copy(sheet = r.value, message = if (discard) "Sheet discarded" else "Sheet restored") }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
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
            val results = repo.listResults(examId = examId)
            val students = repo.listStudents()
            val batches = repo.listBatches(examId = examId)
            val allBatches = (batches as? ApiResult.Ok)?.value ?: emptyList()
            // Fetch sheets for every batch so the class report aggregates all uploads.
            val allSheets = if (allBatches.isEmpty()) emptyList()
            else coroutineScope {
                allBatches.map { batch ->
                    async { (repo.listAnswerSheets(batchId = batch.id) as? ApiResult.Ok)?.value ?: emptyList() }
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
                    examMarks = exam?.marks?.toDouble(),
                    error = (students as? ApiResult.Err)?.message,
                )
            }
        }
    }
}