package com.wolfberserkr.huginn.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class Repository(
    private val api: HuginnApi,
    private val store: SnapshotStore,
    private val bodyFat: BodyFatSource? = null,
    private val clock: () -> Long,
) {
    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    /** Loads the persisted snapshot into [snapshot] (if nothing newer is there yet) and returns it. */
    suspend fun loadCached(): Snapshot? {
        val cached = store.load()
        if (_snapshot.value == null) _snapshot.value = cached
        return _snapshot.value
    }

    /**
     * Fetches a fresh snapshot, persists and emits it. On failure the cache is kept: [snapshot] still holds it
     * and the failure is returned. Body fat comes from [bodyFat]; when that read is unavailable or fails, the previous
     * readings are kept so the chart does not go blank (e.g. a background refresh without background permission).
     */
    suspend fun refresh(): Result<Snapshot> = try {
        val fetched = api.fetchSnapshot()
        val fat = readBodyFat() ?: previousBodyFat()
        // A failed ledger read (null) keeps the previous ledger, so the stat sheets never present "no XP" as fact.
        val xp = fetched.xp ?: previous()?.xp
        // Plans, shifts and ride weather follow the same rule: a failed read keeps what we had, so alarms aren't dropped.
        val fresh = fetched.copy(
            fetchedAt = clock(), bodyFat = fat, xp = xp,
            plans = fetched.plans ?: previous()?.plans, shifts = fetched.shifts ?: previous()?.shifts,
            ride = fetched.ride ?: previous()?.ride, insights = fetched.insights ?: previous()?.insights,
            // Sleipnir: the same rule, so a flaky read never blanks the plan, rides, load chart or settings.
            week = fetched.week ?: previous()?.week, rides = fetched.rides ?: previous()?.rides,
            load = fetched.load ?: previous()?.load, prefs = fetched.prefs ?: previous()?.prefs,
            // Per source: one failed sync-time read keeps that source's last time instead of showing "never".
            sync = fetched.sync?.let { f ->
                val p = previous()?.sync
                SyncTimes(garmin = f.garmin ?: p?.garmin, strava = f.strava ?: p?.strava, jarvis = f.jarvis ?: p?.jarvis)
            } ?: previous()?.sync,
        )
        try {
            store.save(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            System.err.println("Huginn: snapshot save failed: $e") // cache write must not hide a good fetch
        }
        _snapshot.value = fresh
        Result.success(fresh)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        runCatching { loadCached() }
        Result.failure(e)
    }

    private suspend fun readBodyFat(): List<BodyFatPoint>? = try {
        bodyFat?.read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        System.err.println("Huginn: body fat read failed: $e")
        null
    }

    private suspend fun previousBodyFat(): List<BodyFatPoint> {
        if (bodyFat == null) return emptyList()
        return previous()?.bodyFat ?: emptyList()
    }

    /** The snapshot in memory, else the stored one; null when neither is there or the store fails. */
    private suspend fun previous(): Snapshot? = _snapshot.value ?: try {
        store.load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * Replaces [Snapshot.today] (and the [Snapshot.history] entry with the same `localDate`) with [day], emits and
     * persists it. A day not in history yet (a tick across the rollover) is prepended, keeping history newest first.
     * As with [refresh], a failed save must not lose the emit. No-op when nothing is loaded yet.
     */
    suspend fun replaceToday(day: DayRow) {
        val cur = _snapshot.value ?: return
        val history = if (cur.history.any { it.localDate == day.localDate }) {
            cur.history.map { if (it.localDate == day.localDate) day else it }
        } else {
            listOf(day) + cur.history
        }
        val next = cur.copy(today = day, history = history)
        _snapshot.value = next
        try {
            store.save(next)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            System.err.println("Huginn: snapshot save failed: $e")
        }
    }

    /** "as of HH:MM" in the Aruba timezone, regardless of the device timezone. */
    fun asOfLabel(s: Snapshot): String =
        "as of " + LABEL_FORMAT.format(Instant.ofEpochMilli(s.fetchedAt).atZone(ARUBA))

    private companion object {
        val ARUBA: ZoneId = ZoneId.of("America/Aruba")
        val LABEL_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
