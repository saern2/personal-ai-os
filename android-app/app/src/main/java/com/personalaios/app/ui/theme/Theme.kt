package com.personalaios.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object OsColors {
    val Black = Color(0xFF000000)
    val Panel = Color(0xFF0E0B16)
    val PanelHigh = Color(0xFF171226)
    val Outline = Color(0xFF2C2542)
    val Violet = Color(0xFF8B5CF6)
    val VioletSoft = Color(0xFFC4B5FD)
    val VioletDeep = Color(0xFF2A1A5E)
    val Text = Color(0xFFF3F0FA)
    val TextDim = Color(0xFFA39BB8)
    val Good = Color(0xFF34D399)
    val Warn = Color(0xFFFBBF24)
    val Bad = Color(0xFFFB7185)
}

private val scheme = darkColorScheme(
    primary = OsColors.Violet,
    onPrimary = Color.White,
    primaryContainer = OsColors.VioletDeep,
    onPrimaryContainer = Color(0xFFE9E0FF),
    secondary = OsColors.VioletSoft,
    onSecondary = Color(0xFF1B1035),
    secondaryContainer = OsColors.PanelHigh,
    onSecondaryContainer = OsColors.Text,
    tertiary = OsColors.Good,
    background = OsColors.Black,
    onBackground = OsColors.Text,
    surface = OsColors.Black,
    onSurface = OsColors.Text,
    surfaceVariant = OsColors.PanelHigh,
    onSurfaceVariant = OsColors.TextDim,
    surfaceContainerLowest = OsColors.Black,
    surfaceContainerLow = OsColors.Panel,
    surfaceContainer = OsColors.Panel,
    surfaceContainerHigh = OsColors.PanelHigh,
    surfaceContainerHighest = OsColors.PanelHigh,
    outline = OsColors.Outline,
    outlineVariant = OsColors.Outline,
    error = OsColors.Bad,
    onError = Color.Black,
)

private val base = Typography()
private val typography = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
)

@Composable
fun OsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
