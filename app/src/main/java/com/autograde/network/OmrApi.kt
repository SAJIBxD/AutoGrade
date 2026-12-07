package com.autograde.network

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
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/** OMR grading endpoints (Bearer required). Kept apart from [ApiService] so fakes stay small. */
interface OmrApi {
    @GET("api/omr/assessments/")
    suspend fun assessments(): Response<List<OmrAssessment>>

    @POST("api/omr/assessments/")
    suspend fun createAssessment(@Body body: OmrCreateRequest): Response<OmrCreateResponse>

    @GET("api/omr/assessments/{id}/")
    suspend fun assessment(@Path("id") id: Int): Response<OmrAssessmentDetail>

    @DELETE("api/omr/assessments/{id}/")
    suspend fun deleteAssessment(@Path("id") id: Int): Response<Unit>

    @POST("api/omr/assessments/{id}/reprocess/")
    suspend fun reprocess(
        @Path("id") id: Int,
        @Body body: OmrReprocessRequest,
    ): Response<OmrReprocessResponse>

    @GET("api/omr/assessments/{id}/analytics/")
    suspend fun analytics(@Path("id") id: Int): Response<OmrAnalytics>

    @GET("api/omr/assessments/{id}/export/")
    suspend fun export(@Path("id") id: Int): Response<ResponseBody>

    @GET("api/omr/jobs/{id}/")
    suspend fun job(@Path("id") id: Int): Response<OmrJob>

    @GET("api/omr/sheets/{id}/")
    suspend fun sheet(@Path("id") id: Int): Response<OmrSheet>

    @PATCH("api/omr/sheets/{id}/verify/")
    suspend fun verify(@Path("id") id: Int, @Body body: OmrVerifyRequest): Response<OmrSheet>
}
