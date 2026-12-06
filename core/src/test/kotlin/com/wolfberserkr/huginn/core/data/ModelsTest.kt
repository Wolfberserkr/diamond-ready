package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ModelsTest {
    private fun fixture(): DayRow {
        val text = javaClass.getResourceAsStream("/huginn_day.json")!!.bufferedReader().readText()
        return HuginnJson.decodeFromString(DayRow.serializer(), text)
    }

    @Test fun decodesReadinessAndForecast() {
        val day = fixture()
        assertEquals("2026-12-04", day.localDate)
        assertEquals(82, day.readiness!!.score)
        assertEquals("ready", day.readiness!!.band)
        assertEquals(listOf("HRV above baseline", "Slept 7.8 h"), day.readiness!!.why)
        assertEquals(false, day.readiness!!.calibrating)
        assertEquals("2026-12-05", day.forecast!!.forDate)
        assertEquals(48, day.forecast!!.score)
        assertEquals("low", day.forecast!!.band)
    }

    @Test fun decodesEveryChecklistGroup() {
        val day = fixture()
        assertEquals(setOf("training", "fuel", "weigh", "tasks"), day.checklist.map { it.group }.toSet())
        val task = day.checklist.single { it.group == "tasks" }
        assertEquals("task:3f2a", task.id)
        assertEquals(true, task.tappable)
        assertEquals(false, task.auto)
        assertEquals(true, day.checklist.single { it.group == "fuel" }.done)
    }

    @Test fun decodesMetricsIgnoringUnknownKeys() {
        val m = fixture().metrics
        assertNotNull(m)
        assertEquals(64.0, m.hrv)
        assertEquals(7.8, m.sleepH)
        assertEquals(88.0, m.bodyBattery)
    }

    @Test fun nullableColumnsDecodeAsNull() {
        val day = HuginnJson.decodeFromString(
            DayRow.serializer(),
            """{"local_date":"2026-12-04","readiness":null,"forecast":null,"checklist":[],"metrics":null}""",
        )
        assertNull(day.readiness); assertNull(day.forecast); assertNull(day.metrics)
    }

    @Test fun decodesStatRowWithNullableDates() {
        val s = HuginnJson.decodeFromString(
            StatRow.serializer(),
            """{"stat":"all","xp":123.5,"level":4,"last_xp_date":null,"fading":false,"next_level_eta":null,"user_id":"x"}""",
        )
        assertEquals("all", s.stat); assertEquals(123.5, s.xp); assertNull(s.lastXpDate); assertNull(s.nextLevelEta)
        val t = HuginnJson.decodeFromString(
            StatRow.serializer(),
            """{"stat":"str","xp":10,"level":1,"last_xp_date":"2026-12-03","fading":true,"next_level_eta":"2026-12-20"}""",
        )
        assertEquals("2026-12-03", t.lastXpDate); assertEquals("2026-12-20", t.nextLevelEta); assertEquals(true, t.fading)
    }

    @Test fun decodesEventRow() {
        val e = HuginnJson.decodeFromString(
            EventRow.serializer(),
            """{"id":"a1","kind":"level_up","stat":"","local_date":"2026-12-04","payload":{"level":5},"send_after":"2026-12-04T10:00:00+00:00","created_at":"2026-12-04T09:00:00+00:00"}""",
        )
        assertEquals("2026-12-04T10:00:00+00:00", e.sendAfter)
        assertEquals("", e.stat); assertEquals("2026-12-04T09:00:00+00:00", e.createdAt); assertEquals(5, e.payload["level"].toString().toInt())
    }

    @Test fun fractionalMetricsDecode() {
        val d = HuginnJson.decodeFromString(
            DayRow.serializer(),
            """{"local_date":"2026-12-04","checklist":[],"metrics":{"hrv":63.5,"rhr":51.2,"bodyBattery":87.5}}""",
        )
        assertEquals(63.5, d.metrics!!.hrv); assertEquals(51.2, d.metrics!!.rhr); assertEquals(87.5, d.metrics!!.bodyBattery)
    }

    @Test fun snapshotRoundTrips() {
        val snap = Snapshot(fixture(), emptyList(), listOf(fixture()), 1L)
        val text = HuginnJson.encodeToString(Snapshot.serializer(), snap)
        assertEquals(snap, Json.decodeFromString(Snapshot.serializer(), text))
    }

    @Test fun oldCacheWithoutBodyFieldsDecodes() {
        val old = """{"today":null,"stats":[],"history":[],"fetchedAt":5}"""
        val snap = HuginnJson.decodeFromString(Snapshot.serializer(), old)
        assertEquals(emptyList(), snap.weighIns)
        assertEquals(emptyList(), snap.bodyFat)
        assertEquals(5L, snap.fetchedAt)
    }

    @Test fun bodyFatRoundTrips() {
        val snap = Snapshot(null, emptyList(), emptyList(), 1L, listOf(WeighIn("2026-12-01", 97.1)), listOf(BodyFatPoint("2026-12-01", 24.3)))
        val text = HuginnJson.encodeToString(Snapshot.serializer(), snap)
        assertEquals(snap, HuginnJson.decodeFromString(Snapshot.serializer(), text))
    }

    @Test fun oldCacheWithoutXpDecodes() {
        val snap = HuginnJson.decodeFromString(Snapshot.serializer(), """{"today":null,"stats":[],"history":[],"fetchedAt":5}""")
        assertNull(snap.xp) // not loaded, as opposed to loaded and empty
    }

    @Test fun xpRowDecodesFromTableRow() {
        val row = HuginnJson.decodeFromString(XpRow.serializer(), """{"user_id":"u","local_date":"2026-12-05","stat":"rec","amount":10,"source":"hrv","ref":"2026-12-05"}""")
        assertEquals(XpRow("2026-12-05", "rec", 10.0, "hrv", "2026-12-05"), row)
    }

    @Test fun oldCacheWithoutPlansDecodes() {
        val snap = HuginnJson.decodeFromString(Snapshot.serializer(), """{"today":null,"stats":[],"history":[],"fetchedAt":5}""")
        assertNull(snap.plans)
        assertNull(snap.shifts)
    }

    @Test fun planRowDecodesNullNewColumns() {
        val row = HuginnJson.decodeFromString(
            PlanRow.serializer(),
            """{"local_date":"2026-12-08","shift_kind":null,"wake_at":"2026-12-08T15:00:00+00:00","bed_at":"2026-12-08T10:00:00+00:00","nap_from":null,"nap_to":null}""",
        )
        assertEquals(PlanRow("2026-12-08", null, "2026-12-08T15:00:00+00:00", "2026-12-08T10:00:00+00:00"), row)
        assertNull(row.windDownAt)
        assertNull(row.caffeineBy)
    }

    @Test fun planRowDecodesNullTimes() {
        val row = HuginnJson.decodeFromString(
            PlanRow.serializer(),
            """{"local_date":"2026-12-08","wake_at":null,"bed_at":null}""",
        )
        assertEquals(PlanRow("2026-12-08", null, null, null), row)
    }

    @Test fun rideRowDecodesTableRow() {
        val row = HuginnJson.decodeFromString(
            RideRow.serializer(),
            """{"user_id":"u","local_date":"2026-12-07","ride_from":"2026-12-07T11:00:00+00:00","ride_to":"2026-12-07T12:30:00+00:00",
               "ride_minutes":90,"ride_code":"E1","verdict":"good","feels_max":29,"wind_kmh":24,"gust_kmh":36,"wind_dir":"E","uv_max":3,
               "rain_pct":0,"uv_from":"2026-12-07T14:00:00+00:00","uv_to":"2026-12-07T19:00:00+00:00","uv_peak":11,
               "rain_from":null,"rain_to":null,"rain_peak":null,"fetched_at":"2026-12-07T13:07:00+00:00","updated_at":"2026-12-07T13:07:01+00:00"}""",
        )
        assertEquals(
            RideRow(
                localDate = "2026-12-07", rideFrom = "2026-12-07T11:00:00+00:00", rideTo = "2026-12-07T12:30:00+00:00", rideMinutes = 90,
                rideCode = "E1", verdict = "good", feelsMax = 29, windKmh = 24, gustKmh = 36, windDir = "E", uvMax = 3, rainPct = 0,
                uvFrom = "2026-12-07T14:00:00+00:00", uvTo = "2026-12-07T19:00:00+00:00", uvPeak = 11, fetchedAt = "2026-12-07T13:07:00+00:00",
            ),
            row,
        )
        val empty = HuginnJson.decodeFromString(RideRow.serializer(), """{"local_date":"2026-12-07","fetched_at":"2026-12-07T13:07:00+00:00"}""")
        assertNull(empty.rideFrom)
        assertNull(empty.verdict)
        assertNull(HuginnJson.decodeFromString(Snapshot.serializer(), """{"today":null,"stats":[],"history":[],"fetchedAt":5}""").ride)
    }

    @Test fun insightsRowDecodesTableRow() {
        val row = HuginnJson.decodeFromString(
            InsightsRow.serializer(),
            """{"user_id":"u","computed_at":"2026-12-07T13:30:00+00:00","data":{
               "illness":{"status":"watch","date":"2026-12-07","signs":[{"metric":"rhr","delta":7,"text":"resting HR +7 bpm"},{"metric":"resp","delta":1.4,"text":"breathing +1.4/min"}]},
               "heat":{"level":50,"status":"building","hotRides":5,"text":"Heat acclimation 50% (building), 5 hot rides in 2 weeks","advice":null},
               "patterns":[{"id":"sleepByShift","text":"You sleep 1.4 h less before morning shifts (6.1 h vs 7.5 h on days off).","detail":"From 6 and 8 days in the last 90."}]}}""",
        )
        assertEquals("2026-12-07T13:30:00+00:00", row.computedAt)
        assertEquals(InsightIllness("watch", "2026-12-07", listOf(InsightSign("rhr", 7.0, "resting HR +7 bpm"), InsightSign("resp", 1.4, "breathing +1.4/min"))), row.data.illness)
        assertEquals(InsightHeat(50, "building", 5, "Heat acclimation 50% (building), 5 hot rides in 2 weeks", null), row.data.heat)
        assertEquals("sleepByShift", row.data.patterns.single().id)
        val bare = HuginnJson.decodeFromString(InsightsRow.serializer(), """{"computed_at":"x","data":{}}""")
        assertNull(bare.data.illness)
        assertEquals(emptyList(), bare.data.patterns)
        assertNull(HuginnJson.decodeFromString(Snapshot.serializer(), """{"today":null,"stats":[],"history":[],"fetchedAt":5}""").insights)
    }

    @Test fun shiftRowDecodesTableRow() {
        val row = HuginnJson.decodeFromString(ShiftRow.serializer(), """{"starts_at":"2026-12-08T01:00:00+00:00","ends_at":"2026-12-08T09:00:00+00:00","kind":"Night"}""")
        assertEquals(ShiftRow("2026-12-08T01:00:00+00:00", "2026-12-08T09:00:00+00:00", "Night"), row)
    }
}
