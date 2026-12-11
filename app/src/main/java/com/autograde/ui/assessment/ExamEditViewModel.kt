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
 * Lock logic: if the exam already has any scan batch or questions, the
 * grading-identity fields are server-locked and rendered read-only.
 */
class ExamEditViewModel(
    private val repo: AppRepository,
    private val examId: Int,
) : ViewModel() {
    companion object {
        const val EXAM_ID_KEY = "examId"
        const val EXAM_ID_DEFAULT = 0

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
        val section: String = "",
        val examYear: String = "",
        val examDate: String = "",
        val examTime: String = "",
        val totalMarks: String = "100",
        val mcqMark: String = "1.0",
        val negativeMarks: String = "0.0",
        val examType: String = "MCQ",
        val questionCount: Int = 20,
        val optionsCount: Int = 4,
        val allowMultiple: Boolean = false,
        /** True when grading-identity fields are locked by existing batches/questions. */
        val isLocked: Boolean = false,
        val loading: Boolean = true,
        val error: String? = null,
        val message: String? = null,
    )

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
                    var locked = exam.questionCount > 0
                    if (!locked) {
                        when (val b = repo.listBatches(examId = examId)) {
                            is ApiResult.Ok -> locked = b.value.isNotEmpty()
                            else -> Unit
                        }
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            title = exam.titleEntry ?: exam.title,
                            subject = exam.subject.orEmpty(),
                            className = exam.displayClass,
                            section = exam.section.orEmpty(),
                            examYear = exam.examYear.orEmpty(),
                            examDate = exam.examDate?.let { utcToDisplay(it) } ?: "",
                            examTime = exam.examTime.orEmpty(),
                            totalMarks = exam.marks.toString(),
                            mcqMark = exam.mcqMark.toString(),
                            negativeMarks = exam.negativeMarks.toString(),
                            examType = exam.examType,
                            questionCount = exam.questionCount,
                            optionsCount = 4,
                            allowMultiple = false,
                            isLocked = locked,
                        )
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = examResult.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun onTitle(v: String) = _state.update { it.copy(title = v) }
    fun onSubject(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(subject = v) }
    fun onClass(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(className = v) }
    fun onSection(v: String) = _state.update { it.copy(section = v) }
    fun onExamYear(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(examYear = v) }
    fun onDate(v: String) = _state.update { it.copy(examDate = v) }
    fun onExamTime(v: String) = _state.update { it.copy(examTime = v.filter { c -> c == ':' || c.isDigit() }) }
    fun onMarks(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(totalMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onMcqMark(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(mcqMark = v.filter { it.isDigit() || it == '.' }) }
    fun onNegativeMarks(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(negativeMarks = v.filter { it.isDigit() || it == '.' }) }
    fun onExamType(v: String) = _state.update { s -> if (s.isLocked) s else s.copy(examType = v) }
    fun onQuestionCount(v: Int) = _state.update { s -> if (s.isLocked) s else s.copy(questionCount = v.coerceIn(1, 100)) }
    fun onOptionsCount(v: Int) = _state.update { s -> if (s.isLocked) s else s.copy(optionsCount = v.coerceIn(2, 6)) }
    fun onAllowMultiple(v: Boolean) = _state.update { s -> if (s.isLocked) s else s.copy(allowMultiple = v) }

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
                section = s.section.trim().ifEmpty { null },
                examYear = if (s.isLocked) null else s.examYear.trim().ifEmpty { null },
                examDate = s.examDate.ifBlank { null }?.let { toIsoDate(it) },
                examTime = s.examTime.ifBlank { null },
                examType = if (s.isLocked) null else s.examType.lowercase(),
                marks = if (s.isLocked) null else s.totalMarks.toIntOrNull(),
                questionCount = if (s.isLocked) null else s.questionCount,
                mcqMark = if (s.isLocked) null else s.mcqMark.toDoubleOrNull(),
                negativeMarks = if (s.isLocked) null else s.negativeMarks.toDoubleOrNull(),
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
