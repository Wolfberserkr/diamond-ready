package com.wolfberserkr.huginn.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Redraws the snapshot widgets (Huginn and Huginn stats). Each is best effort: one failing does not stop the other. */
suspend fun updateWidgets(context: Context) {
    for (update in listOf<suspend () -> Unit>({ HuginnWidget().updateAll(context) }, { StatsWidget().updateAll(context) })) {
        try {
            update()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // widget redraw is best effort
        }
    }
}

/** The snapshot a widget draws (memory, else the cache) and whether to show "Sign in". */
internal suspend fun widgetState(): Pair<Snapshot?, Boolean> {
    val repo = AppGraph.repository
    val snapshot: Snapshot? = repo.snapshot.value ?: try {
        repo.loadCached()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    // "Sign in" only for a definite sign-out (no session, revoked, rejected by the server, or a SIGNED_OUT
    // background refresh, all of which raise AppGraph.authGate). Offline, refresh failure or a session still
    // loading (timeout, UNKNOWN) keep the cached snapshot, the same rule as the app's launch.
    val signedOut = try {
        AppGraph.authGate.signedOut.value ||
            (withTimeoutOrNull(3_000) { AppGraph.api.sessionState() } ?: SessionState.UNKNOWN) == SessionState.SIGNED_OUT
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false // unknown: fall back to the cache
    }
    return snapshot to signedOut
}
