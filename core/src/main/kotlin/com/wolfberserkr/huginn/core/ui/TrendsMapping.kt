package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.DayRow

/** One day on the Trends charts. Null values are gaps. */
data class TrendPoint(
    val date: String,
    val readiness: Int?,
    val forecastForThisDay: Int?,
    val hrv: Double? = null,
    val sleepH: Double? = null,
    val rhr: Double? = null,
)

/**
 * Oldest-first points. [TrendPoint.forecastForThisDay] is the forecast whose `forDate` equals the day, taken from
 * whichever row stores it (matched by date, never by position, so a missing day does not mispair).
 */
fun trendPoints(history: List<DayRow>): List<TrendPoint> {
    val sorted = history.sortedBy { it.localDate }
    val forecasts = HashMap<String, Int>()
    sorted.forEach { row -> row.forecast?.let { forecasts[it.forDate] = it.score } } // later rows win
    return sorted.map { row ->
        TrendPoint(
            date = row.localDate,
            readiness = row.readiness?.score,
            forecastForThisDay = forecasts[row.localDate],
            hrv = row.metrics?.hrv,
            sleepH = row.metrics?.sleepH,
            rhr = row.metrics?.rhr,
        )
    }
}
