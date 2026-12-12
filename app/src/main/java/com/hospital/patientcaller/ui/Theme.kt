package com.hospital.patientcaller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.hospital.patientcaller.data.AppThemeId

data class AppThemePalette(
    val id: AppThemeId,
    val canvas: Color,
    val surface: Color,
    val subtle: Color,
    val border: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val primary: Color,
    val primarySoft: Color,
    val accent: Color,
    val accentSoft: Color,
    val patternColor: Color,
    // Semantic audio/status colors
    val micActive: Color = Color(0xFFE11D48),
    val micActiveBg: Color = Color(0xFFFFF1F2),
    val speakerActive: Color,
    val speakerActiveBg: Color,
    val warnBg: Color = Color(0xFFFEF3C7),
    val warnText: Color = Color(0xFF92400E),
    val errorBg: Color = Color(0xFFFEE2E2),
    val errorText: Color = Color(0xFF991B1B),
    val infoBg: Color = Color(0xFFE0F2FE),
    val infoText: Color = Color(0xFF075985)
)

object ThemePalettes {
    val LavenderMist = AppThemePalette(
        id = AppThemeId.LAVENDER_MIST,
        canvas = Color(0xFFF6F5FA),
        surface = Color(0xFFFFFFFF),
        subtle = Color(0xFFEFEDF7),
        border = Color(0xFFDED8EC),
        inkPrimary = Color(0xFF2B283A),
        inkSecondary = Color(0xFF5D5873),
        inkMuted = Color(0xFF8E89A4),
        primary = Color(0xFF5D6CE0),
        primarySoft = Color(0xFFEEF0FF),
        accent = Color(0xFF8266DC),
        accentSoft = Color(0xFFF4EFFF),
        patternColor = Color(0xFF8B7CE8),
        speakerActive = Color(0xFF5D6CE0),
        speakerActiveBg = Color(0xFFEEF0FF)
    )

    val BlushPetal = AppThemePalette(
        id = AppThemeId.BLUSH_PETAL,
        canvas = Color(0xFFFDF6F8),
        surface = Color(0xFFFFFFFF),
        subtle = Color(0xFFF8EBF0),
        border = Color(0xFFEBD0DA),
        inkPrimary = Color(0xFF3B2832),
        inkSecondary = Color(0xFF6E5360),
        inkMuted = Color(0xFF9F8490),
        primary = Color(0xFFCF6287),
        primarySoft = Color(0xFFFDF0F4),
        accent = Color(0xFF9A5FB5),
        accentSoft = Color(0xFFF7F0FA),
        patternColor = Color(0xFFD9779B),
        speakerActive = Color(0xFF9A5FB5),
        speakerActiveBg = Color(0xFFF7F0FA)
    )

    val WarmMocha = AppThemePalette(
        id = AppThemeId.WARM_MOCHA,
        canvas = Color(0xFFF8F4F0),
        surface = Color(0xFFFFFDFA),
        subtle = Color(0xFFEFE8E0),
        border = Color(0xFFDDD1C4),
        inkPrimary = Color(0xFF332922),
        inkSecondary = Color(0xFF66564A),
        inkMuted = Color(0xFF98877A),
        primary = Color(0xFF8F6448),
        primarySoft = Color(0xFFF6EFEA),
        accent = Color(0xFF946375),
        accentSoft = Color(0xFFF6EFF2),
        patternColor = Color(0xFF8F6448),
        speakerActive = Color(0xFF946375),
        speakerActiveBg = Color(0xFFF6EFF2)
    )

    val EditorialSlate = AppThemePalette(
        id = AppThemeId.EDITORIAL_SLATE,
        canvas = Color(0xFFF7F8FA),
        surface = Color(0xFFFFFFFF),
        subtle = Color(0xFFEFF2F6),
        border = Color(0xFFD8E0EA),
        inkPrimary = Color(0xFF1E2430),
        inkSecondary = Color(0xFF525C6E),
        inkMuted = Color(0xFF8590A3),
        primary = Color(0xFF485E82),
        primarySoft = Color(0xFFEEF2F8),
        accent = Color(0xFF6267B3),
        accentSoft = Color(0xFFF1F2FA),
        patternColor = Color(0xFF485E82),
        speakerActive = Color(0xFF6267B3),
        speakerActiveBg = Color(0xFFF1F2FA)
    )

    fun forId(id: AppThemeId): AppThemePalette = when (id) {
        AppThemeId.LAVENDER_MIST -> LavenderMist
        AppThemeId.BLUSH_PETAL -> BlushPetal
        AppThemeId.WARM_MOCHA -> WarmMocha
        AppThemeId.EDITORIAL_SLATE -> EditorialSlate
    }
}

val LocalAppPalette = staticCompositionLocalOf { ThemePalettes.LavenderMist }

@Composable
fun HospitalCallerTheme(
    themeId: AppThemeId = AppThemeId.LAVENDER_MIST,
    content: @Composable () -> Unit
) {
    val palette = ThemePalettes.forId(themeId)
    val colorScheme = lightColorScheme(
        primary = palette.primary,
        onPrimary = Color.White,
        primaryContainer = palette.primarySoft,
        onPrimaryContainer = palette.inkPrimary,
        secondary = palette.accent,
        onSecondary = Color.White,
        secondaryContainer = palette.accentSoft,
        onSecondaryContainer = palette.inkPrimary,
        background = palette.canvas,
        onBackground = palette.inkPrimary,
        surface = palette.surface,
        onSurface = palette.inkPrimary,
        surfaceVariant = palette.subtle,
        onSurfaceVariant = palette.inkSecondary,
        outlineVariant = palette.border,
        error = palette.micActive,
        errorContainer = palette.errorBg,
        onErrorContainer = palette.errorText
    )

    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

/**
 * Nền màu pastel kèm họa tiết vector tinh tế giống money-management-web,
 * vẽ trực tiếp bằng Compose Canvas (0 KB asset).
 */
@Composable
fun ThemedPatternBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tilePx = 140.dp.toPx()
            val cols = (size.width / tilePx).toInt() + 1
            val rows = (size.height / tilePx).toInt() + 1
            val tint = palette.patternColor

            for (r in 0..rows) {
                for (c in 0..cols) {
                    val ox = c * tilePx
                    val oy = r * tilePx
                    when (palette.id) {
                        AppThemeId.LAVENDER_MIST -> drawLavenderTile(ox, oy, tilePx, tint)
                        AppThemeId.BLUSH_PETAL -> drawBlushTile(ox, oy, tilePx, tint)
                        AppThemeId.WARM_MOCHA -> drawMochaTile(ox, oy, tilePx, tint)
                        AppThemeId.EDITORIAL_SLATE -> drawSlateTile(ox, oy, tilePx, tint)
                    }
                }
            }
        }
        content()
    }
}

private fun DrawScope.drawLavenderTile(ox: Float, oy: Float, tile: Float, tint: Color) {
    val s = tile / 140f
    // Sparkles & dots
    drawSparkle(ox + 98f * s, oy + 34f * s, 8f * s, tint.copy(alpha = 0.14f))
    drawSparkle(ox + 32f * s, oy + 110f * s, 6f * s, tint.copy(alpha = 0.12f))
    drawCircle(tint.copy(alpha = 0.13f), radius = 2.6f * s, center = Offset(ox + 56f * s, oy + 68f * s))
    drawCircle(tint.copy(alpha = 0.12f), radius = 2.4f * s, center = Offset(ox + 78f * s, oy + 116f * s))
    // Crescent moon
    drawCircle(
        color = tint.copy(alpha = 0.12f),
        radius = 8.5f * s,
        center = Offset(ox + 28f * s, oy + 28f * s),
        style = Stroke(width = 1.6f * s)
    )
    drawCircle(
        color = tint.copy(alpha = 0.08f),
        radius = 6f * s,
        center = Offset(ox + 112f * s, oy + 96f * s)
    )
}

private fun DrawScope.drawBlushTile(ox: Float, oy: Float, tile: Float, tint: Color) {
    val s = tile / 140f
    // Petals & soft dots
    drawOval(
        color = tint.copy(alpha = 0.11f),
        topLeft = Offset(ox + 96f * s, oy + 30f * s),
        size = Size(13f * s, 7f * s)
    )
    drawOval(
        color = tint.copy(alpha = 0.11f),
        topLeft = Offset(ox + 28f * s, oy + 98f * s),
        size = Size(12f * s, 7f * s)
    )
    drawCircle(tint.copy(alpha = 0.13f), radius = 3f * s, center = Offset(ox + 66f * s, oy + 68f * s))
    drawCircle(tint.copy(alpha = 0.10f), radius = 5.5f * s, center = Offset(ox + 38f * s, oy + 28f * s))
    drawCircle(tint.copy(alpha = 0.10f), radius = 5f * s, center = Offset(ox + 100f * s, oy + 102f * s))
}

private fun DrawScope.drawMochaTile(ox: Float, oy: Float, tile: Float, tint: Color) {
    val s = tile / 140f
    // Minimalist bear-ear motif & coffee dots
    drawBearBadge(ox + 32f * s, oy + 34f * s, 9f * s, tint.copy(alpha = 0.11f))
    drawBearBadge(ox + 100f * s, oy + 96f * s, 8f * s, tint.copy(alpha = 0.11f))
    drawCircle(tint.copy(alpha = 0.13f), radius = 2.4f * s, center = Offset(ox + 106f * s, oy + 32f * s))
    drawCircle(tint.copy(alpha = 0.13f), radius = 2.4f * s, center = Offset(ox + 34f * s, oy + 106f * s))
    drawCircle(tint.copy(alpha = 0.10f), radius = 2f * s, center = Offset(ox + 66f * s, oy + 68f * s))
}

private fun DrawScope.drawSlateTile(ox: Float, oy: Float, tile: Float, tint: Color) {
    val s = tile / 140f
    val stroke = Stroke(width = 1.4f * s)
    drawCircle(tint.copy(alpha = 0.10f), radius = 7f * s, center = Offset(ox + 34f * s, oy + 34f * s), style = stroke)
    drawRect(
        color = tint.copy(alpha = 0.09f),
        topLeft = Offset(ox + 96f * s, oy + 92f * s),
        size = Size(12f * s, 12f * s),
        style = stroke
    )
    drawCircle(tint.copy(alpha = 0.13f), radius = 2.2f * s, center = Offset(ox + 70f * s, oy + 68f * s))
    drawCircle(tint.copy(alpha = 0.11f), radius = 2f * s, center = Offset(ox + 106f * s, oy + 32f * s))
    drawCircle(tint.copy(alpha = 0.11f), radius = 2f * s, center = Offset(ox + 34f * s, oy + 108f * s))
}

private fun DrawScope.drawSparkle(cx: Float, cy: Float, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(cx, cy - r)
        lineTo(cx + r * 0.28f, cy - r * 0.28f)
        lineTo(cx + r, cy)
        lineTo(cx + r * 0.28f, cy + r * 0.28f)
        lineTo(cx, cy + r)
        lineTo(cx - r * 0.28f, cy + r * 0.28f)
        lineTo(cx - r, cy)
        lineTo(cx - r * 0.28f, cy - r * 0.28f)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawBearBadge(cx: Float, cy: Float, r: Float, color: Color) {
    drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(width = r * 0.18f))
    drawCircle(color = color, radius = r * 0.42f, center = Offset(cx - r * 0.72f, cy - r * 0.72f))
    drawCircle(color = color, radius = r * 0.42f, center = Offset(cx + r * 0.72f, cy - r * 0.72f))
}
