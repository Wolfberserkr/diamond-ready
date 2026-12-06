package com.wolfberserkr.huginn.core.today

import java.time.LocalDate

/**
 * Lines from the Hávamál in Henry Adams Bellows' 1923 translation (The Poetic Edda; public domain), shown one a day
 * under the date on Today. Each line must be copied verbatim from a published copy of that translation, never written
 * from memory: trim only at a stanza's own punctuation, at most 220 characters, no stanza numbers, brackets or emoji.
 * Note the stanza number beside each line.
 *
 * Empty until the text can be fetched (the source sites were unreachable when this was built); Today hides the line
 * while it is empty.
 */
val PROVERBS: List<String> = emptyList()

/**
 * The line for [date]: the same all day, and no repeats within `lines.size` days. Steps through the list by a stride
 * coprime with its size, so consecutive days don't show neighbouring stanzas. Null when there are no lines.
 */
fun proverbFor(date: LocalDate, lines: List<String> = PROVERBS): String? {
    val n = lines.size
    if (n == 0) return null
    val stride = listOf(37L, 41L, 43L).first { gcd(it, n.toLong()) == 1L }
    return lines[Math.floorMod(date.toEpochDay() * stride, n.toLong()).toInt()]
}

private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
