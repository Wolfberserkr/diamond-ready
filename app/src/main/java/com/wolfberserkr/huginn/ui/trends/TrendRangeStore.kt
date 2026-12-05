package com.wolfberserkr.huginn.ui.trends

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wolfberserkr.huginn.core.ui.TrendRange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.uiDataStore by preferencesDataStore(name = "huginn_ui")

/** Remembers the Trends range between visits; 30D until the owner picks another. */
class TrendRangeStore(context: Context) {
    private val dataStore = context.applicationContext.uiDataStore

    val range: Flow<TrendRange> = dataStore.data.map { prefs ->
        prefs[KEY]?.let { name -> TrendRange.entries.firstOrNull { it.name == name } } ?: TrendRange.D30
    }

    suspend fun save(range: TrendRange) {
        dataStore.edit { it[KEY] = range.name }
    }

    private companion object {
        val KEY = stringPreferencesKey("trend_range")
    }
}
