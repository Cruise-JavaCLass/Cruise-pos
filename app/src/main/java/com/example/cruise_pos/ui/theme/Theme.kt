package com.example.cruise_pos.ui.theme

import android.app.Activity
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

private val MaritimeIvory = Color(0xFFF7F4ED)
private val MaritimeNavy = Color(0xFF102A43)
private val MaritimeGold = Color(0xFFC5A572)
private val MaritimeDeep = Color(0xFF0B1F33)
private val MaritimeTeal = Color(0xFF397C80)
private val MaritimeCharcoal = Color(0xFF252B32)
private val MaritimeBorder = Color(0xFFE5E0D7)
private val MaritimeMuted = Color(0xFF627D98)

private val DarkColorScheme = darkColorScheme(
    primary = MaritimeGold,
    secondary = MaritimeTeal,
    tertiary = MaritimeNavy,
    background = MaritimeDeep,
    surface = MaritimeNavy,
    onPrimary = MaritimeDeep,
    onSecondary = Color.White,
    onBackground = MaritimeIvory,
    onSurface = MaritimeIvory,
    outline = MaritimeMuted
)

private val LightColorScheme = lightColorScheme(
    primary = MaritimeNavy,
    secondary = MaritimeGold,
    tertiary = MaritimeTeal,
    background = MaritimeIvory,
    surface = Color.White,
    surfaceVariant = Color(0xFFF0ECE1),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = MaritimeIvory,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0ECE1),
    surfaceContainerHighest = Color(0xFFEAE4D7),
    primaryContainer = MaritimeNavy,
    onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFFEFE6D5),
    onSecondaryContainer = MaritimeNavy,
    onPrimary = Color.White,
    onSecondary = MaritimeDeep,
    onTertiary = Color.White,
    onBackground = MaritimeCharcoal,
    onSurface = MaritimeCharcoal,
    onSurfaceVariant = MaritimeMuted,
    outline = MaritimeBorder
)

@Composable
fun CruiseposTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}