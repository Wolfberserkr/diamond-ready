package com.wolfberserkr.huginn.core.work

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationTextTest {
    @Test fun levelUp() =
        assertEquals("Strength reached level 12", notificationText(ev("1", "t")).first)

    @Test fun levelUpMissingLevel() =
        assertEquals("Strength leveled up", notificationText(ev("1", "t", payload = emptyMap())).first)

    @Test fun overallLevelUp() =
        assertEquals("Level 15", notificationText(ev("1", "t", "overall_level_up", "all", mapOf("level" to 15))).first)

    @Test fun overallMissingLevel() =
        assertEquals("Overall level up", notificationText(ev("1", "t", "overall_level_up", "all", emptyMap())).first)

    @Test fun fading() =
        assertEquals(
            "Endurance is fading" to "No XP for 9 days",
            notificationText(ev("1", "t", "fading", "end", mapOf("idleDays" to 9))),
        )

    @Test fun fadingMissingDays() =
        assertEquals("No recent XP", notificationText(ev("1", "t", "fading", "end", emptyMap())).second)

    @Test fun lowForecast() =
        assertEquals(
            "Tomorrow ≈ 48" to "short sleep, high load",
            notificationText(ev("1", "t", "low_forecast", "", mapOf("score" to 48, "why" to "short sleep, high load"))),
        )

    @Test fun lowForecastMissingFields() =
        assertEquals(
            "Low readiness tomorrow" to "Plan an easier day",
            notificationText(ev("1", "t", "low_forecast", "", emptyMap())),
        )

    @Test fun unknownKindDoesNotCrash() =
        assertEquals("Huginn", notificationText(ev("1", "t", "something_new", "zzz", emptyMap())).first)

    @Test fun unknownStatKey() =
        assertEquals("A stat reached level 3", notificationText(ev("1", "t", stat = "zzz", payload = mapOf("level" to 3))).first)
}
