package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color

private val SleekColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),           // Sleek Accent Purple
    onPrimary = Color(0xFF381E72),         // Deep Slate Violet
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    background = Color(0xFF1C1B1F),        // Main background
    onBackground = Color(0xFFE6E1E5),      // Warm text
    surface = Color(0xFF25232A),           // Bottom container cards
    onSurface = Color(0xFFE6E1E5),         // On Surface Text
    surfaceVariant = Color(0xFF49454F),    // M3 control neutral backgrounds
    onSurfaceVariant = Color(0xFFCAC4D0),  // M3 control labels
    outline = Color(0xFF938F99),            // Subdued separators
    surfaceDim = Color(0xFF141316)
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true, // Force Dark mode as premium slideshow baseline
  dynamicColor: Boolean = false, // True to prevent system-wide override of customized Sleek colors
  content: @Composable () -> Unit,
) {
  val colorScheme = SleekColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content
  )
}
