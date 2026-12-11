package com.wolfberserkr.huginn.core.sleipnir

import kotlin.math.roundToInt

/** Form (fitness − fatigue): above 5 fresh, −30..5 productive, below −30 overreaching (as the server's briefing line). */
enum class FormLabel(val text: String) { FRESH("fresh"), PRODUCTIVE("productive"), OVERREACHING("overreaching") }

fun formLabel(form: Double): FormLabel = when {
    form > 5.0 -> FormLabel.FRESH
    form < -30.0 -> FormLabel.OVERREACHING
    else -> FormLabel.PRODUCTIVE
}

/** Rounded with an explicit sign and a real minus: −13.2 → "−13", 4.6 → "+5", anything rounding to 0 → "0". */
fun signed(v: Double): String {
    val n = v.roundToInt()
    return when {
        n > 0 -> "+$n"
        n < 0 -> "−${-n}"
        else -> "0"
    }
}
