package com.autograde.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.autograde.AutoGradeApp
import com.autograde.data.AppRepository
import com.autograde.data.AuthRepository
import com.autograde.data.FileRepository
import com.autograde.data.ProfileRepository
import com.autograde.ui.assessment.AssessmentDetailViewModel
import com.autograde.ui.assessment.AssessmentListViewModel
import com.autograde.ui.assessment.AssessmentViewModel
import com.autograde.ui.assessment.ResultsViewModel
import com.autograde.ui.assessment.SheetReviewViewModel

class AppViewModelFactory(private val app: AutoGradeApp) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val authRepo = AuthRepository(app.api, app.tokenStore)
        val fileRepo = FileRepository(app.api)
        val appRepo = AppRepository(app.appApi)
        return when {
            modelClass.isAssignableFrom(AuthViewModel::class.java) ->
                AuthViewModel(authRepo) as T
            modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
                ProfileViewModel(ProfileRepository(app.api), authRepo, app.tokenStore) as T
            modelClass.isAssignableFrom(AssessmentViewModel::class.java) ->
                AssessmentViewModel(fileRepo, appRepo) as T
            modelClass.isAssignableFrom(AssessmentListViewModel::class.java) ->
                AssessmentListViewModel(appRepo) as T
            modelClass.isAssignableFrom(AssessmentDetailViewModel::class.java) ->
                AssessmentDetailViewModel(appRepo) as T
            modelClass.isAssignableFrom(SheetReviewViewModel::class.java) ->
                SheetReviewViewModel(appRepo) as T
            modelClass.isAssignableFrom(ResultsViewModel::class.java) ->
                ResultsViewModel(appRepo) as T
            else -> throw IllegalArgumentException("Unknown VM: $modelClass")
        }
    }
}
