package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AgoLightColors = lightColorScheme(
    primary = AgoYellow,
    onPrimary = AgoEspresso,
    primaryContainer = AgoLatte,
    onPrimaryContainer = AgoEspresso,
    secondary = AgoCaramel,
    onSecondary = AgoWhite,
    secondaryContainer = AgoLatte,
    onSecondaryContainer = AgoEspresso,
    tertiary = AgoSoftPink,
    onTertiary = AgoEspresso,
    background = AgoWhite,
    onBackground = AgoEspresso,
    surface = AgoWhite,
    onSurface = AgoEspresso,
    surfaceVariant = AgoLatte,
    onSurfaceVariant = AgoEspresso,
    outline = AgoCaramel,
    outlineVariant = AgoLatte
)

private val AgoDarkColors = darkColorScheme(
    primary = AgoYellow,
    onPrimary = AgoEspresso,
    primaryContainer = AgoDarkCard,
    onPrimaryContainer = AgoLatte,
    secondary = AgoCaramel,
    onSecondary = AgoEspresso,
    secondaryContainer = AgoDarkCard,
    onSecondaryContainer = AgoLatte,
    tertiary = AgoSoftPink,
    onTertiary = AgoEspresso,
    background = AgoDarkBackground,
    onBackground = AgoWhite,
    surface = AgoDarkSurface,
    onSurface = AgoWhite,
    surfaceVariant = AgoDarkCard,
    onSurfaceVariant = AgoLatte,
    outline = AgoCaramel,
    outlineVariant = AgoDarkCard
)

val AgoShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AgoTheme(
    darkTheme: Boolean = false,
    isRtlLanguage: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AgoDarkColors else AgoLightColors,
        typography = agoTypography(isRtlLanguage),
        shapes = AgoShapes,
        content = content
    )
}
