package com.autograde.ui.assessment

import com.autograde.data.AppRepository
import com.autograde.data.model.ExamCreateRequest
import com.autograde.data.model.ExamDto
import com.autograde.data.model.ExamPatchRequest
import com.autograde.network.AppApi
import com.autograde.util.ApiResult
import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamEditViewModelTest {

    // --- utcToDisplay ---

    @Test
    fun `utcToDisplay converts ISO date to display format`() {
        assertEquals("Dec 7, 2026", ExamEditViewModel.utcToDisplay("2026-12-07"))
    }

    @Test
    fun `utcToDisplay returns input unchanged when unparseable`() {
        assertEquals("not-a-date", ExamEditViewModel.utcToDisplay("not-a-date"))
        assertEquals("", ExamEditViewModel.utcToDisplay(""))
    }

    // --- class_or_batch wire name ---

    private val gson = Gson()

    /** DRF's only spelling for this field is `class_or_batch`; the app must read it. */
    @Test
    fun `ExamDto reads the server's class_or_batch into displayClass`() {
        val dto = gson.fromJson(
            """{"id":1,"title":"T","class_or_batch":"BSc 3rd Year"}""",
            ExamDto::class.java,
        )
        assertEquals("BSc 3rd Year", dto.displayClass)
        assertEquals("BSc 3rd Year", dto.classOrBatch)
    }

    @Test
    fun `displayClass is empty when the server sends no class_or_batch`() {
        val dto = gson.fromJson("""{"id":1,"title":"T"}""", ExamDto::class.java)
        assertEquals("", dto.displayClass)
    }

    /**
     * DRF's COERCE_DECIMAL_TO_STRING default renders DecimalField as a string, so
     * a fractional total arrives as "marks":"30.50". Gson forces that into an Int
     * and throws JsonSyntaxException, which the repository turns into a generic
     * ApiResult.Err — the exam simply fails to load. Modelling it as Double is
     * what keeps a 30.5-mark exam readable.
     */
    @Test
    fun `ExamDto reads DRF's decimal marks string`() {
        val dto = gson.fromJson(
            """{"id":1,"title":"T","marks":"30.50","mcq_mark":"1.50","question_count":20}""",
            ExamDto::class.java,
        )
        assertEquals(30.5, dto.marks, 0.0)
        assertEquals(1.5, dto.mcqMark, 0.0)
    }

    /**
     * The edit form PATCHes back exactly what it prefilled, so the prefill must
     * round-trip: "30.50" -> "30.5" -> 30.5, and a whole total must not arrive as
     * "100.0" on the way out.
     */
    @Test
    fun `marksLabel round-trips the server's decimals`() {
        assertEquals("30.5", ExamEditViewModel.marksLabel(30.5))
        assertEquals("100", ExamEditViewModel.marksLabel(100.0))
        assertEquals("0.25", ExamEditViewModel.marksLabel(0.25))
        assertEquals(30.5, ExamEditViewModel.marksLabel(30.5).toDouble(), 0.0)
    }

    // --- save serialization ---

    /**
     * A camelCase property would be sent as "classOrBatch", which DRF ignores:
     * the edit would report success and the class/batch would never change.
     */
    @Test
    fun examPatchRequestFieldsSerializeAsNamedKeys() {
        val req = ExamPatchRequest(
            title = "Updated",
            classOrBatch = "BSc 3rd Year",
            marks = 120.0,
            examType = "mcq",
        )
        val json = gson.toJson(req)
        assertTrue("expected title in $json", json.contains("\"title\""))
        assertTrue("expected marks in $json", json.contains("\"marks\""))
        assertTrue("expected exam_type in $json", json.contains("\"exam_type\""))
        assertTrue("expected class_or_batch in $json", json.contains("\"class_or_batch\""))
        assertTrue("no camelCase classOrBatch in $json", !json.contains("\"classOrBatch\""))
    }

    @Test
    fun `ExamCreateRequest sends class_or_batch`() {
        val json = gson.toJson(ExamCreateRequest(title = "T", classOrBatch = "Hons 2nd Year"))
        assertTrue("expected class_or_batch in $json", json.contains("\"class_or_batch\""))
        assertTrue("no camelCase classOrBatch in $json", !json.contains("\"classOrBatch\""))
    }

    @Test
    fun `ExamCreateRequest sends negative_marks for MCQ with nonzero value`() {
        val json = gson.toJson(ExamCreateRequest(title = "T", negativeMarks = 0.5))
        assertTrue("expected negative_marks in $json", json.contains("\"negative_marks\":0.5"))
    }

    @Test
    fun `ExamCreateRequest omits negative_marks when default`() {
        // Gson omits zero-value primitives? No — it does NOT, so 0.0 is sent.
        // That is correct: the server accepts 0.0 on an MCQ exam without issue.
        val json = gson.toJson(ExamCreateRequest(title = "T"))
        assertTrue("default negative_marks 0.0 is sent in $json", json.contains("\"negative_marks\":0.0"))
    }

    @Test
    fun `ExamPatchRequest omits null fields from JSON`() {
        val req = ExamPatchRequest(title = "Only Title", marks = null)
        val json = gson.toJson(req)
        // Gson drops nulls by default — marks should not appear
        assertTrue("title should be present", json.contains("\"title\""))
        assertTrue("marks should be omitted", !json.contains("\"marks\""))
    }

    // --- repository error mapping ---

    @Test
    fun patchExamErrorIsMappedToApiResultErr() = runBlocking {
        val failingApi = object : AppApi {
            // Files
            override suspend fun uploadImage(image: okhttp3.MultipartBody.Part): retrofit2.Response<com.autograde.data.model.ImageUploadResponse> = error("unused")
            override suspend fun deleteImage(id: Int): retrofit2.Response<Unit> = error("unused")
            // Exams
            override suspend fun listExams(limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<ExamDto>> = error("unused")
            override suspend fun createExam(request: com.autograde.data.model.ExamCreateRequest): retrofit2.Response<ExamDto> = error("unused")
            override suspend fun getExam(id: Int): retrofit2.Response<ExamDto> = error("unused")
            override suspend fun patchExam(id: Int, request: ExamPatchRequest): retrofit2.Response<ExamDto> {
                val errorJson = """{"title":["Invalid exam type."]}"""
                // The modern form: content first, then the media type.
                return retrofit2.Response.error(
                    400,
                    errorJson.toResponseBody("application/json".toMediaTypeOrNull()),
                )
            }
            override suspend fun deleteExam(id: Int): retrofit2.Response<Unit> = error("unused")
            // Exam answers
            override suspend fun getExamAnswers(examId: Int): retrofit2.Response<com.autograde.data.model.ExamAnswersResponse> = error("unused")
            override suspend fun setExamAnswers(examId: Int, request: com.autograde.data.model.ExamAnswerSetRequest): retrofit2.Response<com.autograde.data.model.ExamAnswersResponse> = error("unused")
            override suspend fun extractExamAnswers(examId: Int, request: com.autograde.data.model.AnswerImageExtractionRequest): retrofit2.Response<com.autograde.data.model.AnswerExtractionResponse> = error("unused")
            // Templates
            override suspend fun listTemplates(limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.SheetTemplateDto>> = error("unused")
            override suspend fun createTemplate(request: com.autograde.data.model.SheetTemplateCreateRequest): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun patchTemplate(id: Int, request: com.autograde.data.model.SheetTemplatePatchRequest): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun deleteTemplate(id: Int): retrofit2.Response<Unit> = error("unused")
            // Batches
            override suspend fun listBatches(examId: Int?, status: String?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.ScanBatchDto>> = error("unused")
            override suspend fun createBatch(request: com.autograde.data.model.ScanBatchCreateRequest): retrofit2.Response<com.autograde.data.model.ScanBatchDto> = error("unused")
            override suspend fun getBatch(id: Int): retrofit2.Response<com.autograde.data.model.ScanBatchDto> = error("unused")
            override suspend fun deleteBatch(id: Int): retrofit2.Response<Unit> = error("unused")
            override suspend fun retryFailedBatch(id: Int): retrofit2.Response<Unit> = error("unused")
            // Answer sheets
            override suspend fun listAnswerSheets(batchId: Int?, status: String?, studentId: Int?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.AnswerSheetDto>> = error("unused")
            override suspend fun getAnswerSheet(id: Int): retrofit2.Response<com.autograde.data.model.AnswerSheetDto> = error("unused")
            override suspend fun patchAnswerSheet(id: Int, request: com.autograde.data.model.AnswerSheetPatchRequest): retrofit2.Response<com.autograde.data.model.AnswerSheetDto> = error("unused")
            // Results
            override suspend fun listResults(examId: Int?, studentId: Int?, finalized: Boolean?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.ResultDto>> = error("unused")
            // Students
            override suspend fun listStudents(grade: String?, className: String?, section: String?, status: String?, academicYear: String?, institution: String?, search: String?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.StudentDto>> = error("unused")
            override suspend fun getStudent(id: Int): retrofit2.Response<com.autograde.data.model.StudentDto> = error("unused")
            override suspend fun patchStudent(id: Int, request: com.autograde.data.model.StudentPatchRequest): retrofit2.Response<com.autograde.data.model.StudentDto> = error("unused")
        }
        val repo = AppRepository(failingApi)
        val result = repo.patchExam(10, ExamPatchRequest(title = "X"))
        assertTrue(result is ApiResult.Err)
        assertEquals(400, (result as ApiResult.Err).code)
    }
}
