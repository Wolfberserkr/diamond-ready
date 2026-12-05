package com.wolfberserkr.huginn

import android.app.Application
import android.content.Context
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.data.DataStoreSnapshotStore
import com.wolfberserkr.huginn.data.SupabaseHuginnApi
import com.wolfberserkr.huginn.health.HealthConnectWeightSync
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

    /** Outlives screens, so a save/compute/refresh started from a sheet survives the sheet being dismissed. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var weightSync: HealthConnectWeightSync
        private set

    fun init(context: Context) {
        if (::api.isInitialized) return
        api = SupabaseHuginnApi()
        repository = Repository(api, DataStoreSnapshotStore(context)) { System.currentTimeMillis() }
        weightSync = HealthConnectWeightSync(context, api)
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
            }
        }
    }
}
