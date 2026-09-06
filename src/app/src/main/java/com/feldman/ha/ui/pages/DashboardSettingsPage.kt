package com.feldman.ha.ui.pages

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.feldman.motion.MotionScaffold
import com.feldman.motion.MotionSymbols
import com.feldman.motion.rememberSymbolPainter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("ha_prefs", Context.MODE_PRIVATE)
    }
    var columnsPortrait by remember { mutableIntStateOf(prefs.getInt("grid_columns_portrait", 0)) }
    var columnsLandscape by remember { mutableIntStateOf(prefs.getInt("grid_columns_landscape", 0)) }
    var rowsPortrait by remember { mutableIntStateOf(prefs.getInt("grid_rows_portrait", 0)) }
    var rowsLandscape by remember { mutableIntStateOf(prefs.getInt("grid_rows_landscape", 0)) }
    val fullscreen = DashboardFullscreenSetting.isEnabled(context)

    val portraitColumnOptions = listOf(0 to "Auto", 4 to "4", 6 to "6", 8 to "8")
    val landscapeColumnOptions = listOf(0 to "Auto", 4 to "4", 6 to "6", 8 to "8", 10 to "10", 12 to "12")
    val portraitRowOptions = listOf(0 to "Auto", 3 to "3", 4 to "4", 5 to "5", 6 to "6")
    val landscapeRowOptions = listOf(0 to "Auto", 2 to "2", 3 to "3", 4 to "4")

    MotionScaffold(
        scaffoldModifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Dashboard") },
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
        title("Display")
        section {
            switchItem(
                title = "Fullscreen dashboard",
                description = "Open without app bars or navigation. Use the floating exit button to show them again.",
                icon = rememberSymbolPainter(MotionSymbols.ic_fullscreen),
                checked = fullscreen,
                onCheckedChange = { DashboardFullscreenSetting.setEnabled(context, it) }
            )
        }

        title("Grid")
        section {
            dropdownItem(
                label = "Portrait columns",
                options = portraitColumnOptions,
                selected = portraitColumnOptions.first { it.first == columnsPortrait },
                onSelected = {
                    columnsPortrait = it.first
                    prefs.edit { putInt("grid_columns_portrait", it.first) }
                },
                leadingIcon = rememberSymbolPainter("view_column"),
                optionLabel = { it.second },
                showSelectedCheck = true
            )
            dropdownItem(
                label = "Landscape columns",
                options = landscapeColumnOptions,
                selected = landscapeColumnOptions.first { it.first == columnsLandscape },
                onSelected = {
                    columnsLandscape = it.first
                    prefs.edit { putInt("grid_columns_landscape", it.first) }
                },
                leadingIcon = rememberSymbolPainter("view_week"),
                optionLabel = { it.second },
                showSelectedCheck = true
            )
            dropdownItem(
                label = "Portrait rows",
                options = portraitRowOptions,
                selected = portraitRowOptions.first { it.first == rowsPortrait },
                onSelected = {
                    rowsPortrait = it.first
                    prefs.edit { putInt("grid_rows_portrait", it.first) }
                },
                leadingIcon = rememberSymbolPainter("table_rows"),
                optionLabel = { it.second },
                showSelectedCheck = true
            )
            dropdownItem(
                label = "Landscape rows",
                options = landscapeRowOptions,
                selected = landscapeRowOptions.first { it.first == rowsLandscape },
                onSelected = {
                    rowsLandscape = it.first
                    prefs.edit { putInt("grid_rows_landscape", it.first) }
                },
                leadingIcon = rememberSymbolPainter("view_stream"),
                optionLabel = { it.second },
                showSelectedCheck = true
            )
        }

        item {
            Text(
                text = "Auto adapts the grid to the screen. Resize individual cards from their card settings.",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant
            )
        }
        item { Spacer(Modifier.height(120.dp)) }
    }
}
