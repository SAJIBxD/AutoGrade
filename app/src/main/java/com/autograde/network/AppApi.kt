package com.autograde.network

import com.autograde.data.model.*
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * DRF Backend API endpoints under /api/app/ and /api/file/image/
 * Maps 1:1 with Django REST Framework router registrations:
 * - students
 * - exams
 * - questions
 * - results
 * - answer-sheet-batch
 * - answer-sheets
 * - sheet-templates
 */
interface AppApi {

    // ========================================================================
    // Image Upload (/api/file/image/)
    // ========================================================================

    @Multipart
    @POST("api/file/image/")
    suspend fun uploadImage(@Part image: MultipartBody.Part): Response<ImageUploadResponse>

    @DELETE("api/file/image/{id}/")
    suspend fun deleteImage(@Path("id") id: Int): Response<Unit>

    // ========================================================================
    // Exams (/api/app/exams/)
    // ========================================================================

    // NOTE: every /api/app/ list endpoint is paginated server-side with DRF's
    // LimitOffsetPagination — it only understands `limit`/`offset` (default
    // limit 50). `page`/`page_size` would be silently ignored and cap every
    // list at 50 rows, so all list endpoints here send limit/offset.
    @GET("api/app/exams/")
    suspend fun listExams(
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<ExamDto>>

    @POST("api/app/exams/")
    suspend fun createExam(@Body request: ExamCreateRequest): Response<ExamDto>

    @GET("api/app/exams/{id}/")
    suspend fun getExam(@Path("id") id: Int): Response<ExamDto>

    @PATCH("api/app/exams/{id}/")
    suspend fun patchExam(@Path("id") id: Int, @Body request: ExamPatchRequest): Response<ExamDto>

    @DELETE("api/app/exams/{id}/")
    suspend fun deleteExam(@Path("id") id: Int): Response<Unit>

    // --- Exam Answers ---
    @GET("api/app/exams/{id}/answers/")
    suspend fun getExamAnswers(@Path("id") examId: Int): Response<ExamAnswersResponse>

    @POST("api/app/exams/{id}/answers/")
    suspend fun setExamAnswers(
        @Path("id") examId: Int,
        @Body request: ExamAnswerSetRequest,
    ): Response<ExamAnswersResponse>

    @POST("api/app/exams/{id}/answers/extract/")
    suspend fun extractExamAnswers(
        @Path("id") examId: Int,
        @Body request: AnswerImageExtractionRequest,
    ): Response<AnswerExtractionResponse>

    // ========================================================================
    // Questions (/api/app/questions/)
    // ========================================================================

    @GET("api/app/questions/")
    suspend fun listQuestions(
        @Query("exam") examId: Int? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<QuestionDto>>

    @POST("api/app/questions/")
    suspend fun createQuestion(@Body request: QuestionCreateRequest): Response<QuestionDto>

    @GET("api/app/questions/{id}/")
    suspend fun getQuestion(@Path("id") id: Int): Response<QuestionDto>

    @PATCH("api/app/questions/{id}/")
    suspend fun patchQuestion(@Path("id") id: Int, @Body request: QuestionPatchRequest): Response<QuestionDto>

    @DELETE("api/app/questions/{id}/")
    suspend fun deleteQuestion(@Path("id") id: Int): Response<Unit>

    // ========================================================================
    // Sheet Templates (/api/app/sheet-templates/)
    // ========================================================================

    @GET("api/app/sheet-templates/")
    suspend fun listTemplates(
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<SheetTemplateDto>>

    @POST("api/app/sheet-templates/")
    suspend fun createTemplate(@Body request: SheetTemplateCreateRequest): Response<SheetTemplateDto>

    /**
     * Create a template for an exam. The server exposes only the collection
     * create route (POST /api/app/sheet-templates/); the request carries the
     * exam id in the body for later association. The exam-scoped
     * `exams/{id}/sheet-templates/` URL does not exist, so we post to the
     * collection and let the body's exam_id drive any exam linkage.
     */
    @POST("api/app/sheet-templates/")
    suspend fun createTemplateForExam(
        @Body request: SheetTemplateCreateRequest,
    ): Response<SheetTemplateDto>

    /**
     * Create a template from an uploaded image (auto-from-first-sheet).
     * The server generates a template name if not provided.
     */
    @POST("api/app/sheet-templates/from-image/")
    suspend fun createTemplateFromImage(@Body request: SheetTemplateCreateFromImageRequest): Response<SheetTemplateDto>

    /**
     * Non-persisting template preview: extract the OMR grid from [request]'s
     * reference image and report the detected structure plus an aligned PNG,
     * without saving a template row. When [request.examId] is set the response's
     * `compatible` flag reflects the exam's question/option settings.
     */
    @POST("api/app/sheet-templates/preview/")
    suspend fun previewSheetTemplate(@Body request: SheetTemplatePreviewRequest): Response<TemplatePreviewDto>

    @GET("api/app/sheet-templates/{id}/")
    suspend fun getTemplate(@Path("id") id: Int): Response<SheetTemplateDto>

    @DELETE("api/app/sheet-templates/{id}/")
    suspend fun deleteTemplate(@Path("id") id: Int): Response<Unit>

    // ========================================================================
    // Answer Sheet Batches (/api/app/answer-sheet-batch/)
    // ========================================================================

    @GET("api/app/answer-sheet-batch/")
    suspend fun listBatches(
        @Query("exam") examId: Int? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<ScanBatchDto>>

    @POST("api/app/answer-sheet-batch/")
    suspend fun createBatch(@Body request: ScanBatchCreateRequest): Response<ScanBatchDto>

    @GET("api/app/answer-sheet-batch/{id}/")
    suspend fun getBatch(@Path("id") id: Int): Response<ScanBatchDto>

    @DELETE("api/app/answer-sheet-batch/{id}/")
    suspend fun deleteBatch(@Path("id") id: Int): Response<Unit>

    @POST("api/app/answer-sheet-batch/{id}/retry-failed/")
    suspend fun retryFailedBatch(@Path("id") id: Int): Response<Unit>

    // ========================================================================
    // Answer Sheets (/api/app/answer-sheets/)
    // ========================================================================

    @GET("api/app/answer-sheets/")
    suspend fun listAnswerSheets(
        @Query("batch") batchId: Int? = null,
        @Query("status") status: String? = null,
        @Query("student") studentId: Int? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<AnswerSheetDto>>

    @GET("api/app/answer-sheets/{id}/")
    suspend fun getAnswerSheet(@Path("id") id: Int): Response<AnswerSheetDto>

    @PATCH("api/app/answer-sheets/{id}/")
    suspend fun patchAnswerSheet(
        @Path("id") id: Int,
        @Body request: AnswerSheetPatchRequest,
    ): Response<AnswerSheetDto>

    // ========================================================================
    // Results (/api/app/results/)
    // ========================================================================

    @GET("api/app/results/")
    suspend fun listResults(
        @Query("exam") examId: Int? = null,
        @Query("student") studentId: Int? = null,
        @Query("finalized") finalized: Boolean? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<ResultDto>>

    @GET("api/app/results/{id}/")
    suspend fun getResult(@Path("id") id: Int): Response<ResultDto>

    @PATCH("api/app/results/{id}/")
    suspend fun patchResult(@Path("id") id: Int, @Body request: RequestBody): Response<ResultDto>

    // ========================================================================
    // Students (/api/app/students/)
    // ========================================================================

    @GET("api/app/students/")
    suspend fun listStudents(
        @Query("grade") grade: String? = null,
        @Query("class_name") className: String? = null,
        @Query("section") section: String? = null,
        @Query("status") status: String? = null,
        @Query("academic_year") academicYear: String? = null,
        @Query("institution") institution: String? = null,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<StudentDto>>

    @POST("api/app/students/")
    suspend fun createStudent(@Body request: StudentCreateRequest): Response<StudentDto>

    @GET("api/app/students/{id}/")
    suspend fun getStudent(@Path("id") id: Int): Response<StudentDto>

    @PATCH("api/app/students/{id}/")
    suspend fun patchStudent(@Path("id") id: Int, @Body request: StudentCreateRequest): Response<StudentDto>

    @DELETE("api/app/students/{id}/")
    suspend fun deleteStudent(@Path("id") id: Int): Response<Unit>
}