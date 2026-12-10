package com.autograde.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.templateStore by preferencesDataStore("template")

/**
 * Persists the last-selected sheet template per exam so that the
 * "Upload Another Batch" path can pre-select it across app sessions.
 *
 * Each exam gets its own pair of keys (`id_<examId>`, `name_<examId>`) so
 * that multiple exams with different templates can coexist. The active
 * exam id is tracked via `activeExamId` so [load] can find the right pair
 * when called without an explicit exam id (the common OMR-upload case).
 */
class TemplateStore(private val context: Context) {

    private val activeExamId = intPreferencesKey("activeExamId")

    private fun idKey(examId: Int) = intPreferencesKey("id_$examId")
    private fun nameKey(examId: Int) = stringPreferencesKey("name_$examId")

    /**
     * Stores the selected template for [examId] and marks it as the active
     * exam. Call this whenever [AssessmentViewModel] successfully sets
     * `selectedTemplateId`.
     */
    suspend fun save(examId: Int, templateId: Int, templateName: String?) {
        context.templateStore.edit {
            it[activeExamId] = examId
            it[idKey(examId)] = templateId
            templateName?.let { name -> it[nameKey(examId)] = name }
                ?: run { it.remove(nameKey(examId)) }
        }
    }

    /**
     * Returns the stored `(templateId, templateName)` for [examId], or null
     * if nothing was saved for that exam.
     */
    suspend fun load(examId: Int): Pair<Int, String?>? {
        val data = context.templateStore.data.first()
        val id = data[idKey(examId)] ?: return null
        return id to data[nameKey(examId)]
    }

    /**
     * Marks [examId] as the active exam so the OMR-upload flow knows which
     * exam's template to restore. Call this at the start of
     * `initializeUploadContext`.
     */
    suspend fun setActive(examId: Int) {
        context.templateStore.edit { it[activeExamId] = examId }
    }

    /**
     * Returns the active exam id, or null if no exam has been marked.
     */
    suspend fun activeExamId(): Int? =
        context.templateStore.data.first()[activeExamId]

    /**
     * Removes all persisted data for [examId]. Call when the exam is deleted.
     */
    suspend fun clear(examId: Int) {
        context.templateStore.edit {
            it.remove(idKey(examId))
            it.remove(nameKey(examId))
        }
    }
}
