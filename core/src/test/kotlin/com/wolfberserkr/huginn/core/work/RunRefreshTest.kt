package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnApiException
import com.wolfberserkr.huginn.core.data.HuginnAuthException
import com.wolfberserkr.huginn.core.data.HuginnOfflineException
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.core.data.Repository
import com.wolfberserkr.huginn.core.data.AuthGate
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.SnapshotStore
import com.wolfberserkr.huginn.core.data.WeighIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RunRefreshTest {
    private val day = DayRow("2026-12-04", Readiness(80, "ready"))
    private val cached = Snapshot(day, emptyList(), listOf(day), 1L)
    private val fresh = Snapshot(day, emptyList(), listOf(day), 0L)

    private class FakeApi(
        var session: suspend () -> SessionState = { SessionState.SIGNED_IN },
        var snapshot: () -> Snapshot,
        var events: (String?) -> List<EventRow> = { emptyList() },
    ) : HuginnApi {
        var eventsCalls = 0
        override suspend fun signIn(email: String, password: String) {}
        override suspend fun sessionState() = session()
        override suspend fun fetchSnapshot(days: Int) = snapshot()
        override suspend fun eventsSince(after: String?): List<EventRow> { eventsCalls++; return events(after) }
        override suspend fun tick(itemId: String, done: Boolean): DayRow? = null
        override suspend fun uploadWeights(weighIns: List<WeighIn>) = 0
        override suspend fun compute() {}
    }

    private class MemStore(var saved: Snapshot?) : SnapshotStore {
        override suspend fun load() = saved
        override suspend fun save(s: Snapshot) { saved = s }
    }

    private class MemMarks(var mark: String? = null) : MarkStore {
        override suspend fun load() = mark
        override suspend fun save(mark: String) { this.mark = mark }
    }

    private class Harness(val api: FakeApi, val store: MemStore, val marks: MemMarks, var sync: suspend () -> Int = { 0 }) {
        var nowMs = java.time.Instant.parse("2026-12-04T08:00:00Z").toEpochMilli()
        var notifyFails: (EventRow) -> Boolean = { false }
        val widgets = mutableListOf<Boolean>()
        val gate = AuthGate()
        /** The gate's value at each widget redraw: the widget must already see the sign-out when it redraws. */
        val gateAtRedraw = mutableListOf<Boolean>()
        val notified = mutableListOf<List<EventRow>>()
        val repo = Repository(api, store) { 5L }
        fun deps() = RefreshDeps(
            api, repo,
            object : WeightSync { override suspend fun sync() = this@Harness.sync() },
            marks,
            { widgets += it; gateAtRedraw += gate.signedOut.value },
            { list ->
                if (list.any(notifyFails)) throw IllegalStateException("notify failed")
                notified += list
            },
            clock = { nowMs },
            signedInTimeoutMs = 10_000L,
            authGate = gate,
        )
    }

    private fun harness(api: FakeApi, mark: String? = null) = Harness(api, MemStore(cached), MemMarks(mark))

    @Test fun authFailureIsSignedOutWidgetSignedOutNoNotifications() = runTest {
        val h = harness(FakeApi(snapshot = { throw HuginnAuthException("expired") }, events = { listOf(ev("a", "2026-12-04T11:00:00Z")) }), "2026-12-04T10:00:00Z")
        assertEquals(RefreshOutcome.SIGNED_OUT, runRefresh(h.deps()))
        assertEquals(listOf(true), h.widgets)
        assertTrue(h.notified.isEmpty())
        assertEquals(0, h.api.eventsCalls)
    }

    @Test fun notSignedInIsSignedOutWithoutFetching() = runTest {
        var fetched = false
        val h = harness(FakeApi(session = { SessionState.SIGNED_OUT }, snapshot = { fetched = true; fresh }))
        assertEquals(RefreshOutcome.SIGNED_OUT, runRefresh(h.deps()))
        assertEquals(listOf(true), h.widgets)
        assertTrue(!fetched)
    }

    @Test fun signedOutRaisesAuthGateBeforeTheWidgetRedraw() = runTest {
        val h = harness(FakeApi(session = { SessionState.SIGNED_OUT }, snapshot = { fresh }))
        runRefresh(h.deps())
        assertTrue(h.gate.signedOut.value)
        assertEquals(listOf(true), h.gateAtRedraw)
    }

    @Test fun serverAuthFailureRaisesAuthGate() = runTest {
        val h = harness(FakeApi(snapshot = { throw HuginnAuthException("Invalid session") }))
        assertEquals(RefreshOutcome.SIGNED_OUT, runRefresh(h.deps()))
        assertTrue(h.gate.signedOut.value)
    }

    @Test fun unknownSessionIsOfflineNotSignedOut() = runTest {
        var fetched = false
        val h = harness(FakeApi(session = { SessionState.UNKNOWN }, snapshot = { fetched = true; fresh }))
        h.repo.loadCached()
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals(listOf(false), h.widgets)
        assertTrue(!fetched)
        assertTrue(!h.gate.signedOut.value)
        assertSame(cached, h.repo.snapshot.value)
    }

    @Test fun sessionNotReadyFromApiIsOfflineNotSignedOut() = runTest {
        // The API's session guard throws offline (not auth) while the stored session is still loading or refreshing.
        val h = harness(FakeApi(snapshot = { throw HuginnOfflineException("session not ready") }))
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals(listOf(false), h.widgets)
        assertTrue(!h.gate.signedOut.value)
    }

    @Test fun networkErrorIsOfflineKeepsCacheStillUpdatesWidget() = runTest {
        val h = harness(FakeApi(snapshot = { throw HuginnOfflineException("no network") }))
        h.repo.loadCached()
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals(listOf(false), h.widgets)
        assertSame(cached, h.repo.snapshot.value)
        assertSame(cached, h.store.saved)
        assertTrue(h.notified.isEmpty())
    }

    @Test fun otherFailureIsOfflineToo() = runTest {
        val h = harness(FakeApi(snapshot = { throw HuginnApiException("boom", status = 500) }))
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals(listOf(false), h.widgets)
    }

    @Test fun notifiesNewEventsOldestFirstAndStoresMaxMark() = runTest {
        val h = harness(
            FakeApi(snapshot = { fresh }, events = { listOf(ev("a", "2026-12-04T11:00:00Z"), ev("b", "2026-12-04T12:00:00Z")) }),
            "2026-12-04T10:00:00Z",
        )
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertEquals(listOf(listOf("a", "b")), h.notified.map { l -> l.map { it.id } })
        assertEquals("2026-12-04T12:00:00Z", h.marks.mark)
        assertEquals(listOf(false), h.widgets)
    }

    @Test fun firstRunAdoptsMarkWithoutNotifying() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }, events = { listOf(ev("a", "2026-12-04T09:00:00Z"), ev("b", "2026-12-04T11:00:00Z")) }))
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertTrue(h.notified.isEmpty())
        assertEquals("2026-12-04T11:00:00Z", h.marks.mark) // newest event is after "now" (08:00)
    }

    @Test fun firstRunWithNoEventsStoresNowAsBaseline() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }))
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertEquals("2026-12-04T08:00:00Z", h.marks.mark)
        assertTrue(h.notified.isEmpty())
    }

    @Test fun firstRunBaselineIsNowWhenEventsAreOlder() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }, events = { listOf(ev("a", "2026-12-04T07:00:00Z")) }))
        runRefresh(h.deps())
        assertEquals("2026-12-04T08:00:00Z", h.marks.mark)
    }

    @Test fun eventAfterFirstRunBaselineIsNotified() = runTest {
        var events = emptyList<EventRow>()
        val h = harness(FakeApi(snapshot = { fresh }, events = { events }))
        runRefresh(h.deps())
        events = listOf(ev("late", "2026-12-04T09:30:00Z"))
        h.nowMs += 2 * 3_600_000
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertEquals(listOf(listOf("late")), h.notified.map { l -> l.map { it.id } })
        assertEquals("2026-12-04T09:30:00Z", h.marks.mark)
    }

    @Test fun throwingEventIsSkippedOthersShownMarkAdvances() = runTest {
        val h = harness(
            FakeApi(snapshot = { fresh }, events = { listOf(ev("a", "2026-12-04T11:00:00Z"), ev("bad", "2026-12-04T11:30:00Z"), ev("c", "2026-12-04T12:00:00Z")) }),
            "2026-12-04T10:00:00Z",
        )
        h.notifyFails = { it.id == "bad" }
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertEquals(listOf("a", "c"), h.notified.flatten().map { it.id })
        assertEquals("2026-12-04T12:00:00Z", h.marks.mark)
    }

    @Test fun slowSessionLoadIsOfflineNotSignedOut() = runTest {
        // Cold or backgrounded process: until the session has loaded, calls would go out with the anon key and 401.
        var initialised = false
        val h = harness(
            FakeApi(
                session = { kotlinx.coroutines.delay(60_000); initialised = true; SessionState.SIGNED_IN },
                snapshot = { if (!initialised) throw HuginnAuthException("anon key") else fresh },
            ),
        )
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals(listOf(false), h.widgets)
        assertTrue(!h.gate.signedOut.value)
        assertSame(cached, h.store.saved)
    }

    @Test fun noNewEventsKeepsMark() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }), "2026-12-04T10:00:00Z")
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertTrue(h.notified.isEmpty())
        assertEquals("2026-12-04T10:00:00Z", h.marks.mark)
    }

    @Test fun weightSyncFailureDoesNotBlockRefresh() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }))
        h.sync = { throw IllegalStateException("health connect down") }
        assertEquals(RefreshOutcome.OK, runRefresh(h.deps()))
        assertEquals(5L, h.repo.snapshot.value?.fetchedAt)
    }

    @Test fun eventsFetchOfflineIsOfflineNoMarkChange() = runTest {
        val h = harness(FakeApi(snapshot = { fresh }, events = { throw HuginnOfflineException("x") }), "2026-12-04T10:00:00Z")
        assertEquals(RefreshOutcome.OFFLINE, runRefresh(h.deps()))
        assertEquals("2026-12-04T10:00:00Z", h.marks.mark)
    }

    @Test fun cancellationPropagates() = runTest {
        val h = harness(FakeApi(snapshot = { throw CancellationException("stop") }))
        assertFailsWith<CancellationException> { runRefresh(h.deps()) }
    }
}
