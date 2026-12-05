package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.HuginnApi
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
    private data class Local(val overrides: Map<String, Boolean> = emptyMap(), val pending: Set<String> = emptySet(), val error: String? = null)

    private val local = MutableStateFlow(Local())

    val state: StateFlow<TodayState> = combine(repo.snapshot, local) { snap, l ->
        val day = snap?.today?.let { d ->
            if (l.overrides.isEmpty()) d
            else d.copy(checklist = d.checklist.map { i -> l.overrides[i.id]?.let { i.copy(done = it) } ?: i })
        }
        TodayState(day, snap?.let(repo::asOfLabel), l.pending, l.error)
    }.stateIn(scope, SharingStarted.Eagerly, TodayState(null, null, emptySet(), null))

    fun onTick(itemId: String) {
        val item = state.value.day?.checklist?.firstOrNull { it.id == itemId } ?: return
        if (item.group == "weigh") { onWeigh(); return }
        if (!item.tappable) return
        // Atomic claim: a second tap while one is in flight is ignored (exactly one API call per item).
        var claimed = false
        local.update { l ->
            claimed = itemId !in l.pending
            if (claimed) l.copy(overrides = l.overrides + (itemId to !item.done), pending = l.pending + itemId, error = null) else l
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
                local.update { it.copy(overrides = it.overrides - itemId, pending = it.pending - itemId, error = e.message ?: e.toString()) }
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
            local.update { it.copy(error = e.message ?: e.toString()) }
        }
        repo.refresh().onFailure { e -> local.update { it.copy(error = e.message ?: e.toString()) } }
    }

    fun clearError() = local.update { it.copy(error = null) }
}
