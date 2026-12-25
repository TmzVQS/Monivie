package app.monivie.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.monivie.data.Category

@Immutable
data class MvColors(
    val accent: Color,
    val onAccent: Color,
    val background: Color,
    val card: Color,
    val field: Color,
    val separator: Color,
    val text: Color,
    val textSecondary: Color,
    val good: Color,
    val bad: Color,
    val isDark: Boolean,
) {
    fun category(c: Category): Color = when (c) {
        Category.SLEEP -> if (isDark) Color(0xFF9A8CFF) else Color(0xFF6B5BE0)
        Category.HEART -> if (isDark) Color(0xFFFF6B70) else Color(0xFFD8343A)
        Category.BODY -> if (isDark) Color(0xFF45C4B5) else Color(0xFF13897C)
        Category.VITALS -> if (isDark) Color(0xFFF4B04F) else Color(0xFFB86E00)
        Category.ACTIVITY -> if (isDark) Color(0xFF5DD07A) else Color(0xFF248A3D)
        Category.NUTRITION -> if (isDark) Color(0xFF5AA8F5) else Color(0xFF1F6FC0)
        Category.MOBILITY -> if (isDark) Color(0xFF7FC7F0) else Color(0xFF0F7BA8)
        Category.WELLBEING -> if (isDark) Color(0xFFE8A0E0) else Color(0xFFA2449A)
        Category.CYCLE -> if (isDark) Color(0xFFFF8FB1) else Color(0xFFC2185B)
    }
}

private val Dark = MvColors(
    // Moni-vie : rouge ; Moni-sport : orange
    accent = if (app.monivie.Edition.sport) Color(0xFFFF8A3D) else Color(0xFFFF6A6E),
    onAccent = if (app.monivie.Edition.sport) Color(0xFF1F0D00) else Color(0xFF1A0607),
    background = Color.Black,
    card = Color(0xFF1C1C1E),
    field = Color(0xFF2C2C2E),
    separator = Color(0x5C787880),
    text = Color.White,
    textSecondary = Color(0xFFAEAEB6),
    good = Color(0xFF30D158),
    bad = Color(0xFFFF7A73),
    isDark = true,
)

private val Light = MvColors(
    accent = if (app.monivie.Edition.sport) Color(0xFFAD4705) else Color(0xFFC4242B),
    onAccent = Color.White,
    background = Color(0xFFF2F2F7),
    card = Color.White,
    field = Color(0xFFEAEAEF),
    separator = Color(0x2B3C3C43),
    text = Color.Black,
    textSecondary = Color(0xFF64646B),
    good = Color(0xFF1F7F3B),
    bad = Color(0xFFC6001A),
    isDark = false,
)

val LocalMv = staticCompositionLocalOf { Dark }

private fun MvColors.toMaterial(): ColorScheme =
    if (isDark) darkColorScheme(
        primary = accent, onPrimary = onAccent, primaryContainer = accent.copy(alpha = .22f).compositeOver(card), onPrimaryContainer = accent,
        secondary = accent, onSecondary = onAccent, secondaryContainer = field, onSecondaryContainer = text,
        background = background, onBackground = text, surface = background, onSurface = text,
        surfaceVariant = Color(0xFF3A3A3C), onSurfaceVariant = textSecondary,
        surfaceContainerLowest = card, surfaceContainerLow = Color(0xFF232326), surfaceContainer = Color(0xFF2A2A2D),
        surfaceContainerHigh = field, surfaceContainerHighest = Color(0xFF3F3F43), surfaceTint = Color.Transparent,
        outline = Color(0xFF7C7C82), outlineVariant = separator,
        error = bad, onError = Color(0xFF3A0604), errorContainer = Color(0xFF4A1513), onErrorContainer = Color(0xFFFFDAD7),
    ) else lightColorScheme(
        primary = accent, onPrimary = onAccent, primaryContainer = accent.copy(alpha = .13f).compositeOver(card), onPrimaryContainer = accent,
        secondary = accent, onSecondary = onAccent, secondaryContainer = field, onSecondaryContainer = text,
        background = background, onBackground = text, surface = background, onSurface = text,
        surfaceVariant = Color(0xFFE5E5EA), onSurfaceVariant = textSecondary,
        surfaceContainerLowest = card, surfaceContainerLow = Color(0xFFF7F7FA), surfaceContainer = Color(0xFFECECF1),
        surfaceContainerHigh = field, surfaceContainerHighest = Color(0xFFDDDDE3), surfaceTint = Color.Transparent,
        outline = Color(0xFF8A8A90), outlineVariant = separator,
        error = bad, onError = Color.White, errorContainer = Color(0xFFFFE1E0), onErrorContainer = Color(0xFF7A0010),
    )

private val MvType = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.018).em),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.012).em),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = (-0.01).em),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

/** [mode] : 0 = système, 1 = clair, 2 = sombre. */
@Composable
fun MonivieTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val colors = if (dark) Dark else Light
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalMv provides colors) {
        MaterialTheme(colorScheme = colors.toMaterial(), typography = MvType) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.text, content = content)
        }
    }
}

object Palette {
    val colors: MvColors @Composable get() = LocalMv.current
    /** Records, trophées, avertissements : doré lisible sur fond clair comme sur fond sombre. */
    val gold: Color @Composable get() = if (LocalMv.current.isDark) Color(0xFFF5A524) else Color(0xFF9A5B00)
}
