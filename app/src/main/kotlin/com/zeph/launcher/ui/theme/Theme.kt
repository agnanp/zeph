package com.zeph.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

private val ZephFallbackDarkScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF141218),
    secondary = Color(0xFFCCC2DC),
    tertiary = Color(0xFFEFB8C8),
    background = Color(0xFF000000),
    surface = Color(0xFF0C0C0E),
    surfaceVariant = Color(0xFF1A1A1E),
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF9A9AA2),
    outline = Color(0xFF2C2C32)
)

@Composable
fun ZephTheme(
    trueBlackAmoled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colorScheme = remember(context, configuration, trueBlackAmoled) {
        val baseScheme = runCatching { dynamicDarkColorScheme(context) }
            .getOrDefault(ZephFallbackDarkScheme)

        if (trueBlackAmoled) {
            baseScheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0C),
                surfaceContainer = Color(0xFF111114),
                surfaceContainerHigh = Color(0xFF18181C),
                surfaceContainerHighest = Color(0xFF202026)
            )
        } else {
            baseScheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ZephTypography,
        content = content
    )
}
