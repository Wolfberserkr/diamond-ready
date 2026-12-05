package com.wolfberserkr.huginn.core.work

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationTextTest {
    @Test fun levelUp() = assertEquals("Strength reached level 12" to "", notificationText(ev("1", "t")))

    @Test fun levelUpMissingLevel() =
        assertEquals("Strength leveled up" to "", notificationText(ev("1", "t", payload = emptyMap())))

    @Test fun overallLevelUp() =
        assertEquals("Overall level 15" to "", notificationText(ev("1", "t", "overall_level_up", "all", mapOf("level" to 15))))

    @Test fun overallMissingLevel() =
        assertEquals("Overall level up" to "", notificationText(ev("1", "t", "overall_level_up", "all", emptyMap())))

    @Test fun fadingUsesIdlePhrase() {
        assertEquals("Endurance is fading" to "No rides for 9 days", notificationText(ev("1", "t", "fading", "end", mapOf("idleDays" to 9))))
        assertEquals("Strength is fading" to "No gym sessions for 4 days", notificationText(ev("1", "t", "fading", "str", mapOf("idleDays" to 4))))
        assertEquals("Order is fading" to "No tasks done for 2 days", notificationText(ev("1", "t", "fading", "ord", mapOf("idleDays" to 2))))
    }

    @Test fun fadingMissingDays() =
        assertEquals("Endurance is fading" to "No rides", notificationText(ev("1", "t", "fading", "end", emptyMap())))

    @Test fun lowForecast() =
        assertEquals(
            "Tomorrow ≈ 48" to "short sleep, high load",
            notificationText(ev("1", "t", "low_forecast", "", mapOf("score" to 48, "why" to "short sleep, high load"))),
        )

    @Test fun lowForecastMissingFields() =
        assertEquals("Low readiness tomorrow" to "", notificationText(ev("1", "t", "low_forecast", "", emptyMap())))

    @Test fun unknownKindDoesNotCrash() =
        assertEquals("Huginn update" to "", notificationText(ev("1", "t", "something_new", "zzz", emptyMap())))

    @Test fun unknownStatKey() =
        assertEquals("A stat reached level 3", notificationText(ev("1", "t", stat = "zzz", payload = mapOf("level" to 3))).first)
}
