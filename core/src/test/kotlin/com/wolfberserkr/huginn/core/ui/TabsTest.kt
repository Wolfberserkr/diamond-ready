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

    @Test fun aRelaunchFromRecentsIgnoresTheOldWidgetTap() {
        assertEquals(1, tabForLaunch(TAB_STATS, fromHistory = false))
        assertNull(tabForLaunch(TAB_STATS, fromHistory = true))
        assertNull(tabForLaunch(null, fromHistory = false))
    }
}
