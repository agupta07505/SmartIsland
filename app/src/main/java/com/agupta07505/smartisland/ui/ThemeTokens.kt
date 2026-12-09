/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object AppDesignTokens {
    val CardCornerRadius = 20.dp
    val InnerCornerRadius = 14.dp
    val PillCornerRadius = 14.dp
    val SearchCornerRadius = 28.dp
    val CardPadding = 16.dp
    val GroupSpacing = 12.dp
    val SectionSpacing = 16.dp
}

internal val SmartIslandTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.15.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.25.sp
    )
)

@Immutable
internal data class AppSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color
)

internal val LocalAppSemanticColors = staticCompositionLocalOf {
    appSemanticColors(dark = false, liquidGlass = false)
}

internal val MaterialTheme.semanticColors: AppSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalAppSemanticColors.current

internal fun appSemanticColors(dark: Boolean, liquidGlass: Boolean): AppSemanticColors {
    val containerAlpha = if (liquidGlass) 0.78f else 1f
    return if (dark) {
        AppSemanticColors(
            success = Color(0xFF4ADE80),
            onSuccess = Color(0xFF003919),
            successContainer = Color(0xFF0A4725).copy(alpha = containerAlpha),
            onSuccessContainer = Color(0xFFA7F3D0),
            warning = Color(0xFFFBBF24),
            onWarning = Color(0xFF422C00),
            warningContainer = Color(0xFF563A00).copy(alpha = containerAlpha),
            onWarningContainer = Color(0xFFFDE68A),
            info = Color(0xFF60A5FA),
            onInfo = Color(0xFF002F65),
            infoContainer = Color(0xFF163D6E).copy(alpha = containerAlpha),
            onInfoContainer = Color(0xFFDBEAFE)
        )
    } else {
        AppSemanticColors(
            success = Color(0xFF15803D),
            onSuccess = Color(0xFFFFFFFF),
            successContainer = Color(0xFFDCFCE7).copy(alpha = containerAlpha),
            onSuccessContainer = Color(0xFF14532D),
            warning = Color(0xFFB45309),
            onWarning = Color(0xFFFFFFFF),
            warningContainer = Color(0xFFFEF3C7).copy(alpha = containerAlpha),
            onWarningContainer = Color(0xFF78350F),
            info = Color(0xFF1D4ED8),
            onInfo = Color(0xFFFFFFFF),
            infoContainer = Color(0xFFDBEAFE).copy(alpha = containerAlpha),
            onInfoContainer = Color(0xFF1E3A8A)
        )
    }
}
