package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnOfflineException
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.SnapshotStore
import com.wolfberserkr.huginn.core.data.WeighIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TodayControllerTest {
    private fun item(id: String, done: Boolean = false, tappable: Boolean = true, group: String = "fuel") =
        ChecklistItem(id, group, id, done, auto = false, tappable = tappable)

    private fun day(vararg items: ChecklistItem) =
        DayRow("2026-12-04", Readiness(80, "ready"), null, items.toList(), null)

    private class FakeApi(var snap: Snapshot) : HuginnApi {
        var tickCalls = 0
        var tickGate: CompletableDeferred<DayRow?> = CompletableDeferred()
        var computeCalls = 0
        var fetchCalls = 0
        var fetchFails = false
        var offline = false
        override suspend fun signIn(email: String, password: String) {}
        override suspend fun sessionState() = SessionState.SIGNED_IN
        override suspend fun fetchSnapshot(days: Int): Snapshot {
            fetchCalls++
            if (offline) throw HuginnOfflineException("Unable to resolve host \"example.supabase.co\"")
            if (fetchFails) throw IllegalStateException("offline")
            return snap
        }
        override suspend fun eventsSince(after: String?) = emptyList<EventRow>()
        override suspend fun tick(itemId: String, done: Boolean): DayRow? { tickCalls++; return tickGate.await() }
        override suspend fun uploadWeights(weighIns: List<WeighIn>) = 0
        override suspend fun compute() {
            computeCalls++
            if (offline) throw HuginnOfflineException("session not ready")
        }
    }

    private class MemStore : SnapshotStore {
        var saved: Snapshot? = null
        override suspend fun load() = saved
        override suspend fun save(s: Snapshot) { saved = s }
    }

    private class Fixture(val api: FakeApi, val repo: Repository, val c: TodayController, val weighs: MutableList<Unit>)

    private suspend fun TestScope.fixture(initial: DayRow): Fixture {
        val api = FakeApi(Snapshot(initial, emptyList(), listOf(initial), 0L))
        val repo = Repository(api, MemStore()) { 0L }
        repo.refresh()
        val weighs = mutableListOf<Unit>()
        val c = TodayController(repo, api, backgroundScope) { weighs.add(Unit) }
        runCurrent()
        return Fixture(api, repo, c, weighs)
    }

    @Test fun optimisticFlipThenServerRow() = runTest {
        val f = fixture(day(item("fuel:water"), item("task:x")))
        f.c.onTick("fuel:water")
        runCurrent()
        val mid = f.c.state.value
        assertTrue(mid.day!!.checklist.first { it.id == "fuel:water" }.done)
        assertEquals(setOf("fuel:water"), mid.pending)
        assertEquals(1, f.api.tickCalls)

        val server = day(item("fuel:water", done = true), item("task:x", done = true)).copy(readiness = Readiness(90, "ready"))
        f.api.tickGate.complete(server)
        runCurrent()
        val end = f.c.state.value
        assertEquals(server, end.day)
        assertTrue(end.pending.isEmpty())
        assertNull(end.error)
        assertEquals(server, f.repo.snapshot.value!!.today)
    }

    @Test fun offlineRefreshSaysSoInPlainWordsAndKeepsTheSavedDay() = runTest {
        val f = fixture(day(item("fuel:water")))
        f.api.offline = true
        f.c.refresh()
        runCurrent()
        val st = f.c.state.value
        assertEquals("No connection. Showing what was saved as of 20:00.", st.error) // fetchedAt 0 is 20:00 in Aruba
        assertEquals(day(item("fuel:water")), st.day)
    }

    @Test fun offlineTickSaysItWasNotSaved() = runTest {
        val f = fixture(day(item("fuel:water")))
        f.c.onTick("fuel:water")
        runCurrent()
        f.api.tickGate.completeExceptionally(HuginnOfflineException("network error"))
        runCurrent()
        assertEquals("No connection. The tick was not saved.", f.c.state.value.error)
        assertFalse(f.c.state.value.day!!.checklist.first().done)
    }

    @Test fun throwRevertsAndSetsError() = runTest {
        val f = fixture(day(item("fuel:water")))
        f.c.onTick("fuel:water")
        runCurrent()
        assertTrue(f.c.state.value.day!!.checklist[0].done)
        f.api.tickGate.completeExceptionally(IllegalStateException("boom"))
        runCurrent()
        val s = f.c.state.value
        assertFalse(s.day!!.checklist[0].done)
        assertTrue(s.pending.isEmpty())
        assertEquals("boom", s.error)
    }

    @Test fun doubleTapMakesOneApiCall() = runTest {
        val f = fixture(day(item("fuel:water")))
        f.c.onTick("fuel:water")
        f.c.onTick("fuel:water")
        runCurrent()
        f.c.onTick("fuel:water")
        runCurrent()
        assertEquals(1, f.api.tickCalls)
        f.api.tickGate.complete(day(item("fuel:water", done = true)))
        runCurrent()
        assertEquals(1, f.api.tickCalls)
    }

    @Test fun nonTappableMakesNoCall() = runTest {
        val f = fixture(day(item("train:run", tappable = false)))
        f.c.onTick("train:run")
        runCurrent()
        assertEquals(0, f.api.tickCalls)
        assertTrue(f.c.state.value.pending.isEmpty())
        assertFalse(f.c.state.value.day!!.checklist[0].done)
    }

    @Test fun nullTickKeepsOptimisticAndRefreshes() = runTest {
        val f = fixture(day(item("fuel:water")))
        val fetchedBefore = f.api.fetchCalls
        f.api.snap = Snapshot(day(item("fuel:water", done = true)), emptyList(), emptyList(), 0L)
        f.c.onTick("fuel:water")
        runCurrent()
        f.api.tickGate.complete(null)
        runCurrent()
        assertEquals(fetchedBefore + 1, f.api.fetchCalls)
        assertTrue(f.c.state.value.pending.isEmpty())
        assertTrue(f.c.state.value.day!!.checklist[0].done)
    }

    @Test fun staleOverrideIsDroppedWhenTheDayChanges() = runTest {
        val f = fixture(day(item("fuel:water")))
        f.api.fetchFails = true
        f.c.onTick("fuel:water")
        runCurrent()
        f.api.tickGate.complete(null) // null tick + failed refresh: the optimistic flip stays
        runCurrent()
        assertTrue(f.c.state.value.day!!.checklist[0].done)

        f.api.fetchFails = false
        val nextDay = day(item("fuel:water")).copy(localDate = "2026-12-05")
        f.api.snap = Snapshot(nextDay, emptyList(), listOf(nextDay), 0L)
        f.repo.refresh()
        runCurrent()
        val s = f.c.state.value
        assertEquals("2026-12-05", s.day!!.localDate)
        assertFalse(s.day!!.checklist[0].done) // yesterday's override must not tick today's item
    }

    @Test fun weighItemInvokesCallbackNotApi() = runTest {
        val f = fixture(day(item("weigh:morning", group = "weigh")))
        f.c.onTick("weigh:morning")
        runCurrent()
        assertEquals(1, f.weighs.size)
        assertEquals(0, f.api.tickCalls)
    }

    @Test fun refreshComputesThenFetchesAndExposesAsOf() = runTest {
        val f = fixture(day(item("fuel:water")))
        assertNotNull(f.c.state.value.asOf)
        f.c.refresh()
        runCurrent()
        assertEquals(1, f.api.computeCalls)
        assertEquals(2, f.api.fetchCalls)
    }

    private class Sync(val fail: Boolean = false) : com.wolfberserkr.huginn.core.work.WeightSync {
        var calls = 0
        override suspend fun sync(): Int { calls++; if (fail) throw IllegalStateException("hc"); return 1 }
    }

    @Test fun refreshRunsForegroundWeightSyncBeforeComputeAndSwallowsItsErrors() = runTest {
        for (sync in listOf(Sync(), Sync(fail = true))) {
            val initial = day(item("fuel:water"))
            val api = FakeApi(Snapshot(initial, emptyList(), listOf(initial), 0L))
            val repo = Repository(api, MemStore()) { 0L }
            val c = TodayController(repo, api, backgroundScope, sync)
            c.refresh()
            runCurrent()
            assertEquals(1, sync.calls)
            assertEquals(1, api.computeCalls)
            assertNull(c.state.value.error)
        }
    }
}
