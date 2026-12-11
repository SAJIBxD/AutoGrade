package com.autograde.ui.assessment

import com.autograde.data.model.*

/**
 * Flag name for a per-question "the OMR mark was unclear/faint" review. The
 * backend stores this as a sheet-level `review_reasons` object with field
 * `answer` (one per unclear question_number, see backend/app/services/grading.py
 * line 174) and also as a bare `StudentAnswer.needs_review` boolean. We label the
 * per-question chip with the same `"answer"` token the banner renders, so a sheet's
 * banner and its flagged questions read the same wording ("Faint or partial mark
 * on an answer").
 */
const val AMBIGUOUS_FLAG = "answer"

/**
 * A per-question review flag that also carries the selected-option context the
 * UI needs to render a precise chip ("Multiple options selected: C, D" vs
 * "Faint or partial mark"). When [selectedOptions] is non-empty and >1, the chip
 * names them; when empty/1, it falls back to the generic unclear-mark wording.
 */
data class FlaggedAnswer(
    val questionNumber: Int,
    /** True when the OMR reader kept multiple bubbles for this question. */
    val multi: Boolean,
    /** The option letters the reader kept (may be empty for a fully-blank read). */
    val selectedOptions: List<String>,
)

/**
 * Mapping layer from DRF backend DTOs (DrfModels) to UI state models (OmrModels).
 * The UI screens (DashboardScreen, ExamsScreen, ReportsScreen, SubmissionsListScreen,
 * SheetReviewScreen, ResultScreen) expect OmrModels. ViewModels now use DrfModels.
 * This file bridges the gap with extension functions.
 */

// ============================================================================
// ExamDto → OmrAssessment / OmrAssessmentDetail
// ============================================================================

fun ExamDto.toOmrAssessment(batch: ScanBatchDto? = null, batchCount: Int = 0): OmrAssessment {
    // With a batch, mirror toOmrAssessmentDetail so the card's status/counts
    // come from the real scan batch instead of being hard-coded to
    // "processing"/zero — which is what made every card read "Processing"
    // and "No sheets" even when sheets had been graded.
    val status = when {
        batch == null -> if (questionCount > 0) "processing" else "completed"
        else -> when (batch.status) {
            "done", "done_with_errors" -> "completed"
            "failed" -> "failed"
            else -> "processing" // "pending" / "processing"
        }
    }
    val counts = batch?.let { b ->
        OmrCounts(
            sheets = b.totalSheets,
            processed = b.processedCount,
            rejected = b.failedCount,
            pending = b.totalSheets - b.processedCount - b.failedCount,
            needsReview = b.flaggedCount,
        )
    } ?: OmrCounts()
    return OmrAssessment(
        id = id,
        title = displayTitle,
        subject = subject,
        className = displayClass,
        examDate = examDate,
        assessmentType = examType,
        status = status,
        questionCount = questionCount,
        createdAt = createdAt,
        counts = counts,
        totalMarks = marks,
        templateConfigured = questionCount > 0,
        batchCount = batchCount,
    )
}

fun ExamDto.toOmrAssessmentDetail(batches: List<ScanBatchDto>? = null): OmrAssessmentDetail {
    // Aggregate counts across all batches so the "X of Y sheets graded" header
    // reflects the total, not just the first batch.
    val totalSheets = batches?.sumOf { it.totalSheets } ?: 0
    val processedCount = batches?.sumOf { it.processedCount } ?: 0
    val flaggedCount = batches?.sumOf { it.flaggedCount } ?: 0
    val failedCount = batches?.sumOf { it.failedCount } ?: 0
    val activeBatch = batches?.find { it.status == "processing" || it.status == "pending" }
        ?: batches?.firstOrNull()

    return OmrAssessmentDetail(
        id = id,
        title = displayTitle,
        subject = subject,
        className = displayClass,
        examDate = examDate,
        status = activeBatch?.status?.let { if (it == "done") "completed" else if (it == "failed") "failed" else "processing" } ?: "completed",
        questionCount = questionCount,
        counts = OmrCounts(
            sheets = totalSheets,
            processed = processedCount,
            rejected = failedCount,
            pending = totalSheets - processedCount - failedCount,
            needsReview = flaggedCount,
        ),
        correctMarks = mcqMark.toInt(),
        latestJob = activeBatch?.let { b ->
            OmrJob(
                id = b.id,
                assessmentId = id,
                status = when (b.status) {
                    "done" -> "done"
                    "failed" -> "error"
                    else -> "running"
                },
                stageIndex = 0,
                stageName = b.status,
                sheetsTotal = b.totalSheets,
                sheetsDone = b.processedCount,
                error = if (b.failedCount > 0) "Some sheets failed" else null,
                summary = OmrJobSummary(
                    processed = b.processedCount,
                    rejected = b.failedCount,
                    needsReview = b.flaggedCount,
                    average = null,
                ),
            )
        } ?: OmrJob(id = 0, assessmentId = id, status = "done", sheetsTotal = 0, sheetsDone = 0),
        sheets = emptyList(),
    )
}

// ============================================================================
// ScanBatchDto → OmrJob / counts
// ============================================================================

fun ScanBatchDto.toOmrCounts(): OmrCounts = OmrCounts(
    sheets = totalSheets,
    processed = processedCount,
    rejected = failedCount,
    pending = totalSheets - processedCount - failedCount,
    needsReview = flaggedCount,
)

// ============================================================================
// AnswerSheetDto → OmrSheet
// ============================================================================

/**
 * Maps a single [AnswerSheetDto] row to the Omr-model UI shape. The DRF list
 * endpoint only returns the `student` FK id (never the name/roll) — so the
 * resolved [student] record and the exam's total [totalMarks] are supplied by
 * the caller.
 *
 * The "total" shown is the marks the student earned, not the exam's max:
 * - with an answer [key] (review path): correct_count × (totalMarks / question_count)
 * - without (list path): the backend-computed `scanned_mcq_marks`
 * The percentage is that earned total against [totalMarks].
 */
fun AnswerSheetDto.toOmrSheet(
    student: StudentDto? = null,
    totalMarks: Double? = null,
    fileName: String? = null,
    /** Exam answer key: correct option(s) per question number. When present the
     *  per-question outcome (correct/wrong/blank) and marks are computed below;
     *  when absent they stay null, matching the DRF list payload which has no
     *  per-question data. */
    key: Map<Int, List<String>>? = null,
    /** Marks per correct answer (Exam.mcq_mark), matching the backend's per-question
     *  correct-answer value. */
    mcqMark: Double = 0.0,
    /** Negative-marks penalty for a wrong answer (Exam.negative_marks), matching
     *  the backend's `calculate_mcq_marks` penalty term. Default 0 disables it. */
    negativeMarks: Double = 0.0,
    /** The [flagLabels] names SheetReviewScreen renders. A per-question `needs_review`
     *  (an unclear/faint mark read) carries no sheet-level field name, so its true
     *  reason is this "unclear" flag, not the student-matching sheet-level reasons.
     *  Defaults to [AMBIGUOUS_FLAG] — "Faint or partial mark". */
    unclearFlag: String = AMBIGUOUS_FLAG,
    /** When true, the per-question `OmrQuestion` carries the reader's kept
     *  option letters in [OmrQuestion.options] as single-letter [OmrOption] rows,
     *  so the review screen can render a precise chip ("Multiple options selected: C, D").
     *  Off by default to keep the list-path payload lightweight. */
    withSelectedContext: Boolean = false,
): OmrSheet {
    // The score shown is what a paper earns from its correct answers: each
    // correct answer is worth (exam.marks / question_count) marks, so the
    // total is correct_count × (exam.marks / question_count). The per-question
    // value below mirrors the backend's `calculate_mcq_marks`:
    //   +mcqMark for a correct answer, −negativeMarks for a wrong one, blank → 0,
    // clamped to [0, mcqMark × question_count].
    val questionCount = key?.size ?: answers.size
    val perQuestion = if (questionCount > 0) (totalMarks ?: 0.0) / questionCount else 0.0
    var correctCount = 0
    var wrongCount = 0
    var blankCount = 0
    val questions: List<OmrQuestion>? = key?.let { keyMap ->
        val marks = mcqMark
        val penalty = negativeMarks
        answers.map { ans ->
            val expected = keyMap[ans.questionNumber] ?: emptyList()
            val selectedSet = ans.selectedOptions.toSet()
            val expectedSet = expected.toSet()
            val outcome: String? = if (selectedSet.isEmpty()) "blank"
                else if (selectedSet == expectedSet) "correct"
                else "wrong"
            when (outcome) {
                "correct" -> correctCount++
                "wrong" -> wrongCount++
                "blank" -> blankCount++
                else -> Unit
            }
            // Mirror the backend exactly: correct adds mcqMark, wrong subtracts
            // negativeMarks, blank adds 0.
            val qMarks = when (outcome) {
                "correct" -> marks
                "wrong" -> -penalty
                else -> 0.0
            }
            // A per-question needs_review means the OMR mark was unclear/faint —
            // a different, per-question reason. It is NOT one of the sheet-level
            // student-matching flags, so label it with its own "unclear" flag.
            OmrQuestion(
                q = ans.questionNumber,
                options = if (withSelectedContext && ans.needsReview)
                    ans.selectedOptions.map { letter -> OmrOption(letter = letter) }
                else null,
                selected = ans.selectedOptions.firstOrNull(),
                multi = ans.selectedOptions.size > 1,
                confidence = null,
                flags = if (ans.needsReview) listOf(unclearFlag) else null,
                flagged = ans.needsReview,
                crop = null,
                expected = expected.firstOrNull(),
                outcome = outcome,
                marks = qMarks,
                verified = false,
                verifiedSelected = ans.selectedOptions.firstOrNull(),
            )
        }
    }
    // Total earned. When the answer key is present (review path) it's
    // correct_count × (totalMarks / question_count). When it is absent (list
    // path) the backend already computed the scanned score, so use
    // scanned_mcq_marks as the student's earned marks.
    val totalEarned = if (key != null) correctCount * perQuestion else (scannedMcqMarks ?: 0.0)
    // The displayed total is what the student earned; totalMarks (the exam's
    // full mark total) is only the denominator for the percentage.
    val total = totalEarned
    // Percentage against the exam's total marks when known, else against the
    // achieved total so the ratio still makes sense.
    val percentage = if ((totalMarks ?: total) > 0)
        (totalEarned / (totalMarks ?: total) * 100).coerceIn(0.0, 100.0) else 0.0

    val grade = when {
        percentage >= 90 -> "A+"
        percentage >= 80 -> "A"
        percentage >= 70 -> "B"
        percentage >= 60 -> "C"
        percentage >= 50 -> "D"
        else -> "F"
    }
    // A flagged answer (needs_review on any extracted answer) means this sheet
    // still needs a teacher's eyes, even though it finished grading.
    val flagged = answers.any { it.needsReview } || status == "needs_review"
    val needsReviewCount = if (flagged) 1 else 0

    return OmrSheet(
        id = id,
        fileId = image,
        fileName = fileName,
        rollNo = student?.rollNo,
        rollConfidence = if (student != null) "high" else "none",
        status = when {
            discard -> "rejected"
            else -> status // "processed" / "needs_review" / "pending" / "failed" / "discarded"
        },
        rejectReason = errorMessage,
        result = OmrResultSummary(
            total = total,
            correct = correctCount,
            wrong = wrongCount,
            blank = blankCount,
            scoredQuestions = answers.size,
            percentage = percentage,
            grade = grade,
            needsReviewCount = needsReviewCount,
            verified = answers.any { it.selectedOptions.isNotEmpty() },
            perQuestion = questions ?: answers.map { ans ->
                OmrQuestion(
                    q = ans.questionNumber,
                    options = null,
                    selected = ans.selectedOptions.firstOrNull(),
                    multi = false,
                    confidence = null,
                    flags = if (needsReviewCount > 0) listOf(unclearFlag) else null,
                    flagged = needsReviewCount > 0,
                    crop = null,
                    expected = null,
                    outcome = null,
                    marks = null,
                    verified = ans.selectedOptions.isNotEmpty(),
                    verifiedSelected = ans.selectedOptions.firstOrNull(),
                )
            },
        ),
        imageUrl = imageUrl,
    )
}

// ============================================================================
// ResultDto → OmrResultSummary (for student-level results)
// ============================================================================

fun ResultDto.toOmrResultSummary(studentName: String = "", studentRollNo: String = ""): OmrResultSummary {
    val percentage = if (totalMarks > 0) (mcqMarks / totalMarks * 100).coerceIn(0.0, 100.0) else 0.0

    val grade = when {
        percentage >= 90 -> "A+"
        percentage >= 80 -> "A"
        percentage >= 70 -> "B"
        percentage >= 60 -> "C"
        percentage >= 50 -> "D"
        else -> "F"
    }

    return OmrResultSummary(
        total = totalMarks,
        correct = mcqMarks.toInt(),
        wrong = 0,
        blank = 0,
        scoredQuestions = 0,
        percentage = percentage,
        grade = grade,
        needsReviewCount = 0,
        verified = finalized,
        perQuestion = null,
    )
}

// ============================================================================
// List<ResultDto> + List<StudentDto> → OmrAnalytics
// ============================================================================

/**
 * Build aggregate class analytics from the per-student [results] (marks,
 * pass rate, topper, histogram) and, when [sheets] and [key] are supplied,
 * per-question difficulty (how many students picked the right option on each
 * question) that the ResultScreen's "Question-wise performance" card renders.
 *
 * [key] is a `questionNumber -> correct option(s)` map, sourced from the
 * exam's [SavedAnswer] list. Without it, [questionDifficulty] is empty.
 */
fun buildOmrAnalytics(
    results: List<ResultDto>,
    students: List<StudentDto> = emptyList(),
    sheets: List<AnswerSheetDto> = emptyList(),
    key: Map<Int, List<String>>? = null,
    /**
     * The exam's maximum possible marks. When null, percentages fall back to
     * each result's own `totalMarks` (= earned marks), which is wrong for
     * pass-rate / grade / histogram: it makes every graded sheet read 100%.
     */
    maxMarks: Double? = null,
): OmrAnalytics {
    val studentMap = students.associateBy { it.id }
    // A result counts as "graded" once it has a linked sheet (i.e. an OMR scan
    // produced a score) OR a teacher has finalized/overridden it. The backend's
    // `Result.finalized` flag only flips on a teacher's PATCH, so auto-graded
    // results default to false — filtering on it alone hides every auto-grade.
    val gradedResults = results.filter { it.sheet != null || it.finalized || it.isOverridden }

    val sheetCount = results.size
    val graded = gradedResults.size
    val average = if (graded > 0) gradedResults.map { it.mcqMarks }.average() else 0.0
    val highest = gradedResults.maxByOrNull { it.mcqMarks }?.mcqMarks ?: 0.0
    val lowest = gradedResults.minByOrNull { it.mcqMarks }?.mcqMarks ?: 0.0

    /** Percentage of earned marks relative to the exam's maximum (or the result's own total when maxMarks is unknown). */
    fun pctOf(r: ResultDto): Double = when {
        maxMarks != null && maxMarks > 0 -> (r.mcqMarks / maxMarks * 100).coerceIn(0.0, 100.0)
        r.totalMarks > 0 -> (r.mcqMarks / r.totalMarks * 100).coerceIn(0.0, 100.0)
        else -> 0.0
    }

    val passRate = if (graded > 0) {
        // Pass = ≥50% of the exam's maximum marks.
        gradedResults.count { r -> pctOf(r) >= 50.0 }.toDouble() / graded * 100
    } else 0.0

    val topper = gradedResults.maxByOrNull { it.mcqMarks }?.let { r ->
        val student = studentMap[r.student]
        val pct = pctOf(r)
        OmrTopper(
            sheetId = r.sheet ?: 0,
            rollNo = student?.rollNo,
            percentage = pct,
            grade = when {
                pct >= 90 -> "A+"
                pct >= 80 -> "A"
                pct >= 70 -> "B"
                pct >= 60 -> "C"
                pct >= 50 -> "D"
                else -> "F"
            },
        )
    }

    // Per-question difficulty: across the graded sheets, count how many
    // students picked the correct option on each question vs wrong vs blank.
    // A question is "hard" when a large share of the class missed it.
    val questionDifficulty = if (key.isNullOrEmpty() || sheets.isEmpty()) {
        emptyList<OmrQuestionStat>()
    } else {
        val gradedSheets = sheets.filter { it.status == "processed" }
        key.map { (qNum, correctOpts) ->
            var correct = 0
            var wrong = 0
            var blank = 0
            gradedSheets.forEach { sheet ->
                sheet.answers.firstOrNull { it.questionNumber == qNum }?.let { ans ->
                    when {
                        ans.selectedOptions.isEmpty() -> blank++
                        ans.selectedOptions.toSet() == correctOpts.toSet() -> correct++
                        else -> wrong++
                    }
                }
            }
            val attempted = correct + wrong + blank
            val difficulty =
                if (attempted > 0) (wrong + blank).toDouble() / attempted * 100 else 0.0
            OmrQuestionStat(
                q = qNum,
                expected = correctOpts.joinToString(", "),
                correct = correct,
                wrong = wrong,
                blank = blank,
                difficulty = difficulty,
            )
        }
    }

    // Grade distribution
    val gradeDist = mutableMapOf<String, Int>()
    gradedResults.forEach { r ->
        val pct = pctOf(r)
        val g = when {
            pct >= 90 -> "A+"
            pct >= 80 -> "A"
            pct >= 70 -> "B"
            pct >= 60 -> "C"
            pct >= 50 -> "D"
            else -> "F"
        }
        gradeDist[g] = gradeDist.getOrDefault(g, 0) + 1
    }

    // Score histogram (11 buckets: 0-9, 10-19, ..., 90-99, 100)
    // The last bucket catches any result that scored 100% (a perfect paper).
    val scoreHistogram = mutableListOf<OmrHistogramBucket>()
    for (i in 0..9) {
        val bucket = "${i * 10}-${i * 10 + 9}"
        val count = gradedResults.count { r ->
            val pct = pctOf(r)
            pct >= i * 10 && pct < i * 10 + 10
        }
        scoreHistogram.add(OmrHistogramBucket(bucket, count))
    }
    // Perfect-score bucket: 100% (or anything ≥ 99.5 that rounds up).
    val topCount = gradedResults.count { r ->
        val pct = pctOf(r)
        pct >= 99.5
    }
    scoreHistogram.add(OmrHistogramBucket("100", topCount))

    return OmrAnalytics(
        sheets = sheetCount,
        graded = graded,
        average = average,
        highest = highest,
        lowest = lowest,
        passRate = passRate,
        topper = topper,
        questionDifficulty = questionDifficulty,
        gradeDistribution = gradeDist,
        scoreHistogram = scoreHistogram,
    )
}

// ============================================================================
// AssessmentDetailState → OmrAssessmentDetail + analytics for screens
// ============================================================================

/**
 * Extension to provide the UI state shape that SubmissionsListScreen and ResultScreen expect.
 * The screens access `state.detail`, `state.analytics`, `state.processing`, `state.counts`, etc.
 */
val AssessmentDetailState.detail: OmrAssessmentDetail?
    get() = exam?.toOmrAssessmentDetail(batches)

val AssessmentDetailState.analytics: OmrAnalytics?
    get() = if (results != null && students != null) {
        buildOmrAnalytics(
            results = results!!,
            students = students!!,
            sheets = answerSheets.orEmpty(),
            key = key,
            maxMarks = exam?.marks?.toDouble(),
        )
    } else null

val AssessmentDetailState.processing: Boolean
    get() = batches?.any { it.status == "processing" || it.status == "pending" } ?: false

val AssessmentDetailState.counts: OmrCounts?
    get() = batches?.takeIf { it.isNotEmpty() }?.let { batches ->
        OmrCounts(
            sheets = batches.sumOf { it.totalSheets },
            processed = batches.sumOf { it.processedCount },
            rejected = batches.sumOf { it.failedCount },
            pending = batches.sumOf { it.totalSheets - it.processedCount - it.failedCount },
            needsReview = batches.sumOf { it.flaggedCount },
        )
    }

val AssessmentDetailState.sheets: List<OmrSheet>
    get() = answerSheets?.let { sheets ->
        val byId = students?.associateBy { it.id }
        val examMarks = exam?.marks?.toDouble()
        sheets.map { sheet ->
            val student = sheet.student?.let { byId?.get(it) }
            // Label the sheet with the resolved student's roll (or name) so the
            // list reads "Roll 12" / "Asha" instead of "Sheet 48".
            val name = student?.let {
                it.rollNo?.takeIf { r -> r.isNotBlank() }?.let { r -> "Roll $r" }
                    ?: it.name.takeIf { n -> n.isNotBlank() }
            }
            sheet.toOmrSheet(student = student, totalMarks = examMarks, fileName = name)
        }
    } ?: emptyList()
    /** True while any listed sheet hasn't finished grading; the list refreshes then. */
val AssessmentDetailState.sheetsLoading: Boolean
    get() = sheets.any { it.status == "pending" }

// ============================================================================
// SheetReviewState → OmrSheet for SheetReviewScreen
// ============================================================================

/**
 * Bridges the DRF [SheetReviewState.sheet] (an [AnswerSheetDto]) to the Omr-model
 * UI shape SheetReviewScreen expects. Named `omrSheet` because a member property
 * of the same name `sheet` would shadow any same-name extension and make it
 * unreachable.
 *
 * Also threads through the exam's [SheetReviewState.key] (correct options per
 * question) and [SheetReviewState.mcqMark] / [SheetReviewState.negativeMarks]
 * so the review screen can show each answer's outcome (correct / wrong / blank)
 * and per-question marks — the DRF sheet payload on its own does not include
 * these.
 */
val SheetReviewState.omrSheet: OmrSheet?
    get() = this.sheet?.toOmrSheet(
        student = student,
        totalMarks = examMarks ?: 0.0,
        fileName = null,
        key = key,
        mcqMark = mcqMark ?: 0.0,
        negativeMarks = negativeMarks ?: 0.0,
        withSelectedContext = true,
    )

// ============================================================================
// ResultsState → analytics for ResultScreen
// ============================================================================

val ResultsState.analytics: OmrAnalytics?
    get() = if (results != null && students != null) {
        buildOmrAnalytics(
            results = results!!,
            students = students!!,
            sheets = answerSheets.orEmpty(),
            key = key,
            maxMarks = examMarks,
        )
    } else null

// ============================================================================
// AssessmentListState → OmrAssessment list for Dashboard/Exams screens
// ============================================================================

val AssessmentListState.omrItems: List<OmrAssessment>?
    get() = items?.sortedByDescending { it.updatedAt ?: "" }?.map {
        it.toOmrAssessment(batch = latestBatchByExam?.get(it.id))
    }
