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
     * and the failure is returned.
     */
    suspend fun refresh(): Result<Snapshot> = try {
        val fresh = api.fetchSnapshot().copy(fetchedAt = clock())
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
