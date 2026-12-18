package com.autograde.ui.assessment

/**
 * A one-line status shown on an assessment screen.
 *
 * - [isError]: a failure the user must act on (shown in red).
 * - [progress]: work in flight; screens show a spinner or disable actions instead of a banner.
 * - neither: a plain confirmation.
 */
data class UiMessage(
    val text: String,
    val isError: Boolean = false,
    val progress: Boolean = false,
) {
    companion object {
        fun error(text: String) = UiMessage(text, isError = true)
        fun info(text: String) = UiMessage(text)
        fun progress(text: String) = UiMessage(text, progress = true)
    }
}
