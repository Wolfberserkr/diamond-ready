package com.wolfberserkr.huginn.core.health

import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.WeighIn
import java.time.Instant
import java.time.ZoneId
import kotlin.math.round

private val ARUBA: ZoneId = ZoneId.of("America/Aruba")

/** First-sync lookback used by the Health Connect reader when there is no `lastSync` yet. */
const val FIRST_SYNC_LOOKBACK_DAYS = 30L

private const val MIN_KG = 40.0
private const val MAX_KG = 250.0

data class RawWeight(val time: Instant, val kg: Double)

enum class HcStatus { READY, NO_PERMISSION, NOT_INSTALLED }

data class WeighInSheetState(val showSync: Boolean, val showTyped: Boolean = true)

/** Sync is offered unless Health Connect is not installed; the typed field is always available. */
fun weighInSheetState(status: HcStatus): WeighInSheetState = WeighInSheetState(showSync = status != HcStatus.NOT_INSTALLED)

private fun round1(kg: Double) = round(kg * 10.0) / 10.0

/** Records strictly after [lastSync], the latest record per Aruba local date, kg to 0.1, sorted by date. */
fun weighInsToUpload(records: List<RawWeight>, lastSync: Instant?): List<WeighIn> =
    records
        .filter { lastSync == null || it.time.isAfter(lastSync) }
        .groupBy { it.time.atZone(ARUBA).toLocalDate() }
        .map { (date, rs) -> WeighIn(date.toString(), round1(rs.maxBy { it.time }.kg)) }
        .sortedBy { it.date }

/** 40..250 kg inclusive, comma or dot decimal, rounded to 0.1; null otherwise. */
fun validateTypedKg(text: String): Double? {
    val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    if (!v.isFinite()) return null
    val r = round1(v)
    return if (r in MIN_KG..MAX_KG) r else null
}

/** Today's calendar date in Aruba; the backend accepts the local date within a window. */
fun typedWeighInDate(clock: () -> Instant): String = clock().atZone(ARUBA).toLocalDate().toString()

fun interface WeightReader {
    suspend fun read(since: Instant?): List<RawWeight>
}

interface LastSyncStore {
    suspend fun load(): Instant?
    suspend fun save(time: Instant)
}

/**
 * Uploads new weigh-ins when Health Connect is [HcStatus.READY]; returns the server's `added` count, 0 otherwise.
 * `lastSync` advances only after a successful upload, to the latest record time uploaded.
 */
suspend fun syncWeights(status: HcStatus, reader: WeightReader, api: HuginnApi, lastSync: LastSyncStore): Int {
    if (status != HcStatus.READY) return 0
    val last = lastSync.load()
    val records = reader.read(last)
    val fresh = records.filter { last == null || it.time.isAfter(last) }
    val uploads = weighInsToUpload(fresh, last)
    if (uploads.isEmpty()) return 0
    val added = api.uploadWeights(uploads)
    lastSync.save(fresh.maxOf { it.time })
    return added
}
