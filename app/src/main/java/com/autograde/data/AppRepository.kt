package com.autograde.data

import com.autograde.data.model.*
import com.autograde.network.AppApi
import com.autograde.util.ApiResult
import com.autograde.util.friendlyNetworkError
import com.autograde.util.map
import com.autograde.util.retrofitErrorMessage
import kotlinx.coroutines.CancellationException
import retrofit2.Response

/**
 * Repository for DRF backend endpoints under /api/app/ and /api/file/image/
 * Bridges backend serializers with app's business logic.
 */
class AppRepository(private val api: AppApi) {

    // -------------------------------------------------------------------------
    // Exams
    // -------------------------------------------------------------------------

    // DRF paginated lists arrive as `{"count":N,...,"results":[...]}`; unwrap
    // the envelope here so callers keep seeing plain lists. The backend uses
    // LimitOffsetPagination under /api/app/, so callers pass limit/offset —
    // a large `limit` fetches everything in one request.
    suspend fun listExams(limit: Int? = null, offset: Int? = null): ApiResult<List<ExamDto>> =
        call { api.listExams(limit, offset) }.map { it.results }

    suspend fun createExam(request: ExamCreateRequest): ApiResult<ExamDto> =
        call { api.createExam(request) }

    suspend fun getExam(id: Int): ApiResult<ExamDto> =
        call { api.getExam(id) }

    suspend fun patchExam(id: Int, request: ExamPatchRequest): ApiResult<ExamDto> =
        call { api.patchExam(id, request) }

    /**
     * DELETE /api/app/exams/{id}/ — a live server route, but nothing in the UI
     * calls it yet (the Exams tab has no delete control). Kept, not pruned: the
     * server cascade it triggers is what a "delete exam" action would need, and
     * the request itself is one line. Until that UI exists it is unreachable.
     */
    suspend fun deleteExam(id: Int): ApiResult<Unit> =
        callVoid { api.deleteExam(id) }

    // Exam Answers
    suspend fun getExamAnswers(examId: Int): ApiResult<ExamAnswersResponse> =
        call { api.getExamAnswers(examId) }

    suspend fun setExamAnswers(examId: Int, request: ExamAnswerSetRequest): ApiResult<ExamAnswersResponse> =
        call { api.setExamAnswers(examId, request) }

    suspend fun extractExamAnswers(examId: Int, imageId: Int): ApiResult<AnswerExtractionResponse> =
        call { api.extractExamAnswers(examId, AnswerImageExtractionRequest(imageId)) }

    // -------------------------------------------------------------------------
    // Sheet Templates
    // -------------------------------------------------------------------------

    suspend fun listTemplates(limit: Int? = null, offset: Int? = null): ApiResult<List<SheetTemplateDto>> =
        call { api.listTemplates(limit, offset) }.map { it.results }

    /**
     * Create a template. POST /api/app/sheet-templates/ is the only create route
     * the server has (no exam-scoped variant, and `exam_id` is not part of the
     * create serializer), and it performs the reference-image validation and the
     * whole OMR extraction in the same call — so there is no separate preview
     * round-trip to make. See [AppApi.createTemplate] for the failure codes.
     */
    suspend fun createTemplate(request: SheetTemplateCreateRequest): ApiResult<SheetTemplateDto> =
        call { api.createTemplate(request) }

    /**
     * PATCH /api/app/sheet-templates/{id}/ — used to persist a rename of the
     * selected/auto-created template. 409 means a batch already uses it; 400
     * means the name is already taken by another of the teacher's templates.
     */
    suspend fun patchTemplate(id: Int, request: SheetTemplatePatchRequest): ApiResult<SheetTemplateDto> =
        call { api.patchTemplate(id, request) }

    /**
     * DELETE /api/app/sheet-templates/{id}/ — removes a saved template. 409
     * means a batch already grades with it (the server refuses to break that
     * link), and 409 also covers a reference image still in use.
     */
    suspend fun deleteTemplate(id: Int): ApiResult<Unit> =
        callVoid { api.deleteTemplate(id) }

    // -------------------------------------------------------------------------
    // Answer Sheet Batches
    // -------------------------------------------------------------------------

    suspend fun listBatches(
        examId: Int? = null,
        status: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ApiResult<List<ScanBatchDto>> =
        call { api.listBatches(examId, status, limit, offset) }.map { it.results }

    suspend fun createBatch(request: ScanBatchCreateRequest): ApiResult<ScanBatchDto> =
        call { api.createBatch(request) }

    suspend fun getBatch(id: Int): ApiResult<ScanBatchDto> =
        call { api.getBatch(id) }

    /**
     * DELETE /api/app/answer-sheet-batch/{id}/ — live server route, no UI call
     * site yet. `retryFailedBatch` below is the batch action the UI does offer.
     */
    suspend fun deleteBatch(id: Int): ApiResult<Unit> =
        callVoid { api.deleteBatch(id) }

    suspend fun retryFailedBatch(id: Int): ApiResult<Unit> =
        callVoid { api.retryFailedBatch(id) }

    // -------------------------------------------------------------------------
    // Answer Sheets
    // -------------------------------------------------------------------------

    // Like the other list endpoints, answer-sheets arrives as the paginated
    // `{"count":N,...,"results":[...]}` envelope; unwrap it so callers keep
    // seeing a plain list.
    suspend fun listAnswerSheets(
        batchId: Int? = null,
        status: String? = null,
        studentId: Int? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ApiResult<List<AnswerSheetDto>> =
        call { api.listAnswerSheets(batchId, status, studentId, limit, offset) }.map { it.results }

    suspend fun getAnswerSheet(id: Int): ApiResult<AnswerSheetDto> =
        call { api.getAnswerSheet(id) }

    suspend fun patchAnswerSheet(id: Int, request: AnswerSheetPatchRequest): ApiResult<AnswerSheetDto> =
        call { api.patchAnswerSheet(id, request) }

    // -------------------------------------------------------------------------
    // Results
    // -------------------------------------------------------------------------

    suspend fun listResults(
        examId: Int? = null,
        studentId: Int? = null,
        finalized: Boolean? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ApiResult<List<ResultDto>> = call { api.listResults(examId, studentId, finalized, limit, offset) }.map { it.results }

    // -------------------------------------------------------------------------
    // Students
    // -------------------------------------------------------------------------

    suspend fun listStudents(
        grade: String? = null,
        className: String? = null,
        section: String? = null,
        status: String? = null,
        academicYear: String? = null,
        institution: String? = null,
        search: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ApiResult<List<StudentDto>> = call {
        api.listStudents(grade, className, section, status, academicYear, institution, search, limit, offset)
    }.map { it.results }

    suspend fun getStudent(id: Int): ApiResult<StudentDto> =
        call { api.getStudent(id) }

    /**
     * PATCH /api/app/students/{id}/ — update a student's details. Used from an
     * answer sheet to complete or correct the sheet's matched student (name,
     * roll, registration, class, section). 400 covers a duplicate roll or
     * registration number or both being left blank.
     */
    suspend fun patchStudent(id: Int, request: StudentPatchRequest): ApiResult<StudentDto> =
        call { api.patchStudent(id, request) }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private suspend fun <T> call(block: suspend () -> Response<T>): ApiResult<T> = try {
        val res = block()
        val body = res.body()
        if (res.isSuccessful && body != null) ApiResult.Ok(body)
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(friendlyNetworkError(e))
    }

    private suspend fun callVoid(block: suspend () -> Response<Unit>): ApiResult<Unit> = try {
        val res = block()
        if (res.isSuccessful) ApiResult.Ok(Unit)
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(friendlyNetworkError(e))
    }
}