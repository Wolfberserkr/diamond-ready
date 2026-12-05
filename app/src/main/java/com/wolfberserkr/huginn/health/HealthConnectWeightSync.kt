package com.wolfberserkr.huginn.health

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.wolfberserkr.huginn.core.data.BodyFatPoint
import com.wolfberserkr.huginn.core.data.BodyFatSource
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.health.BackfillFlag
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
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.round

private val Context.healthDataStore by preferencesDataStore(name = "huginn_health_sync")

/** Whether the one-time weight history import has run. */
class DataStoreBackfillFlag(context: Context) : BackfillFlag {
    private val dataStore = context.applicationContext.healthDataStore

    override suspend fun done(): Boolean = dataStore.data.first()[KEY] == true

    override suspend fun markDone() {
        dataStore.edit { it[KEY] = true }
    }

    private companion object {
        val KEY = booleanPreferencesKey("history_backfill_done")
    }
}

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

/** Reads [BodyFatRecord]s from [from] to now, one per Aruba local date (the latest that day), percent to 0.1. */
private suspend fun readBodyFat(client: HealthConnectClient, from: Instant): List<BodyFatPoint> {
    val now = Instant.now()
    val out = mutableListOf<BodyFatRecord>()
    var pageToken: String? = null
    do {
        val response = client.readRecords(
            ReadRecordsRequest(
                recordType = BodyFatRecord::class,
                timeRangeFilter = TimeRangeFilter.between(from, now.plusSeconds(60)),
                pageToken = pageToken,
            ),
        )
        out += response.records
        pageToken = response.pageToken
    } while (pageToken != null)
    return out
        .filter { it.percentage.value.isFinite() }
        .groupBy { it.time.atZone(ARUBA).toLocalDate() }
        .map { (date, rs) -> BodyFatPoint(date.toString(), round(rs.maxBy { it.time }.percentage.value * 10.0) / 10.0) }
        .sortedBy { it.date }
}

private val ARUBA: ZoneId = ZoneId.of("America/Aruba")

/** How far back the Trends body-fat chart reads (the app fetches 90 days). */
private const val BODY_FAT_DAYS = 90L

class HealthConnectWeightSync(
    context: Context,
    private val api: HuginnApi,
    private val lastSync: LastSyncStore = DataStoreLastSyncStore(context),
    private val backfill: BackfillFlag = DataStoreBackfillFlag(context),
) : WeightSync, BodyFatSource {
    private val appContext = context.applicationContext

    private fun client(): HealthConnectClient? =
        if (HealthConnectClient.getSdkStatus(appContext) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(appContext)
        } else {
            null
        }

    private fun backgroundReadAvailable(client: HealthConnectClient): Boolean =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    private fun historyReadAvailable(client: HealthConnectClient): Boolean =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    /** What to ask Health Connect for, all at once: weight and body fat, plus background and history read where available. */
    suspend fun permissionsToRequest(): Set<String> {
        val base = setOf(HealthPermissions.WEIGHT, HealthPermissions.BODY_FAT)
        val client = client() ?: return base
        return buildSet {
            addAll(base)
            if (backgroundReadAvailable(client)) add(HealthPermissions.BACKGROUND)
            if (historyReadAvailable(client)) add(HealthPermissions.HISTORY)
        }
    }

    /** Granted permissions, or empty when Health Connect is missing or the lookup fails. */
    private suspend fun granted(client: HealthConnectClient): Set<String> = try {
        client.permissionController.getGrantedPermissions()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptySet()
    }

    /** Whether the body-fat read is granted; null when Health Connect is unavailable (nothing to ask). */
    suspend fun bodyFatAllowed(): Boolean? {
        val client = client() ?: return null
        return HealthPermissions.BODY_FAT in granted(client)
    }

    /** Body fat for the last 90 days; null when Health Connect is missing, the read is not granted or is denied. */
    override suspend fun read(): List<BodyFatPoint>? {
        val client = client() ?: return null
        if (HealthPermissions.BODY_FAT !in granted(client)) return null
        return try {
            readBodyFat(client, Instant.now().minus(BODY_FAT_DAYS, ChronoUnit.DAYS))
        } catch (e: SecurityException) {
            Log.w("HealthConnectWeightSync", "Health Connect body fat read denied", e)
            null
        }
    }

    /** Suspends because the granted-permission lookup does. Never throws except on cancellation. */
    suspend fun availability(): HcStatus {
        val client = client() ?: return HcStatus.NOT_INSTALLED
        return try {
            val granted = client.permissionController.getGrantedPermissions()
            when {
                HealthPermissions.WEIGHT !in granted -> HcStatus.NO_PERMISSION
                HealthPermissions.BACKGROUND !in granted && backgroundReadAvailable(client) -> HcStatus.NO_BACKGROUND
                else -> HcStatus.READY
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
            val history = HealthPermissions.HISTORY in granted(client)
            syncWeights(status, HealthConnectReader(client), api, lastSync, historyGranted = history, backfill = backfill)
        } catch (e: SecurityException) {
            Log.w("HealthConnectWeightSync", "Health Connect read denied (status=$status)", e)
            0
        }
    }
}
