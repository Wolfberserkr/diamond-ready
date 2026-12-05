package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.BodyFatPoint
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.WeighIn

/** One day on the Trends charts. Null values are gaps. */
data class TrendPoint(
    val date: String,
    val readiness: Int?,
    val forecastForThisDay: Int?,
    val hrv: Double? = null,
    val sleepH: Double? = null,
    val rhr: Double? = null,
    val bodyBattery: Double? = null,
    val weightKg: Double? = null,
    val bodyFatPct: Double? = null,
)

/**
 * Oldest-first points, one per history row. [TrendPoint.forecastForThisDay] is the forecast whose `forDate` equals
 * the day, taken from whichever row stores it (matched by date, never by position, so a missing day does not mispair).
 * Weight and body fat are the reading on that date; with several readings on one date the last in the list wins.
 * Readings on dates without a history row are not shown.
 */
fun trendPoints(
    history: List<DayRow>,
    weighIns: List<WeighIn> = emptyList(),
    bodyFat: List<BodyFatPoint> = emptyList(),
): List<TrendPoint> {
    val sorted = history.sortedBy { it.localDate }
    val forecasts = HashMap<String, Int>()
    sorted.forEach { row -> row.forecast?.let { forecasts[it.forDate] = it.score } } // later rows win
    val weights = weighIns.associate { it.date to it.kg } // last wins
    val fat = bodyFat.associate { it.date to it.pct }
    return sorted.map { row ->
        TrendPoint(
            date = row.localDate,
            readiness = row.readiness?.score,
            forecastForThisDay = forecasts[row.localDate],
            hrv = row.metrics?.hrv,
            sleepH = row.metrics?.sleepH,
            rhr = row.metrics?.rhr,
            bodyBattery = row.metrics?.bodyBattery,
            weightKg = weights[row.localDate],
            bodyFatPct = fat[row.localDate],
        )
    }
}
