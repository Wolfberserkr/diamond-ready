package com.wolfberserkr.huginn.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SleipnirModelsTest {
    private val day = javaClass.getResourceAsStream("/huginn_day.json")!!.bufferedReader().readText()

    @Test fun oldCachedSnapshotDecodesWithTheNewFieldsNull() {
        // What the current release writes to its cache: no week/rides/load/prefs/sync.
        val cached = """{"today":$day,"stats":[],"history":[$day],"fetchedAt":1,"weighIns":[],"bodyFat":[],"ride":[]}"""
        val snap = HuginnJson.decodeFromString(Snapshot.serializer(), cached)
        assertEquals("2026-12-04", snap.today!!.localDate)
        assertNull(snap.week)
        assertNull(snap.rides)
        assertNull(snap.load)
        assertNull(snap.prefs)
        assertNull(snap.sync)
    }

    @Test fun decodesAPlanRowWithExpandedSteps() {
        val step = { name: String, sec: Int, zone: Int, lo: Int?, hi: Int?, kind: String, rep: Int?, reps: Int? ->
            """{"name":"$name","sec":$sec,"zone":$zone,"lo":$lo,"hi":$hi,"kind":"$kind","rep":$rep,"reps":$reps}"""
        }
        val steps = buildList {
            add(step("Warm-up", 900, 2, 115, 135, "warmup", null, null))
            for (i in 1..4) {
                add(step("Climb", 180, 4, 151, 167, "interval", i, 4))
                add(step("Easy", 210, 2, 90, 135, "recovery", i, 4))
            }
            add(step("Cool-down", 600, 2, 115, 135, "cooldown", null, null))
        }.joinToString(",")
        val json = """{"user_id":"u1","local_date":"2026-12-10","updated_at":"2026-12-10T05:00:00+00:00","data":{
            "kind":"ride","title":"Hill repeats","subtitle":"Alto Vista climbs","minutes":51,"code":"H1","moved":null,
            "steps":[$steps],"exercises":[],"estLoad":54,"onWatch":true,"done":{"workout":"2026-12-10_LA"},
            "phase":{"key":"1","name":"Foundation cut","week":1,"weeks":12,"phases":[{"key":"1","name":"Foundation cut","weeks":12}]}}}"""
        val row = HuginnJson.decodeFromString(PlanDayRow.serializer(), json)
        assertEquals("2026-12-10", row.localDate)
        assertEquals(10, row.data.steps.size)
        assertEquals(1, row.data.steps[1].rep)
        assertEquals(4, row.data.steps[1].reps)
        assertNull(row.data.steps[0].rep)
        assertEquals(PlanDone(workout = "2026-12-10_LA"), row.data.done)
        assertEquals(12, row.data.phase!!.weeks)
    }

    @Test fun decodesARideRowIgnoringUnknownKeys() {
        val json = """{"ride_id":"2026-12-08_g2","local_date":"2026-12-08","updated_at":"2026-12-08T18:00:00+00:00","raw":{"x":1},
            "detail":{"title":"Arikok loop","startedAt":"2026-12-08T10:42:00Z","distanceM":34200,"movingS":5520,"elevGainM":486,
            "avgHr":139,"maxHr":171,"load":112,"te":3.4,"zoneS":[300,3420,1300,480,20],"polyline":"_p~iF~ps|U","elevProfile":[20,21.5],
            "segments":[{"id":"s1","name":"Climb","distanceM":900,"elapsedS":285,"prRank":1,"komRank":null,"deltaS":-15,"extra":true}],
            "bestSegmentIdx":0,"jarvisNote":"62% in Z2.","stravaUrl":null,"futureField":[1,2]}}"""
        val row = HuginnJson.decodeFromString(RideDetailRow.serializer(), json)
        assertEquals("2026-12-08_g2", row.rideId)
        assertEquals(34200.0, row.detail.distanceM)
        assertEquals(listOf(300, 3420, 1300, 480, 20), row.detail.zoneS)
        assertEquals(-15, row.detail.segments.single().deltaS)
        assertNull(row.detail.stravaUrl)
    }

    @Test fun decodesSleepStagesInMetrics() {
        val json = """{"local_date":"2026-12-10","metrics":{"sleepH":7.2,"deepMin":80,"remMin":95,"lightMin":250,"awakeMin":12,
            "sleepStart":"2026-12-10T03:05:00.000Z","sleepEnd":"2026-12-10T10:20:00.000Z"}}"""
        val m = HuginnJson.decodeFromString(DayRow.serializer(), json).metrics!!
        assertEquals(80.0, m.deepMin)
        assertEquals(95.0, m.remMin)
        assertEquals("2026-12-10T03:05:00.000Z", m.sleepStart)
    }

    @Test fun decodesLoadPrefsAndChatRows() {
        val load = HuginnJson.decodeFromString(DailyLoadRow.serializer(),
            """{"local_date":"2026-12-10","ride_load":112,"gym_load":60,"load":172,"ctl":48.3,"atl":61.5,"form":-13.2,"updated_at":"x"}""")
        assertEquals(-13.2, load.form)
        val prefs = HuginnJson.decodeFromString(SleipnirPrefs.serializer(),
            """{"user_id":"u1","jarvis_may_adjust":false,"mirror_telegram":true,"units":"mi","pulled_at":null}""")
        assertEquals(SleipnirPrefs(jarvisMayAdjust = false, mirrorTelegram = true, units = "mi"), prefs)
        val msg = HuginnJson.decodeFromString(ChatMsg.serializer(),
            """{"id":7,"role":"owner","text":"Hi","source":"app","client_id":"c1","status":"pending","reply_to":null,"pending_since":"x","created_at":"2026-12-10T15:00:00+00:00"}""")
        assertEquals("pending", msg.status)
        assertEquals("c1", msg.clientId)
    }

    @Test fun noPrefsRowMeansTheDefaults() {
        assertEquals(SleipnirPrefs(), prefsFromRows("[]"))
        assertEquals(SleipnirPrefs(units = "mi"), prefsFromRows("""[{"jarvis_may_adjust":true,"mirror_telegram":true,"units":"mi"}]"""))
    }

    @Test fun ridesSortNewestFirstWithinADay() {
        fun ride(id: String, date: String, started: String?) = RideDetailRow(id, date, RideDetail(title = id, startedAt = started), "x")
        val rows = listOf(
            ride("2026-12-08_g1", "2026-12-08", "2026-12-08T10:00:00Z"),
            ride("2026-12-07_g0", "2026-12-07", "2026-12-07T10:00:00Z"),
            ride("2026-12-08_g3", "2026-12-08", null),
            ride("2026-12-08_g2", "2026-12-08", "2026-12-08T18:00:00Z"),
        )
        assertEquals(listOf("2026-12-08_g2", "2026-12-08_g1", "2026-12-08_g3", "2026-12-07_g0"), newestRidesFirst(rows).map { it.rideId })
    }
}
