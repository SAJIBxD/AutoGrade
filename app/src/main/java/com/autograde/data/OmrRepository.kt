package com.autograde.data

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
import com.autograde.util.retrofitErrorMessage
import kotlinx.coroutines.CancellationException
import retrofit2.Response

/** Thin wrapper over [OmrApi] that turns every call into an [ApiResult]. */
class OmrRepository(private val api: OmrApi) {

    suspend fun assessments(): ApiResult<List<OmrAssessment>> = call { api.assessments() }

    suspend fun create(body: OmrCreateRequest): ApiResult<OmrCreateResponse> =
        call { api.createAssessment(body) }

    suspend fun assessment(id: Int): ApiResult<OmrAssessmentDetail> = call { api.assessment(id) }

    suspend fun analytics(id: Int): ApiResult<OmrAnalytics> = call { api.analytics(id) }

    suspend fun job(id: Int): ApiResult<OmrJob> = call { api.job(id) }

    suspend fun sheet(id: Int): ApiResult<OmrSheet> = call { api.sheet(id) }

    suspend fun verify(sheetId: Int, question: Int, selected: String?): ApiResult<OmrSheet> =
        call { api.verify(sheetId, OmrVerifyRequest(question, selected)) }

    /** Re-reads pending/rejected sheets; returns the new job (null if nothing to do). */
    suspend fun reprocess(id: Int): ApiResult<OmrReprocessResponse> =
        call { api.reprocess(id, OmrReprocessRequest()) }

    suspend fun delete(id: Int): ApiResult<Unit> = try {
        val res = api.deleteAssessment(id)
        if (res.isSuccessful) ApiResult.Ok(Unit)
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(e.message ?: "Network error")
    }

    /** CSV export as text. */
    suspend fun exportCsv(id: Int): ApiResult<String> = try {
        val res = api.export(id)
        val body = res.body()
        if (res.isSuccessful && body != null) ApiResult.Ok(body.string())
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(e.message ?: "Network error")
    }

    private suspend fun <T> call(block: suspend () -> Response<T>): ApiResult<T> = try {
        val res = block()
        val body = res.body()
        if (res.isSuccessful && body != null) ApiResult.Ok(body)
        else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.Err(e.message ?: "Network error")
    }
}
