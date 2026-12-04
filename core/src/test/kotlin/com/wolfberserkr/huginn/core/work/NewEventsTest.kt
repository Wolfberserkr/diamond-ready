package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.EventRow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal fun ev(
    id: String,
    sendAfter: String,
    kind: String = "level_up",
    stat: String = "str",
    payload: Map<String, Any> = mapOf("level" to 12),
) = EventRow(
    id = id, kind = kind, stat = stat, localDate = "2026-12-04",
    payload = JsonObject(payload.mapValues { (_, v) -> if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString()) }),
    sendAfter = sendAfter, createdAt = "2026-12-01T00:00:00Z",
)

class NewEventsTest {
    @Test fun returnsOnlyLaterEventsOldestFirst() {
        val events = listOf(
            ev("c", "2026-12-04T12:00:00Z"),
            ev("a", "2026-12-04T09:00:00Z"),
            ev("b", "2026-12-04T11:00:00Z"),
            ev("old", "2026-12-04T10:00:00Z"),
        )
        assertEquals(listOf("b", "c"), newEvents(events, "2026-12-04T10:00:00Z").map { it.id })
    }

    @Test fun nullMarkNotifiesNothing() {
        assertTrue(newEvents(listOf(ev("a", "2026-12-04T09:00:00Z")), null).isEmpty())
    }

    @Test fun comparesInstantsNotStrings() {
        // 11:00+02:00 is 09:00Z: before the mark although it sorts after it as a string.
        val events = listOf(ev("a", "2026-12-04T11:00:00.000000+02:00"), ev("b", "2026-12-04T10:30:00+00:00"))
        assertEquals(listOf("b"), newEvents(events, "2026-12-04T10:00:00Z").map { it.id })
    }

    @Test fun dedupesById() {
        val events = listOf(ev("a", "2026-12-04T11:00:00Z"), ev("a", "2026-12-04T11:00:00Z"))
        assertEquals(1, newEvents(events, "2026-12-04T10:00:00Z").size)
    }

    @Test fun skipsUnparseableSendAfter() {
        assertTrue(newEvents(listOf(ev("a", "garbage")), "2026-12-04T10:00:00Z").isEmpty())
    }
}
