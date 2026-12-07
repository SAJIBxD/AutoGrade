package com.autograde

import android.app.Application
import com.autograde.data.local.TokenStore
import com.autograde.network.ApiService
import com.autograde.network.AppApi
import com.autograde.network.OmrApi
import com.autograde.network.RetrofitProvider

class AutoGradeApp : Application() {
    lateinit var tokenStore: TokenStore
    private val retrofit by lazy { RetrofitProvider.createRetrofit(tokenStore) }
    val api: ApiService by lazy { retrofit.create(ApiService::class.java) }
    val appApi: AppApi by lazy { retrofit.create(AppApi::class.java) }
    val omrApi: OmrApi by lazy { retrofit.create(OmrApi::class.java) }

    override fun onCreate() {
        super.onCreate()
        tokenStore = TokenStore(this)
    }
}
