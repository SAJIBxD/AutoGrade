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
 * that multiple exams with different templates can coexist.
 */
class TemplateStore(private val context: Context) {

    private fun idKey(examId: Int) = intPreferencesKey("id_$examId")
    private fun nameKey(examId: Int) = stringPreferencesKey("name_$examId")

    /**
     * Stores the selected template for [examId]. Call this whenever
     * [com.autograde.ui.assessment.AssessmentViewModel] successfully sets
     * `selectedTemplateId`.
     */
    suspend fun save(examId: Int, templateId: Int, templateName: String?) {
        context.templateStore.edit {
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
     * Removes all persisted data for [examId]. Call when the exam is deleted.
     */
    suspend fun clear(examId: Int) {
        context.templateStore.edit {
            it.remove(idKey(examId))
            it.remove(nameKey(examId))
        }
    }
}
