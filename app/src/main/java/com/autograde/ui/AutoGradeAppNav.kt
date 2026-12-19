package com.autograde.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.autograde.AutoGradeApp
import com.autograde.data.model.Profile
import com.autograde.ui.assessment.AnswerKeyScreen
import com.autograde.ui.assessment.AssessmentDetailViewModel
import com.autograde.ui.assessment.AssessmentListState
import com.autograde.ui.assessment.AssessmentListViewModel
import com.autograde.ui.assessment.AssessmentSuccessScreen
import com.autograde.ui.assessment.AssessmentViewModel
import com.autograde.ui.assessment.CollectSubmissionsScreen
import com.autograde.ui.assessment.CreateAssessmentScreen
import com.autograde.ui.assessment.EditExamScreen
import com.autograde.ui.assessment.ExamEditViewModel
import com.autograde.ui.ExamEditViewModelFactory
import com.autograde.ui.assessment.ProcessingScreen
import com.autograde.ui.assessment.SheetReviewScreen
import com.autograde.ui.assessment.SheetReviewViewModel
import com.autograde.ui.assessment.SubmissionsListScreen
import com.autograde.ui.assessment.TemplateScreen
import com.autograde.ui.dashboard.BottomNavBar
import com.autograde.ui.dashboard.DashboardScreen
import com.autograde.ui.dashboard.ExamsScreen
import com.autograde.ui.dashboard.ReportsScreen
import com.autograde.ui.dashboard.navigateToTab
import com.autograde.ui.login.LoginScreen
import com.autograde.ui.profile.ProfileScreen
import com.autograde.ui.result.ResultScreen
import com.autograde.ui.theme.Bg

/** Every route in the app, so hosts and screens can't drift apart on names. */
object Routes {
    const val LOGIN = "login"

    // Bottom-tab destinations
    const val DASHBOARD = "dashboard"
    const val EXAMS = "exams"
    const val REPORTS = "reports"
    const val PROFILE = "profile"

    // One assessment. Top-level so they're reachable both from the tabs and
    // from the end of the OMR flow (which is popped once grading finishes).
    const val ARG_ID = "id"
    const val SUBMISSIONS = "assessment/{$ARG_ID}"
    const val RESULT = "assessment/{$ARG_ID}/report"
    const val SHEET = "sheet/{$ARG_ID}"

    fun submissions(id: Int) = "assessment/$id"
    fun result(id: Int) = "assessment/$id/report"
    fun sheet(id: Int) = "sheet/$id"

    // Edit an existing exam. Top-level so it's reachable from the Exams tab;
    // its ViewModel is scoped to this entry, so it's cleared on pop.
    const val EDIT = "edit/{$ARG_ID}"

    fun edit(id: Int) = "edit/$id"

    // Create-assessment OMR flow. A nested graph, so its ViewModel lives exactly
    // as long as the flow and a new assessment always starts from a clean slate.
    // Order: details (with template selection) → answer key → success → answer sheets → processing.
    const val OMR_FLOW = "omr"
    const val CREATE = "omr/create"
    const val ANSWER_KEY = "omr/answer_key"
    const val TEMPLATE = "omr/template"
    const val SUCCESS = "omr/success"
    const val COLLECT = "omr/collect"
    const val PROCESSING = "omr/processing"

    // Upload-to-existing-assessment OMR flow. The teacher arrives from the
    // SubmissionsListScreen results page; this graph reuses CollectSubmissionsScreen
    // (to upload sheets), and ProcessingScreen (to track status). No template step
    // in the create flow, but the upload flow adds a TEMPLATE screen for exams
    // that were created with "configure later" so the teacher can explicitly
    // pick or create a template before evaluation.
    const val OMR_UPLOAD = "omr_upload"
    const val UPLOAD_COLLECT = "omr_upload/collect"
    const val UPLOAD_PROCESSING = "omr_upload/processing"

    val tabs = setOf(DASHBOARD, EXAMS, REPORTS, PROFILE)
}

/** One- or two-letter badge for the dashboard / profile avatar. */
fun Profile.avatarInitials(): String {
    val named = listOfNotNull(firstName, lastName)
        .mapNotNull { it.trim().firstOrNull()?.uppercaseChar() }
        .joinToString("")
    if (named.isNotBlank()) return named
    return email?.trim()?.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
}

/**
 * The single-activity navigation graph, hosted by [com.autograde.MainActivity].
 *
 * One scaffold owns the bottom bar, which is shown only on tab destinations.
 * The OMR flow is a nested graph:
 * details → answer key → template → answer sheets (→ scan) → processing → results.
 */
@Composable
fun AutoGradeAppNav(
    startDestination: String = Routes.LOGIN,
    authUiState: AuthUiState = AuthUiState(),
    profileUiState: ProfileUiState = ProfileUiState(),
    onGoogleClick: () -> Unit = {},
    onRequestOtp: (email: String) -> Unit = {},
    onVerifyOtp: (email: String, otp: String) -> Unit = { _, _ -> },
    onEditEmail: () -> Unit = {},
    onAuthSuccess: () -> Unit = {},
    onUploadPhoto: () -> Unit = {},
    onLogout: () -> Unit = {},
) {
    val nav: NavHostController = rememberNavController()

    LaunchedEffect(authUiState.auth) {
        if (authUiState.auth != null) {
            onAuthSuccess()
            nav.navigate(Routes.DASHBOARD) {
                popUpTo(Routes.LOGIN) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(profileUiState.loggedOut) {
        if (profileUiState.loggedOut) {
            nav.navigate(Routes.LOGIN) {
                popUpTo(nav.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val backStackEntry by nav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val profile = profileUiState.profile

    Scaffold(
        containerColor = Bg,
        // Each screen handles the status bar itself; the bottom bar handles the nav bar.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            AnimatedVisibility(
                visible = currentRoute in Routes.tabs,
                enter = slideInVertically(tween(220)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180)),
            ) {
                BottomNavBar(
                    currentRoute = currentRoute,
                    onItemClick = { nav.navigateToTab(it.route) },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = nav,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { enter(forward = true) },
            exitTransition = { exit(forward = true) },
            popEnterTransition = { enter(forward = false) },
            popExitTransition = { exit(forward = false) },
        ) {
            composable(Routes.LOGIN) {
                LoginScreen(
                    uiState = authUiState,
                    onRequestOtp = onRequestOtp,
                    onVerifyOtp = onVerifyOtp,
                    onEditEmail = onEditEmail,
                    onGoogleClick = onGoogleClick,
                )
            }

            // --- tabs ---
            composable(Routes.DASHBOARD) { entry ->
                val vm: AssessmentListViewModel = entry.appViewModel()
                val listState by vm.state.collectAsState()
                DashboardScreen(
                    listState = listState,
                    firstName = profile?.firstName,
                    avatarInitials = profile?.avatarInitials() ?: "?",
                    avatarUrl = profile?.imageUrl,
                    onStartMarking = { nav.navigateFrom(entry, Routes.OMR_FLOW) },
                    onOpenAssessment = { nav.navigateFrom(entry, Routes.submissions(it)) },
                    onSeeAll = { nav.navigateToTab(Routes.EXAMS) },
                    onOpenProfile = { nav.navigateToTab(Routes.PROFILE) },
                    onEditAssessment = { nav.navigateFrom(entry, Routes.edit(it)) },
                    onDeleteAssessment = { vm.deleteExam(it) },
                    onDeleteErrorShown = vm::consumeDeleteError,
                )
                // Re-runs on every return to the tab, so a delete made on the edit
                // screen is reflected here without the list owning that state.
                LaunchedEffect(Unit) { vm.refresh() }
            }
            composable(Routes.EXAMS) { entry ->
                val vm: AssessmentListViewModel = entry.appViewModel()
                val listState by vm.state.collectAsState()
                ExamsScreen(
                    listState = listState,
                    onOpenAssessment = { nav.navigateFrom(entry, Routes.submissions(it)) },
                    onCreate = { nav.navigateFrom(entry, Routes.OMR_FLOW) },
                    onEditAssessment = { nav.navigateFrom(entry, Routes.edit(it)) },
                    onDeleteAssessment = { vm.deleteExam(it) },
                    onDeleteErrorShown = vm::consumeDeleteError,
                )
                LaunchedEffect(Unit) { vm.refresh() }
            }
            composable(Routes.REPORTS) { entry ->
                ReportsScreen(
                    listState = entry.assessmentList(),
                    onOpenReport = { nav.navigateFrom(entry, Routes.result(it)) },
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    uiState = profileUiState,
                    onUploadPhoto = onUploadPhoto,
                    onLogout = onLogout,
                )
            }

            composable(Routes.SUBMISSIONS, arguments = idArg) { entry ->
                val id = entry.idArg()
                val vm: AssessmentDetailViewModel = entry.appViewModel()
                val state by vm.state.collectAsState()
                // Re-runs on every return here, so verified sheets show fresh scores.
                LaunchedEffect(id) { vm.load(id) }
                SubmissionsListScreen(
                    state = state,
                    onBack = { nav.popFrom(entry) },
                    onViewReport = { nav.navigateFrom(entry, Routes.result(id)) },
                    onOpenSheet = { nav.navigateFrom(entry, Routes.sheet(it)) },
                    onReprocess = vm::retryFailed,
                    onMessageShown = vm::consumeMessage,
                    onUploadAnotherBatch = {
                        // Navigation Compose nested-graph arguments don't populate
                        // (exam_id/exam_title on the omr_upload graph stay at
                        // their defaults). Use the process-level holder in the
                        // Application instead.
                        val app = nav.localApplicationContext()
                        app.setPendingUpload(id)
                        nav.navigate(Routes.OMR_UPLOAD)
                    },
                )
            }
            composable(Routes.RESULT, arguments = idArg) { entry ->
                val id = entry.idArg()
                val vm: AssessmentDetailViewModel = entry.appViewModel()
                val state by vm.state.collectAsState()
                LaunchedEffect(id) { vm.load(id) }
                ResultScreen(
                    state = state,
                    onBack = { nav.popFrom(entry) },
                    onExport = vm::export,
                    onExportShown = vm::consumeExport,
                    onMessageShown = vm::consumeMessage,
                )
            }
            composable(Routes.SHEET, arguments = idArg) { entry ->
                val id = entry.idArg()
                val vm: SheetReviewViewModel = entry.appViewModel()
                val state by vm.state.collectAsState()
                LaunchedEffect(id) { vm.load(id) }
                SheetReviewScreen(
                    state = state,
                    onBack = { nav.popFrom(entry) },
                    onVerify = { q, sel -> vm.verify(q, listOfNotNull(sel)) },
                    onSaveStudent = { request, onSaved -> vm.updateStudent(request, onSaved) },
                    onClearStudentError = vm::clearStudentError,
                    onMessageShown = vm::consumeMessage,
                )
            }

            // --- create-assessment OMR flow ---
            // Order: details → answer key → sheet template → success → answer sheets → processing.
            // The sheet template is its own step (TEMPLATE), reached after the answer key;
            // the teacher can pick/create it here or skip it (auto from first sheet).
            // Each step navigates forward only after its API call succeeds.
            navigation(startDestination = Routes.CREATE, route = Routes.OMR_FLOW) {
                composable(Routes.CREATE) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    CreateAssessmentScreen(
                        state = state,
                        onBack = { nav.popFrom(entry) },
                        onNext = {
                            vm.createExam { ok ->
                                if (ok) nav.navigateFrom(entry, Routes.ANSWER_KEY)
                            }
                        },
                        onTitle = vm::onTitle,
                        onSubject = vm::onSubject,
                        onClass = vm::onClass,
                        onDate = vm::onDate,
                        onExamYear = vm::onExamYear,
                        onMarks = vm::onMarks,
                        onMessage = vm::setMessage,
                    )
                }
                composable(Routes.ANSWER_KEY) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    AnswerKeyScreen(
                        state = state,
                        onBack = { nav.popFrom(entry) },
                        onQuestionCount = vm::onQuestionCount,
                        onAnswer = vm::setAnswer,
                        onPickKeyImage = vm::extractAnswerKeyFromPhoto,
                        onConfirm = {
                            vm.saveAnswerKey { ok ->
                                if (ok) nav.navigateFrom(entry, Routes.TEMPLATE)
                            }
                        },
                    )
                }
                composable(Routes.TEMPLATE) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    TemplateScreen(
                        state = state,
                        existingTemplates = state.existingTemplates,
                        onBack = { nav.popFrom(entry) },
                        onDone = { nav.navigateFrom(entry, Routes.SUCCESS) },
                        onSkipTemplate = {
                            vm.skipTemplate()
                            nav.navigateFrom(entry, Routes.SUCCESS)
                        },
                        onTemplateName = vm::onTemplateName,
                        onSelectExistingTemplate = vm::setSelectedTemplate,
                        onDeleteTemplate = vm::deleteTemplate,
                        onUploadTemplateImage = { file, name -> vm.uploadTemplateImage(file, name) },
                        onLoadExistingTemplates = vm::loadExistingTemplates,
                    )
                }
                composable(Routes.SUCCESS) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    AssessmentSuccessScreen(
                        state = state,
                        onBack = { nav.popFrom(entry) },
                        onUploadNow = {
                            // Jump straight into the existing collect step.
                            nav.navigateFrom(entry, Routes.COLLECT)
                        },
                        onLater = {
                            // "I'll do it later" — exit the whole OMR flow back to
                            // the app home (dashboard tab). The assessment is
                            // already saved; the teacher can pick it up from
                            // Exams at any time.
                            nav.navigate(Routes.DASHBOARD) {
                                popUpTo(Routes.LOGIN) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(Routes.COLLECT) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    CollectSubmissionsScreen(
                        state = state,
                        onBack = { nav.popFrom(entry) },
                        onUpload = vm::uploadSubmissions,
                        onRemove = vm::removeSubmission,
                        onRetry = vm::retrySubmission,
                        onStartEvaluation = {
                            vm.startEvaluation { ok ->
                                if (ok) nav.navigateFrom(entry, Routes.PROCESSING)
                            }
                        },
                    )
                }
                composable(Routes.PROCESSING) { entry ->
                    val vm = entry.omrViewModel(nav)
                    val state by vm.state.collectAsState()
                    ProcessingScreen(
                        evaluation = state.evaluation,
                        sheetCount = state.sheetCount,
                        onStart = vm::resumePolling,
                        onRetry = vm::retryFailed,
                        onReview = { sheetId -> nav.navigateFrom(entry, Routes.sheet(sheetId)) },
                        onBack = { nav.popFrom(entry) },
                        onDone = { examId ->
                            // Drop the whole setup flow: Back from the results goes home.
                            nav.navigateFrom(entry, Routes.submissions(examId)) {
                                popUpTo(Routes.OMR_FLOW) { inclusive = true }
                            }
                        },
                    )
                }
            }

            // --- upload sheets to an existing assessment ---
            // The teacher arrives from the SubmissionsListScreen "Upload Another
            // Batch" button. This graph reuses CollectSubmissionsScreen (to upload
            // sheets), and ProcessingScreen (to track status). No CreateAssessmentScreen,
            // AnswerKeyScreen, or TemplateScreen — the exam already exists and has
            // a template selected during creation. If no template was selected (skip),
            // the first uploaded sheet will be used to auto-create a template.
            //
            // No graph arguments: the exam travels in the process-level holder
            // (AutoGradeApp.pendingUploadExamId), which every composable below
            // reads directly.
            navigation(
                startDestination = Routes.UPLOAD_COLLECT,
                route = Routes.OMR_UPLOAD,
            ) {
                composable(Routes.UPLOAD_COLLECT) { entry ->
                    val vm = entry.omrUploadViewModel(nav)
                    val state by vm.state.collectAsState()
                    // exam_id / exam_title are passed via the process-level holder
                    // in AutoGradeApp because Navigation Compose nested-graph
                    // arguments don't populate from a navigate() query string.
                    val app = LocalContext.current.applicationContext as AutoGradeApp
                    val examId = app.pendingUploadExamId
                    // Initialize the upload context: set examId, clear previous
                    // batch state.
                    LaunchedEffect(examId) {
                        vm.initializeUploadContext(examId)
                    }
                    CollectSubmissionsScreen(
                        state = state,
                        onBack = { nav.popFrom(entry) },
                        onUpload = vm::uploadSubmissions,
                        onRemove = vm::removeSubmission,
                        onRetry = vm::retrySubmission,
                        onStartEvaluation = {
                            // No template selected: startEvaluation will auto-create
                            // one from the first uploaded sheet. No separate
                            // template step in the upload path.
                            vm.startEvaluation { ok ->
                                if (ok) nav.navigateFrom(entry, Routes.UPLOAD_PROCESSING)
                            }
                        },
                    )
                }
                composable(Routes.UPLOAD_PROCESSING) { entry ->
                    val vm = entry.omrUploadViewModel(nav)
                    val state by vm.state.collectAsState()
                    val app = LocalContext.current.applicationContext as AutoGradeApp
                    val examId = app.pendingUploadExamId
                    ProcessingScreen(
                        evaluation = state.evaluation,
                        sheetCount = state.sheetCount,
                        onStart = vm::resumePolling,
                        onRetry = vm::retryFailed,
                        onReview = { sheetId -> nav.navigateFrom(entry, Routes.sheet(sheetId)) },
                        onBack = { nav.popFrom(entry) },
                        onDone = { doneExamId ->
                            // Return to the same assessment's results page, refresh
                            // its data. Back navigation returns to the original
                            // assessment (not the create flow).
                            nav.navigateFrom(entry, Routes.submissions(doneExamId)) {
                                popUpTo(Routes.OMR_UPLOAD) { inclusive = true }
                            }
                        },
                    )
                }
            }

            // --- edit an existing exam ---
            composable(Routes.EDIT, arguments = idArg) { entry ->
                val app = LocalContext.current.applicationContext as AutoGradeApp
                val vm: ExamEditViewModel = viewModel(
                    factory = ExamEditViewModelFactory(app, entry.arguments ?: android.os.Bundle()),
                )
                EditExamScreen(
                    viewModel = vm,
                    onBack = { nav.popFrom(entry) },
                    onSave = {
                        vm.save {
                            nav.popFrom(entry)
                        }
                    },
                )
            }
        }
    }
}

// --- helpers ---

/** The shared OMR-flow ViewModel, scoped to the nested graph's back stack entry. */
@Composable
private fun NavBackStackEntry.omrViewModel(nav: NavHostController): AssessmentViewModel {
    val parent = remember(this) { nav.getBackStackEntry(Routes.OMR_FLOW) }
    val app = LocalContext.current.applicationContext as AutoGradeApp
    return viewModel(parent, factory = AppViewModelFactory(app))
}

/** The OMR-upload ViewModel, scoped to the OMR_UPLOAD nested graph's back stack entry. */
@Composable
private fun NavBackStackEntry.omrUploadViewModel(nav: NavHostController): AssessmentViewModel {
    val parent = remember(this) { nav.getBackStackEntry(Routes.OMR_UPLOAD) }
    val app = LocalContext.current.applicationContext as AutoGradeApp
    return viewModel(parent, factory = AppViewModelFactory(app))
}

/** A ViewModel from [AppViewModelFactory], scoped to this back stack entry. */
@Composable
private inline fun <reified VM : ViewModel> NavBackStackEntry.appViewModel(): VM {
    val app = LocalContext.current.applicationContext as AutoGradeApp
    return viewModel(this, factory = AppViewModelFactory(app))
}

/** The teacher's assessments, refreshed each time the tab is shown. */
@Composable
private fun NavBackStackEntry.assessmentList(): AssessmentListState {
    val vm: AssessmentListViewModel = appViewModel()
    LaunchedEffect(Unit) { vm.refresh() }
    return vm.state.collectAsState().value
}

private val idArg = listOf(navArgument(Routes.ARG_ID) { type = NavType.IntType })

private fun NavBackStackEntry.idArg(): Int = arguments?.getInt(Routes.ARG_ID) ?: 0

/** The Application instance, callable from non-composable navigation callbacks. */
private fun NavHostController.localApplicationContext(): AutoGradeApp =
    this.context.applicationContext as AutoGradeApp

/**
 * Navigate only if [entry] is the visible, settled screen. Stops double taps
 * (or taps during a transition) from pushing the same screen twice.
 */
private fun NavHostController.navigateFrom(
    entry: NavBackStackEntry,
    route: String,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    if (entry.isResumed()) navigate(route, builder)
}

/** Pop only from the visible screen, so a double back-tap can't pop two screens. */
private fun NavHostController.popFrom(entry: NavBackStackEntry) {
    if (entry.isResumed()) popBackStack()
}

private fun NavBackStackEntry.isResumed() =
    lifecycle.currentState == Lifecycle.State.RESUMED

private fun NavBackStackEntry.isTab() = destination.route in Routes.tabs

private const val NAV_MS = 280

/** Tab ↔ tab cross-fades; everything else slides like a pushed screen. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(forward: Boolean): EnterTransition =
    if (initialState.isTab() && targetState.isTab()) {
        fadeIn(tween(200))
    } else {
        slideIntoContainer(
            if (forward) AnimatedContentTransitionScope.SlideDirection.Start
            else AnimatedContentTransitionScope.SlideDirection.End,
            tween(NAV_MS),
            initialOffset = { if (forward) it else it / 4 },
        ) + fadeIn(tween(NAV_MS))
    }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(forward: Boolean): ExitTransition =
    if (initialState.isTab() && targetState.isTab()) {
        fadeOut(tween(200))
    } else {
        slideOutOfContainer(
            if (forward) AnimatedContentTransitionScope.SlideDirection.Start
            else AnimatedContentTransitionScope.SlideDirection.End,
            tween(NAV_MS),
            targetOffset = { if (forward) it / 4 else it },
        ) + fadeOut(tween(NAV_MS))
    }
