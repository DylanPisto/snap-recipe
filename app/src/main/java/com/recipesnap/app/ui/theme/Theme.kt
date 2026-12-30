package com.recipesnap.app.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaDark,
    onPrimary = OnTerracottaDark,
    primaryContainer = TerracottaContainerDark,
    onPrimaryContainer = OnTerracottaContainerDark,
    secondary = HerbDark,
    onSecondary = OnHerbDark,
    secondaryContainer = HerbContainerDark,
    onSecondaryContainer = OnHerbContainerDark,
    background = EspressoBackgroundDark,
    onBackground = WarmOnSurfaceDark,
    surface = EspressoSurfaceDark,
    onSurface = WarmOnSurfaceDark,
    surfaceVariant = EspressoSurfaceVariantDark,
    onSurfaceVariant = WarmMutedDark,
)

private val LightColorScheme = lightColorScheme(
    primary = TerracottaLight,
    onPrimary = OnTerracottaLight,
    primaryContainer = TerracottaContainerLight,
    onPrimaryContainer = OnTerracottaContainerLight,
    secondary = HerbLight,
    onSecondary = OnHerbLight,
    secondaryContainer = HerbContainerLight,
    onSecondaryContainer = OnHerbContainerLight,
    tertiary = HoneyLight,
    tertiaryContainer = HoneyContainerLight,
    background = CreamBackgroundLight,
    onBackground = InkOnSurfaceLight,
    surface = CreamSurfaceLight,
    onSurface = InkOnSurfaceLight,
    surfaceVariant = CreamSurfaceVariantLight,
    onSurfaceVariant = InkMutedLight,
    outline = OutlineWarmLight,
)

@Composable
fun RecipeSnapTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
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
        content = content,
    )
}
