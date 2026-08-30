package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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
            secondary = secondaryColor,
            tertiary = SipRegistering,
            background = NeonBg,
            surface = NeonSurface,
            onPrimary = Color.Black, // Hyper-legible dark text on neon glow backgrounds
            onBackground = Color(0xFFF1F5F9),
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = NeonTonal,
            onSurfaceVariant = Color(0xFF94A3B8)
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

        lightColorScheme(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = SipRegistering,
            background = EasyLightBg,
            surface = EasyLightSurface,
            onPrimary = Color.White,
            onBackground = Color(0xFF0F172A), // Slate 900
            onSurface = Color(0xFF0F172A),
            surfaceVariant = EasyLightBorder,
            onSurfaceVariant = Color(0xFF475569) // Slate 600
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
