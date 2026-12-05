package com.wolfberserkr.huginn.core.health

import com.wolfberserkr.huginn.core.data.WeighIn
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeighInMappingTest {
    private fun w(iso: String, kg: Double) = RawWeight(Instant.parse(iso), kg)

    @Test fun sameArubaDateKeepsLatestRecord() {
        // 07:00 and 07:05 Aruba (UTC-4) = 11:00 and 11:05Z
        val out = weighInsToUpload(listOf(w("2026-12-04T11:05:00Z", 98.0), w("2026-12-04T11:00:00Z", 99.0)), null)
        assertEquals(listOf(WeighIn("2026-12-04", 98.0)), out)
    }

    @Test fun lateUtcRecordBelongsToPreviousArubaDate() {
        val out = weighInsToUpload(listOf(w("2026-12-05T02:30:00Z", 97.0)), null)
        assertEquals(listOf(WeighIn("2026-12-04", 97.0)), out)
    }

    @Test fun skipsRecordsAtOrBeforeLastSyncAndRoundsToTenth() {
        val last = Instant.parse("2026-12-03T12:00:00Z")
        val out = weighInsToUpload(
            listOf(w("2026-12-03T11:00:00Z", 100.0), w("2026-12-03T12:00:00Z", 100.0), w("2026-12-04T12:00:00Z", 98.26)),
            last,
        )
        assertEquals(listOf(WeighIn("2026-12-04", 98.3)), out)
    }

    @Test fun sortedByDate() {
        val out = weighInsToUpload(listOf(w("2026-12-04T12:00:00Z", 98.0), w("2026-12-01T12:00:00Z", 99.0)), null)
        assertEquals(listOf("2026-12-01", "2026-12-04"), out.map { it.date })
    }

    @Test fun sheetStateByStatus() {
        assertEquals(WeighInSheetState(showSync = true), weighInSheetState(HcStatus.READY))
        assertEquals(WeighInSheetState(showSync = true), weighInSheetState(HcStatus.NO_PERMISSION))
        assertEquals(WeighInSheetState(showSync = false), weighInSheetState(HcStatus.NOT_INSTALLED))
        assertEquals(true, weighInSheetState(HcStatus.NOT_INSTALLED).showTyped)
    }

    @Test fun validateTypedKg() {
        assertEquals(98.3, validateTypedKg("98.26"))
        assertEquals(98.5, validateTypedKg(" 98,5 "))
        assertEquals(40.0, validateTypedKg("40"))
        assertEquals(250.0, validateTypedKg("250"))
        assertNull(validateTypedKg("39.9"))
        assertNull(validateTypedKg("250.1"))
        assertNull(validateTypedKg("abc"))
        assertNull(validateTypedKg(""))
        assertNull(validateTypedKg("NaN"))
    }

    @Test fun typedDateIsArubaCalendarDate() {
        assertEquals("2026-12-04", typedWeighInDate { Instant.parse("2026-12-05T02:30:00Z") })
        assertEquals("2026-12-05", typedWeighInDate { Instant.parse("2026-12-05T04:00:00Z") })
    }
}
