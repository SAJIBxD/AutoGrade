package com.autograde.util

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val message: String, val code: Int? = null) : ApiResult<Nothing>
    data object Loading : ApiResult<Nothing>
}

/** Transform the value of an [ApiResult.Ok]; [ApiResult.Err] and [ApiResult.Loading] pass through unchanged. */
fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(value))
    is ApiResult.Err -> this
    is ApiResult.Loading -> this
}

/** Short, human message for a failed request (no host names or stack details). */
fun friendlyNetworkError(e: Exception): String = when (e) {
    is java.net.UnknownHostException,
    is java.net.ConnectException,
    is java.net.SocketTimeoutException,
    is java.io.IOException -> "No connection. Try again."
    else -> e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong."
}

fun retrofitErrorMessage(code: Int, body: String?): String {
    if (body.isNullOrBlank()) return "HTTP $code"
    // SimpleJWT's catch-all for an expired/invalid/wrong-type token. In this app
    // that means the session is gone (rotated, blacklisted or timed out), which
    // the raw backend wording does not tell the user.
    if (code == 401 && (body.contains("token_not_valid") || body.contains("Given token not valid"))) {
        return "Session expired. Please log in again."
    }
    // Surface DRF's {"detail": "..."} or the filesystem app's {"error": "..."}
    // without pulling in a JSON parser here.
    val patterns = listOf(
        "\"detail\"\\s*:\\s*\"([^\"]+)\"",
        "\"error\"\\s*:\\s*\"([^\"]+)\"",
    )
    for (pattern in patterns) {
        val found = Regex(pattern).find(body)?.groupValues?.getOrNull(1)
        if (found != null) return found
    }
    // DRF validation errors: {"field": ["msg", ...], "detail": [...]}.
    // Collect the first message string from any list-of-strings value.
    val msgPatterns = listOf(
        "\"detail\"\\s*:\\s*\\[\\s*\"([^\"]+)\"",
        "\"\\w+\"\\s*:\\s*\\[\\s*\"([^\"]+)\"",
    )
    for (pattern in msgPatterns) {
        val found = Regex(pattern).find(body)?.groupValues?.getOrNull(1)
        if (found != null) return found
    }
    return "HTTP $code"
}
