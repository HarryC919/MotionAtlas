package com.android.motionatlas.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val BaseTextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
)

val Typography = Typography(
    displayLarge = BaseTextStyle.copy(
        fontSize = 64.sp,
        lineHeight = 68.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        letterSpacing = (-1.5).sp,
    ),
    displaySmall = BaseTextStyle.copy(
        fontSize = 40.sp,
        lineHeight = 46.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = BaseTextStyle.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = BaseTextStyle.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTextStyle.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTextStyle.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    titleSmall = BaseTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = BaseTextStyle.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = BaseTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = BaseTextStyle.copy(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = BaseTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = BaseTextStyle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = BaseTextStyle.copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

internal val NumericTextStyle = BaseTextStyle.copy(
    fontSize = 23.sp,
    lineHeight = 29.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)
