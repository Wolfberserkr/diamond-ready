package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnAuthException
import com.wolfberserkr.huginn.core.data.Repository
import kotlinx.coroutines.CancellationException

enum class RefreshOutcome { OK, OFFLINE, SIGNED_OUT }

/** Persists the `sendAfter` cursor of the last event already notified. */
interface MarkStore {
    suspend fun load(): String?
    suspend fun save(mark: String)
}

/** Uploads new Health Connect weigh-ins (Task 7); returns how many were uploaded. */
interface WeightSync {
    suspend fun sync(): Int
}

class RefreshDeps(
    val api: HuginnApi,
    val repo: Repository,
    val weightSync: WeightSync,
    val marks: MarkStore,
    val updateWidgets: suspend (signedOut: Boolean) -> Unit,
    val notify: suspend (List<EventRow>) -> Unit,
)

private fun Throwable.isAuth() = this is HuginnAuthException

/**
 * One background refresh. Never throws except [CancellationException], so WorkManager does not retry in a loop.
 * Widgets are redrawn on every outcome; nothing is notified unless the refresh succeeded.
 */
suspend fun runRefresh(deps: RefreshDeps): RefreshOutcome {
    val signedIn = try {
        deps.api.isSignedIn()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isAuth()) false else return finish(deps, false, RefreshOutcome.OFFLINE)
    }
    if (!signedIn) return finish(deps, true, RefreshOutcome.SIGNED_OUT)

    try {
        deps.weightSync.sync()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // a failed weight upload must not block the refresh
    }

    val refreshed = deps.repo.refresh()
    refreshed.exceptionOrNull()?.let { e ->
        return if (e.isAuth()) finish(deps, true, RefreshOutcome.SIGNED_OUT) else finish(deps, false, RefreshOutcome.OFFLINE)
    }
    safeWidgets(deps, false)

    try {
        val mark = deps.marks.load()
        val events = deps.api.eventsSince(mark)
        val fresh = newEvents(events, mark)
        if (fresh.isNotEmpty()) deps.notify(fresh)
        // With no mark yet, adopt the newest event without notifying; later events are then caught.
        val newMark = maxSendAfter(events)
        if (newMark != null && (mark == null || fresh.isNotEmpty())) deps.marks.save(newMark)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return if (e.isAuth()) finish(deps, true, RefreshOutcome.SIGNED_OUT) else RefreshOutcome.OFFLINE
    }
    return RefreshOutcome.OK
}

private suspend fun finish(deps: RefreshDeps, signedOut: Boolean, outcome: RefreshOutcome): RefreshOutcome {
    safeWidgets(deps, signedOut)
    return outcome
}

private suspend fun safeWidgets(deps: RefreshDeps, signedOut: Boolean) {
    try {
        deps.updateWidgets(signedOut)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // widget redraw is best effort
    }
}
