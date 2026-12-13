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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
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
 * Nền màu pastel kèm họa tiết vector port 1-1 từ money-management-web (0 KB asset).
 * Tile 140dp được render sẵn 1 lần vào ImageBitmap và lặp lại bằng ImageShader.
 */
@Composable
fun ThemedPatternBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalAppPalette.current
    val density = LocalDensity.current
    val tileSizePx = with(density) { 140.dp.toPx().roundToInt().coerceAtLeast(1) }

    val patternBrush = remember(palette.id, tileSizePx) {
        if (palette.id == AppThemeId.EDITORIAL_SLATE) {
            null
        } else {
            val tileBitmap = createPatternTileBitmap(
                themeId = palette.id,
                tint = palette.patternColor,
                tileSizePx = tileSizePx,
                density = density
            )
            ShaderBrush(ImageShader(tileBitmap, TileMode.Repeated, TileMode.Repeated))
        }
    }

    val groupAlpha = when (palette.id) {
        AppThemeId.LAVENDER_MIST -> 0.14f
        AppThemeId.BLUSH_PETAL -> 0.13f
        AppThemeId.WARM_MOCHA -> 0.14f
        AppThemeId.EDITORIAL_SLATE -> 0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
    ) {
        if (patternBrush != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(brush = patternBrush, alpha = groupAlpha)
            }
        }
        content()
    }
}

private object PatternPaths {
    private fun parse(pathData: String): Path = PathParser().parsePathString(pathData).toPath()

    // Lavender Mist
    val crescentMoon by lazy { parse("M26 22a9 9 0 1 0 10 10 7 7 0 0 1-10-10z") }
    val sparkleLarge by lazy { parse("M98 26l2.5 5.5 5.5 2.5-5.5 2.5L98 42l-2.5-5.5L90 34l5.5-2.5z") }
    val fivePointStar by lazy { parse("M110 92l1.8 3.7 4 .6-2.9 2.8.7 4-3.6-1.9-3.6 1.9.7-4-2.9-2.8 4-.6z") }
    val sparkleSmall by lazy { parse("M32 104l2 4 4 2-4 2-2 4-2-4-4-2 4-2z") }

    // Blush Petal
    val heartLarge by lazy { parse("M30 28c0-4 3.5-7 7.5-7 2 0 3.7 1 4.5 2.4C42.8 22 44.5 21 46.5 21c4 0 7.5 3 7.5 7 0 6.5-12 13-12 13S30 34.5 30 28z") }
    val heartSmall by lazy { parse("M92 98c0-3 2.6-5.2 5.6-5.2 1.5 0 2.8.8 3.4 1.8.6-1 1.9-1.8 3.4-1.8 3 0 5.6 2.2 5.6 5.2 0 4.8-9 9.6-9 9.6s-9-4.8-9-9.6z") }
}

private fun createPatternTileBitmap(
    themeId: AppThemeId,
    tint: Color,
    tileSizePx: Int,
    density: Density
): ImageBitmap {
    val bitmap = ImageBitmap(tileSizePx, tileSizePx)
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
    val drawScope = CanvasDrawScope()
    val size = Size(tileSizePx.toFloat(), tileSizePx.toFloat())
    val s = tileSizePx / 140f

    drawScope.draw(density, LayoutDirection.Ltr, canvas, size) {
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
            when (themeId) {
                AppThemeId.LAVENDER_MIST -> drawLavenderTileContent(tint)
                AppThemeId.BLUSH_PETAL -> drawBlushTileContent(tint)
                AppThemeId.WARM_MOCHA -> drawMochaTileContent(tint)
                AppThemeId.EDITORIAL_SLATE -> Unit
            }
        }
    }
    return bitmap
}

private fun DrawScope.drawLavenderTileContent(tint: Color) {
    val stroke = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    drawPath(PatternPaths.crescentMoon, color = tint.copy(alpha = 0.18f))
    drawPath(PatternPaths.crescentMoon, color = tint, style = stroke)

    drawPath(PatternPaths.sparkleLarge, color = tint.copy(alpha = 0.22f))
    drawPath(PatternPaths.sparkleLarge, color = tint, style = stroke)

    drawCircle(color = tint, radius = 2f, center = Offset(56f, 68f))
    drawCircle(color = tint, radius = 2f, center = Offset(56f, 68f), style = stroke)

    drawPath(PatternPaths.fivePointStar, color = tint.copy(alpha = 0.18f))
    drawPath(PatternPaths.fivePointStar, color = tint, style = stroke)

    drawPath(PatternPaths.sparkleSmall, color = tint.copy(alpha = 0.16f))
    drawPath(PatternPaths.sparkleSmall, color = tint, style = stroke)

    drawCircle(color = tint, radius = 2.2f, center = Offset(78f, 116f))
    drawCircle(color = tint, radius = 2.2f, center = Offset(78f, 116f), style = stroke)
}

private fun DrawScope.drawBlushTileContent(tint: Color) {
    drawPath(PatternPaths.heartLarge, color = tint)

    withTransform({ rotate(degrees = -28f, pivot = Offset(104f, 34f)) }) {
        drawOval(
            color = tint,
            topLeft = Offset(104f - 6f, 34f - 3.5f),
            size = Size(12f, 7f)
        )
    }
    withTransform({ rotate(degrees = 24f, pivot = Offset(112f, 40f)) }) {
        drawOval(
            color = tint,
            topLeft = Offset(112f - 5.5f, 40f - 3.2f),
            size = Size(11f, 6.4f)
        )
    }

    drawCircle(color = tint, radius = 2.3f, center = Offset(66f, 68f))
    drawPath(PatternPaths.heartSmall, color = tint)

    withTransform({ rotate(degrees = 18f, pivot = Offset(34f, 102f)) }) {
        drawOval(
            color = tint,
            topLeft = Offset(34f - 6.2f, 102f - 3.5f),
            size = Size(12.4f, 7f)
        )
    }
    drawCircle(color = tint, radius = 2f, center = Offset(43f, 112f))
}

private fun DrawScope.drawMochaTileContent(tint: Color) {
    val stroke = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Bear 1: translate(20, 18) rotate(-10, 18, 18)
    withTransform({
        translate(left = 20f, top = 18f)
        rotate(degrees = -10f, pivot = Offset(18f, 18f))
    }) {
        drawBearFace(
            tint = tint,
            stroke = stroke,
            leftEar = Offset(8f, 9f),
            rightEar = Offset(28f, 9f),
            earRadius = 4.5f,
            headCenter = Offset(18f, 20f),
            headRx = 11.5f,
            headRy = 10f,
            leftEye = Offset(14f, 18f),
            rightEye = Offset(22f, 18f),
            eyeRadius = 1f,
            snoutCenter = Offset(18f, 22f),
            snoutRx = 3.2f,
            snoutRy = 2.3f,
            noseCenter = Offset(18f, 21.2f),
            noseRadius = 1f
        )
    }

    // Bear 2: translate(86, 80) rotate(12, 16, 16)
    withTransform({
        translate(left = 86f, top = 80f)
        rotate(degrees = 12f, pivot = Offset(16f, 16f))
    }) {
        drawBearFace(
            tint = tint,
            stroke = stroke,
            leftEar = Offset(7f, 8f),
            rightEar = Offset(25f, 8f),
            earRadius = 4f,
            headCenter = Offset(16f, 18f),
            headRx = 10.5f,
            headRy = 9f,
            leftEye = Offset(12.5f, 16.5f),
            rightEye = Offset(19.5f, 16.5f),
            eyeRadius = 0.9f,
            snoutCenter = Offset(16f, 20f),
            snoutRx = 2.8f,
            snoutRy = 2f,
            noseCenter = Offset(16f, 19.3f),
            noseRadius = 0.9f
        )
    }

    // Accent dots
    listOf(
        Offset(106f, 32f) to 2f,
        Offset(34f, 106f) to 2f,
        Offset(66f, 68f) to 1.6f
    ).forEach { (center, radius) ->
        drawCircle(color = tint, radius = radius, center = center)
        drawCircle(color = tint, radius = radius, center = center, style = stroke)
    }
}

private fun DrawScope.drawBearFace(
    tint: Color,
    stroke: Stroke,
    leftEar: Offset,
    rightEar: Offset,
    earRadius: Float,
    headCenter: Offset,
    headRx: Float,
    headRy: Float,
    leftEye: Offset,
    rightEye: Offset,
    eyeRadius: Float,
    snoutCenter: Offset,
    snoutRx: Float,
    snoutRy: Float,
    noseCenter: Offset,
    noseRadius: Float
) {
    // Ears
    drawCircle(color = tint.copy(alpha = 0.16f), radius = earRadius, center = leftEar)
    drawCircle(color = tint, radius = earRadius, center = leftEar, style = stroke)
    drawCircle(color = tint.copy(alpha = 0.16f), radius = earRadius, center = rightEar)
    drawCircle(color = tint, radius = earRadius, center = rightEar, style = stroke)

    // Head
    val headTopLeft = Offset(headCenter.x - headRx, headCenter.y - headRy)
    val headSize = Size(headRx * 2f, headRy * 2f)
    drawOval(color = tint.copy(alpha = 0.12f), topLeft = headTopLeft, size = headSize)
    drawOval(color = tint, topLeft = headTopLeft, size = headSize, style = stroke)

    // Eyes
    drawCircle(color = tint, radius = eyeRadius, center = leftEye)
    drawCircle(color = tint, radius = eyeRadius, center = leftEye, style = stroke)
    drawCircle(color = tint, radius = eyeRadius, center = rightEye)
    drawCircle(color = tint, radius = eyeRadius, center = rightEye, style = stroke)

    // Snout
    val snoutTopLeft = Offset(snoutCenter.x - snoutRx, snoutCenter.y - snoutRy)
    val snoutSize = Size(snoutRx * 2f, snoutRy * 2f)
    drawOval(color = tint.copy(alpha = 0.18f), topLeft = snoutTopLeft, size = snoutSize)
    drawOval(color = tint, topLeft = snoutTopLeft, size = snoutSize, style = stroke)

    // Nose
    drawCircle(color = tint, radius = noseRadius, center = noseCenter)
    drawCircle(color = tint, radius = noseRadius, center = noseCenter, style = stroke)
}
