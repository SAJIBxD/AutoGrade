package com.autograde.data

import com.autograde.data.model.ImageUploadResponse
import com.autograde.data.model.FileUploadResponse
import com.autograde.network.ApiService
import com.autograde.util.ApiResult
import com.autograde.util.friendlyNetworkError
import com.autograde.util.retrofitErrorMessage
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.net.URLConnection

/**
 * File repository handling two distinct upload endpoints:
 * - `POST api/file/file/` (field name "file", max 20MB) — PDFs, rubrics, question papers
 * - `POST api/file/image/` (field name "image", max 5MB) — answer sheet images for OMR scanning
 *
 * The backend validates foreign keys against ImageModel, so answer sheets MUST
 * use `api/file/image/` with part name "image".
 *
 * `upload`/`delete` (the `api/file/file/` pair) have no UI call site yet;
 * they are exercised by `FileRepositoryTest` and available for future features
 * that need to store general files (e.g. question-paper PDFs).
 */
class FileRepository(private val api: ApiService) {

    // -------------------------------------------------------------------------
    // General file upload (field="file", max 20MB)
    // -------------------------------------------------------------------------

    suspend fun upload(file: File): ApiResult<FileUploadResponse> {
        if (!file.exists() || file.length() == 0L) {
            return ApiResult.Err("That file is empty or unreadable.")
        }
        if (file.length() > MAX_FILE_BYTES) {
            return ApiResult.Err("File too large. Max 20MB.")
        }
        return try {
            val part = MultipartBody.Part.createFormData(
                "file",
                file.name,
                file.asRequestBody(mimeTypeOf(file).toMediaTypeOrNull()),
            )
            val res = api.uploadFile(part)
            when {
                res.isSuccessful && res.body() != null -> ApiResult.Ok(res.body()!!)
                else -> ApiResult.Err(
                    retrofitErrorMessage(res.code(), res.errorBody()?.string()),
                    res.code(),
                )
            }
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    suspend fun delete(id: Int): ApiResult<Unit> {
        return try {
            val res = api.deleteFile(id)
            if (res.isSuccessful) ApiResult.Ok(Unit)
            else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    // -------------------------------------------------------------------------
    // Image upload for OMR answer sheets (field="image", max 5MB)
    // -------------------------------------------------------------------------

    suspend fun uploadImage(file: File): ApiResult<ImageUploadResponse> {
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
            when {
                res.isSuccessful && res.body() != null -> ApiResult.Ok(res.body()!!)
                else -> ApiResult.Err(
                    retrofitErrorMessage(res.code(), res.errorBody()?.string()),
                    res.code(),
                )
            }
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    suspend fun deleteImage(id: Int): ApiResult<Unit> {
        return try {
            val res = api.deleteImage(id)
            if (res.isSuccessful) ApiResult.Ok(Unit)
            else ApiResult.Err(retrofitErrorMessage(res.code(), res.errorBody()?.string()), res.code())
        } catch (e: Exception) {
            ApiResult.Err(friendlyNetworkError(e))
        }
    }

    /** Guess a MIME type the server will accept; fall back to octet-stream. */
    private fun mimeTypeOf(file: File): String {
        val fromName = URLConnection.guessContentTypeFromName(file.name)
        if (fromName != null) return fromName
        return when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    companion object {
        const val MAX_FILE_BYTES = 20L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 5L * 1024 * 1024
    }
}
