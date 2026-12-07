package com.autograde

import com.autograde.data.OmrRepository
import com.autograde.data.model.OmrAnalytics
import com.autograde.data.model.OmrAssessment
import com.autograde.data.model.OmrAssessmentDetail
import com.autograde.data.model.OmrCreateRequest
import com.autograde.data.model.OmrCreateResponse
import com.autograde.data.model.OmrJob
import com.autograde.data.model.OmrReprocessRequest
import com.autograde.data.model.OmrReprocessResponse
import com.autograde.data.model.OmrSheet
import com.autograde.data.model.OmrVerifyRequest
import com.autograde.network.OmrApi
import com.autograde.util.ApiResult
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/** DTO shapes must match backend/omr/views/views.py; the repository must never throw. */
class OmrRepositoryTest {
    private val gson = Gson()

    @Test
    fun `assessment list row parses`() {
        val json = """[{"id": 3, "title": "Mid", "subject": "", "class_name": "9-B",
            "exam_date": "Nov 6, 2026", "assessment_type": "OMR", "status": "completed",
            "question_count": 20, "created_at": "2026-11-06T10:00:00Z",
            "counts": {"sheets": 5, "processed": 4, "rejected": 1, "pending": 0, "needs_review": 2}}]"""
        val list: List<OmrAssessment> = gson.fromJson(json, object : TypeToken<List<OmrAssessment>>() {}.type)
        val row = list.single()
        assertEquals(3, row.id)
        assertEquals("9-B", row.className)
        assertEquals(2, row.counts?.needsReview)
        assertEquals(1, row.counts?.rejected)
    }

    @Test
    fun `job with stages parses and knows when it is finished`() {
        val json = """{"id": 9, "assessment_id": 3, "status": "running", "stage_index": 5,
            "stage_name": "Bubble recognition",
            "stages": [{"index": 1, "name": "Upload & scan", "status": "done", "ms": 12.5, "detail": "5 sheets"},
                       {"index": 5, "name": "Bubble recognition", "status": "running", "ms": null, "detail": ""}],
            "sheets_total": 5, "sheets_done": 2, "error": "", "summary": {}, "created_at": "x"}"""
        val job = gson.fromJson(json, OmrJob::class.java)
        assertEquals(2, job.stages?.size)
        assertEquals(2, job.sheetsDone)
        assertFalse(job.finished)
        assertTrue(job.copy(status = "done").finished)
        assertTrue(job.copy(status = "error").finished)
    }

    @Test
    fun `assessment detail with sheets and null result parses`() {
        val json = """{"id": 3, "title": "Mid", "status": "processing", "question_count": 2,
            "answer_key": {"1": "A", "2": "C"}, "correct_marks": 1, "wrong_marks": 0, "blank_marks": 0,
            "counts": {"sheets": 2, "processed": 1, "rejected": 0, "pending": 1, "needs_review": 1},
            "latest_job": null,
            "sheets": [
              {"id": 1, "file_id": 10, "file_name": "a.jpg", "roll_no": "123", "roll_confidence": "high",
               "status": "processed", "reject_reason": "",
               "result": {"total": 1.5, "correct": 1, "wrong": 1, "blank": 0, "scored_questions": 2,
                          "percentage": 50.0, "grade": "D", "needs_review_count": 1, "verified": false}},
              {"id": 2, "file_id": 11, "file_name": "b.jpg", "roll_no": "", "roll_confidence": "none",
               "status": "pending", "reject_reason": "", "result": null}]}"""
        val d = gson.fromJson(json, OmrAssessmentDetail::class.java)
        assertEquals(2, d.sheets.size)
        assertTrue(d.sheets[0].needsReview)
        assertEquals(1.5, d.sheets[0].result!!.total, 0.0)
        assertNull(d.sheets[1].result)
        assertFalse(d.sheets[1].needsReview)
    }

    @Test
    fun `sheet detail per-question verification picks the teacher's answer`() {
        val json = """{"id": 1, "status": "processed", "result": {"percentage": 50.0,
            "per_question": [
              {"q": 1, "box": [0,0,1,1], "options": [{"letter": "A", "ratio": 0.8, "state": "filled", "box": [0,0,1,1]}],
               "selected": "A", "multi": false, "confidence": 0.9, "flags": [], "raw_flags": [], "flagged": false,
               "crop": null, "expected": "A", "outcome": "correct", "marks": 1, "verified": false, "verified_selected": null},
              {"q": 2, "selected": "B", "multi": true, "flags": ["multi_mark"], "flagged": true, "crop": "data:image/png;base64,AAA",
               "expected": "C", "outcome": "correct", "marks": 1, "verified": true, "verified_selected": "C"}]}}"""
        val sheet = gson.fromJson(json, OmrSheet::class.java)
        val qs = sheet.result!!.perQuestion!!
        assertEquals("A", qs[0].effective)
        assertEquals("C", qs[1].effective)
        assertEquals(listOf("multi_mark"), qs[1].flags)
    }

    @Test
    fun `analytics parses grade distribution and histogram`() {
        val json = """{"sheets": 4, "graded": 3, "average": 71.7, "highest": 90.0, "lowest": 50.0,
            "pass_rate": 100.0, "topper": {"sheet_id": 1, "roll_no": "7", "percentage": 90.0, "grade": "A+"},
            "question_difficulty": [{"q": 1, "expected": "A", "correct": 2, "wrong": 1, "blank": 0,
                                     "options": {"A": 2, "B": 1}, "difficulty": 33.3}],
            "grade_distribution": {"A+": 1, "B": 1, "D": 1},
            "score_histogram": [{"bucket": "0-40", "count": 0}, {"bucket": "90-100", "count": 1}]}"""
        val a = gson.fromJson(json, OmrAnalytics::class.java)
        assertEquals(3, a.graded)
        assertEquals("7", a.topper?.rollNo)
        assertEquals(1, a.gradeDistribution["A+"])
        assertEquals(33.3, a.questionDifficulty.single().difficulty, 0.0)
        assertEquals(2, a.scoreHistogram.size)
    }

    @Test
    fun `create response parses`() {
        val json = """{"assessment_id": 3, "job_id": 9, "sheets_queued": 4, "duplicates": 1, "missing_file_ids": [12]}"""
        val r = gson.fromJson(json, OmrCreateResponse::class.java)
        assertEquals(9, r.jobId)
        assertEquals(1, r.duplicates)
        assertEquals(listOf(12), r.missingFileIds)
    }

    @Test
    fun `create request serializes snake_case keys`() {
        val body = gson.toJson(
            OmrCreateRequest(
                title = "T", subject = "S", className = "C", examDate = "D", assessmentType = "OMR",
                answerKey = mapOf("1" to "A"), fileIds = listOf(4, 5),
            ),
        )
        for (key in listOf("class_name", "exam_date", "assessment_type", "answer_key", "file_ids", "correct_marks")) {
            assertTrue("missing $key in $body", body.contains("\"$key\""))
        }
    }

    // --- repository error mapping ---

    private open class FakeOmrApi : OmrApi {
        override suspend fun assessments(): Response<List<OmrAssessment>> = error("unused")
        override suspend fun createAssessment(body: OmrCreateRequest): Response<OmrCreateResponse> = error("unused")
        override suspend fun assessment(id: Int): Response<OmrAssessmentDetail> = error("unused")
        override suspend fun deleteAssessment(id: Int): Response<Unit> = error("unused")
        override suspend fun reprocess(id: Int, body: OmrReprocessRequest): Response<OmrReprocessResponse> = error("unused")
        override suspend fun analytics(id: Int): Response<OmrAnalytics> = error("unused")
        override suspend fun export(id: Int): Response<ResponseBody> = error("unused")
        override suspend fun job(id: Int): Response<OmrJob> = error("unused")
        override suspend fun sheet(id: Int): Response<OmrSheet> = error("unused")
        override suspend fun verify(id: Int, body: OmrVerifyRequest): Response<OmrSheet> = error("unused")
    }

    @Test
    fun `backend error message is surfaced`() = runBlocking {
        val api = object : FakeOmrApi() {
            override suspend fun createAssessment(body: OmrCreateRequest): Response<OmrCreateResponse> =
                Response.error(400, """{"error": "No usable sheets."}""".toResponseBody())
        }
        val r = OmrRepository(api).create(
            OmrCreateRequest("t", "", "", "", "OMR", mapOf("1" to "A"), fileIds = listOf(1)),
        )
        assertEquals(ApiResult.Err("No usable sheets.", 400), r)
    }

    @Test
    fun `network failure becomes an error, not a crash`() = runBlocking {
        val api = object : FakeOmrApi() {
            override suspend fun job(id: Int): Response<OmrJob> = throw IOException("timeout")
        }
        assertEquals(ApiResult.Err("timeout"), OmrRepository(api).job(1))
    }

    @Test
    fun `verify sends question number and letter`() = runBlocking {
        var sent: OmrVerifyRequest? = null
        val api = object : FakeOmrApi() {
            override suspend fun verify(id: Int, body: OmrVerifyRequest): Response<OmrSheet> {
                sent = body
                return Response.success(OmrSheet(id = id))
            }
        }
        val r = OmrRepository(api).verify(5, 3, null)
        assertTrue(r is ApiResult.Ok)
        assertEquals(OmrVerifyRequest(3, null), sent)
        // Gson drops nulls by default; the backend treats a missing "selected" as blank.
        assertEquals("""{"question_no":3}""", gson.toJson(sent))
    }
}
