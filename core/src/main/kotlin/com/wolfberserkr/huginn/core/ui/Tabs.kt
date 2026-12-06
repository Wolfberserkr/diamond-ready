package com.wolfberserkr.huginn.core.ui

/** Intent extra a widget sets to open a tab ("tab" = [TAB_STATS]). */
const val EXTRA_TAB = "tab"
const val TAB_STATS = "stats"

/** The tab index (Today 0, Stats 1, Trends 2) an [EXTRA_TAB] value asks for, or null to keep the current tab. */
fun tabForExtra(value: String?): Int? = when (value) {
    TAB_STATS -> 1
    else -> null
}

/** The tab a launch intent asks for. A relaunch from Recents replays the original intent: ignore its old widget tap. */
fun tabForLaunch(value: String?, fromHistory: Boolean): Int? = if (fromHistory) null else tabForExtra(value)
