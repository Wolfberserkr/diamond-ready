package com.wolfberserkr.huginn

import android.app.Application
import android.content.Context
import com.wolfberserkr.huginn.core.data.AuthGate
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.data.DataStoreSnapshotStore
import com.wolfberserkr.huginn.data.SupabaseHuginnApi
import com.wolfberserkr.huginn.health.HealthConnectWeightSync
import com.wolfberserkr.huginn.sleep.SleepScheduler
import com.wolfberserkr.huginn.widget.HuginnWidget
import com.wolfberserkr.huginn.work.Schedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch

/** Hand-wired singletons (no DI framework). Initialised once from [HuginnApp.onCreate]. */
object AppGraph {
    lateinit var api: HuginnApi
        private set
    lateinit var repository: Repository
        private set

    /**
     * "The session is gone" signal: [MainActivity]'s Root shows the login screen while it is raised, and the widget
     * shows "Sign in". Raised by the API (server rejected the session, supabase-kt signed out) and by a SIGNED_OUT
     * background refresh; cleared by a fresh sign-in.
     */
    val authGate = AuthGate()

    /** Outlives screens, so a save/compute/refresh started from a sheet survives the sheet being dismissed. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var weightSync: HealthConnectWeightSync
        private set

    fun init(context: Context) {
        if (::api.isInitialized) return
        api = SupabaseHuginnApi(authGate)
        weightSync = HealthConnectWeightSync(context, api)
        repository = Repository(api, DataStoreSnapshotStore(context), weightSync) { System.currentTimeMillis() }
    }
}

class HuginnApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        Schedule.enqueue(this)
        // Redraw the widget whenever a new snapshot lands (app refresh, ticks, the Task 6 worker).
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            AppGraph.repository.snapshot.drop(1).collect {
                try {
                    HuginnWidget().updateAll(this@HuginnApp)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // widget redraw is best effort
                }
                // A new plan or roster moves the sleep alarms and the next-shift widget.
                SleepScheduler.reschedule(this@HuginnApp)
            }
        }
        // At start, from the cached plan: restores alarms lost to a force stop or a revoked exact-alarm permission.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { SleepScheduler.reschedule(this@HuginnApp) }
        // Sign-out (or a fresh sign-in) flips the widget between "Sign in to Huginn" and the snapshot.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            AppGraph.authGate.signedOut.drop(1).collect {
                try {
                    HuginnWidget().updateAll(this@HuginnApp)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // widget redraw is best effort
                }
            }
        }
    }
}
