package com.wolfberserkr.huginn.ui.theme

import androidx.compose.ui.graphics.Color
import com.wolfberserkr.huginn.core.Band

val Black = Color(0xFF000000)
val Amber = Color(0xFFFFB000)
val Red = Color(0xFFE5322D)
val Green = Color(0xFF3DDC84)
val OnDark = Color(0xFFEDEDED)
val Muted = Color(0xFF8A8A8A)

/** Maps the core band (ARGB Long) to a Compose color. */
fun Band.color(): Color = Color(argb)
