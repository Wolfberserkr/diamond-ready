package com.wolfberserkr.huginn.health

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.health.FIRST_SYNC_LOOKBACK_DAYS
import com.wolfberserkr.huginn.core.health.HcStatus
import com.wolfberserkr.huginn.core.health.LastSyncStore
import com.wolfberserkr.huginn.core.health.RawWeight
import com.wolfberserkr.huginn.core.health.WeightReader
import com.wolfberserkr.huginn.core.health.syncWeights
import com.wolfberserkr.huginn.core.work.WeightSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.temporal.ChronoUnit

private val Context.healthDataStore by preferencesDataStore(name = "huginn_health_sync")

/** Persists the time of the latest weigh-in already uploaded. */
class DataStoreLastSyncStore(context: Context) : LastSyncStore {
    private val dataStore = context.applicationContext.healthDataStore

    override suspend fun load(): Instant? = dataStore.data.first()[KEY]?.let(Instant::ofEpochMilli)

    override suspend fun save(time: Instant) {
        dataStore.edit { it[KEY] = time.toEpochMilli() }
    }

    private companion object {
        val KEY = longPreferencesKey("last_sync_epoch_ms")
    }
}

/** Reads [WeightRecord]s from Health Connect. [since] null means the first sync: look back 30 days. */
private class HealthConnectReader(private val client: HealthConnectClient) : WeightReader {
    override suspend fun read(since: Instant?): List<RawWeight> {
        val now = Instant.now()
        val from = since ?: now.minus(FIRST_SYNC_LOOKBACK_DAYS, ChronoUnit.DAYS)
        val out = mutableListOf<RawWeight>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(from, now.plusSeconds(60)),
                    pageToken = pageToken,
                ),
            )
            response.records.mapTo(out) { RawWeight(it.time, it.weight.inKilograms) }
            pageToken = response.pageToken
        } while (pageToken != null)
        return out
    }
}

class HealthConnectWeightSync(
    context: Context,
    private val api: HuginnApi,
    private val lastSync: LastSyncStore = DataStoreLastSyncStore(context),
) : WeightSync {
    private val appContext = context.applicationContext

    private fun client(): HealthConnectClient? =
        if (HealthConnectClient.getSdkStatus(appContext) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(appContext)
        } else {
            null
        }

    /** Suspends because the granted-permission lookup does. Never throws except on cancellation. */
    suspend fun availability(): HcStatus {
        val client = client() ?: return HcStatus.NOT_INSTALLED
        return try {
            if (client.permissionController.getGrantedPermissions().containsAll(HealthPermissions.PERMISSIONS)) {
                HcStatus.READY
            } else {
                HcStatus.NO_PERMISSION
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HcStatus.NOT_INSTALLED
        }
    }

    /** 0 when Health Connect is unavailable or permission is missing (including a revoked or background-denied read). */
    override suspend fun sync(): Int {
        val status = availability()
        val client = client() ?: return 0
        return try {
            syncWeights(status, HealthConnectReader(client), api, lastSync)
        } catch (e: SecurityException) {
            0
        }
    }
}
