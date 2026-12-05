package com.wolfberserkr.huginn.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wolfberserkr.huginn.core.data.HuginnJson
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.SnapshotStore
import kotlinx.coroutines.flow.first

private val Context.snapshotDataStore by preferencesDataStore(name = "huginn_snapshot")

/** Persists the last good [Snapshot] as one JSON string in Preferences DataStore. */
class DataStoreSnapshotStore(context: Context) : SnapshotStore {
    private val dataStore = context.applicationContext.snapshotDataStore

    override suspend fun load(): Snapshot? {
        val raw = dataStore.data.first()[KEY] ?: return null
        // A cache written by an older/incompatible build is dropped rather than crashing the app.
        return runCatching { HuginnJson.decodeFromString(Snapshot.serializer(), raw) }.getOrNull()
    }

    override suspend fun save(s: Snapshot) {
        val raw = HuginnJson.encodeToString(Snapshot.serializer(), s)
        dataStore.edit { it[KEY] = raw }
    }

    private companion object {
        val KEY = stringPreferencesKey("snapshot_json")
    }
}
