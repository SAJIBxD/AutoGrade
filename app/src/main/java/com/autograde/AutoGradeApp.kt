package com.autograde

import android.app.Application
import com.autograde.data.local.TemplateStore
import com.autograde.data.local.TokenStore
import com.autograde.network.ApiService
import com.autograde.network.AppApi
import com.autograde.network.OmrApi
import com.autograde.network.RetrofitProvider

class AutoGradeApp : Application() {
    lateinit var tokenStore: TokenStore
    lateinit var templateStore: TemplateStore
    private val retrofit by lazy { RetrofitProvider.createRetrofit(tokenStore) }
    val api: ApiService by lazy { retrofit.create(ApiService::class.java) }
    val appApi: AppApi by lazy { retrofit.create(AppApi::class.java) }
    val omrApi: OmrApi by lazy { retrofit.create(OmrApi::class.java) }

    // Process-level holder for the OMR_UPLOAD flow — Navigation Compose
    // nested-graph arguments don't work, so we store exam_id/title here
    // before navigate and read them in UPLOAD_COLLECT / UPLOAD_PROCESSING.
    var pendingUploadExamId: Int = 0
        private set
    var pendingUploadExamTitle: String = ""
        private set

    fun setPendingUpload(examId: Int, title: String) {
        pendingUploadExamId = examId
        pendingUploadExamTitle = title
    }

    override fun onCreate() {
        super.onCreate()
        tokenStore = TokenStore(this)
        templateStore = TemplateStore(this)
    }
}
