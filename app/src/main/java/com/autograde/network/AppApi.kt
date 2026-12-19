package com.autograde.network

import com.autograde.data.model.*
import okhttp3.MultipartBody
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
 * Maps 1:1 with the registrations in backend/app/urls.py, limited to the verbs
 * this app calls:
 * - exams (incl. the answers/ and answers/extract/ actions)
 * - sheet-templates
 * - answer-sheet-batch
 * - answer-sheets
 * - results
 * - students
 *
 * The server also routes /api/app/questions/, but `Question` is a OneToOneField
 * on Exam and nothing in this app calls that route — question layout arrives on
 * the sheet template's structure_summary instead — so it is not declared here.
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
    // Sheet Templates (/api/app/sheet-templates/)
    // ========================================================================

    @GET("api/app/sheet-templates/")
    suspend fun listTemplates(
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<PaginatedList<SheetTemplateDto>>

    /**
     * Create a template. POST /api/app/sheet-templates/ is the only create route
     * the server exposes — there is no exam-scoped `exams/{id}/sheet-templates/`,
     * and `exam_id` is not a field of SheetTemplateCreateSerializer (only `name`
     * and `image_id` are), so nothing is sent for exam linkage.
     *
     * The server validates the reference image and runs the full OMR extraction
     * inside this one call, then returns the saved template with its
     * structure_summary — the same detection the app used to model as a separate
     * "preview" round-trip on a route that does not exist.
     * Failures: 400 (field error, image not owned by the requester, or a name
     * that already exists for this user), 422 (extraction failed / layout
     * mismatch), 502 or 503 (AI provider unavailable), 429 (throttled).
     */
    @POST("api/app/sheet-templates/")
    suspend fun createTemplate(@Body request: SheetTemplateCreateRequest): Response<SheetTemplateDto>

    /**
     * Rename a template (or swap its reference image / numbering on the server).
     * Returns 409 when the template is already used by a batch, and 400 when the
     * teacher already has another template with that name.
     */
    @PATCH("api/app/sheet-templates/{id}/")
    suspend fun patchTemplate(
        @Path("id") id: Int,
        @Body request: SheetTemplatePatchRequest,
    ): Response<SheetTemplateDto>

    /**
     * Delete a template that no batch uses yet. Returns 409 when a batch is
     * already grading with it, and 409 when its reference image is still in use.
     */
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

    @GET("api/app/students/{id}/")
    suspend fun getStudent(@Path("id") id: Int): Response<StudentDto>

    @PATCH("api/app/students/{id}/")
    suspend fun patchStudent(
        @Path("id") id: Int,
        @Body request: StudentPatchRequest,
    ): Response<StudentDto>
}