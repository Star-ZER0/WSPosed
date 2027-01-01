// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.theme

import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.ColorSpec2025
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.materialkolor.scheme.Variant
import java.util.Locale
import org.lsposed.manager.ui.component.WearBackground

@Composable
internal fun WearManagerTheme(appearance: UiAppearance = UiAppearance(), content: @Composable () -> Unit) {
    val seed = if (appearance.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        colorResource(android.R.color.system_accent1_500).toArgb()
    } else {
        appearance.seed
    }
    val colors = remember(seed, appearance.style, appearance.spec) {
        appearance.style.watchScheme(seed, appearance.spec).wearColors()
    }
    val config = LocalConfiguration.current
    val localized = remember(config, appearance.language) {
        if (appearance.language.isEmpty()) return@remember config
        Configuration(config).apply { setLocale(Locale.forLanguageTag(appearance.language)) }
    }
    val density = LocalDensity.current
    val scaledDensity = remember(density, appearance.scale) {
        if (appearance.scale == 1f) density else Density(density.density * appearance.scale, density.fontScale)
    }
    MaterialTheme(colorScheme = colors, motionScheme = MotionScheme.expressive()) {
        CompositionLocalProvider(
            LocalConfiguration provides localized,
            LocalLayoutDirection provides if (localized.layoutDirection == 1) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalDensity provides scaledDensity,
            content = { WearBackground(content) },
        )
    }
}

private fun PaletteStyle.watchScheme(seed: Int, spec: ColorSpec.SpecVersion): DynamicScheme {
    val createScheme = when (this) {
        PaletteStyle.TonalSpot -> ::SchemeTonalSpot
        PaletteStyle.Neutral -> ::SchemeNeutral
        PaletteStyle.Vibrant -> ::SchemeVibrant
        PaletteStyle.Expressive -> ::SchemeExpressive
        PaletteStyle.Rainbow -> ::SchemeRainbow
        PaletteStyle.FruitSalad -> ::SchemeFruitSalad
        PaletteStyle.Monochrome -> ::SchemeMonochrome
        PaletteStyle.Fidelity -> ::SchemeFidelity
        PaletteStyle.Content -> ::SchemeContent
    }
    return createScheme(Hct.fromInt(seed), true, 0.0, spec, DynamicScheme.Platform.WATCH)
}

private fun DynamicScheme.wearColors(): ColorScheme {
    // Only the 2025 spec defines dedicated Watch dim roles. The 2021 spec uses fixed pairs.
    val watch = if (specVersion == ColorSpec.SpecVersion.SPEC_2025) ColorSpec2025() else null
    val surface = Hct.fromInt(surfaceContainer)
    val seedChroma = (sourceColorHct.chroma / 3).coerceAtMost(24.0)
    // Keep a visible seed tint on cards without tinting monochrome palettes.
    val surfaces = TonalPalette.fromHueAndChroma(
        surface.hue,
        if (variant == Variant.MONOCHROME) surface.chroma else maxOf(surface.chroma, seedChroma),
    )
    return ColorScheme(
        primary = Color(if (watch != null) primary else primaryFixed),
        primaryDim = Color(watch?.primaryDim()?.getArgb(this) ?: primaryFixedDim),
        primaryContainer = Color(primaryContainer),
        onPrimary = Color(if (watch != null) onPrimary else onPrimaryFixed),
        onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(if (watch != null) secondary else secondaryFixed),
        secondaryDim = Color(watch?.secondaryDim()?.getArgb(this) ?: secondaryFixedDim),
        secondaryContainer = Color(secondaryContainer),
        onSecondary = Color(if (watch != null) onSecondary else onSecondaryFixed),
        onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(if (watch != null) tertiary else tertiaryFixed),
        tertiaryDim = Color(watch?.tertiaryDim()?.getArgb(this) ?: tertiaryFixedDim),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiary = Color(if (watch != null) onTertiary else onTertiaryFixed),
        onTertiaryContainer = Color(onTertiaryContainer),
        surfaceContainerLow = Color(surfaces.tone(15)),
        surfaceContainer = Color(surfaces.tone(20)),
        surfaceContainerHigh = Color(surfaces.tone(30)),
        onSurface = Color(onSurface),
        onSurfaceVariant = Color(onSurfaceVariant),
        outline = Color(outline),
        outlineVariant = Color(outlineVariant),
        background = Color.Black,
        onBackground = Color(onBackground),
        error = Color(error),
        errorDim = Color(watch?.errorDim()?.getArgb(this) ?: Hct.fromInt(errorContainer).withTone(68.0).toInt()),
        errorContainer = Color(errorContainer),
        onError = Color(onError),
        onErrorContainer = Color(onErrorContainer),
    )
}
