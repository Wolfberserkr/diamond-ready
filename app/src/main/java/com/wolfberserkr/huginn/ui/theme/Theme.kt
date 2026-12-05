package com.wolfberserkr.huginn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val HuginnColors = darkColorScheme(
    primary = Amber,
    onPrimary = Black,
    background = Black,
    onBackground = OnDark,
    surface = Black,
    onSurface = OnDark,
    error = Red,
)

@Composable
fun HuginnTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = HuginnColors, typography = HuginnTypography, content = content)
}
