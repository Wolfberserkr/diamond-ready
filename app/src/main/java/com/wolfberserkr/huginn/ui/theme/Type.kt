package com.wolfberserkr.huginn.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wolfberserkr.huginn.R

val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

val HuginnTypography = Typography(
    displayLarge = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 64.sp, color = Amber),
    headlineMedium = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = OnDark),
    titleMedium = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = OnDark),
    bodyLarge = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = OnDark),
    labelMedium = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Muted),
)
