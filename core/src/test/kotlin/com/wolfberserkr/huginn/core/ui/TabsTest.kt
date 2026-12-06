package com.wolfberserkr.huginn.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TabsTest {
    @Test fun tabExtraOpensStatsOnlyForItsValue() {
        assertEquals(1, tabForExtra(TAB_STATS))
        assertEquals(1, tabForExtra("stats"))
        assertNull(tabForExtra(null)) // a normal launch keeps Today
        assertNull(tabForExtra("nonsense"))
    }
}
