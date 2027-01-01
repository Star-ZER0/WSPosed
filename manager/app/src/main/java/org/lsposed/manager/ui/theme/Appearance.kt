package org.lsposed.manager.ui.theme

import android.content.SharedPreferences
import androidx.core.content.edit
import com.materialkolor.dynamiccolor.ColorSpec

internal val UiScaleRange = 0.75f..1.5f

internal enum class PaletteStyle(val label: String) {
    TonalSpot("Tonal Spot"),
    Neutral("Neutral"),
    Vibrant("Vibrant"),
    Expressive("Expressive"),
    Rainbow("Rainbow"),
    FruitSalad("Fruit Salad"),
    Monochrome("Monochrome"),
    Fidelity("Fidelity"),
    Content("Content"),
}

internal data class UiAppearance(
    val language: String = "",
    val dynamic: Boolean = true,
    val seed: Int = 0xFF4A672D.toInt(),
    val style: PaletteStyle = PaletteStyle.TonalSpot,
    val spec: ColorSpec.SpecVersion = ColorSpec.SpecVersion.SPEC_2025,
    val blockObscuredTouches: Boolean = true,
    val scale: Float = 1f,
)

internal fun SharedPreferences.readAppearance(): UiAppearance {
    val defaults = UiAppearance()
    val style = getString("palette_style", null)
    val spec = getString("color_spec", null)
    val oldSeed = when (getString("palette", null)) {
        "OCEAN" -> 0xFF335BBC.toInt()
        "MOSS" -> 0xFF006D39.toInt()
        "STONE" -> 0xFF7D524A.toInt()
        else -> defaults.seed
    }
    return UiAppearance(
        language = getString("language", "").orEmpty(),
        dynamic = getBoolean("dynamic", true),
        seed = getInt("seed", oldSeed),
        style = PaletteStyle.entries.firstOrNull { it.name == style } ?: defaults.style,
        spec = ColorSpec.SpecVersion.entries.firstOrNull { it.name == spec } ?: defaults.spec,
        blockObscuredTouches = getBoolean("block_obscured_touches", true),
        scale = getFloat("ui_scale", getFloat("text_scale", 1f)).coerceIn(UiScaleRange),
    )
}

internal fun SharedPreferences.writeAppearance(value: UiAppearance) {
    edit {
        putString("language", value.language)
        putBoolean("dynamic", value.dynamic)
        putInt("seed", value.seed)
        putString("palette_style", value.style.name)
        putString("color_spec", value.spec.name)
        putBoolean("block_obscured_touches", value.blockObscuredTouches)
        putFloat("ui_scale", value.scale)
        remove("text_scale")
        remove("palette")
        remove("pure_black")
    }
}
