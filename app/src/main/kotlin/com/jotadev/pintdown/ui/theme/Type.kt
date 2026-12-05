package com.jotadev.pintdown.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jotadev.pintdown.R

/** Instrument Sans (OFL-1.1), the web app's font, bundled as one variable TTF. */
@OptIn(ExperimentalTextApi::class)
private fun instrument(weight: Int) = Font(
    R.font.instrument_sans,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val InstrumentSans = FontFamily(instrument(400), instrument(500), instrument(600), instrument(700))

private fun style(size: Int, weight: FontWeight, line: Float, tracking: Float = 0f) = TextStyle(
    fontFamily = InstrumentSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = (size * line).sp,
    letterSpacing = tracking.em,
)

val PtTypography = Typography(
    displayLarge = style(52, FontWeight.SemiBold, 1.04f, -0.025f),
    displayMedium = style(42, FontWeight.SemiBold, 1.05f, -0.025f),
    displaySmall = style(34, FontWeight.SemiBold, 1.06f, -0.025f),
    headlineMedium = style(26, FontWeight.SemiBold, 1.15f, -0.02f),
    headlineSmall = style(22, FontWeight.SemiBold, 1.2f, -0.015f),
    titleLarge = style(20, FontWeight.SemiBold, 1.25f, -0.01f),
    titleMedium = style(17, FontWeight.SemiBold, 1.3f),
    titleSmall = style(15, FontWeight.Medium, 1.3f),
    bodyLarge = style(17, FontWeight.Normal, 1.5f),
    bodyMedium = style(15, FontWeight.Normal, 1.45f),
    bodySmall = style(13, FontWeight.Normal, 1.4f),
    labelLarge = style(16, FontWeight.Medium, 1.25f),
    labelMedium = style(14, FontWeight.Medium, 1.25f),
    labelSmall = style(12, FontWeight.Medium, 1.2f),
)
