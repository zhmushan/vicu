package com.zhmushan.vicu.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Semantic typography hierarchy matching iOS `DesignSystem/AppTypography.swift`.
 * All monetary, quantity, delta, and timestamp styles enforce `tnum` tabular numerals.
 */
@Immutable
data class VicuTypography(
    val pageTitle: TextStyle,
    val heroLabel: TextStyle,
    val heroValue: TextStyle,
    val heroDelta: TextStyle,
    val sectionHeader: TextStyle,
    val rowTitle: TextStyle,
    val rowValue: TextStyle,
    val rowMeta: TextStyle,
    val control: TextStyle,
    val chip: TextStyle,
    val caption: TextStyle,
) {
    fun withTabularNumbers(style: TextStyle): TextStyle =
        style.copy(fontFeatureSettings = TABULAR_NUMBERS_FEATURE)

    companion object {
        const val TABULAR_NUMBERS_FEATURE = "tnum"

        val Default = VicuTypography(
            pageTitle = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                lineHeight = 36.sp,
            ),
            heroLabel = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
            heroValue = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 40.sp,
                fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
            ),
            heroDelta = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
            ),
            sectionHeader = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
            rowTitle = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
            rowValue = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
            ),
            rowMeta = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            ),
            control = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
            chip = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
            caption = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
        )
    }
}
