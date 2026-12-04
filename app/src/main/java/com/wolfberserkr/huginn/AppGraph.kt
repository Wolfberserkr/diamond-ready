package com.wolfberserkr.huginn

import android.app.Application
import android.content.Context
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.data.DataStoreSnapshotStore
import com.wolfberserkr.huginn.data.SupabaseHuginnApi

/** Hand-wired singletons (no DI framework). Initialised once from [HuginnApp.onCreate]. */
object AppGraph {
    lateinit var api: HuginnApi
        private set
    lateinit var repository: Repository
        private set

    fun init(context: Context) {
        if (::api.isInitialized) return
        api = SupabaseHuginnApi()
        repository = Repository(api, DataStoreSnapshotStore(context)) { System.currentTimeMillis() }
    }
}

class HuginnApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
