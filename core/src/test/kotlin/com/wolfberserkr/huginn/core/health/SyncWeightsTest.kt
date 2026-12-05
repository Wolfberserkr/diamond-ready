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
}
