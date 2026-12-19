package com.zedtv.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ZedDarkColorScheme = darkColorScheme(
  primary = ZedColors.Lime,
  onPrimary = ZedColors.OnLime,
  primaryContainer = ZedColors.LimeContainer,
  onPrimaryContainer = ZedColors.Lime,
  secondary = ZedColors.TextPrimary,
  onSecondary = ZedColors.Background,
  secondaryContainer = ZedColors.SurfaceHigh,
  onSecondaryContainer = ZedColors.TextPrimary,
  tertiary = ZedColors.Info,
  onTertiary = ZedColors.Background,
  background = ZedColors.Background,
  onBackground = ZedColors.TextPrimary,
  surface = ZedColors.Surface,
  onSurface = ZedColors.TextPrimary,
  surfaceVariant = ZedColors.SurfaceElevated,
  onSurfaceVariant = ZedColors.TextSecondary,
  surfaceContainerLowest = ZedColors.Background,
  surfaceContainerLow = ZedColors.Surface,
  surfaceContainer = ZedColors.SurfaceElevated,
  surfaceContainerHigh = ZedColors.SurfaceHigh,
  outline = ZedColors.Border,
  outlineVariant = ZedColors.Border,
  error = ZedColors.Danger,
  onError = ZedColors.Background,
  errorContainer = ZedColors.DangerContainer,
  onErrorContainer = ZedColors.Danger
)

val ZedShapes = Shapes(
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ZedTvTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = ZedDarkColorScheme,
    typography = ZedTypography,
    shapes = ZedShapes,
    content = content
  )
}
