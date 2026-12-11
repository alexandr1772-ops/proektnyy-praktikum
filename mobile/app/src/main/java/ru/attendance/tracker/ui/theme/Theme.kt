package ru.attendance.tracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Современная минималистичная палитра (светлая и тёмная темы). */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val background: Color,
    val title: Color,
    val subtitle: Color,
    val label: Color,
    val muted: Color,
    val placeholder: Color,
    val input: Color,
    val icon: Color,
    val fieldFill: Color,
    val fieldBorder: Color,
    val primary: Color,
    val onPrimary: Color,
    val error: Color,
    // Карточки и вспомогательные поверхности
    val card: Color,
    val cardBorder: Color,
    val soft: Color,
    val track: Color,
    val divider: Color,
    val navBar: Color,
    val chipOff: Color,
    // Статусы
    val success: Color,
    val successSoft: Color,
    val successText: Color,
    val warning: Color,
    val warningSoft: Color,
    val warningText: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerText: Color,
    val orange: Color,
    val orangeSoft: Color,
)

val LightAppColors = AppColors(
    isDark = false,
    background = Color(0xFFF5F6FA),
    title = Color(0xFF0F172A),
    subtitle = Color(0xFF334155),
    label = Color(0xFF334155),
    muted = Color(0xFF64748B),
    placeholder = Color(0xFF94A3B8),
    input = Color(0xFF0F172A),
    icon = Color(0xFF475569),
    fieldFill = Color(0xFFFFFFFF),
    fieldBorder = Color(0xFFDCE1EA),
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    error = Color(0xFFDC2626),
    card = Color.White,
    cardBorder = Color(0xFFE9ECF2),
    soft = Color(0xFFEEF1F6),
    track = Color(0xFFE7EBF2),
    divider = Color(0xFFF0F2F7),
    navBar = Color.White,
    chipOff = Color(0xFFF3F5F9),
    success = Color(0xFF10B981),
    successSoft = Color(0xFFECFDF5),
    successText = Color(0xFF047857),
    warning = Color(0xFFF59E0B),
    warningSoft = Color(0xFFFFFBEB),
    warningText = Color(0xFFB45309),
    danger = Color(0xFFEF4444),
    dangerSoft = Color(0xFFFEF2F2),
    dangerText = Color(0xFFDC2626),
    orange = Color(0xFFF97316),
    orangeSoft = Color(0xFFFFF7ED),
)

val DarkAppColors = AppColors(
    isDark = true,
    background = Color(0xFF0B0D12),
    title = Color(0xFFF1F5F9),
    subtitle = Color(0xFFCBD5E1),
    label = Color(0xFFCBD5E1),
    muted = Color(0xFF94A3B8),
    placeholder = Color(0xFF64748B),
    input = Color(0xFFF1F5F9),
    icon = Color(0xFF94A3B8),
    fieldFill = Color(0xFF141821),
    fieldBorder = Color(0xFF262D3D),
    primary = Color(0xFF3B82F6),
    onPrimary = Color.White,
    error = Color(0xFFF87171),
    card = Color(0xFF141821),
    cardBorder = Color(0xFF202634),
    soft = Color(0xFF1C2230),
    track = Color(0xFF232A3B),
    divider = Color(0xFF1E2433),
    navBar = Color(0xFF10131B),
    chipOff = Color(0xFF191F2C),
    success = Color(0xFF34D399),
    successSoft = Color(0xFF0D2B22),
    successText = Color(0xFF6EE7B7),
    warning = Color(0xFFFBBF24),
    warningSoft = Color(0xFF2F230C),
    warningText = Color(0xFFFCD34D),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0xFF311519),
    dangerText = Color(0xFFFCA5A5),
    orange = Color(0xFFFB923C),
    orangeSoft = Color(0xFF311E10),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

@Composable
fun AttendanceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkAppColors else LightAppColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            background = colors.background,
            surface = colors.card,
            onSurface = colors.title,
            error = colors.error,
        )
    } else {
        lightColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            background = colors.background,
            surface = Color.White,
            onSurface = colors.title,
            error = colors.error,
        )
    }
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
