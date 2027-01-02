@file:OptIn(ExperimentalTextApi::class)

package com.aman4india.backrow.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.aman4india.backrow.R

// Anek by Ek Type, drawn as one family across India's scripts. One variable font file covers both
// uses: normal width for reading, and expanded for names and titles.
private fun anek(weight: FontWeight, width: Float) = Font(
    resId = R.font.anek_latin,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.width(width)
    )
)

private val Weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
private val Reading = FontFamily(Weights.map { anek(it, width = 100f) })
private val Wide = FontFamily(Weights.map { anek(it, width = 118f) })

private fun style(family: FontFamily, weight: FontWeight, size: TextUnit, line: TextUnit) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size, lineHeight = line)

private val Default = Typography()

val Typography = Typography(
    displayLarge = Default.displayLarge.copy(fontFamily = Wide),
    displayMedium = Default.displayMedium.copy(fontFamily = Wide),
    displaySmall = style(Wide, FontWeight.Bold, 34.sp, 38.sp),
    headlineLarge = style(Wide, FontWeight.Bold, 30.sp, 34.sp),
    headlineMedium = style(Wide, FontWeight.Bold, 26.sp, 30.sp),
    headlineSmall = style(Wide, FontWeight.SemiBold, 22.sp, 28.sp),
    titleLarge = style(Wide, FontWeight.Bold, 21.sp, 26.sp),
    titleMedium = style(Reading, FontWeight.SemiBold, 17.sp, 22.sp),
    titleSmall = style(Reading, FontWeight.SemiBold, 15.sp, 20.sp),
    bodyLarge = style(Reading, FontWeight.Normal, 17.sp, 24.sp),
    bodyMedium = style(Reading, FontWeight.Normal, 15.sp, 21.sp),
    bodySmall = style(Reading, FontWeight.Normal, 13.sp, 18.sp),
    labelLarge = style(Reading, FontWeight.SemiBold, 16.sp, 20.sp),
    labelMedium = style(Reading, FontWeight.Medium, 13.sp, 16.sp),
    labelSmall = style(Reading, FontWeight.Medium, 12.sp, 16.sp)
)
