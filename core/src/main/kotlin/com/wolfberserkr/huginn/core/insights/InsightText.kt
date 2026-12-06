package com.wolfberserkr.huginn.core.insights

import com.wolfberserkr.huginn.core.data.Snapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The amber "Possible illness" card on Today. */
data class IllnessCard(val title: String, val lines: List<String>)

internal const val ILLNESS_TITLE = "Possible illness"
internal const val ILLNESS_ADVICE = "Rest, drink more, keep training easy today."
private const val PATTERNS_WAIT = "Patterns appear after a few weeks of data."

/** "Resting HR +7 bpm, HRV -22% vs your normal.", or null when there are no sign texts. */
internal fun signsSentence(texts: List<String>): String? =
    texts.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }
        ?.joinToString(", ")?.replaceFirstChar { it.uppercase() }?.let { "$it vs your normal." }

/** The card when the server's illness status is `watch` and its date is today or yesterday in [zone]; else null. */
fun illnessCard(snapshot: Snapshot, now: Instant, zone: ZoneId): IllnessCard? {
    val ill = snapshot.insights?.data?.illness ?: return null
    if (ill.status != "watch") return null
    val date = ill.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val today = now.atZone(zone).toLocalDate()
    if (date != today && date != today.minusDays(1)) return null
    return IllnessCard(ILLNESS_TITLE, listOfNotNull(signsSentence(ill.signs.map { it.text }), ILLNESS_ADVICE))
}

/** The heat acclimation line for the Ride card, plus the advice when the server gives one. Empty when not loaded. */
fun heatLines(snapshot: Snapshot): List<String> {
    val heat = snapshot.insights?.data?.heat ?: return emptyList()
    return listOfNotNull(heat.text.takeIf { it.isNotBlank() }, heat.advice?.takeIf { it.isNotBlank() })
}

/** (sentence, detail) per personal pattern, or the one waiting line when there are none yet. */
fun patternLines(snapshot: Snapshot): List<Pair<String, String>> =
    snapshot.insights?.data?.patterns.orEmpty().map { it.text to it.detail }
        .ifEmpty { listOf(PATTERNS_WAIT to "") }
