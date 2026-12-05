package com.wolfberserkr.huginn.core

/** Readiness band. [argb] is the band color as an ARGB Long (0xAARRGGBB). */
enum class Band(val wire: String, val argb: Long) {
    READY("ready", 0xFF3DDC84),
    MODERATE("moderate", 0xFFFFB000),
    LOW("low", 0xFFE5322D);

    companion object {
        const val READY_MIN = 75
        const val MODERATE_MIN = 50

        fun parse(s: String?): Band? = entries.firstOrNull { it.wire == s }

        fun forScore(score: Int): Band = when {
            score >= READY_MIN -> READY
            score >= MODERATE_MIN -> MODERATE
            else -> LOW
        }
    }
}
