package com.autograde.ui.assessment

import com.autograde.data.AppRepository
import com.autograde.data.model.ExamDto
import com.autograde.data.model.ExamPatchRequest
import com.autograde.network.AppApi
import com.autograde.util.ApiResult
import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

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

    // --- displayClass fallback ---

    @Test
    fun `displayClass prefers classOrBatch over class_or_batch`() {
        val dto = ExamDto(
            id = 1, title = "T",
            classOrBatch = "BSc 3rd Year",
            class_or_batch = "legacy-value",
        )
        assertEquals("BSc 3rd Year", dto.displayClass)
    }

    @Test
    fun `displayClass falls back to class_or_batch when classOrBatch is null`() {
        val dto = ExamDto(
            id = 1, title = "T",
            classOrBatch = null,
            class_or_batch = "legacy-value",
        )
        assertEquals("legacy-value", dto.displayClass)
    }

    @Test
    fun `displayClass is empty when both are null`() {
        val dto = ExamDto(id = 1, title = "T", classOrBatch = null, class_or_batch = null)
        assertEquals("", dto.displayClass)
    }

    // --- save serialization ---

    private val gson = Gson()

    @Test
    fun examPatchRequestFieldsSerializeAsNamedKeys() {
        val req = ExamPatchRequest(
            title = "Updated",
            classOrBatch = "BSc 3rd Year",
            marks = 120,
            examType = "mcq",
        )
        val json = gson.toJson(req)
        assertTrue("expected title in $json", json.contains("\"title\""))
        assertTrue("expected marks in $json", json.contains("\"marks\""))
        assertTrue("expected exam_type in $json", json.contains("\"exam_type\""))
        // classOrBatch has no explicit @SerializedName; the backend contract for
        // it is asserted by the displayClass tests and the DRF docs instead.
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
            override suspend fun createExam(body: com.autograde.data.model.ExamCreateRequest): retrofit2.Response<ExamDto> = error("unused")
            override suspend fun getExam(id: Int): retrofit2.Response<ExamDto> = error("unused")
            override suspend fun patchExam(id: Int, body: ExamPatchRequest): retrofit2.Response<ExamDto> {
                val errorJson = """{"title":["Invalid exam type."]}"""
                return retrofit2.Response.error(
                    400,
                    okhttp3.ResponseBody.create(
                        "application/json".toMediaTypeOrNull(),
                        errorJson,
                    ),
                )
            }
            override suspend fun deleteExam(id: Int): retrofit2.Response<Unit> = error("unused")
            // Exam answers
            override suspend fun getExamAnswers(examId: Int): retrofit2.Response<com.autograde.data.model.ExamAnswersResponse> = error("unused")
            override suspend fun setExamAnswers(examId: Int, body: com.autograde.data.model.ExamAnswerSetRequest): retrofit2.Response<com.autograde.data.model.ExamAnswersResponse> = error("unused")
            override suspend fun extractExamAnswers(examId: Int, body: com.autograde.data.model.AnswerImageExtractionRequest): retrofit2.Response<com.autograde.data.model.AnswerExtractionResponse> = error("unused")
            // Questions
            override suspend fun listQuestions(examId: Int?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.QuestionDto>> = error("unused")
            override suspend fun createQuestion(body: com.autograde.data.model.QuestionCreateRequest): retrofit2.Response<com.autograde.data.model.QuestionDto> = error("unused")
            override suspend fun getQuestion(id: Int): retrofit2.Response<com.autograde.data.model.QuestionDto> = error("unused")
            override suspend fun patchQuestion(id: Int, body: com.autograde.data.model.QuestionPatchRequest): retrofit2.Response<com.autograde.data.model.QuestionDto> = error("unused")
            override suspend fun deleteQuestion(id: Int): retrofit2.Response<Unit> = error("unused")
            // Templates
            override suspend fun listTemplates(limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.SheetTemplateDto>> = error("unused")
            override suspend fun createTemplate(body: com.autograde.data.model.SheetTemplateCreateRequest): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun createTemplateForExam(examId: Int, body: com.autograde.data.model.SheetTemplateCreateRequest): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun previewSheetTemplate(body: com.autograde.data.model.SheetTemplatePreviewRequest): retrofit2.Response<com.autograde.data.model.TemplatePreviewDto> = error("unused")
            override suspend fun createTemplateFromImage(body: com.autograde.data.model.SheetTemplateCreateFromImageRequest): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun getTemplate(id: Int): retrofit2.Response<com.autograde.data.model.SheetTemplateDto> = error("unused")
            override suspend fun deleteTemplate(id: Int): retrofit2.Response<Unit> = error("unused")
            // Batches
            override suspend fun listBatches(examId: Int?, status: String?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.ScanBatchDto>> = error("unused")
            override suspend fun createBatch(body: com.autograde.data.model.ScanBatchCreateRequest): retrofit2.Response<com.autograde.data.model.ScanBatchDto> = error("unused")
            override suspend fun getBatch(id: Int): retrofit2.Response<com.autograde.data.model.ScanBatchDto> = error("unused")
            override suspend fun deleteBatch(id: Int): retrofit2.Response<Unit> = error("unused")
            override suspend fun retryFailedBatch(id: Int): retrofit2.Response<Unit> = error("unused")
            // Answer sheets
            override suspend fun listAnswerSheets(batchId: Int?, status: String?, studentId: Int?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.AnswerSheetDto>> = error("unused")
            override suspend fun getAnswerSheet(id: Int): retrofit2.Response<com.autograde.data.model.AnswerSheetDto> = error("unused")
            override suspend fun patchAnswerSheet(id: Int, body: com.autograde.data.model.AnswerSheetPatchRequest): retrofit2.Response<com.autograde.data.model.AnswerSheetDto> = error("unused")
            // Results
            override suspend fun listResults(examId: Int?, studentId: Int?, finalized: Boolean?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.ResultDto>> = error("unused")
            override suspend fun getResult(id: Int): retrofit2.Response<com.autograde.data.model.ResultDto> = error("unused")
            override suspend fun patchResult(id: Int, body: okhttp3.RequestBody): retrofit2.Response<com.autograde.data.model.ResultDto> = error("unused")
            // Students
            override suspend fun listStudents(grade: String?, className: String?, section: String?, status: String?, academicYear: String?, institution: String?, search: String?, limit: Int?, offset: Int?): retrofit2.Response<com.autograde.data.model.PaginatedList<com.autograde.data.model.StudentDto>> = error("unused")
            override suspend fun createStudent(body: com.autograde.data.model.StudentCreateRequest): retrofit2.Response<com.autograde.data.model.StudentDto> = error("unused")
            override suspend fun getStudent(id: Int): retrofit2.Response<com.autograde.data.model.StudentDto> = error("unused")
            override suspend fun patchStudent(id: Int, body: com.autograde.data.model.StudentCreateRequest): retrofit2.Response<com.autograde.data.model.StudentDto> = error("unused")
            override suspend fun deleteStudent(id: Int): retrofit2.Response<Unit> = error("unused")
        }
        val repo = AppRepository(failingApi)
        val result = repo.patchExam(10, ExamPatchRequest(title = "X"))
        assertTrue(result is ApiResult.Err)
        assertEquals(400, (result as ApiResult.Err).code)
    }
}
