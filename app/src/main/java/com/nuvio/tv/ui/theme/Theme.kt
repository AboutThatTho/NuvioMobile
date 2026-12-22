package com.nuvio.tv.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import com.nuvio.tv.mobile.mobileSemanticTap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.nuvio.tv.domain.model.AppFont
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.domain.model.SettingsUiStyle

data class NuvioExtendedColors(
    val backgroundElevated: Color,
    val backgroundCard: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val focusRing: Color,
    val focusBackground: Color,
    val rating: Color
)

val LocalNuvioColors = staticCompositionLocalOf {
    NuvioColorScheme(ThemeColors.Ocean)
}

/** The app's own colours while a screen shows its own through [LocalNuvioColors]; null: none does. */
val LocalAppColors = staticCompositionLocalOf<NuvioColorScheme?> { null }

/** Pop-ups keep the app's colours, also over a screen that has its own (docs/THEME.md). */
@Composable
fun AppColors(content: @Composable () -> Unit) {
    val app = LocalAppColors.current
    if (app == null) content() else androidx.compose.runtime.CompositionLocalProvider(LocalNuvioColors provides app, content = content)
}

val LocalNuvioExtendedColors = staticCompositionLocalOf {
    NuvioExtendedColors(
        backgroundElevated = Color(0xFF1A1A1A),
        backgroundCard = Color(0xFF242424),
        textSecondary = Color(0xFFB3B3B3),
        textTertiary = Color(0xFF8C8C8C),
        focusRing = ThemeColors.Ocean.focusRing,
        focusBackground = ThemeColors.Ocean.focusBackground,
        rating = Color(0xFFFFD700)
    )
}

val LocalNuvioTextStyles = staticCompositionLocalOf { NuvioTextStyles }

val LocalAppTheme = staticCompositionLocalOf { AppTheme.WHITE }

val LocalThemePalette = staticCompositionLocalOf { ThemeColors.White }

val LocalSettingsUiStyle = staticCompositionLocalOf { SettingsUiStyle.CLASSIC }

val LocalNuvioFocusRingStyle = staticCompositionLocalOf {
    createFocusRingStyle(ThemeColors.Ocean)
}

/** The app's colours as one theme ([NuvioSkin]) draws them. */
private class SkinColors(palette: ThemeColorPalette, amoledMode: Boolean, amoledSurfacesMode: Boolean, skin: NuvioSkin) {
    val scheme = NuvioColorScheme(palette, amoledMode, amoledSurfacesMode, skin)
    val extended = NuvioExtendedColors(
        backgroundElevated = scheme.BackgroundElevated,
        backgroundCard = scheme.BackgroundCard,
        textSecondary = scheme.TextSecondary,
        textTertiary = scheme.TextTertiary,
        focusRing = scheme.FocusRing,
        focusBackground = scheme.FocusBackground,
        rating = scheme.Rating
    )
}

/** What [SettingsTheme] switches to; null outside [NuvioTheme]. */
private val LocalSettingsSkinColors = staticCompositionLocalOf<SkinColors?> { null }

@Composable
fun NuvioTheme(
    appTheme: AppTheme = AppTheme.WHITE,
    appFont: AppFont = AppFont.INTER,
    amoledMode: Boolean = false,
    amoledSurfacesMode: Boolean = false,
    settingsUiStyle: SettingsUiStyle = SettingsUiStyle.CLASSIC,
    customThemeColors: CustomThemeColors = CustomThemeColors.Default,
    launcherSkin: AppSkin = AppSkin.CLASSIC,
    settingsSkin: AppSkin = launcherSkin,
    content: @Composable () -> Unit
) {
    val palette = remember(appTheme, customThemeColors) { ThemeColors.getColorPalette(appTheme, customThemeColors) }
    val focusRingStyle = createFocusRingStyle(palette)
    val launcherColors = remember(palette, amoledMode, amoledSurfacesMode, launcherSkin) {
        SkinColors(palette, amoledMode, amoledSurfacesMode, NuvioSkins.of(launcherSkin))
    }
    val settingsColors = remember(palette, amoledMode, amoledSurfacesMode, settingsSkin) {
        SkinColors(palette, amoledMode, amoledSurfacesMode, NuvioSkins.of(settingsSkin))
    }
    val typography = buildNuvioTypography(getFontFamily(appFont))
    val textStyles = buildNuvioTextStyles(typography)

    CompositionLocalProvider(
        LocalSettingsSkinColors provides settingsColors,
        LocalNuvioTextStyles provides textStyles,
        LocalAppTheme provides appTheme,
        LocalThemePalette provides palette,
        LocalSettingsUiStyle provides settingsUiStyle,
        LocalNuvioFocusRingStyle provides focusRingStyle
    ) {
        ProvideSkinColors(launcherColors, typography) {
            com.nuvio.tv.livetv.ui.syncModernLook()
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().mobileSemanticTap()) { content() } // Finger taps reach TV buttons
        }
    }
}

/** Settings pages and everything that opens from them use the theme picked for Settings (docs/THEMES.md). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsTheme(content: @Composable () -> Unit) {
    val colors = LocalSettingsSkinColors.current
    if (colors == null) content() else ProvideSkinColors(colors, MaterialTheme.typography, content)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProvideSkinColors(colors: SkinColors, typography: androidx.tv.material3.Typography, content: @Composable () -> Unit) {
    val scheme = colors.scheme
    CompositionLocalProvider(
        LocalNuvioColors provides scheme,
        LocalNuvioExtendedColors provides colors.extended
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = scheme.Primary,
                onPrimary = scheme.OnPrimary,
                secondary = scheme.Secondary,
                onSecondary = scheme.OnSecondary,
                background = scheme.Background,
                surface = scheme.Surface,
                surfaceVariant = scheme.SurfaceVariant,
                onBackground = scheme.TextPrimary,
                onSurface = scheme.TextPrimary,
                onSurfaceVariant = scheme.TextSecondary,
                error = scheme.Error
            ),
            typography = typography,
            content = content
        )
    }
}

object NuvioTheme {
    val palette: ThemeColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalThemePalette.current

    val colors: NuvioColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalNuvioColors.current

    /** The theme drawn here (Classic, Glass): for the shared pieces in SkinSurfaces.kt, not for screens. */
    val skin: NuvioSkin
        @Composable
        @ReadOnlyComposable
        get() = LocalNuvioColors.current.skin

    val extendedColors: NuvioExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalNuvioExtendedColors.current

    val textStyles: NuvioTextStyleTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalNuvioTextStyles.current

    val spacing: NuvioSpacingTokens
        get() = NuvioSpacing.tokens

    val radii: NuvioRadiusTokens
        get() = NuvioRadii.tokens

    val shapes: NuvioShapeTokens
        get() = NuvioShapes.tokens

    val sizes: NuvioSizeTokens
        get() = NuvioSizes.tokens

    val strokes: NuvioStrokeTokens
        get() = NuvioStrokes.tokens

    val elevations: NuvioElevationTokens
        get() = NuvioElevations.tokens

    val effects: NuvioEffectTokens
        get() = NuvioEffects.tokens

    val motion: NuvioMotionTokens
        get() = NuvioMotion.tokens

    val focus: NuvioFocusTokens
        get() = NuvioFocus.tokens

    val focusRing: NuvioFocusRingStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalNuvioFocusRingStyle.current

    val layout: NuvioLayoutTokens
        get() = NuvioLayout.tokens

    val media: NuvioMediaTokens
        get() = NuvioMedia.tokens

    val components: NuvioComponentTokens
        get() = NuvioComponents.tokens

    val currentTheme: AppTheme
        @Composable
        @ReadOnlyComposable
        get() = LocalAppTheme.current

    val settingsUiStyle: SettingsUiStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalSettingsUiStyle.current
}
