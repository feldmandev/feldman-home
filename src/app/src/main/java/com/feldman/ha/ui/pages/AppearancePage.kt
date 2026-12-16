package com.feldman.ha.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.feldman.ha.ui.cards.CardBackgroundSetting
import com.feldman.ha.ui.cards.ExpressiveCanvasSetting
import com.feldman.motion.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Switch
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val themeRepository = remember(context) { MotionThemeRepository(context) }
    val scope = rememberCoroutineScope()

    // One switch over what used to be two settings: tinted card/widget surfaces and the tinted
    // page canvas. They were always turned on together in practice, and neither reads as a
    // meaningful choice on its own. Considered on only when both underlying flags are.
    var expressiveDesign by remember {
        mutableStateOf(
            CardBackgroundSetting.useSecondary(context) && ExpressiveCanvasSetting.isEnabled(context)
        )
    }

    val themeMode by themeRepository.themeMode.collectAsState(initial = themeRepository.initialThemeMode)
    val themeColor by themeRepository.themeColor.collectAsState(initial = themeRepository.initialThemeColor)
    val dynamicColor by themeRepository.dynamicColor.collectAsState(initial = themeRepository.initialDynamicColor)
    val paletteStyle by themeRepository.paletteStyle.collectAsState(initial = themeRepository.initialPaletteStyle)
    val oledBlack by themeRepository.oledBlack.collectAsState(initial = themeRepository.initialOledBlack)
    val motionLevel by themeRepository.motionLevel.collectAsState(initial = themeRepository.initialMotionLevel)
    val useDark = isMotionDarkTheme()
    val seeds = MotionThemeDefaults.SeedColors
    val seedColors = remember(useDark) { seeds.map { if (useDark) it.dark else it.light } }
    val seedColor = seedColors[themeColor.coerceIn(seedColors.indices)]
    // The wallpaper's own accent, so the dynamic swatch previews what picking it gives.
    val wallpaperColor = colorResource(if (useDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
    val motionLevels = listOf(MotionLevel.NONE, MotionLevel.LOW, MotionLevel.MEDIUM, MotionLevel.HIGH)

    MotionScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { SettingsTopBar("Appearance", onBack) }
    ) {
        Title("Theme")
        Section {
            SegmentedPickerItem(
                options = listOf("System", "Light", "Dark"),
                icons = listOf(
                    rememberSymbolPainter("brightness_auto"),
                    rememberSymbolPainter("light_mode"),
                    rememberSymbolPainter("dark_mode")
                ),
                selectedIndex = themeMode.coerceIn(0, 2),
                onSelected = { scope.launch { themeRepository.setThemeMode(it) } }
            )
            SwitchItem(
                title = "OLED black",
                description = "Pure black backgrounds in dark theme",
                icon = rememberSymbolPainter("contrast"),
                checked = oledBlack,
                onCheckedChange = { scope.launch { themeRepository.setOledBlack(it) } }
            )
        }

        Title("Color")
        Section {
            ColorPickerItem(
                colors = seedColors,
                selectedIndex = if (dynamicColor) -1 else themeColor,
                onSelected = { index ->
                    scope.launch {
                        themeRepository.setDynamicColor(false)
                        themeRepository.setThemeColor(index)
                    }
                },
                dynamicColor = MotionDynamicColorSwatch(
                    color = wallpaperColor,
                    selected = dynamicColor,
                    onSelected = { scope.launch { themeRepository.setDynamicColor(true) } },
                    icon = rememberSymbolPainter("wallpaper")
                )
            )
            Item(visible = !dynamicColor) {
                MotionPalettePicker(
                    selected = paletteStyle,
                    seedColor = seedColor,
                    onSelected = { scope.launch { themeRepository.setPaletteStyle(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SwitchItem(
                title = "Expressive design",
                description = "Tinted cards and widgets, with an accented page canvas",
                icon = rememberSymbolPainter("auto_awesome"),
                checked = expressiveDesign,
                onCheckedChange = { enabled ->
                    expressiveDesign = enabled
                    CardBackgroundSetting.setUseSecondary(context, enabled)
                    ExpressiveCanvasSetting.setEnabled(context, enabled)
                    scope.launch { themeRepository.setExpressiveDesign(enabled) }
                }
            )
        }

        Title("Motion")
        Section {
            SegmentedPickerItem(
                options = listOf("None", "Low", "Medium", "High"),
                selectedIndex = motionLevels.indexOf(motionLevel).coerceAtLeast(0),
                onSelected = { scope.launch { themeRepository.setMotionLevel(motionLevels[it]) } }
            )
        }
    }
}
