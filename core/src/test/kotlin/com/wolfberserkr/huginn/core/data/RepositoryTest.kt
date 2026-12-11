package com.wolfberserkr.huginn.core.data

import kotlinx.coroutines.test.runTest
import java.time.Instant
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RepositoryTest {
    private val originalTz = TimeZone.getDefault()

    @AfterTest fun restoreTz() = TimeZone.setDefault(originalTz)

    private fun day(date: String = "2026-12-04") = DayRow(
        localDate = date,
        readiness = Readiness(82, "ready", listOf("ok"), false),
        forecast = null,
        checklist = emptyList(),
        metrics = null,
    )

    private fun snap(date: String = "2026-12-04") = Snapshot(day(date), emptyList(), listOf(day(date)), 0L)

    private class FakeApi(var next: () -> Snapshot) : HuginnApi {
        var days: Int? = null
        override suspend fun signIn(email: String, password: String) {}
        override suspend fun sessionState() = SessionState.SIGNED_IN
        override suspend fun fetchSnapshot(days: Int): Snapshot { this.days = days; return next() }
        override suspend fun eventsSince(after: String?) = emptyList<EventRow>()
        override suspend fun tick(itemId: String, done: Boolean): DayRow? = null
        override suspend fun uploadWeights(weighIns: List<WeighIn>) = 0
        override suspend fun compute() {}
    }

    private class MemStore(var saved: Snapshot? = null) : SnapshotStore {
        override suspend fun load() = saved
        override suspend fun save(s: Snapshot) { saved = s }
    }

    @Test fun refreshSuccessSavesAndEmitsWithClockTimestamp() = runTest {
        val store = MemStore()
        val repo = Repository(FakeApi { snap() }, store) { 1234L }
        assertNull(repo.snapshot.value)
        val r = repo.refresh()
        assertTrue(r.isSuccess)
        assertEquals(1234L, r.getOrThrow().fetchedAt)
        assertEquals(r.getOrThrow(), repo.snapshot.value)
        assertEquals(r.getOrThrow(), store.saved)
    }

    @Test fun refreshFailureAfterSuccessKeepsCache() = runTest {
        var fail = false
        val store = MemStore()
        val repo = Repository(FakeApi { if (fail) error("offline") else snap() }, store) { 99L }
        val cached = repo.refresh().getOrThrow()
        fail = true
        val r = repo.refresh()
        assertTrue(r.isFailure)
        assertEquals("offline", r.exceptionOrNull()!!.message)
        assertSame(cached, repo.snapshot.value)
        assertEquals(cached, store.saved)
    }

    @Test fun refreshFailureOnColdStartLoadsStoredCache() = runTest {
        val stored = snap("2026-12-03")
        val repo = Repository(FakeApi { error("offline") }, MemStore(stored)) { 5L }
        assertTrue(repo.refresh().isFailure)
        assertEquals(stored, repo.snapshot.value)
    }

    @Test fun refreshSucceedsEvenIfStoreSaveThrows() = runTest {
        val store = object : SnapshotStore {
            override suspend fun load(): Snapshot? = null
            override suspend fun save(s: Snapshot) { error("disk full") }
        }
        val repo = Repository(FakeApi { snap() }, store) { 7L }
        val r = repo.refresh()
        assertTrue(r.isSuccess)
        assertEquals(7L, repo.snapshot.value!!.fetchedAt)
    }

    @Test fun loadCachedPopulatesSnapshot() = runTest {
        val stored = snap()
        val repo = Repository(FakeApi { error("x") }, MemStore(stored)) { 0L }
        assertEquals(stored, repo.loadCached())
        assertEquals(stored, repo.snapshot.value)
    }

    @Test fun asOfLabelUsesArubaTime() {
        val repo = Repository(FakeApi { snap() }, MemStore()) { 0L }
        val s = snap().copy(fetchedAt = Instant.parse("2026-12-04T22:15:00Z").toEpochMilli())
        assertEquals("as of 18:15", repo.asOfLabel(s))
    }

    @Test fun asOfLabelIgnoresJvmDefaultTimezone() = runTest {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"))
        val repo = Repository(FakeApi { snap() }, MemStore()) { Instant.parse("2026-12-04T22:15:00Z").toEpochMilli() }
        val s = repo.refresh().getOrThrow()
        assertEquals("as of 18:15", repo.asOfLabel(s))
        // "today" is the server's row, not the device date.
        assertEquals("2026-12-04", s.today!!.localDate)
    }

    @Test fun replaceTodayUpdatesTodayAndMatchingHistoryAndSaves() = runTest {
        val store = MemStore()
        val older = day("2026-12-03")
        val base = Snapshot(day(), emptyList(), listOf(day(), older), 0L)
        val repo = Repository(FakeApi { base }, store) { 5L }
        repo.refresh()
        val updated = day().copy(readiness = Readiness(40, "low"))
        repo.replaceToday(updated)
        val s = repo.snapshot.value!!
        assertEquals(updated, s.today)
        assertEquals(listOf(updated, older), s.history)
        assertEquals(s, store.saved)
    }

    @Test fun replaceTodayWithNewDayPrependsItToHistory() = runTest {
        val store = MemStore()
        val yesterday = day("2026-12-04")
        val repo = Repository(FakeApi { Snapshot(yesterday, emptyList(), listOf(yesterday), 0L) }, store) { 5L }
        repo.refresh()
        val newDay = day("2026-12-05")
        repo.replaceToday(newDay) // tick across the wake-to-wake rollover returns the new day's row
        val s = repo.snapshot.value!!
        assertEquals(newDay, s.today)
        assertEquals(listOf(newDay, yesterday), s.history) // newest first, like fetchSnapshot
        assertEquals(s, store.saved)
    }

    @Test fun replaceTodaySaveFailureStillEmits() = runTest {
        val repo = Repository(FakeApi { snap() }, object : SnapshotStore {
            override suspend fun load(): Snapshot? = null
            override suspend fun save(s: Snapshot) { error("disk full") }
        }) { 1L }
        repo.refresh()
        val updated = day().copy(readiness = Readiness(10, "low"))
        repo.replaceToday(updated)
        assertEquals(updated, repo.snapshot.value!!.today)
    }

    // ---- body fat & fetch window ----
    private val fat1 = listOf(BodyFatPoint("2026-12-03", 24.5))
    private val fat2 = listOf(BodyFatPoint("2026-12-04", 24.1))

    @Test fun fetchDefaultIsNinetyDays() = runTest {
        val api = FakeApi { snap() }
        Repository(api, MemStore()) { 0L }.refresh()
        assertEquals(90, api.days)
    }

    @Test fun refreshStoresBodyFat() = runTest {
        val store = MemStore()
        val repo = Repository(FakeApi { snap() }, store, { fat1 }) { 0L }
        repo.refresh()
        assertEquals(fat1, repo.snapshot.value!!.bodyFat)
        assertEquals(fat1, store.saved!!.bodyFat)
    }

    @Test fun failedBodyFatReadKeepsPrevious() = runTest {
        var next: List<BodyFatPoint>? = fat1
        val repo = Repository(FakeApi { snap() }, MemStore(), { next }) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(fat1, repo.snapshot.value!!.bodyFat)
        next = fat2
        repo.refresh()
        assertEquals(fat2, repo.snapshot.value!!.bodyFat)
    }

    @Test fun failedBodyFatReadOnColdStartKeepsCached() = runTest {
        val stored = snap().copy(bodyFat = fat1)
        val repo = Repository(FakeApi { snap() }, MemStore(stored), { null }) { 0L }
        repo.refresh()
        assertEquals(fat1, repo.snapshot.value!!.bodyFat)
    }

    @Test fun throwingBodyFatReadKeepsPrevious() = runTest {
        var fail = false
        val repo = Repository(FakeApi { snap() }, MemStore(), { if (fail) throw SecurityException("revoked") else fat1 }) { 0L }
        repo.refresh()
        fail = true
        assertTrue(repo.refresh().isSuccess)
        assertEquals(fat1, repo.snapshot.value!!.bodyFat)
    }

    @Test fun noSourceGivesEmpty() = runTest {
        val repo = Repository(FakeApi { snap() }, MemStore()) { 0L }
        repo.refresh()
        assertEquals(emptyList(), repo.snapshot.value!!.bodyFat)
    }

    // ---- XP ledger ----
    private val ledger = listOf(XpRow("2026-12-04", "rec", 10.0, "hrv"))

    @Test fun failedXpReadKeepsPrevious() = runTest {
        var next: List<XpRow>? = ledger
        val repo = Repository(FakeApi { snap().copy(xp = next) }, MemStore()) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(ledger, repo.snapshot.value!!.xp)
    }

    @Test fun failedXpReadOnColdStartKeepsCached() = runTest {
        val repo = Repository(FakeApi { snap().copy(xp = null) }, MemStore(snap().copy(xp = ledger))) { 0L }
        repo.refresh()
        assertEquals(ledger, repo.snapshot.value!!.xp)
    }

    @Test fun loadedEmptyXpReplacesPrevious() = runTest {
        var next: List<XpRow>? = ledger
        val repo = Repository(FakeApi { snap().copy(xp = next) }, MemStore()) { 0L }
        repo.refresh()
        next = emptyList()
        repo.refresh()
        assertEquals(emptyList(), repo.snapshot.value!!.xp)
    }

    // ---- Sleep plans and shifts ----
    private val plans = listOf(PlanRow("2026-12-08", "Night", "2026-12-08T15:00:00Z", "2026-12-08T10:00:00Z"))
    private val shifts = listOf(ShiftRow("2026-12-08T01:00:00Z", "2026-12-08T09:00:00Z", "Night"))

    @Test fun failedPlanReadKeepsPrevious() = runTest {
        var next: List<PlanRow>? = plans
        val repo = Repository(FakeApi { snap().copy(plans = next) }, MemStore()) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(plans, repo.snapshot.value!!.plans)
        next = emptyList()
        repo.refresh()
        assertEquals(emptyList(), repo.snapshot.value!!.plans)
    }

    @Test fun failedShiftReadKeepsPrevious() = runTest {
        var next: List<ShiftRow>? = shifts
        val repo = Repository(FakeApi { snap().copy(shifts = next) }, MemStore()) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(shifts, repo.snapshot.value!!.shifts)
    }

    @Test fun failedPlanReadOnColdStartKeepsCached() = runTest {
        val repo = Repository(FakeApi { snap() }, MemStore(snap().copy(plans = plans, shifts = shifts))) { 0L }
        repo.refresh()
        assertEquals(plans, repo.snapshot.value!!.plans)
        assertEquals(shifts, repo.snapshot.value!!.shifts)
    }

    @Test fun failedRideReadKeepsPrevious() = runTest {
        val rides = listOf(RideRow(localDate = "2026-12-07", fetchedAt = "2026-12-07T13:07:00Z"))
        var next: List<RideRow>? = rides
        val repo = Repository(FakeApi { snap().copy(ride = next) }, MemStore()) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(rides, repo.snapshot.value!!.ride)
    }

    @Test fun failedInsightsReadKeepsPrevious() = runTest {
        val ins = InsightsRow(InsightsData(heat = InsightHeat(10, "low", 1, "Heat acclimation 10% (low), 1 hot ride in 2 weeks")), "2026-12-07T13:30:00Z")
        var next: InsightsRow? = ins
        val repo = Repository(FakeApi { snap().copy(insights = next) }, MemStore()) { 0L }
        repo.refresh()
        next = null
        repo.refresh()
        assertEquals(ins, repo.snapshot.value!!.insights)
    }

    private val sleipnir = snap().copy(
        week = listOf(PlanDayRow("2026-12-07", PlanDayData(kind = "rest", title = "Rest"))),
        rides = listOf(RideDetailRow("2026-12-08_g2", "2026-12-08", RideDetail(title = "Arikok loop"), "2026-12-08T18:00:00+00:00")),
        load = listOf(DailyLoadRow("2026-12-08", 112.0, 0.0, 112.0, 48.3, 61.5, -13.2)),
        prefs = SleipnirPrefs(units = "mi"),
        sync = SyncTimes(garmin = "2026-12-08T17:00:00Z"),
    )

    @Test fun aFailedSleipnirReadKeepsThePreviousValues() = runTest {
        var next = sleipnir
        val repo = Repository(FakeApi { next }, MemStore()) { 0L }
        repo.refresh().getOrThrow()
        next = snap()
        val kept = repo.refresh().getOrThrow()
        assertEquals(sleipnir.week, kept.week)
        assertEquals(sleipnir.rides, kept.rides)
        assertEquals(sleipnir.load, kept.load)
        assertEquals(sleipnir.prefs, kept.prefs)
        assertEquals(sleipnir.sync, kept.sync)
    }

    @Test fun freshSleipnirValuesReplaceThePreviousOnes() = runTest {
        var next = sleipnir
        val repo = Repository(FakeApi { next }, MemStore()) { 0L }
        repo.refresh().getOrThrow()
        next = snap().copy(week = emptyList(), rides = emptyList(), load = emptyList(), prefs = SleipnirPrefs(), sync = SyncTimes(garmin = "2026-12-10T06:00:00Z"))
        val r = repo.refresh().getOrThrow()
        assertEquals(emptyList(), r.week)
        assertEquals(emptyList(), r.rides)
        assertEquals(SleipnirPrefs(), r.prefs) // no prefs row: the defaults, not null
        assertEquals("2026-12-10T06:00:00Z", r.sync?.garmin) // a newer time replaces the old one
    }

    @Test fun aFailedSyncTimeReadKeepsThatSourcesPreviousTime() = runTest {
        var next = snap().copy(sync = SyncTimes(garmin = "2026-12-08T17:00:00Z", strava = "2026-12-08T18:00:00Z", jarvis = "2026-12-08T19:00:00Z"))
        val repo = Repository(FakeApi { next }, MemStore()) { 0L }
        repo.refresh().getOrThrow()
        next = snap().copy(sync = SyncTimes(garmin = "2026-12-09T17:00:00Z")) // the Strava and Jarvis reads failed
        assertEquals(
            SyncTimes(garmin = "2026-12-09T17:00:00Z", strava = "2026-12-08T18:00:00Z", jarvis = "2026-12-08T19:00:00Z"),
            repo.refresh().getOrThrow().sync,
        )
    }
}
