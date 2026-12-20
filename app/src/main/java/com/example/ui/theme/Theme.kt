package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeAccent: String = "Cyber Neon",
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        // Futuristic Cyber Neon Dark Themes
        val primaryColor = when (themeAccent) {
            "Indigo Night" -> NeonViolet
            "Teal Breeze" -> NeonCyanDark
            else -> NeonCyan // "Cyber Neon"
        }
        val secondaryColor = when (themeAccent) {
            "Indigo Night" -> NeonMagenta
            "Teal Breeze" -> NeonCyan
            else -> NeonViolet // "Cyber Neon"
        }
        
        darkColorScheme(
            primary = primaryColor,
            onPrimary = Color.Black, // Hyper-legible dark text on neon glow backgrounds
            primaryContainer = NeonTonal,
            onPrimaryContainer = primaryColor,
            secondary = secondaryColor,
            onSecondary = Color.Black,
            secondaryContainer = Color(0xFF1E293B),
            onSecondaryContainer = secondaryColor,
            tertiary = SipRegistering,
            onTertiary = Color.Black,
            tertiaryContainer = Color(0xFF3F2E05),
            onTertiaryContainer = Color(0xFFFDE68A),
            background = NeonBg,
            onBackground = Color(0xFFF1F5F9),
            surface = NeonSurface,
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = NeonTonal,
            onSurfaceVariant = Color(0xFF94A3B8),
            error = SipFailed,
            onError = Color.White,
            errorContainer = Color(0xFF450A0A),
            onErrorContainer = Color(0xFFFECACA),
            outline = Color(0xFF475569),
            outlineVariant = Color(0xFF283548)
        )
    } else {
        // Custom Easy-on-the-Eyes Slate Light Themes
        val primaryColor = when (themeAccent) {
            "Indigo Night" -> Color(0xFF4F46E5) // Soft Elegant Indigo 600
            "Teal Breeze" -> SlateTeal
            else -> SlateTealDark // "Cyber Neon" -> default calm slate teal dark
        }
        val secondaryColor = when (themeAccent) {
            "Indigo Night" -> Color(0xFF6366F1) // Soft Indigo 500
            "Teal Breeze" -> Color(0xFF0F766E)
            else -> SlateTeal // "Cyber Neon" -> default calm slate teal
        }
        val primaryContainerColor = when (themeAccent) {
            "Indigo Night" -> Color(0xFFE0E7FF)
            else -> SlateTealLight
        }
        val onPrimaryContainerColor = when (themeAccent) {
            "Indigo Night" -> Color(0xFF312E81)
            else -> Color(0xFF134E4A)
        }

        lightColorScheme(
            primary = primaryColor,
            onPrimary = Color.White,
            primaryContainer = primaryContainerColor,
            onPrimaryContainer = onPrimaryContainerColor,
            secondary = secondaryColor,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE2E8F0),
            onSecondaryContainer = Color(0xFF1E293B),
            tertiary = Color(0xFFB45309), // High-contrast amber 700 for light theme readability
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFEF3C7),
            onTertiaryContainer = Color(0xFF78350F),
            background = EasyLightBg,
            onBackground = Color(0xFF0F172A), // Slate 900
            surface = EasyLightSurface,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = EasyLightBorder,
            onSurfaceVariant = Color(0xFF475569), // Slate 600
            error = Color(0xFFDC2626),
            onError = Color.White,
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF7F1D1D),
            outline = Color(0xFF94A3B8),
            outlineVariant = EasyLightBorder
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun emeraldAccentColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF047857) else Color(0xFF10B981)

@Composable
fun amberAccentColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFFB45309) else Color(0xFFF59E0B)

@Composable
fun violetAccentColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF6D28D9) else Color(0xFF8B5CF6)
