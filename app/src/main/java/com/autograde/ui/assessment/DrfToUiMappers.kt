package com.autograde.ui.assessment

import com.autograde.data.model.*

/**
 * Mapping layer from DRF backend DTOs (DrfModels) to UI state models (OmrModels).
 * The UI screens (DashboardScreen, ExamsScreen, ReportsScreen, SubmissionsListScreen,
 * SheetReviewScreen, ResultScreen) expect OmrModels. ViewModels now use DrfModels.
 * This file bridges the gap with extension functions.
 */

// ============================================================================
// ExamDto → OmrAssessment / OmrAssessmentDetail
// ============================================================================

fun ExamDto.toOmrAssessment(): OmrAssessment = OmrAssessment(
    id = id,
    title = title,
    subject = subject,
    className = displayClass,
    examDate = examDate,
    assessmentType = examType,
    status = if (questionCount > 0) "processing" else "completed",
    questionCount = questionCount,
    createdAt = createdAt,
    counts = OmrCounts(
        sheets = 0,
        processed = 0,
        rejected = 0,
        pending = 0,
        needsReview = 0,
    ),
)

fun ExamDto.toOmrAssessmentDetail(batches: List<ScanBatchDto>? = null): OmrAssessmentDetail {
    val batch = batches?.firstOrNull()
    val totalSheets = batch?.totalSheets ?: 0
    val processedCount = batch?.processedCount ?: 0
    val flaggedCount = batch?.flaggedCount ?: 0
    val failedCount = batch?.failedCount ?: 0

    return OmrAssessmentDetail(
        id = id,
        title = title,
        subject = subject,
        className = displayClass,
        examDate = examDate,
        status = batch?.status?.let { if (it == "done") "completed" else if (it == "failed") "failed" else "processing" } ?: "completed",
        questionCount = questionCount,
        counts = OmrCounts(
            sheets = totalSheets,
            processed = processedCount,
            rejected = failedCount,
            pending = totalSheets - processedCount - failedCount,
            needsReview = flaggedCount,
        ),
        correctMarks = mcqMark.toInt(),
        latestJob = batch?.let { b ->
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

fun AnswerSheetDto.toOmrSheet(): OmrSheet {
    // Calculate result from scanned marks
    val mcqMarks = scannedMcqMarks ?: 0.0
    val cqMarks = 0.0 // Not available in DRF model
    val total = mcqMarks + cqMarks
    val percentage = if (mcqMarks > 0) (mcqMarks / 100.0 * 100).coerceIn(0.0, 100.0) else 0.0

    val grade = when {
        percentage >= 90 -> "A+"
        percentage >= 80 -> "A"
        percentage >= 70 -> "B"
        percentage >= 60 -> "C"
        percentage >= 50 -> "D"
        else -> "F"
    }

    val correct = 0 // Not directly available
    val wrong = 0
    val blank = 0
    // A flagged answer (needs_review on any extracted answer) means this sheet
    // still needs a teacher's eyes, even though it finished grading.
    val flagged = answers.any { it.needsReview } || status == "needs_review"
    val needsReviewCount = if (flagged) 1 else 0

    return OmrSheet(
        id = id,
        fileId = image,
        fileName = "Sheet $id",
        rollNo = null, // Will be populated from student if needed
        rollConfidence = "none",
        status = when {
            discard -> "rejected"
            else -> status // "processed" / "needs_review" / "pending" / "failed" / "discarded"
        },
        rejectReason = errorMessage,
        result = OmrResultSummary(
            total = total,
            correct = correct,
            wrong = wrong,
            blank = blank,
            scoredQuestions = answers.size,
            percentage = percentage,
            grade = grade,
            needsReviewCount = needsReviewCount,
            verified = answers.any { it.selectedOptions.isNotEmpty() },
            perQuestion = answers.map { ans ->
                OmrQuestion(
                    q = ans.questionNumber,
                    options = null,
                    selected = ans.selectedOptions.firstOrNull(),
                    multi = false,
                    confidence = null,
                    flags = if (needsReviewCount > 0) reviewFieldNames else null,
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

fun buildOmrAnalytics(
    results: List<ResultDto>,
    students: List<StudentDto> = emptyList(),
): OmrAnalytics {
    val studentMap = students.associateBy { it.id }
    val gradedResults = results.filter { it.finalized }

    val sheets = results.size
    val graded = gradedResults.size
    val average = if (graded > 0) gradedResults.map { it.mcqMarks }.average() else 0.0
    val highest = gradedResults.maxByOrNull { it.mcqMarks }?.mcqMarks ?: 0.0
    val lowest = gradedResults.minByOrNull { it.mcqMarks }?.mcqMarks ?: 0.0

    val passRate = if (graded > 0) {
        gradedResults.count { it.mcqMarks >= 50.0 }.toDouble() / graded * 100
    } else 0.0

    val topper = gradedResults.maxByOrNull { it.mcqMarks }?.let { r ->
        val student = studentMap[r.student]
        OmrTopper(
            sheetId = r.sheet ?: 0,
            rollNo = student?.rollNo,
            percentage = if (r.totalMarks > 0) (r.mcqMarks / r.totalMarks * 100).coerceIn(0.0, 100.0) else 0.0,
            grade = when {
                r.mcqMarks / r.totalMarks * 100 >= 90 -> "A+"
                r.mcqMarks / r.totalMarks * 100 >= 80 -> "A"
                r.mcqMarks / r.totalMarks * 100 >= 70 -> "B"
                r.mcqMarks / r.totalMarks * 100 >= 60 -> "C"
                r.mcqMarks / r.totalMarks * 100 >= 50 -> "D"
                else -> "F"
            },
        )
    }

    // Question difficulty - not available in DRF model, use empty
    val questionDifficulty = emptyList<OmrQuestionStat>()

    // Grade distribution
    val gradeDist = mutableMapOf<String, Int>()
    gradedResults.forEach { r ->
        val pct = if (r.totalMarks > 0) (r.mcqMarks / r.totalMarks * 100) else 0.0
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

    // Score histogram (10 buckets: 0-9, 10-19, ..., 90-100)
    val scoreHistogram = mutableListOf<OmrHistogramBucket>()
    for (i in 0..10) {
        val bucket = "${i * 10}-${i * 10 + 9}"
        val count = gradedResults.count { r ->
            val pct = if (r.totalMarks > 0) (r.mcqMarks / r.totalMarks * 100) else 0.0
            pct >= i * 10 && pct <= i * 10 + 9
        }
        scoreHistogram.add(OmrHistogramBucket(bucket, count))
    }

    return OmrAnalytics(
        sheets = sheets,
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
        buildOmrAnalytics(results!!, students!!)
    } else null

val AssessmentDetailState.processing: Boolean
    get() = batches?.any { it.status == "processing" || it.status == "pending" } ?: false

val AssessmentDetailState.counts: OmrCounts?
    get() = batches?.firstOrNull()?.toOmrCounts()

val AssessmentDetailState.sheets: List<OmrSheet>
    get() = answerSheets?.map { it.toOmrSheet() } ?: emptyList()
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
 */
val SheetReviewState.omrSheet: OmrSheet?
    get() = this.sheet?.toOmrSheet()

// ============================================================================
// ResultsState → analytics for ResultScreen
// ============================================================================

val ResultsState.analytics: OmrAnalytics?
    get() = if (results != null && students != null) {
        buildOmrAnalytics(results!!, students!!)
    } else null

// ============================================================================
// AssessmentListState → OmrAssessment list for Dashboard/Exams screens
// ============================================================================

val AssessmentListState.omrItems: List<OmrAssessment>?
    get() = items?.sortedByDescending { it.updatedAt ?: "" }?.map { it.toOmrAssessment() }
