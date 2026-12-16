package com.autograde.data

import com.autograde.data.model.ImageUploadResponse
import com.autograde.data.model.Profile
import com.autograde.data.model.ProfilePatch
import com.autograde.network.ApiService
import com.autograde.util.ApiResult
import com.autograde.util.friendlyNetworkError
import com.autograde.util.retrofitErrorMessage
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.net.URLConnection

class ProfileRepository(private val api: ApiService) {
    companion object {
        const val MAX_IMAGE_BYTES = 5L * 1024 * 1024
    }
    suspend fun load(id: String): ApiResult<Profile> {
        return try {
            val res = api.profile(id)
            if ((res.isSuccessful) && (res.body() != null)) {
                ApiResult.Ok(res.body()!!)
            } else {
                ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
            }
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    suspend fun update(id: String, patch: ProfilePatch): ApiResult<Profile> {
        return try {
            val res = api.updateProfile(id, patch)
            if ((res.isSuccessful) && (res.body() != null)) {
                ApiResult.Ok(res.body()!!)
            } else {
                ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
            }
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    suspend fun uploadImage(file: File): ApiResult<ImageUploadResponse?> {
        if (!file.exists() || file.length() == 0L) {
            return ApiResult.Err("That image is empty or unreadable.")
        }
        if (file.length() > MAX_IMAGE_BYTES) {
            return ApiResult.Err("Image too large. Max 5MB.")
        }
        return try {
            val part = MultipartBody.Part.createFormData(
                "image",
                file.name,
                file.asRequestBody(mimeTypeOf(file).toMediaTypeOrNull()),
            )
            val res = api.uploadImage(part)
            if (res.isSuccessful) {
                ApiResult.Ok(res.body())
            } else {
                ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
            }
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    /** Guess a MIME type the server will accept; fall back to image/jpeg. */
    private fun mimeTypeOf(file: File): String {
        val fromName = URLConnection.guessContentTypeFromName(file.name)
        if (fromName != null) return fromName
        return when (file.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            else -> "image/jpeg"
        }
    }
}
