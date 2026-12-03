package com.openfolio.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.openfolio.R

private val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val OpenFolioTypography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.withInter().copy(letterSpacing = (-0.5).sp),
        displayMedium = base.displayMedium.withInter().copy(letterSpacing = (-0.4).sp),
        displaySmall = base.displaySmall.withInter().copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            lineHeight = 40.sp,
        ),
        headlineLarge = base.headlineLarge.withInter().copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        headlineMedium = base.headlineMedium.withInter().copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = base.headlineSmall.withInter().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.withInter().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.withInter().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.withInter().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.withInter().copy(lineHeight = 22.sp),
        bodyMedium = base.bodyMedium.withInter().copy(lineHeight = 20.sp),
        bodySmall = base.bodySmall.withInter().copy(lineHeight = 16.sp),
        labelLarge = base.labelLarge.withInter().copy(fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.withInter().copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.withInter().copy(fontWeight = FontWeight.Medium),
    )
}

private fun TextStyle.withInter(): TextStyle = copy(fontFamily = InterFontFamily)

@Composable
fun OpenFolioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    check(!dynamicColor) { "Dynamic color is disabled to preserve the OpenFolio design system." }
    val openFolioColors = if (darkTheme) DarkOpenFolioColors else LightOpenFolioColors
    val materialColors = if (darkTheme) {
        darkColorScheme(
            primary = openFolioColors.brand,
            onPrimary = openFolioColors.onAccent,
            primaryContainer = openFolioColors.brandSubtle,
            onPrimaryContainer = openFolioColors.brand,
            background = openFolioColors.background,
            onBackground = openFolioColors.content,
            surface = openFolioColors.surface,
            onSurface = openFolioColors.content,
            surfaceVariant = openFolioColors.surfaceSubtle,
            onSurfaceVariant = openFolioColors.muted,
            outline = openFolioColors.border,
            outlineVariant = openFolioColors.divider,
            error = openFolioColors.lossGlyph,
            onError = openFolioColors.onAccent,
        )
    } else {
        lightColorScheme(
            primary = openFolioColors.brand,
            onPrimary = openFolioColors.onAccent,
            primaryContainer = openFolioColors.brandSubtle,
            onPrimaryContainer = openFolioColors.brand,
            background = openFolioColors.background,
            onBackground = openFolioColors.content,
            surface = openFolioColors.surface,
            onSurface = openFolioColors.content,
            surfaceVariant = openFolioColors.surfaceSubtle,
            onSurfaceVariant = openFolioColors.muted,
            outline = openFolioColors.border,
            outlineVariant = openFolioColors.divider,
            error = openFolioColors.lossGlyph,
            onError = openFolioColors.onAccent,
        )
    }

    CompositionLocalProvider(LocalOpenFolioColors provides openFolioColors) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = OpenFolioTypography,
            content = content,
        )
    }
}
