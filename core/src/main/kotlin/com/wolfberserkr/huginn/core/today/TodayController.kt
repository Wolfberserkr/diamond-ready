package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnOfflineException
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.core.work.WeightSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TodayState(val day: DayRow?, val asOf: String?, val pending: Set<String>, val error: String?)

/**
 * Today screen logic. [TodayState.day] derives from [Repository.snapshot] with optimistic checklist overrides on top.
 * Taps on `weigh` group items do not call the API; they invoke [onWeigh] (the weigh-in sheet).
 */
class TodayController(
    private val repo: Repository,
    private val api: HuginnApi,
    private val scope: CoroutineScope,
    /** Foreground weigh-in sync run before each refresh (covers devices without background Health Connect reads). */
    private val weightSync: WeightSync? = null,
    private val onWeigh: () -> Unit = {},
) {
    /** [overrides] are optimistic flips for the day [overridesDay]; they never apply to another day's checklist. */
    private data class Local(
        val overrides: Map<String, Boolean> = emptyMap(),
        val overridesDay: String? = null,
        val pending: Set<String> = emptySet(),
        val error: String? = null,
    )

    private val local = MutableStateFlow(Local())

    val state: StateFlow<TodayState> = combine(repo.snapshot, local) { snap, l ->
        val day = snap?.today?.let { d ->
            if (l.overrides.isEmpty() || l.overridesDay != d.localDate) d
            else d.copy(checklist = d.checklist.map { i -> l.overrides[i.id]?.let { i.copy(done = it) } ?: i })
        }
        TodayState(day, snap?.let(repo::asOfLabel), l.pending, l.error)
    }.stateIn(scope, SharingStarted.Eagerly, TodayState(null, null, emptySet(), null))

    init {
        // A new day (wake-to-wake rollover) drops any optimistic flips left over from the previous one.
        scope.launch {
            repo.snapshot.collect { snap ->
                val date = snap?.today?.localDate ?: return@collect
                local.update { l -> if (l.overridesDay != null && l.overridesDay != date) l.copy(overrides = emptyMap(), overridesDay = null) else l }
            }
        }
    }

    fun onTick(itemId: String) {
        val today = state.value.day ?: return
        val item = today.checklist.firstOrNull { it.id == itemId } ?: return
        if (item.group == "weigh") { onWeigh(); return }
        if (!item.tappable) return
        // Atomic claim: a second tap while one is in flight is ignored (exactly one API call per item).
        var claimed = false
        local.update { l ->
            claimed = itemId !in l.pending
            if (!claimed) return@update l
            val kept = if (l.overridesDay == today.localDate) l.overrides else emptyMap()
            l.copy(overrides = kept + (itemId to !item.done), overridesDay = today.localDate, pending = l.pending + itemId, error = null)
        }
        if (!claimed) return
        val target = !item.done
        scope.launch {
            try {
                val row = api.tick(itemId, target)
                if (row != null) {
                    repo.replaceToday(row)
                    local.update { it.copy(overrides = it.overrides - itemId, pending = it.pending - itemId) }
                } else {
                    // Server has no row: keep the optimistic flip until a fresh snapshot confirms it.
                    local.update { it.copy(pending = it.pending - itemId) }
                    if (repo.refresh().isSuccess) local.update { it.copy(overrides = it.overrides - itemId) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = if (e is HuginnOfflineException) "No connection. The tick was not saved." else e.message ?: e.toString()
                local.update { it.copy(overrides = it.overrides - itemId, pending = it.pending - itemId, error = error) }
            }
        }
    }

    /** `compute` then a snapshot refresh. The returned [Job] completes when both are done (drives the pull-to-refresh spinner). */
    fun refresh(): Job = scope.launch {
        local.update { it.copy(error = null) }
        try {
            weightSync?.sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // best effort; the hourly worker retries
        }
        try {
            api.compute()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            local.update { it.copy(error = refreshError(e)) }
        }
        repo.refresh().onFailure { e -> local.update { it.copy(error = refreshError(e)) } }
    }

    fun clearError() = local.update { it.copy(error = null) }

    /** Offline in plain words, with when the shown data was saved; any other failure keeps its own message. */
    private fun refreshError(e: Throwable): String {
        if (e !is HuginnOfflineException) return e.message ?: e.toString()
        val saved = repo.snapshot.value?.let { "Showing what was saved ${repo.asOfLabel(it)}." } ?: "Nothing is saved on this phone yet."
        return "No connection. $saved"
    }
}
