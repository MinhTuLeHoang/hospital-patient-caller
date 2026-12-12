package com.hospital.patientcaller.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MedicalColors {
    val Background = Color(0xFFF4F7FA)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFEEF2F6)
    val Border = Color(0xFFE2E8F0)

    val TealPrimary = Color(0xFF0F766E)
    val TealAccent = Color(0xFF0D9488)
    val TealContainer = Color(0xFFCCFBF1)
    val OnTealContainer = Color(0xFF134E4A)

    val SlateDark = Color(0xFF1E293B)
    val SlateText = Color(0xFF0F172A)
    val SlateMuted = Color(0xFF64748B)

    val MicActive = Color(0xFFE11D48)
    val MicActiveBg = Color(0xFFFFF1F2)

    val SpeakerActive = Color(0xFF0284C7)
    val SpeakerActiveBg = Color(0xFFF0F9FF)

    val WarnBg = Color(0xFFFEF3C7)
    val WarnText = Color(0xFF92400E)
    val ErrorBg = Color(0xFFFEE2E2)
    val ErrorText = Color(0xFF991B1B)
    val InfoBg = Color(0xFFE0F2FE)
    val InfoText = Color(0xFF075985)
}

private val LightMedicalColorScheme = lightColorScheme(
    primary = MedicalColors.TealPrimary,
    onPrimary = Color.White,
    primaryContainer = MedicalColors.TealContainer,
    onPrimaryContainer = MedicalColors.OnTealContainer,
    secondary = MedicalColors.SpeakerActive,
    onSecondary = Color.White,
    secondaryContainer = MedicalColors.SpeakerActiveBg,
    onSecondaryContainer = MedicalColors.SlateText,
    background = MedicalColors.Background,
    onBackground = MedicalColors.SlateText,
    surface = MedicalColors.Surface,
    onSurface = MedicalColors.SlateText,
    surfaceVariant = MedicalColors.SurfaceMuted,
    onSurfaceVariant = MedicalColors.SlateMuted,
    outlineVariant = MedicalColors.Border,
    error = MedicalColors.MicActive,
    errorContainer = MedicalColors.ErrorBg,
    onErrorContainer = MedicalColors.ErrorText
)

@Composable
fun HospitalCallerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightMedicalColorScheme,
        content = content
    )
}
