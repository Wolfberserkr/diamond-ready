package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.StatRow

/** A stat (or the overall level, key "all") that went up a level; [label] is already in capitals. */
data class LevelUp(val key: String, val label: String, val level: Int)

/** Banner copy, e.g. "STRENGTH reached level 4". */
fun LevelUp.message(): String = "$label reached level $level"

/**
 * Stats whose level rose between two snapshots, in stat order with overall last. A null [previous]
 * (first install, first load) gives none, as does a stat missing from [previous].
 */
fun levelUps(previous: List<StatRow>?, current: List<StatRow>): List<LevelUp> {
    if (previous == null) return emptyList()
    val order = STAT_ORDER.map { (key, name) -> key to name.uppercase() } + ("all" to "OVERALL")
    return order.mapNotNull { (key, label) ->
        val before = previous.firstOrNull { it.stat == key } ?: return@mapNotNull null
        val now = current.firstOrNull { it.stat == key } ?: return@mapNotNull null
        if (now.level > before.level) LevelUp(key, label, now.level) else null
    }
}
