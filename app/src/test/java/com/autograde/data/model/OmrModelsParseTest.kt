package com.autograde.data.model

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These models are built by [com.autograde.ui.assessment.DrfToUiMappers] from the
 * /api/app/ DTOs, never parsed off a response body — so every field has to carry a
 * default: a mapper that has nothing for a field simply leaves it out. Parsing a
 * partial JSON here is the cheap way to prove that.
 *
 * The keys below are therefore the Kotlin property names, not server field names —
 * the two are only the same where [SerializedName] is present, and that is deliberate:
 * a snake_case key here would look like something the wire sends while nothing on the
 * wire ever reads these classes.
 */
class OmrModelsParseTest {
    private val gson = Gson()

    @Test
    fun `assessment list row parses`() {
        val json = """[{"id": 3, "title": "Mid", "class_name": "9-B",
            "exam_date": "Nov 6, 2026", "status": "completed", "batch_count": 2,
            "counts": {"sheets": 5, "processed": 4, "rejected": 1, "needs_review": 2}}]"""
        val list: List<OmrAssessment> = gson.fromJson(json, object : TypeToken<List<OmrAssessment>>() {}.type)
        val row = list.single()
        assertEquals(3, row.id)
        assertEquals("9-B", row.className)
        assertEquals(2, row.batchCount)
        assertEquals(2, row.counts?.needsReview)
        assertEquals(1, row.counts?.rejected)
    }

    @Test
    fun `assessment header and empty optionals default`() {
        val d = gson.fromJson("""{"id": 3}""", OmrAssessmentDetail::class.java)
        assertEquals(3, d.id)
        assertNull(d.title)
        assertNull(d.className)
        assertNull(d.examDate)

        val counts = gson.fromJson("""{}""", OmrCounts::class.java)
        assertEquals(0, counts.sheets)
        assertEquals(0, counts.needsReview)
    }

    @Test
    fun `sheet row parses, pending sheet has no result`() {
        val json = """[
            {"id": 1, "file_name": "a.jpg", "roll_no": "123", "status": "processed", "rejectReason": "",
             "result": {"total": 1.5, "correct": 1, "wrong": 1, "blank": 0,
                        "percentage": 50.0, "grade": "D", "needs_review_count": 1}},
            {"id": 2, "file_name": "b.jpg", "roll_no": "", "status": "pending", "result": null},
            {"id": 3, "status": "rejected", "rejectReason": "No answer bubbles found"}]"""
        val sheets: List<OmrSheet> = gson.fromJson(json, object : TypeToken<List<OmrSheet>>() {}.type)
        assertEquals(3, sheets.size)
        assertTrue(sheets[0].needsReview)
        assertEquals(1.5, sheets[0].result!!.total, 0.0)
        assertNull(sheets[1].result)
        assertFalse(sheets[1].needsReview)
        assertEquals("No answer bubbles found", sheets[2].rejectReason)
    }

    @Test
    fun `sheet detail per-question verification picks the teacher's answer`() {
        val json = """{"id": 1, "status": "processed", "result": {"percentage": 50.0,
            "perQuestion": [
              {"q": 1, "options": [{"letter": "A"}], "selected": "A", "multi": false, "flags": [],
               "flagged": false, "expected": "A", "outcome": "correct", "verified": false},
              {"q": 2, "selected": "B", "multi": true, "flags": ["multi_mark"], "flagged": true,
               "expected": "C", "outcome": "wrong", "verified": true, "verified_selected": "C"}]}}"""
        val sheet = gson.fromJson(json, OmrSheet::class.java)
        val qs = sheet.result!!.perQuestion!!
        assertEquals("A", qs[0].effective)
        assertEquals("C", qs[1].effective)
        assertEquals(listOf("multi_mark"), qs[1].flags)
    }

    @Test
    fun `analytics parses grade distribution and histogram`() {
        val json = """{"graded": 3, "average": 71.7, "highest": 90.0, "lowest": 50.0,
            "pass_rate": 100.0, "topper": {"roll_no": "7", "percentage": 90.0, "grade": "A+"},
            "question_difficulty": [{"q": 1, "correct": 2, "wrong": 1, "blank": 0}],
            "grade_distribution": {"A+": 1, "B": 1, "D": 1},
            "score_histogram": [{"bucket": "0-40", "count": 0}, {"bucket": "90-100", "count": 1}]}"""
        val a = gson.fromJson(json, OmrAnalytics::class.java)
        assertEquals(3, a.graded)
        assertEquals("7", a.topper?.rollNo)
        assertEquals(1, a.gradeDistribution["A+"])
        assertEquals(1, a.questionDifficulty.single().wrong)
        assertEquals(2, a.scoreHistogram.size)
    }
}
