package com.wolfberserkr.huginn.work

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wolfberserkr.huginn.core.work.MarkStore
import kotlinx.coroutines.flow.first

private val Context.markDataStore by preferencesDataStore(name = "huginn_event_mark")

/** Persists the `sendAfter` of the last event already notified. */
class DataStoreMarkStore(context: Context) : MarkStore {
    private val dataStore = context.applicationContext.markDataStore

    override suspend fun load(): String? = dataStore.data.first()[KEY]

    override suspend fun save(mark: String) {
        dataStore.edit { it[KEY] = mark }
    }

    private companion object {
        val KEY = stringPreferencesKey("last_send_after")
    }
}
