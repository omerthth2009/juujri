package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// Bundled local multi-script fonts (IBM Plex Sans Arabic, Readex Pro)
val ReadexProDisplayFontFamily = FontFamily(
    Font(R.font.readex_pro, FontWeight.Normal),
    Font(R.font.readex_pro, FontWeight.Medium),
    Font(R.font.readex_pro, FontWeight.SemiBold),
    Font(R.font.readex_pro, FontWeight.Bold),
    Font(R.font.readex_pro, FontWeight.ExtraBold),
)

val IbmPlexArabicFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_arabic, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic, FontWeight.Bold),
    Font(R.font.ibm_plex_sans_arabic, FontWeight.ExtraBold),
)

val WesalTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = ReadexProDisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.2).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = ReadexProDisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.1).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = ReadexProDisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = ReadexProDisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = ReadexProDisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = IbmPlexArabicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
)

fun wesalTypography(fontScale: Float = 1f): Typography {
    val factor = fontScale.coerceIn(0.85f, 1.3f)
    if (factor == 1f) return WesalTypography
    fun TextStyle.scale(): TextStyle = copy(
        fontSize = (fontSize.value * factor).sp,
        lineHeight = (lineHeight.value * factor).sp,
    )
    return Typography(
        displayLarge = WesalTypography.displayLarge.scale(),
        displaySmall = WesalTypography.displaySmall.scale(),
        headlineMedium = WesalTypography.headlineMedium.scale(),
        headlineSmall = WesalTypography.headlineSmall.scale(),
        titleLarge = WesalTypography.titleLarge.scale(),
        titleMedium = WesalTypography.titleMedium.scale(),
        titleSmall = WesalTypography.titleSmall.scale(),
        bodyLarge = WesalTypography.bodyLarge.scale(),
        bodyMedium = WesalTypography.bodyMedium.scale(),
        bodySmall = WesalTypography.bodySmall.scale(),
        labelLarge = WesalTypography.labelLarge.scale(),
        labelMedium = WesalTypography.labelMedium.scale(),
        labelSmall = WesalTypography.labelSmall.scale(),
    )
}
