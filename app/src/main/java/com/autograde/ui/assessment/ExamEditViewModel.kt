package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.AppRepository
import com.autograde.data.model.ExamDto
import com.autograde.data.model.ExamPatchRequest
import com.autograde.util.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * ViewModel for editing an existing exam. Loads the exam's current values and
 * saves changes via [AppRepository.patchExam].
 *
 * Lock logic mirrors `ExamSerializer.update`: the server rejects a changed
 * `class_or_batch`/`section`/`institution`/`exam_year`/`exam_type`/`marks`/
 * `question_count`/`mcq_mark`/`negative_marks` only once the exam has a scan
 * batch, so the form is read-only for exactly those fields when a batch exists.
 * (An exam always arrives with a question_count — the server derives one from
 * marks/mcq_mark for MCQ — so a non-zero count on its own means nothing.)
 */
class ExamEditViewModel(
    private val repo: AppRepository,
    private val examId: Int,
) : ViewModel() {
    companion object {
        const val EXAM_ID_KEY = "examId"
        const val EXAM_ID_DEFAULT = 0

        /**
         * Prefills a marks field from the decimal the server sent: "30.50" -> "30.5",
         * "100.00" -> "100". Unlike the `marks()` display helper in OmrFormat.kt,
         * this one must round-trip — the field's content is what gets PATCHed back —
         * and `marks`/`mcq_mark` are DecimalFields with at most two decimal places,
         * so Double.toString's shortest form never loses them.
         */
        fun marksLabel(value: Double): String =
            value.toString().trimEnd('0').trimEnd('.')

        /** Renders a UTC ISO `YYYY-MM-DD` exam date for display in the form. */
        fun utcToDisplay(iso: String): String {
            val parsed = try {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)
            } catch (e: Exception) {
                null
            }
            if (parsed == null) return iso
            return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(parsed)
        }
    }

    /** Editable form state, prefilled from the loaded exam. */
    data class EditState(
        val title: String = "",
        val subject: String = "",
        val className: String = "",
        val examYear: String = "",
        val examDate: String = "",
        val examTime: String = "",
        val totalMarks: String = "100",
        val mcqMark: String = "1.0",
        val negativeMarks: String = "0.0",
        // Neither has a control on this screen; both are carried from the loaded exam
        // so the PATCH echoes them back unchanged. Omitting `question_count` instead
        // would make `ExamSerializer.validate` recompute it as marks / mcq_mark and
        // 400 when that division leaves a remainder — so editing only the title of a
        // 30.5-mark exam would fail without it.
        val examType: String = ExamDto.TYPE_MCQ,
        val questionCount: Int = 0,
        /** True when grading-identity fields are locked by existing batches/questions. */
        val isLocked: Boolean = false,
        val loading: Boolean = true,
        val error: String? = null,
        val message: String? = null,
    ) {
        /** Only MCQ exams carry `negative_marks`, so only they show that field. */
        val isMcq: Boolean get() = examType.equals(ExamDto.TYPE_MCQ, ignoreCase = true)
    }

    private val _state = MutableStateFlow(EditState())
    val state: StateFlow<EditState> = _state
    private var loadJob: Job? = null

    init { loadExam() }

    private fun loadExam() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val examResult = repo.getExam(examId)) {
                is ApiResult.Ok -> {
                    val exam = examResult.value
                    // `ExamSerializer.update` only raises the identity-field 400 when the
                    // exam has at least one scan batch, so batch existence is the whole
                    // test — and one row is enough to know it. (Question/answer existence
                    // gates two other rules, but those fields are not editable here.)
                    var locked = false
                    when (val b = repo.listBatches(examId = examId, limit = 1)) {
                        is ApiResult.Ok -> locked = b.value.isNotEmpty()
                        else -> Unit
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            title = exam.title,
                            subject = exam.subject.orEmpty(),
                            className = exam.displayClass,
                            examYear = exam.examYear.orEmpty(),
                            examDate = exam.examDate?.let { utcToDisplay(it) } ?: "",
                            examTime = exam.examTime.orEmpty(),
                            totalMarks = marksLabel(exam.marks),
                            mcqMark = marksLabel(exam.mcqMark),
                            negativeMarks = marksLabel(exam.negativeMarks),
                            examType = exam.examType,
                            questionCount = exam.questionCount,
                            isLocked = locked,
                        )
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = examResult.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    // Only the fields EditExamScreen actually renders get a setter. `examType` and
    // `questionCount` are carried in state purely to echo back on save (see EditState).
    fun onTitle(v: String) = _state.update { it.copy(title = v) }
    fun onSubject(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(subject = v) }
    fun onClass(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(className = v) }
    fun onExamYear(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(examYear = v) }
    fun onDate(v: String) = _state.update { it.copy(examDate = v) }
    fun onExamTime(v: String) = _state.update { it.copy(examTime = v.filter { c -> c == ':' || c.isDigit() }) }
    fun onMarks(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(totalMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onMcqMark(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(mcqMark = v.filter { it.isDigit() || it == '.' }) }
    fun onNegativeMarks(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(negativeMarks = v.filter { it.isDigit() || it == '.' }) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    /** Save changes via PATCH. Surfaces server 4xx message on failure. */
    fun save(onSuccess: () -> Unit) {
        val s = _state.value
        if (s.loading) return
        viewModelScope.launch {
            _state.update { it.copy(message = "Saving…") }
            val request = ExamPatchRequest(
                title = s.title.trim().ifBlank { null },
                subject = if (s.isLocked) null else s.subject.trim().ifEmpty { null },
                classOrBatch = if (s.isLocked) null else s.className.trim().ifEmpty { null },
                // `section` is a server-locked field with no control on this screen, so
                // it is not sent at all: a partial PATCH that omits it can't trip the lock.
                examYear = if (s.isLocked) null else s.examYear.trim().ifEmpty { null },
                examDate = s.examDate.ifBlank { null }?.let { toIsoDate(it) },
                examTime = s.examTime.ifBlank { null },
                examType = if (s.isLocked) null else s.examType.lowercase(),
                marks = if (s.isLocked) null else s.totalMarks.toDoubleOrNull(),
                questionCount = if (s.isLocked) null else s.questionCount,
                mcqMark = if (s.isLocked) null else s.mcqMark.toDoubleOrNull(),
                // A CQ exam never has negative_marks stored (the serializer omits it from
                // the response), so echoing "0.0" back would 400 with "This field is only
                // valid for MCQ exams." It goes out only for MCQ.
                negativeMarks = if (s.isLocked || !s.isMcq) null else s.negativeMarks.toDoubleOrNull(),
            )
            when (val r = repo.patchExam(examId, request)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Exam updated") }
                    onSuccess()
                }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }
}
