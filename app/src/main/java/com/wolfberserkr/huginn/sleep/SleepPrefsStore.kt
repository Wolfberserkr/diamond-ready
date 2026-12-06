package com.wolfberserkr.huginn.sleep

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wolfberserkr.huginn.core.sleep.SleepPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

private val Context.sleepDataStore by preferencesDataStore(name = "huginn_sleep")

/**
 * The Sleep options switches, the sleeps skipped with "Not tonight" (by plan date), the periods whose ON action
 * already fired ("sleep:2026-12-08"), and the ids of Huginn's two Android modes. Dates older than a week are pruned.
 */
class SleepPrefsStore(context: Context) {
    private val ds = context.applicationContext.sleepDataStore

    val prefs: Flow<SleepPrefs> = ds.data.map { p ->
        SleepPrefs(countdown = p[COUNTDOWN] ?: true, dnd = p[DND] ?: true, grayscale = p[GRAYSCALE] ?: true)
    }

    suspend fun prefs(): SleepPrefs = prefs.first()
    suspend fun skipped(): Set<String> = ds.data.first()[SKIPPED].orEmpty()
    suspend fun started(): Set<String> = ds.data.first()[STARTED].orEmpty()

    suspend fun setCountdown(on: Boolean) = ds.edit { it[COUNTDOWN] = on }
    suspend fun setDnd(on: Boolean) = ds.edit { it[DND] = on }
    suspend fun setGrayscale(on: Boolean) = ds.edit { it[GRAYSCALE] = on }

    suspend fun skip(date: String) = ds.edit { it[SKIPPED] = prune(it[SKIPPED].orEmpty() + date) { d -> d } }
    suspend fun markStarted(key: String) = ds.edit { it[STARTED] = prune(it[STARTED].orEmpty() + key) { k -> k.substringAfter(':') } }

    suspend fun ruleId(mode: String): String? = ds.data.first()[ruleKey(mode)]
    suspend fun setRuleId(mode: String, id: String) = ds.edit { it[ruleKey(mode)] = id }

    private fun ruleKey(mode: String): Preferences.Key<String> = stringPreferencesKey("rule_$mode")

    /** Keeps entries whose date (as [dateOf] extracts it) is within the last week; unparseable ones are dropped. */
    private fun prune(set: Set<String>, dateOf: (String) -> String): Set<String> {
        val cutoff = LocalDate.now(ZoneId.systemDefault()).minusDays(7)
        return set.filterTo(mutableSetOf()) { e -> runCatching { !LocalDate.parse(dateOf(e)).isBefore(cutoff) }.getOrDefault(false) }
    }

    private companion object {
        val COUNTDOWN = booleanPreferencesKey("countdown")
        val DND = booleanPreferencesKey("dnd")
        val GRAYSCALE = booleanPreferencesKey("grayscale")
        val SKIPPED = stringSetPreferencesKey("skipped")
        val STARTED = stringSetPreferencesKey("started")
    }
}
