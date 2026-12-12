package com.autograde

import android.app.Application
import com.autograde.data.local.TemplateStore
import com.autograde.data.local.TokenStore
import com.autograde.network.ApiService
import com.autograde.network.AppApi
import com.autograde.network.RetrofitProvider

class AutoGradeApp : Application() {
    lateinit var tokenStore: TokenStore
    lateinit var templateStore: TemplateStore
    private val retrofit by lazy { RetrofitProvider.createRetrofit(tokenStore) }
    val api: ApiService by lazy { retrofit.create(ApiService::class.java) }
    val appApi: AppApi by lazy { retrofit.create(AppApi::class.java) }

    // Process-level holder for the OMR_UPLOAD flow — Navigation Compose
    // nested-graph arguments don't populate from navigate(), so the exam id is
    // stored here before navigating and read in UPLOAD_COLLECT.
    var pendingUploadExamId: Int = 0
        private set

    fun setPendingUpload(examId: Int) {
        pendingUploadExamId = examId
    }

    override fun onCreate() {
        super.onCreate()
        tokenStore = TokenStore(this)
        templateStore = TemplateStore(this)
    }
}
