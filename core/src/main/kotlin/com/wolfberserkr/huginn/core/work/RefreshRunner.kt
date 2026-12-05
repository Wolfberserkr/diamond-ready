package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.AuthGate
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnAuthException
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.core.data.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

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
    /** Epoch millis; the baseline mark of a first run is at least "now". */
    val clock: () -> Long = System::currentTimeMillis,
    val signedInTimeoutMs: Long = 10_000L,
    /** Raised on a SIGNED_OUT outcome before the widget redraw, so the widget (and the app) show "Sign in". */
    val authGate: AuthGate? = null,
)

private fun Throwable.isAuth() = this is HuginnAuthException

/**
 * One background refresh. Never throws except [CancellationException], so WorkManager does not retry in a loop.
 * Widgets are redrawn on every outcome; nothing is notified unless the refresh succeeded.
 */
suspend fun runRefresh(deps: RefreshDeps): RefreshOutcome {
    // A session that is still loading or refreshing (UNKNOWN, or slower than the timeout) is not a sign-out:
    // keep the cache and retry next period. Only a definite SIGNED_OUT asks the owner to sign in.
    val session = try {
        withTimeoutOrNull(deps.signedInTimeoutMs) { deps.api.sessionState() } ?: SessionState.UNKNOWN
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isAuth()) SessionState.SIGNED_OUT else SessionState.UNKNOWN
    }
    when (session) {
        SessionState.SIGNED_OUT -> return finish(deps, true, RefreshOutcome.SIGNED_OUT)
        SessionState.UNKNOWN -> return finish(deps, false, RefreshOutcome.OFFLINE)
        SessionState.SIGNED_IN -> Unit
    }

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
        if (fresh.isNotEmpty()) notifyAll(deps, fresh)
        if (mark == null) {
            // First run: baseline = max(now, newest event) so nothing old floods the phone and later events are caught.
            val now = deps.clock()
            val newest = maxSendAfter(events)
            val newestMs = newest?.let(::instantMillis)
            deps.marks.save(if (newest != null && newestMs != null && newestMs >= now) newest else Instant.ofEpochMilli(now).toString())
        } else if (fresh.isNotEmpty()) {
            maxSendAfter(events)?.let { deps.marks.save(it) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return if (e.isAuth()) finish(deps, true, RefreshOutcome.SIGNED_OUT) else RefreshOutcome.OFFLINE
    }
    return RefreshOutcome.OK
}

private suspend fun finish(deps: RefreshDeps, signedOut: Boolean, outcome: RefreshOutcome): RefreshOutcome {
    if (signedOut) deps.authGate?.markSignedOut()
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

/** Notifies the batch; if that throws, retries one event at a time so a single bad event is skipped, not all of them. */
private suspend fun notifyAll(deps: RefreshDeps, fresh: List<EventRow>) {
    try {
        deps.notify(fresh)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (fresh.size == 1) return
        for (event in fresh) {
            try {
                deps.notify(listOf(event))
            } catch (c: CancellationException) {
                throw c
            } catch (ignored: Exception) {
            }
        }
    }
}
