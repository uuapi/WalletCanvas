package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.FolkDropdownRow
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.SettingsSwitchRow
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleColorPicker
import com.uuapi.apkuikit.theme.ApkUiStyle
import com.uuapi.apkuikit.theme.AppearanceSettings
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.R

@Composable
fun AppearanceScreen(
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    appearancePrefs: AppearancePrefs,
    frostedBar: Boolean,
    onFrostedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    StyleBottomSheet(title = "外观与配色", onDismissRequest = onDismiss) {
        WcHero(
            eyebrow = "外观与配色",
            headline = "${appearance.apkUiStyle.label} · ${appearance.colorMode.label}",
            message = if (frostedBar) "磨砂悬浮底栏已开启；主色作用于按钮、选中态与整页点缀。" else "主色作用于按钮、选中态与整页点缀；切换后立即预览。",
            level = StatusLevel.INFO,
            footer = {
                WcHeroTag("主色 #%06X".format(appearance.keyColor and 0xFFFFFF), dot = Color(appearance.keyColor))
            },
        )
        Spacer(Modifier.height(16.dp))
        SectionHeader("界面皮肤")
        Spacer(Modifier.height(8.dp))
        GroupCard {
            FolkDropdownRow(
                title = "设计语言",
                value = appearance.apkUiStyle.label,
                options = ApkUiStyle.entries.map { it.label },
                selectedIndex = appearance.apkUiStyle.ordinal,
                onSelect = { index ->
                    onAppearanceChange(appearance.copy(apkUiStyle = ApkUiStyle.entries[index]))
                },
            )
            RowDivider()
            FolkDropdownRow(
                title = "深浅色",
                value = appearance.colorMode.label,
                options = ColorMode.entries.map { it.label },
                selectedIndex = appearance.colorMode.ordinal,
                onSelect = { index ->
                    onAppearanceChange(appearance.copy(colorMode = ColorMode.entries[index]))
                },
            )
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_nav_status,
                title = "磨砂悬浮底栏",
                summary = "设备支持实时模糊时启用玻璃效果",
                checked = frostedBar,
            ) { onFrostedChange(it) }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("主题主色")
        Spacer(Modifier.height(8.dp))
        GroupCard {
            GroupBlock(Modifier.padding(16.dp)) {
                StyleColorPicker(
                    color = Color(appearance.keyColor),
                    onColorChange = { picked ->
                        val mode = when (appearance.colorMode) {
                            ColorMode.MONET_SYSTEM -> ColorMode.SYSTEM
                            ColorMode.MONET_LIGHT -> ColorMode.LIGHT
                            ColorMode.MONET_DARK -> ColorMode.DARK
                            else -> appearance.colorMode
                        }
                        onAppearanceChange(appearance.copy(keyColor = picked.toArgb(), colorMode = mode))
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "恢复默认外观",
                summary = "COUI 皮肤 + 跟随系统壁纸取色",
                onClick = {
                    appearancePrefs.reset()
                    onFrostedChange(false)
                    onAppearanceChange(AppearanceSettings())
                },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
