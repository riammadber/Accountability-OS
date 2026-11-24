package com.accountabilityos.app.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.accountabilityos.app.core.strings.AppStrings
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.AppLanguage

private val AccountabilityLightColorScheme = lightColorScheme(
    primary = ForestEmerald,
    onPrimary = Color.White,
    primaryContainer = ForestEmeraldSoft,
    onPrimaryContainer = ForestEmeraldDark,
    secondary = AntiqueGold,
    onSecondary = Color.White,
    secondaryContainer = AntiqueGoldSoft,
    onSecondaryContainer = AntiqueGoldDark,
    tertiary = WarmSlate,
    onTertiary = Color.White,
    tertiaryContainer = MutedSlateSoft,
    onTertiaryContainer = CharcoalInk,
    background = WarmAlabaster,
    onBackground = CharcoalInk,
    surface = PureCardWhite,
    onSurface = CharcoalInk,
    surfaceVariant = WarmSurfaceContainer,
    onSurfaceVariant = WarmSlate,
    outline = CardHairlineBorder,
    error = CrimsonDestructive,
    onError = Color.White,
    errorContainer = CrimsonSoft,
    onErrorContainer = CrimsonDestructive
)

private val AccountabilityTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = CharcoalInk
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = CharcoalInk
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = CharcoalInk
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = CharcoalInk
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = CharcoalInk
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = WarmSlate
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun AccountabilityOSTheme(
    language: AppLanguage = AppLanguage.BANGLA,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalAppStrings provides AppStrings.forLanguage(language)) {
        MaterialTheme(
            colorScheme = AccountabilityLightColorScheme,
            typography = AccountabilityTypography,
            content = content
        )
    }
}
