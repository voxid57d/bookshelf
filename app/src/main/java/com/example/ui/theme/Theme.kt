package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = GeoPrimaryDark,
    secondary = GeoSecondaryDark,
    tertiary = GeoSurfaceVariantDark,
    background = GeoBgDark,
    surface = GeoSurfaceDark,
    onPrimary = GeoOnPrimaryDark,
    onSecondary = GeoBgDark,
    onBackground = Color(0xFFE6E1E5),
    onSurface = Color(0xFFE6E1E5),
    outline = GeoOutlineDark,
    surfaceVariant = GeoSurfaceVariantDark
  )

private val LightColorScheme =
  lightColorScheme(
    primary = GeoPrimaryLight,
    secondary = GeoSecondaryLight,
    tertiary = GeoSurfaceVariantLight,
    background = GeoBgLight,
    surface = GeoSurfaceLight,
    onPrimary = GeoOnPrimaryLight,
    onSecondary = GeoBgLight,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    outline = GeoOutlineLight,
    surfaceVariant = GeoSurfaceVariantLight
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  // Disable dynamic color by default so users enjoy the custom premium warm leather style
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
