package com.wolfberserkr.huginn.core.health

import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.WeighIn
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class SyncWeightsTest {
    private class Store(var value: Instant? = null) : LastSyncStore {
        override suspend fun load() = value
        override suspend fun save(time: Instant) { value = time }
    }

    private class Reader(val records: List<RawWeight>) : WeightReader {
        var calls = 0
        var since: Instant? = null
        override suspend fun read(since: Instant?): List<RawWeight> { calls++; this.since = since; return records }
    }

    private class Api(val uploaded: MutableList<WeighIn>, val fail: Boolean = false) : HuginnApi {
        override suspend fun uploadWeights(weighIns: List<WeighIn>): Int {
            if (fail) throw IllegalStateException("boom")
            uploaded += weighIns
            return weighIns.size
        }
        override suspend fun signIn(email: String, password: String) = TODO()
        override suspend fun sessionState() = TODO()
        override suspend fun fetchSnapshot(days: Int) = TODO()
        override suspend fun eventsSince(after: String?) = TODO()
        override suspend fun tick(itemId: String, done: Boolean) = TODO()
        override suspend fun compute() = TODO()
    }

    private fun api(uploaded: MutableList<WeighIn>, fail: Boolean = false): HuginnApi = Api(uploaded, fail)

    private val recs = listOf(
        RawWeight(Instant.parse("2026-12-04T11:00:00Z"), 98.0),
        RawWeight(Instant.parse("2026-12-05T11:00:00Z"), 97.5),
    )

    @Test fun notInstalledReturnsZeroWithoutReadingOrThrowing() = runBlocking {
        val reader = Reader(recs); val up = mutableListOf<WeighIn>(); val store = Store()
        assertEquals(0, syncWeights(HcStatus.NOT_INSTALLED, reader, api(up), store))
        assertEquals(0, reader.calls); assertEquals(emptyList(), up); assertNull(store.value)
    }

    @Test fun noPermissionReturnsZero() = runBlocking {
        val reader = Reader(recs); val up = mutableListOf<WeighIn>()
        assertEquals(0, syncWeights(HcStatus.NO_PERMISSION, reader, api(up), Store()))
        assertEquals(0, reader.calls)
    }

    @Test fun readyUploadsAndAdvancesLastSyncToLatestRecord() = runBlocking {
        val up = mutableListOf<WeighIn>(); val store = Store()
        assertEquals(2, syncWeights(HcStatus.READY, Reader(recs), api(up), store))
        assertEquals(listOf(WeighIn("2026-12-04", 98.0), WeighIn("2026-12-05", 97.5)), up)
        assertEquals(Instant.parse("2026-12-05T11:00:00Z"), store.value)
    }

    @Test fun failedUploadDoesNotAdvanceLastSync() = runBlocking {
        val store = Store(Instant.parse("2026-12-01T00:00:00Z"))
        assertFailsWith<IllegalStateException> { syncWeights(HcStatus.READY, Reader(recs), api(mutableListOf(), fail = true), store) }
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), store.value)
    }

    @Test fun passesLastSyncToReader() = runBlocking {
        val reader = Reader(emptyList()); val last = Instant.parse("2026-12-01T00:00:00Z")
        assertEquals(0, syncWeights(HcStatus.READY, reader, api(mutableListOf()), Store(last)))
        assertEquals(last, reader.since)
    }

    @Test fun noBackgroundStillSyncsInForeground() = runBlocking {
        val up = mutableListOf<WeighIn>()
        assertEquals(2, syncWeights(HcStatus.NO_BACKGROUND, Reader(recs), api(up), Store()))
    }

    // ---- history backfill ----
    private class Flag(var isDone: Boolean = false) : BackfillFlag {
        var marks = 0
        override suspend fun done() = isDone
        override suspend fun markDone() { marks++; isDone = true }
    }

    private val now = Instant.parse("2026-12-05T12:00:00Z")
    private val old = RawWeight(Instant.parse("2026-01-10T11:00:00Z"), 101.0)

    @Test fun backfillReadsFourHundredDaysOnce() = runBlocking {
        val last = Instant.parse("2026-12-04T12:00:00Z")
        val store = Store(last); val flag = Flag(); val up = mutableListOf<WeighIn>()
        val reader = Reader(listOf(old) + recs)
        syncWeights(HcStatus.READY, reader, api(up), store, historyGranted = true, backfill = flag) { now }
        assertEquals(now.minus(java.time.Duration.ofDays(HISTORY_BACKFILL_DAYS)), reader.since)
        assertEquals(listOf(WeighIn("2026-01-10", 101.0), WeighIn("2026-12-04", 98.0), WeighIn("2026-12-05", 97.5)), up)
        assertEquals(1, flag.marks)
        assertEquals(Instant.parse("2026-12-05T11:00:00Z"), store.value)
        syncWeights(HcStatus.READY, reader, api(up), store, historyGranted = true, backfill = flag) { now }
        assertEquals(Instant.parse("2026-12-05T11:00:00Z"), reader.since)
        assertEquals(1, flag.marks)
    }

    @Test fun backfillNeedsHistoryGrant() = runBlocking {
        val last = Instant.parse("2026-12-01T00:00:00Z"); val flag = Flag(); val reader = Reader(emptyList())
        syncWeights(HcStatus.READY, reader, api(mutableListOf()), Store(last), historyGranted = false, backfill = flag) { now }
        assertEquals(last, reader.since)
        assertEquals(0, flag.marks)
    }

    @Test fun backfillMarkedDoneWhenNothingNew() = runBlocking {
        val flag = Flag(); val up = mutableListOf<WeighIn>()
        assertEquals(0, syncWeights(HcStatus.READY, Reader(emptyList()), api(up), Store(), historyGranted = true, backfill = flag) { now })
        assertEquals(1, flag.marks)
        assertEquals(emptyList(), up)
    }

    @Test fun failedBackfillUploadIsRetried() = runBlocking {
        val flag = Flag()
        assertFailsWith<IllegalStateException> {
            syncWeights(HcStatus.READY, Reader(recs), api(mutableListOf(), fail = true), Store(), historyGranted = true, backfill = flag) { now }
        }
        assertEquals(0, flag.marks)
    }
}
