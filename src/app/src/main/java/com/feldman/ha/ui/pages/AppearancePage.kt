package com.feldman.ha.ui.pages

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.feldman.motion.MotionLevel
import com.feldman.motion.MotionScaffold
import com.feldman.motion.MotionSymbols
import com.feldman.motion.MotionThemeRepository
import com.feldman.motion.isDarkTheme
import com.feldman.motion.rememberSymbolPainter
import com.feldman.motion.themeColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppearancePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val themeRepository = remember(context) { MotionThemeRepository(context) }
    val scope = rememberCoroutineScope()

    val themeMode by themeRepository.themeMode.collectAsState(initial = 0)
    val themeColor by themeRepository.themeColor.collectAsState(initial = 0)
    val dynamicColor by themeRepository.dynamicColor.collectAsState(initial = true)
    val tintPalette by themeRepository.tintPalette.collectAsState(initial = false)
    val motionLevel by themeRepository.motionLevel.collectAsState(initial = MotionLevel.MEDIUM)
    val expressiveDesign by themeRepository.expressiveDesign.collectAsState(initial = true)
    val useDark = isDarkTheme()
    val dynamicColorSeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (useDark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
    } else {
        colorScheme.primary
    }

    MotionScaffold(
        scaffoldModifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Appearance") },
                navigationIcon = {
                    FilledIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = colorScheme.surface,
                            contentColor = colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.surfaceContainer
                )
            )
        }
    ) {
        title("Appearance")
        section {
            listOf(
                Triple(0, "System", MotionSymbols.ic_brightness_auto),
                Triple(1, "Light", MotionSymbols.ic_light_mode),
                Triple(2, "Dark", MotionSymbols.ic_dark_mode)
            ).forEach { (id, label, icon) ->
                choiceItem(
                    key = id,
                    title = label,
                    icon = rememberSymbolPainter(icon),
                    selected = themeMode == id,
                    containerColor = if (themeMode == id) colorScheme.primary else colorScheme.surfaceVariant,
                    onClick = { scope.launch { themeRepository.setThemeMode(id) } }
                )
            }
        }

        title("Theme color")
        section {
            colorPickerItem(
                colors = themeColors.map { if (useDark) it.dark else it.light },
                selectedIndex = if (dynamicColor) -1 else themeColor,
                onSelected = { index ->
                    scope.launch {
                        themeRepository.setThemeColor(index)
                        themeRepository.setDynamicColor(false)
                    }
                },
                dynamicColor = dynamicColorSeed,
                dynamicColorSelected = dynamicColor,
                onDynamicColorSelected = {
                    scope.launch { themeRepository.setDynamicColor(true) }
                },
                dynamicColorIcon = rememberSymbolPainter(MotionSymbols.ic_hdr_auto)
            )
            switchItem(
                title = "Vibrant Palette",
                description = "Use higher saturation tones",
                icon = rememberSymbolPainter(MotionSymbols.ic_contrast),
                checked = tintPalette,
                onCheckedChange = { checked ->
                    scope.launch { themeRepository.setTintPalette(checked) }
                },
                visible = !dynamicColor
            )
        }

        title("Design")
        section {
            switchItem(
                title = "Expressive design",
                description = "Use expressive, bold UI",
                icon = rememberSymbolPainter(MotionSymbols.ic_animation),
                iconShape = if (expressiveDesign) MaterialShapes.Cookie12Sided else MaterialShapes.Circle,
                iconMorphShape = if (expressiveDesign) MaterialShapes.Circle else MaterialShapes.Cookie12Sided,
                iconMorphOnSelection = false,
                checked = expressiveDesign,
                onCheckedChange = { checked ->
                    scope.launch { themeRepository.setExpressiveDesign(checked) }
                }
            )
        }

        title("Motion")
        section {
            listOf(
                Triple(MotionLevel.NONE, "None", MotionSymbols.ic_stop_circle),
                Triple(MotionLevel.LOW, "Low", MotionSymbols.ic_trail_length_short),
                Triple(MotionLevel.MEDIUM, "Medium", MotionSymbols.ic_trail_length_medium),
                Triple(MotionLevel.HIGH, "High", MotionSymbols.ic_trail_length)
            ).forEach { (level, label, icon) ->
                choiceItem(
                    key = level.id,
                    title = label,
                    selected = motionLevel == level,
                    icon = rememberSymbolPainter(icon),
                    containerColor = if (motionLevel == level) colorScheme.primary else colorScheme.surfaceVariant,
                    onClick = { scope.launch { themeRepository.setMotionLevel(level) } }
                )
            }
        }

        item { Spacer(Modifier.height(120.dp)) }
    }
}
