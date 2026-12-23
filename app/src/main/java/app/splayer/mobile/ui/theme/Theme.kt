package app.splayer.mobile.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val SPlayerLightColors = lightColorScheme(
    primary = Color(0xFFC02E52),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDADC),
    onPrimaryContainer = Color(0xFF410013),
    secondary = Color(0xFF5C5862),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF6E3E7),
    onSecondaryContainer = Color(0xFF1D1B22),
    tertiary = Color(0xFF6B5D4D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3ECE2),
    onTertiaryContainer = Color(0xFF241B10),
    background = Color(0xFFFFF9F9),
    onBackground = Color(0xFF18171B),
    surface = Color(0xFFFFF9F9),
    onSurface = Color(0xFF18171B),
    surfaceVariant = Color(0xFFEFEDF2),
    onSurfaceVariant = Color(0xFF625F68),
    outline = Color(0xFF8C8893),
    outlineVariant = Color(0xFFE2DFE6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F5F8),
    surfaceContainer = Color(0xFFF1F0F4),
    surfaceContainerHigh = Color(0xFFECEAEF),
    surfaceContainerHighest = Color(0xFFE6E3EA),
)

private val SPlayerDarkColors = darkColorScheme(
    primary = Color(0xFFFF9DB4),
    onPrimary = Color(0xFF5E0D0C),
    primaryContainer = Color(0xFF852034),
    onPrimaryContainer = Color(0xFFFFDADC),
    secondary = Color(0xFFCBC6D2),
    onSecondary = Color(0xFF322F38),
    secondaryContainer = Color(0xFF493139),
    onSecondaryContainer = Color(0xFFEEEBF2),
    tertiary = Color(0xFFDDC8A8),
    onTertiary = Color(0xFF3C2E18),
    tertiaryContainer = Color(0xFF4B3D28),
    onTertiaryContainer = Color(0xFFF7E7CE),
    background = Color(0xFF101013),
    onBackground = Color(0xFFECEAF0),
    surface = Color(0xFF101013),
    onSurface = Color(0xFFECEAF0),
    surfaceVariant = Color(0xFF36333C),
    onSurfaceVariant = Color(0xFFAFAAB6),
    outline = Color(0xFF797480),
    outlineVariant = Color(0xFF322F38),
    surfaceContainerLowest = Color(0xFF0C0B0E),
    surfaceContainerLow = Color(0xFF18171C),
    surfaceContainer = Color(0xFF1E1D23),
    surfaceContainerHigh = Color(0xFF25232B),
    surfaceContainerHighest = Color(0xFF2F2C36),
)

private val SPlayerShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val SPlayerTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/**
 * themeMode: 0 = follow system, 1 = light, 2 = dark
 */
@Composable
fun SPlayerTheme(
    themeMode: Int,
    dynamicColor: Boolean,
    amoledBlack: Boolean,
    forceDarkBars: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = themeMode == 2 || (themeMode == 0 && systemDark)
    val context = LocalContext.current

    val baseScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> SPlayerDarkColors
        else -> SPlayerLightColors
    }

    // Keep album art distinct from the surrounding canvas, including with wallpaper colors.
    val neutral = if (dark) SPlayerDarkColors else SPlayerLightColors
    val balanced = baseScheme.copy(
        background = lerp(baseScheme.background, neutral.background, .60f),
        surface = lerp(baseScheme.surface, neutral.surface, .60f),
        surfaceContainerLow = lerp(baseScheme.surfaceContainerLow, neutral.surfaceContainerLow, .54f),
        surfaceContainer = lerp(baseScheme.surfaceContainer, neutral.surfaceContainer, .54f),
        surfaceContainerHigh = lerp(baseScheme.surfaceContainerHigh, neutral.surfaceContainerHigh, .54f),
    )
    val colorScheme = if (dark && amoledBlack) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0B),
            surfaceContainer = Color(0xFF121214),
            surfaceContainerHigh = Color(0xFF1B1B1E),
            surfaceContainerHighest = Color(0xFF242428),
        )
    } else {
        balanced
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val lightIcons = !dark && !forceDarkBars
            controller.isAppearanceLightStatusBars = lightIcons
            controller.isAppearanceLightNavigationBars = lightIcons
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SPlayerTypography,
        shapes = SPlayerShapes,
        content = content,
    )
}
