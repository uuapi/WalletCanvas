package com.uuapi.walletcanvas.ui

import android.content.Context
import androidx.core.content.edit
import com.uuapi.apkuikit.theme.ApkUiStyle
import com.uuapi.apkuikit.theme.AppearanceSettings
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.apkuikit.theme.ColorSpecOption
import com.uuapi.apkuikit.theme.ContrastOption
import com.uuapi.apkuikit.theme.PaletteStyleOption

/** Persists the six ApkUiKit appearance dimensions; default skin is COUI (ColorOS). */
class AppearancePrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("walletcanvas_appearance", Context.MODE_PRIVATE)

    var frostedBar: Boolean
        get() = prefs.getBoolean("frosted_bar", false)
        set(value) = prefs.edit { putBoolean("frosted_bar", value) }

    fun load(): AppearanceSettings = AppearanceSettings(
        apkUiStyle = runCatching { ApkUiStyle.valueOf(prefs.getString("style", ApkUiStyle.COUI.name)!!) }
            .getOrDefault(ApkUiStyle.COUI),
        colorMode = runCatching { ColorMode.valueOf(prefs.getString("color_mode", ColorMode.MONET_SYSTEM.name)!!) }
            .getOrDefault(ColorMode.MONET_SYSTEM),
        keyColor = prefs.getInt("key_color", AppearanceSettings().keyColor),
        paletteStyle = runCatching { PaletteStyleOption.valueOf(prefs.getString("palette", PaletteStyleOption.TONAL_SPOT.name)!!) }
            .getOrDefault(PaletteStyleOption.TONAL_SPOT),
        colorSpec = runCatching { ColorSpecOption.valueOf(prefs.getString("spec", ColorSpecOption.SPEC_2025.name)!!) }
            .getOrDefault(ColorSpecOption.SPEC_2025),
        contrast = runCatching { ContrastOption.valueOf(prefs.getString("contrast", ContrastOption.STANDARD.name)!!) }
            .getOrDefault(ContrastOption.STANDARD),
    )

    fun save(a: AppearanceSettings) {
        prefs.edit {
            putString("style", a.apkUiStyle.name)
            putString("color_mode", a.colorMode.name)
            putInt("key_color", a.keyColor)
            putString("palette", a.paletteStyle.name)
            putString("spec", a.colorSpec.name)
            putString("contrast", a.contrast.name)
        }
    }

    fun reset() {
        prefs.edit { clear() }
        frostedBar = false
    }
}
