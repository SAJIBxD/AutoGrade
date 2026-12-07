package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.FileRepository
import com.autograde.data.OmrRepository
import com.autograde.data.model.OmrCreateRequest
import com.autograde.data.model.OmrJob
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

/** Formats a UTC-midnight date from the Material date picker. */
fun utcDateLabel(millis: Long): String =
    dateFormat().apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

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
    val assessmentId: Int? = null,
    val jobId: Int? = null,
    val job: OmrJob? = null,
    /** Set when the request or the job failed; the screen offers a retry. */
    val error: String? = null,
    /** Files the server couldn't find or had already graded in this assessment. */
    val skipped: Int = 0,
) {
    val done: Boolean get() = job?.status == "done"
}

data class AssessmentUiState(
    // --- form ---
    val title: String = "",
    val subject: String = "Operating System",
    val className: String = "BSc 3rd Year",
    val examDate: String = todayLabel(),
    val totalMarks: String = "100",
    val type: String = "OMR",
    // --- files ---
    val submissions: List<UploadedFile> = emptyList(),
    // --- answer key: one slot per question, null = not set yet ---
    val answerKey: List<String?> = List(DEFAULT_QUESTIONS) { null },
    val evaluation: EvaluationState = EvaluationState(),
    val message: String? = null,
) {
    /** Step 1 is complete once there's a title and a positive mark total. */
    val detailsValid: Boolean
        get() = title.isNotBlank() && (totalMarks.toIntOrNull() ?: 0) > 0

    /** Anything the teacher would lose by leaving the flow. */
    val hasProgress: Boolean
        get() = title.isNotBlank() || submissions.isNotEmpty() || answerKey.any { it != null }

    val questionCount: Int get() = answerKey.size
    val answeredCount: Int get() = answerKey.count { it != null }
    val answerKeyComplete: Boolean get() = answerKey.isNotEmpty() && answerKey.all { it != null }

    /** Sheets stored on the server and ready to grade. */
    val sheetCount: Int get() = uploadedSubmissions

    /** How many submissions are safely stored server-side. */
    val uploadedSubmissions: Int
        get() = submissions.count { it.state == UploadState.DONE }

    val uploadsInFlight: Boolean
        get() = submissions.any { it.state == UploadState.UPLOADING }
}

/**
 * Owns the OMR create-assessment flow: form fields and student submission uploads.
 *
 * Uploads go to the real backend via [FileRepository]; OMR key setup and scoring
 * are handled in the OMR screens.
 */
class AssessmentViewModel(
    private val fileRepo: FileRepository,
    private val omrRepo: OmrRepository,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
) : ViewModel() {

    private val _state = MutableStateFlow(AssessmentUiState())
    private var nextId = 0L
    private var evaluation: Job? = null
    val state: StateFlow<AssessmentUiState> = _state

    fun consumeMessage() = _state.update { it.copy(message = null) }

    // --- form fields ---

    fun onTitle(v: String) = _state.update { it.copy(title = v) }
    fun onSubject(v: String) = _state.update { it.copy(subject = v) }
    fun onClass(v: String) = _state.update { it.copy(className = v) }
    fun onDate(v: String) = _state.update { it.copy(examDate = v) }
    fun onMarks(v: String) = _state.update { it.copy(totalMarks = v.filter(Char::isDigit)) }
    fun onType(v: String) = _state.update { it.copy(type = v) }

    // --- answer key ---

    /** Grow or shrink the key, keeping answers already set for surviving questions. */
    fun setQuestionCount(count: Int) = _state.update { s ->
        val n = count.coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)
        s.copy(answerKey = List(n) { i -> s.answerKey.getOrNull(i) })
    }

    /** Set question [index]'s answer; tapping the current answer clears it. */
    fun setAnswer(index: Int, option: String) = _state.update { s ->
        if (index !in s.answerKey.indices) return@update s
        val list = s.answerKey.toMutableList()
        list[index] = if (list[index] == option) null else option
        s.copy(answerKey = list)
    }

    // --- uploads ---

    /** Student answer sheets picked on the collect-submissions screen. */
    fun uploadSubmissions(files: List<File>) {
        files.forEach { file ->
            val pending = UploadedFile(
                localName = file.name,
                displaySize = com.autograde.util.humanSize(file.length()),
                id = nextId++,
            )
            _state.update { it.copy(submissions = it.submissions + pending) }
            viewModelScope.launch {
                val done = when (val result = fileRepo.upload(file)) {
                    is ApiResult.Ok -> pending.copy(
                        state = UploadState.DONE,
                        serverId = result.value.id,
                        serverPath = result.value.filePath,
                    )
                    is ApiResult.Err -> pending.copy(state = UploadState.ERROR, error = result.message)
                    ApiResult.Loading -> pending
                }
                // Match by id, not position: rows may have been removed meanwhile.
                val stillListed = _state.value.submissions.any { it.id == pending.id }
                if (!stillListed) {
                    // Removed while uploading — don't leave an orphan on the server.
                    done.serverId?.let { fileRepo.delete(it) }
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
        target.serverId?.let { serverId -> viewModelScope.launch { fileRepo.delete(serverId) } }
    }

    // --- evaluation ---

    /**
     * Create the assessment on the server (which starts grading) and follow the
     * job until it finishes. Safe to call again: a running evaluation is left
     * alone, and after a failure it resumes polling the existing job rather
     * than creating a duplicate assessment.
     */
    fun evaluate() {
        if (evaluation?.isActive == true) return
        val s = _state.value
        if (s.evaluation.done) return
        evaluation = viewModelScope.launch {
            val existingJob = s.evaluation.jobId
            val jobId = existingJob ?: submit(s) ?: return@launch
            poll(jobId)
        }
    }

    /** Grade the uploaded sheets again after a job error (e.g. the server restarted). */
    fun retryEvaluation() {
        val ev = _state.value.evaluation
        val id = ev.assessmentId
        if (id == null || ev.job?.status != "error") {
            evaluate()
            return
        }
        if (evaluation?.isActive == true) return
        evaluation = viewModelScope.launch {
            updateEval { it.copy(submitting = true, error = null) }
            when (val r = omrRepo.reprocess(id)) {
                is ApiResult.Ok -> {
                    val newJob = r.value.jobId
                    if (newJob == null) {
                        updateEval { it.copy(submitting = false, error = "Nothing left to grade.") }
                    } else {
                        updateEval { it.copy(submitting = false, jobId = newJob, job = null) }
                        poll(newJob)
                    }
                }
                is ApiResult.Err -> updateEval { it.copy(submitting = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    private suspend fun submit(s: AssessmentUiState): Int? {
        val fileIds = s.submissions.filter { it.state == UploadState.DONE }.mapNotNull { it.serverId }
        if (fileIds.isEmpty()) {
            updateEval { it.copy(error = "Upload at least one answer sheet first.") }
            return null
        }
        val key = s.answerKey.withIndex()
            .mapNotNull { (i, letter) -> letter?.let { (i + 1).toString() to it } }
            .toMap()
        val request = OmrCreateRequest(
            title = s.title.trim().ifBlank { "Untitled Assessment" },
            subject = s.subject.trim(),
            className = s.className.trim(),
            examDate = s.examDate,
            assessmentType = s.type,
            answerKey = key,
            fileIds = fileIds,
        )
        updateEval { it.copy(submitting = true, error = null) }
        return when (val r = omrRepo.create(request)) {
            is ApiResult.Ok -> {
                val skipped = r.value.duplicates + (r.value.missingFileIds?.size ?: 0)
                updateEval {
                    it.copy(
                        submitting = false,
                        assessmentId = r.value.assessmentId,
                        jobId = r.value.jobId,
                        skipped = skipped,
                    )
                }
                r.value.jobId
            }
            is ApiResult.Err -> {
                updateEval { it.copy(submitting = false, error = r.message) }
                null
            }
            ApiResult.Loading -> null
        }
    }

    private suspend fun poll(jobId: Int) {
        var failures = 0
        while (true) {
            when (val r = omrRepo.job(jobId)) {
                is ApiResult.Ok -> {
                    failures = 0
                    val job = r.value
                    updateEval {
                        it.copy(
                            job = job,
                            error = if (job.status == "error") job.error ?: "Grading failed." else null,
                        )
                    }
                    if (job.finished) return
                }
                is ApiResult.Err -> {
                    // Ride out brief network blips; give up (with a retry button) after a few.
                    if (++failures >= MAX_POLL_FAILURES || r.code in 400..499) {
                        updateEval { it.copy(error = r.message) }
                        return
                    }
                }
                ApiResult.Loading -> Unit
            }
            delay(pollIntervalMs)
        }
    }

    private fun updateEval(f: (EvaluationState) -> EvaluationState) =
        _state.update { it.copy(evaluation = f(it.evaluation)) }

    fun reset() {
        evaluation?.cancel()
        _state.value = AssessmentUiState()
    }

    companion object {
        const val POLL_INTERVAL_MS = 1_000L
        const val MAX_POLL_FAILURES = 5
    }
}
