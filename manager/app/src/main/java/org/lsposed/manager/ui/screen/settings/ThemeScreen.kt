package org.lsposed.manager.ui.screen.settings

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.IconToggleButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import com.materialkolor.dynamiccolor.ColorSpec
import kotlin.math.roundToInt
import org.lsposed.manager.R
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearScaledItem
import org.lsposed.manager.ui.component.WearSectionHeader
import org.lsposed.manager.ui.component.WearSliderCard
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.settings.settingsRowColors
import org.lsposed.manager.ui.component.settings.wearChoicePage
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.theme.PaletteStyle
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.UiScaleRange

private val accentColors = listOf(
    0xFF4A672D, 0xFFB94073, 0xFFBA1A1A, 0xFF944A00, 0xFF8C5300, 0xFF795900,
    0xFF5E6400, 0xFF006D39, 0xFF006A64, 0xFF006874, 0xFF00639B, 0xFF335BBC,
    0xFF5355A9, 0xFF6750A4, 0xFF7E42A4, 0xFF575D7E, 0xFF7D524A,
).map(Long::toInt).chunked(3)

private val ColorSpec.SpecVersion.label: String
    get() = "Spec " + name.removePrefix("SPEC_")

@Composable
internal fun ThemeScreen(appearance: UiAppearance, back: () -> Unit, onAppearance: (UiAppearance) -> Unit) {
    val s = uiStrings()
    var pendingScale by rememberSaveable(appearance.scale) { mutableFloatStateOf(appearance.scale) }
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val expansionState = animateFloatAsState(
        targetValue = if (supportsDynamicColor && appearance.dynamic) 0f else 1f,
        animationSpec = if (LocalReduceMotion.current) snap() else tween(240),
        label = "manual-accent",
    )
    val showAccents by remember { derivedStateOf { expansionState.value > 0f } }
    SettingsChoicePages(
        onChoose = { key, value ->
            if (key == SettingsChoice.Palette) onAppearance(appearance.copy(style = PaletteStyle.valueOf(value)))
            if (key == SettingsChoice.Spec) onAppearance(appearance.copy(spec = ColorSpec.SpecVersion.valueOf(value)))
        },
        choices = { spec, key, choose ->
            if (key == SettingsChoice.Palette) {
                wearChoicePage(
                    spec,
                    PaletteStyle.entries,
                    { it.name },
                    appearance.style,
                    label = { it.label },
                    onChoose = { choose(it.name) },
                )
            }
            if (key == SettingsChoice.Spec) {
                wearChoicePage(
                    spec,
                    ColorSpec.SpecVersion.entries,
                    { it.name },
                    appearance.spec,
                    label = { it.label },
                    onChoose = { choose(it.name) },
                )
            }
        },
    ) { open ->
        WearList(pageTitle = s(R.string.ui_theme), onBack = back, tonalFooter = true) { spec ->
            if (supportsDynamicColor) {
                item("dynamic") {
                    WearSettingsSwitchWidget(
                        spec,
                        s(R.string.ui_dynamic_color),
                        appearance.dynamic,
                        { onAppearance(appearance.copy(dynamic = it)) },
                        secondaryLabel = s(R.string.ui_dynamic_color_description),
                        icon = Icons.Filled.Palette,
                    )
                }
            }
            item("palette") {
                WearSettingsJumpPageWidget(
                    spec,
                    s(R.string.ui_palette_style),
                    { open(SettingsChoice.Palette) },
                    colors = settingsRowColors(),
                    icon = Icons.Filled.AutoAwesome,
                    description = appearance.style.label,
                )
            }
            item("spec") {
                WearSettingsJumpPageWidget(
                    spec,
                    s(R.string.ui_color_spec),
                    { open(SettingsChoice.Spec) },
                    colors = settingsRowColors(),
                    icon = Icons.Filled.Style,
                    description = appearance.spec.label,
                )
            }
            if (showAccents) {
                item("accent-title") { WearSectionHeader(spec, s(R.string.ui_seed_palette)) }
                accentColors.forEachIndexed { index, row ->
                    item("accents-$index", contentType = "accent-row") {
                        WearScaledItem(spec) {
                            Row(
                                Modifier.fillMaxWidth().layout { measurable, constraints ->
                                    val expansion = expansionState.value
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, (placeable.height * expansion).roundToInt()) {
                                        placeable.placeRelativeWithLayer(0, 0) {
                                            val progress = expansionState.value
                                            transformOrigin = TransformOrigin(.5f, 0f)
                                            scaleY = progress
                                            alpha = progress
                                            clip = true
                                        }
                                    }
                                },
                            ) {
                                row.forEach { seed ->
                                    val selected = appearance.seed == seed
                                    val color = Color(seed)
                                    val contrast = if (color.luminance() > .5f) Color.Black else Color.White
                                    Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                                        IconToggleButton(
                                            checked = selected,
                                            onCheckedChange = { onAppearance(appearance.copy(seed = seed)) },
                                            modifier = Modifier.fillMaxWidth(.9f).heightIn(min = 48.dp),
                                            colors = IconToggleButtonDefaults.colors(checkedContainerColor = color, uncheckedContainerColor = color),
                                            shapes = IconToggleButtonDefaults.variantAnimatedShapes(),
                                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
                                        ) {
                                            Icon(
                                                Icons.Filled.Check,
                                                s(R.string.ui_seed_palette) + " #%06X".format(seed and 0xffffff),
                                                tint = if (selected) contrast else Color.Transparent,
                                            )
                                        }
                                    }
                                }
                                if (row.size < 3) Spacer(Modifier.weight((3 - row.size).toFloat()))
                            }
                        }
                    }
                }
            }
            item("scale") {
                WearSliderCard(
                    spec,
                    Icons.Filled.Tune,
                    s(R.string.ui_page_scale),
                    s(R.string.ui_text_scale_value, (pendingScale * 100).roundToInt()),
                    pendingScale,
                    { pendingScale = it },
                    UiScaleRange,
                    14,
                )
            }
            item("apply") {
                WearActionButton(
                    spec,
                    Icons.Filled.Check,
                    s(R.string.ui_apply),
                    { onAppearance(appearance.copy(scale = pendingScale)) },
                    enabled = pendingScale != appearance.scale,
                )
            }
            item("reset") {
                WearActionButton(
                    spec,
                    Icons.Filled.Restore,
                    s(R.string.ui_system_default),
                    { pendingScale = 1f },
                    colors = settingsRowColors(),
                    secondaryText = s(R.string.ui_text_scale_value, 100),
                    enabled = pendingScale != 1f,
                )
            }
        }
    }
}
