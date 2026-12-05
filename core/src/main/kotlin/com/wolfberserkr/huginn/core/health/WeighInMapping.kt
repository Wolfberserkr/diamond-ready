package com.wolfberserkr.huginn.core.health

import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.WeighIn
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.round

private val ARUBA: ZoneId = ZoneId.of("America/Aruba")

/** One-time Health Connect history import once history access is granted (the server's `maxPastDays`). */
const val HISTORY_BACKFILL_DAYS = 400L

/** Whether the one-time history import has run. */
interface BackfillFlag {
    suspend fun done(): Boolean
    suspend fun markDone()
}

/** First-sync lookback used by the Health Connect reader when there is no `lastSync` yet. */
const val FIRST_SYNC_LOOKBACK_DAYS = 30L

private const val MIN_KG = 40.0
private const val MAX_KG = 250.0

/** Backend bounds (`weights.minKg/maxKg` in the huginn config); one record outside them 400s the whole batch. */
const val WEIGHTS_MIN_KG = 20.0
const val WEIGHTS_MAX_KG = 400.0

private val TYPED_KG = Regex("^\\d{2,3}([.,]\\d{1,2})?$")

data class RawWeight(val time: Instant, val kg: Double)

/** NO_BACKGROUND: weight is readable in the foreground but background read is available and not granted. */
enum class HcStatus { READY, NO_BACKGROUND, NO_PERMISSION, NOT_INSTALLED }

data class WeighInSheetState(val showSync: Boolean, val showTyped: Boolean = true, val showBackgroundPrompt: Boolean = false)

/** Sync is offered unless Health Connect is not installed; the typed field is always available. */
fun weighInSheetState(status: HcStatus): WeighInSheetState = WeighInSheetState(
    showSync = status != HcStatus.NOT_INSTALLED,
    showBackgroundPrompt = status == HcStatus.NO_BACKGROUND,
)

private fun round1(kg: Double) = round(kg * 10.0) / 10.0

/** Records strictly after [lastSync], the latest record per Aruba local date, kg to 0.1, sorted by date. */
fun weighInsToUpload(records: List<RawWeight>, lastSync: Instant?): List<WeighIn> =
    records
        .filter { (lastSync == null || it.time.isAfter(lastSync)) && it.kg.isFinite() && it.kg in WEIGHTS_MIN_KG..WEIGHTS_MAX_KG }
        .groupBy { it.time.atZone(ARUBA).toLocalDate() }
        .map { (date, rs) -> WeighIn(date.toString(), round1(rs.maxBy { it.time }.kg)) }
        .sortedBy { it.date }

/** 40..250 kg inclusive, comma or dot decimal, rounded to 0.1; null otherwise. */
fun validateTypedKg(text: String): Double? {
    val t = text.trim()
    if (!TYPED_KG.matches(t)) return null
    val v = t.replace(',', '.').toDouble()
    val r = round1(v)
    return if (r in MIN_KG..MAX_KG) r else null
}

/** The server skips a date that already has a weigh-in, so `added == 0` means nothing was stored. */
fun typedSaveMessage(added: Int): String =
    if (added > 0) "Added $added weigh-in${if (added == 1) "" else "s"}" else "Today already has a weigh-in, not changed"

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
 * Uploads new weigh-ins when Health Connect is [HcStatus.READY] or [HcStatus.NO_BACKGROUND] (foreground reads work); returns the server's `added` count, 0 otherwise.
 * `lastSync` advances only after a successful upload, to the latest record time uploaded.
 *
 * History import: when [historyGranted] and [backfill] has not run, reads [HISTORY_BACKFILL_DAYS] back and uploads
 * everything read (the server skips dates it already has), then marks the backfill done, even when nothing was read.
 * A failed upload leaves it not done, so the next sync retries.
 */
suspend fun syncWeights(
    status: HcStatus,
    reader: WeightReader,
    api: HuginnApi,
    lastSync: LastSyncStore,
    historyGranted: Boolean = false,
    backfill: BackfillFlag? = null,
    now: () -> Instant = Instant::now,
): Int {
    if (status != HcStatus.READY && status != HcStatus.NO_BACKGROUND) return 0
    val last = lastSync.load()
    val backfilling = historyGranted && backfill != null && !backfill.done()
    val records = reader.read(if (backfilling) now().minus(Duration.ofDays(HISTORY_BACKFILL_DAYS)) else last)
    val fresh = if (backfilling) records else records.filter { last == null || it.time.isAfter(last) }
    val uploads = weighInsToUpload(fresh, if (backfilling) null else last)
    val added = if (uploads.isEmpty()) 0 else api.uploadWeights(uploads)
    if (uploads.isNotEmpty()) {
        val newest = fresh.maxOf { it.time }
        if (last == null || newest.isAfter(last)) lastSync.save(newest)
    }
    if (backfilling) backfill!!.markDone()
    return added
}
