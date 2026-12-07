package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.AppRepository
import com.autograde.data.model.*
import com.autograde.util.ApiResult
import kotlinx.coroutines.Job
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
            when (val r = repo.listExams()) {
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
        // The batch still grading is the one whose per-student results matter;
        // when none is active we still load the latest batch's results.
        val activeBatchId =
            batches?.find { it.status == "processing" || it.status == "pending" }?.id
                ?: batches?.firstOrNull()?.id

        // Results and roster feed the class report; the active batch's sheets
        // feed the submissions list. All three are cheap reads off /api/app/.
        val results = if (examId != 0) repo.listResults(examId = examId) else ApiResult.Loading
        val students = repo.listStudents()
        val answerSheets =
            activeBatchId?.let { repo.listAnswerSheets(batchId = it) } ?: ApiResult.Ok(emptyList())

        _state.update {
            it.copy(
                loading = false,
                exam = exam,
                batches = batches,
                results = (results as? ApiResult.Ok)?.value,
                students = (students as? ApiResult.Ok)?.value,
                answerSheets = (answerSheets as? ApiResult.Ok)?.value,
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
                is ApiResult.Ok -> _state.update { it.copy(loading = false, sheet = r.value) }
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

    /** Assign student to this sheet. */
    fun assignStudent(studentId: Int) {
        val sheet = _state.value.sheet ?: return
        viewModelScope.launch {
            val request = AnswerSheetPatchRequest(student = studentId)
            when (val r = repo.patchAnswerSheet(sheet.id, request)) {
                is ApiResult.Ok -> _state.update { it.copy(sheet = r.value, message = "Student assigned") }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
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
            val results = repo.listResults(examId = examId)
            val students = repo.listStudents()

            if (results is ApiResult.Err) {
                _state.update { it.copy(loading = false, error = results.message) }
                return@launch
            }

            _state.update {
                it.copy(
                    loading = false,
                    results = (results as? ApiResult.Ok)?.value,
                    students = (students as? ApiResult.Ok)?.value,
                    error = (students as? ApiResult.Err)?.message,
                )
            }
        }
    }
}