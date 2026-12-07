package com.autograde.ui.assessment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autograde.data.OmrRepository
import com.autograde.data.model.OmrAnalytics
import com.autograde.data.model.OmrAssessment
import com.autograde.data.model.OmrAssessmentDetail
import com.autograde.data.model.OmrSheet
import com.autograde.util.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// --- assessment list (Home, Assessments and Results tabs) -------------------

data class AssessmentListState(
    val loading: Boolean = false,
    /** null until the first successful load. */
    val items: List<OmrAssessment>? = null,
    val error: String? = null,
)

class AssessmentListViewModel(private val repo: OmrRepository) : ViewModel() {
    private val _state = MutableStateFlow(AssessmentListState())
    val state: StateFlow<AssessmentListState> = _state
    private var loadJob: Job? = null

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repo.assessments()) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, items = r.value) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }
}

// --- one assessment: sheets + class report ---------------------------------

data class AssessmentDetailState(
    val loading: Boolean = false,
    val detail: OmrAssessmentDetail? = null,
    val analytics: OmrAnalytics? = null,
    val error: String? = null,
    val message: String? = null,
    val exporting: Boolean = false,
    /** CSV ready to hand to the share sheet; cleared by [AssessmentDetailViewModel.consumeExport]. */
    val exportCsv: String? = null,
) {
    val processing: Boolean get() = detail?.status == "processing"
}

/**
 * Loads an assessment's sheets and analytics. While the server is still
 * grading, it re-polls so the list fills in without a manual refresh.
 */
class AssessmentDetailViewModel(
    private val repo: OmrRepository,
    private val pollIntervalMs: Long = 2_000L,
) : ViewModel() {
    private val _state = MutableStateFlow(AssessmentDetailState())
    val state: StateFlow<AssessmentDetailState> = _state
    private var loadJob: Job? = null
    private var id: Int? = null

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun load(assessmentId: Int) {
        if (id == assessmentId && loadJob?.isActive == true) return
        id = assessmentId
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            while (true) {
                if (!fetch(assessmentId)) break
                if (!_state.value.processing) break
                delay(pollIntervalMs)
            }
        }
    }

    fun export() {
        val assessmentId = id ?: return
        if (_state.value.exporting) return
        viewModelScope.launch {
            _state.update { it.copy(exporting = true) }
            when (val r = repo.exportCsv(assessmentId)) {
                is ApiResult.Ok -> _state.update { it.copy(exporting = false, exportCsv = r.value) }
                is ApiResult.Err -> _state.update { it.copy(exporting = false, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun consumeExport() = _state.update { it.copy(exportCsv = null) }

    /** Re-run grading on rejected/pending sheets (e.g. after a blurry photo). */
    fun reprocess() {
        val assessmentId = id ?: return
        viewModelScope.launch {
            when (val r = repo.reprocess(assessmentId)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(message = "Re-grading rejected sheets…") }
                    loadJob?.cancel()
                    load(assessmentId)
                }
                is ApiResult.Err -> _state.update { it.copy(message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Returns false when loading failed, so the poll loop stops. */
    private suspend fun fetch(assessmentId: Int): Boolean {
        val detail = repo.assessment(assessmentId)
        if (detail is ApiResult.Err) {
            _state.update { it.copy(loading = false, error = detail.message) }
            return false
        }
        val analytics = repo.analytics(assessmentId)
        _state.update {
            it.copy(
                loading = false,
                detail = (detail as? ApiResult.Ok)?.value ?: it.detail,
                analytics = (analytics as? ApiResult.Ok)?.value ?: it.analytics,
                error = (analytics as? ApiResult.Err)?.message,
            )
        }
        return true
    }
}

// --- one sheet: teacher review of flagged answers --------------------------

data class SheetReviewState(
    val loading: Boolean = false,
    val sheet: OmrSheet? = null,
    /** Question currently being saved, to disable its buttons. */
    val saving: Int? = null,
    val error: String? = null,
    val message: String? = null,
)

class SheetReviewViewModel(private val repo: OmrRepository) : ViewModel() {
    private val _state = MutableStateFlow(SheetReviewState())
    val state: StateFlow<SheetReviewState> = _state

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun load(sheetId: Int) {
        if (_state.value.sheet?.id == sheetId) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repo.sheet(sheetId)) {
                is ApiResult.Ok -> _state.update { it.copy(loading = false, sheet = r.value) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Confirm (or correct) question [q]'s answer; null = the student left it blank. */
    fun verify(q: Int, selected: String?) {
        val sheet = _state.value.sheet ?: return
        if (_state.value.saving != null) return
        viewModelScope.launch {
            _state.update { it.copy(saving = q) }
            when (val r = repo.verify(sheet.id, q, selected)) {
                is ApiResult.Ok -> _state.update { it.copy(saving = null, sheet = r.value) }
                is ApiResult.Err -> _state.update { it.copy(saving = null, message = r.message) }
                ApiResult.Loading -> Unit
            }
        }
    }
}
