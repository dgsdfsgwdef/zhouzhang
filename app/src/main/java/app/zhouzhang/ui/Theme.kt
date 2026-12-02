package app.zhouzhang.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ZColors(
    val bg: Color,
    val surface: Color,
    val sunk: Color,
    val border: Color,
    val hairline: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val accent: Color,
    val accentFill: Color,
    val onAccent: Color,
    val up: Color,
    val upBg: Color,
    val down: Color,
    val downBg: Color,
    val barIdle: Color,
)

val LightColors = ZColors(
    bg = Color(0xFFF7F5F0),
    surface = Color(0xFFFFFFFF),
    sunk = Color(0xFFF0EDE5),
    border = Color(0xFFD5CCB8),
    hairline = Color(0xFFE3DCCD),
    text = Color(0xFF171B21),
    text2 = Color(0xFF5A6069),
    text3 = Color(0xFF676D75),
    accent = Color(0xFFA25A09),
    accentFill = Color(0xFFD9821B),
    onAccent = Color(0xFF2A1A04),
    up = Color(0xFFB3352A),
    upBg = Color(0xFFFBEEEC),
    down = Color(0xFF2C6E52),
    downBg = Color(0xFFEDF5F1),
    barIdle = Color(0xFFCFC7B6),
)

val DarkColors = ZColors(
    bg = Color(0xFF14161A),
    surface = Color(0xFF1C1F25),
    sunk = Color(0xFF24282F),
    border = Color(0xFF2C3138),
    hairline = Color(0xFF23272E),
    text = Color(0xFFEDE9E0),
    text2 = Color(0xFFA2A8B2),
    text3 = Color(0xFF8B9199),
    accent = Color(0xFFF2A93B),
    accentFill = Color(0xFFF2A93B),
    onAccent = Color(0xFF2A1A04),
    up = Color(0xFFE8705F),
    upBg = Color(0xFF3B2222),
    down = Color(0xFF6FBF9A),
    downBg = Color(0xFF1E3329),
    barIdle = Color(0xFF3A3F48),
)

val LocalZColors = staticCompositionLocalOf { LightColors }

object Ink {
    val Bg: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.bg
    val Surface: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.surface
    val Sunk: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.sunk
    val Border: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.border
    val Hairline: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.hairline
    val Text: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.text
    val Text2: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.text2
    val Text3: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.text3
    val Accent: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.accent
    val AccentFill: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.accentFill
    val OnAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.onAccent
    val Up: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.up
    val UpBg: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.upBg
    val Down: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.down
    val DownBg: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.downBg
    val BarIdle: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalZColors.current.barIdle
}

private fun zTypography() = Typography(
    displayLarge = ZType.display,
    displayMedium = ZType.display,
    displaySmall = ZType.displaySmall,
    headlineLarge = ZType.display,
    headlineMedium = ZType.displaySmall,
    headlineSmall = ZType.title,
    titleLarge = ZType.title,
    titleMedium = ZType.titleSmall,
    titleSmall = ZType.bodySmall,
    bodyLarge = ZType.body,
    bodyMedium = ZType.bodySmall,
    bodySmall = ZType.secondary,
    labelLarge = ZType.titleSmall,
    labelMedium = ZType.secondary,
    labelSmall = ZType.caption,
)

@Composable
fun ZhouTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val c = if (darkTheme) DarkColors else LightColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = c.accentFill,
            onPrimary = c.onAccent,
            secondary = c.accent,
            onSecondary = c.surface,
            background = c.bg,
            onBackground = c.text,
            surface = c.surface,
            onSurface = c.text,
            surfaceVariant = c.sunk,
            onSurfaceVariant = c.text2,
            outline = c.border,
            outlineVariant = c.hairline,
            error = c.up,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = c.accentFill,
            onPrimary = c.onAccent,
            secondary = c.accent,
            onSecondary = c.surface,
            background = c.bg,
            onBackground = c.text,
            surface = c.surface,
            onSurface = c.text,
            surfaceVariant = c.sunk,
            onSurfaceVariant = c.text2,
            outline = c.border,
            outlineVariant = c.hairline,
            error = c.up,
            onError = Color.White,
        )
    }
    CompositionLocalProvider(LocalZColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = zTypography(), content = content)
    }
}
