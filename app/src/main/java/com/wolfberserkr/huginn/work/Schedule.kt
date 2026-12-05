package com.wolfberserkr.huginn.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object Schedule {
    const val UNIQUE_NAME = "huginn-refresh"

    /**
     * Enqueues the hourly refresh. UPDATE (WorkManager 2.8+) applies a changed interval or constraints to an
     * existing install without resetting its schedule; KEEP would never apply them.
     */
    fun enqueue(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(60, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
