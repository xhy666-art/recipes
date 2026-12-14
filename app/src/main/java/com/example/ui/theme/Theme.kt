package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = WarmCreamOnPrimary,
    primaryContainer = ApricotPrimaryContainer,
    onPrimaryContainer = DeepClayOnPrimaryContainer,
    secondary = SageSecondary,
    onSecondary = SoftWhiteOnSecondary,
    secondaryContainer = HerbalSecondaryContainer,
    onSecondaryContainer = DeepForestOnSecondaryContainer,
    tertiary = SoyAmberTertiary,
    onTertiary = CreamOnTertiary,
    tertiaryContainer = HoneyTertiaryContainer,
    onTertiaryContainer = DarkCaramelOnTertiaryContainer,
    background = RicePaperBackground,
    onBackground = EspressoOnBackground,
    surface = RicePaperSurface,
    onSurface = EspressoOnSurface,
    onSurfaceVariant = WarmTaupeOnSurfaceVariant,
    surfaceContainerLowest = SurfaceLowestLight,
    surfaceContainerLow = SurfaceLowLight,
    surfaceContainer = SurfaceDefaultLight,
    surfaceContainerHigh = SurfaceHighLight,
    surfaceContainerHighest = SurfaceHighestLight,
    outline = WarmOutlineLight,
    outlineVariant = WarmOutlineVariantLight,
    error = ChiliErrorLight,
    errorContainer = ChiliErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaDark,
    onPrimary = DeepClayOnPrimaryDark,
    primaryContainer = TerracottaContainerDark,
    onPrimaryContainer = ApricotOnPrimaryContainerDark,
    secondary = SageDark,
    onSecondary = ForestOnSecondaryDark,
    secondaryContainer = SageContainerDark,
    onSecondaryContainer = HerbalOnSecondaryContainerDark,
    tertiary = HoneyDark,
    onTertiary = CaramelOnTertiaryDark,
    tertiaryContainer = HoneyContainerDark,
    onTertiaryContainer = CreamOnTertiaryContainerDark,
    background = CastIronBackground,
    onBackground = ParchmentOnBackgroundDark,
    surface = CastIronSurface,
    onSurface = ParchmentOnSurfaceDark,
    onSurfaceVariant = MutedTaupeOnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceLowestDark,
    surfaceContainerLow = SurfaceLowDark,
    surfaceContainer = SurfaceDefaultDark,
    surfaceContainerHigh = SurfaceHighDark,
    surfaceContainerHighest = SurfaceHighestDark,
    outline = WarmOutlineDark,
    outlineVariant = WarmOutlineVariantDark
)

val RecipeJournalShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RecipeJournalTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = RecipeJournalShapes,
        content = content
    )
}
