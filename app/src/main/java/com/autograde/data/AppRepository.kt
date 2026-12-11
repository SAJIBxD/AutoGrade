package com.autograde.data

import com.autograde.data.model.*
import com.autograde.network.AppApi
import com.autograde.util.ApiResult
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
    // Questions
    // -------------------------------------------------------------------------

    suspend fun listQuestions(
        examId: Int? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ApiResult<List<QuestionDto>> = call { api.listQuestions(examId, limit, offset) }.map { it.results }

    suspend fun createQuestion(request: QuestionCreateRequest): ApiResult<QuestionDto> =
        call { api.createQuestion(request) }

    suspend fun getQuestion(id: Int): ApiResult<QuestionDto> =
        call { api.getQuestion(id) }

    suspend fun patchQuestion(id: Int, request: QuestionPatchRequest): ApiResult<QuestionDto> =
        call { api.patchQuestion(id, request) }

    suspend fun deleteQuestion(id: Int): ApiResult<Unit> =
        callVoid { api.deleteQuestion(id) }

    // -------------------------------------------------------------------------
    // Sheet Templates
    // -------------------------------------------------------------------------

    suspend fun listTemplates(limit: Int? = null, offset: Int? = null): ApiResult<List<SheetTemplateDto>> =
        call { api.listTemplates(limit, offset) }.map { it.results }

    suspend fun createTemplate(request: SheetTemplateCreateRequest): ApiResult<SheetTemplateDto> =
        call { api.createTemplate(request) }

    /**
     * Create a template under an exam. The standalone collection endpoint is
     * unimplemented on the server, so template creation goes through the
     * exam-scoped route instead.
     */
    suspend fun createTemplateForExam(request: SheetTemplateCreateRequest): ApiResult<SheetTemplateDto> =
        call { api.createTemplateForExam(request) }

    /**
     * Create a template from an uploaded image (auto-from-first-sheet).
     * The server generates a template name if not provided.
     */
    suspend fun createTemplateFromImage(request: SheetTemplateCreateFromImageRequest): ApiResult<SheetTemplateDto> =
        call { api.createTemplateFromImage(request) }

    /**
     * Non-persisting template preview. Runs server-side extraction on an already
     * uploaded reference image and returns the detected grid plus an aligned
     * PNG, without saving a template. Pass [examId] to also check the detected
     * layout against that exam's settings.
     */
    suspend fun previewSheetTemplate(imageId: Int, examId: Int? = null): ApiResult<TemplatePreviewDto> =
        call { api.previewSheetTemplate(SheetTemplatePreviewRequest(imageId, examId)) }

    suspend fun getTemplate(id: Int): ApiResult<SheetTemplateDto> =
        call { api.getTemplate(id) }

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

    suspend fun getResult(id: Int): ApiResult<ResultDto> =
        call { api.getResult(id) }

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

    suspend fun createStudent(request: StudentCreateRequest): ApiResult<StudentDto> =
        call { api.createStudent(request) }

    suspend fun getStudent(id: Int): ApiResult<StudentDto> =
        call { api.getStudent(id) }

    suspend fun patchStudent(id: Int, request: StudentCreateRequest): ApiResult<StudentDto> =
        call { api.patchStudent(id, request) }

    suspend fun deleteStudent(id: Int): ApiResult<Unit> =
        callVoid { api.deleteStudent(id) }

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
        ApiResult.Err(e.message ?: "Network error")
    }

    private suspend fun callVoid(block: suspend () -> Response<Unit>): ApiResult<Unit> = try {
        val res = block()
        if (res.isSuccessful) ApiResult.Ok(Unit)
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(e.message ?: "Network error")
    }
}