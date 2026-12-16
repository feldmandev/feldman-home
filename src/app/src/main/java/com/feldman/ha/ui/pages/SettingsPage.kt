package com.feldman.ha.ui.pages

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.feldman.ha.api.HomeAssistantAuth
import com.feldman.ha.mobile.MobileAppRegistration
import com.feldman.ha.widgets.WidgetSettingsActivity
import com.feldman.motion.*

/**
 * Hub for everything configurable. Each row is a destination rather than an inline control, so the
 * page stays a readable map of the app instead of one long scroll mixing text fields, switches and
 * chips. Each category keeps its own icon colour so the list is scannable without reading it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenConnection: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenScreensaver: () -> Unit,
    onOpenCameras: () -> Unit,
    onOpenPhone: () -> Unit
) {
    val context = LocalContext.current

    // Read on each composition rather than remembered: coming back from the connection or phone
    // page should show the new state, and both are cheap prefs lookups.
    val connected = HomeAssistantAuth.hasCredentials(context)
    val phoneRegistered = MobileAppRegistration.isRegistered(context)
    val isDark = isMotionDarkTheme()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { searchSettings(query) }

    fun open(target: SettingsPageTarget) = when (target) {
        SettingsPageTarget.CONNECTION -> onOpenConnection()
        SettingsPageTarget.PHONE -> onOpenPhone()
        SettingsPageTarget.APPEARANCE -> onOpenAppearance()
        SettingsPageTarget.DASHBOARD -> onOpenDashboard()
        SettingsPageTarget.SCREENSAVER -> onOpenScreensaver()
        SettingsPageTarget.CAMERAS -> onOpenCameras()
        SettingsPageTarget.WIDGETS ->
            context.startActivity(Intent(context, WidgetSettingsActivity::class.java))
    }

    MotionScaffold(
        title = "Settings",
        modifier = Modifier.fillMaxSize(),
        topBar = { SettingsTopBar("Settings", onBack) }
    ) {
        Item {
            SettingsSearchField(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (query.isNotBlank()) {
            if (results.isEmpty()) {
                Title("No matching settings")
            } else {
                Title("Results")
                Section {
                    results.forEach { entry ->
                        PageItem(
                            key = "search:${entry.page}:${entry.title}",
                            title = entry.title,
                            description = "${entry.page.title} · ${entry.section}",
                            icon = rememberSymbolPainter(entry.icon),
                            iconStyle = MotionSectionDefaults.iconStyle(
                                containerColor = entry.page.color.container(isDark),
                                contentColor = entry.page.color.content(isDark)
                            ),
                            onClick = { open(entry.page) }
                        )
                    }
                }
            }
            return@MotionScaffold
        }

        Title("Home Assistant")
        Section {
            PageItem(
                title = "Connection",
                description = "Instance URL, sign-in, and local discovery",
                // The only state left in this list: whether the app can actually reach Home
                // Assistant is worth knowing before you tap in. Carried by the glyph rather than
                // the colour, so the category stays recognisable either way.
                icon = rememberSymbolPainter(if (connected) "cloud_done" else "cloud_off"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.CONNECTION.container(isDark), contentColor = SettingsCategoryColor.CONNECTION.content(isDark)),
                onClick = onOpenConnection
            )
            PageItem(
                title = "Phone",
                description = "Registration, sensors, and what this device reports",
                icon = rememberSymbolPainter(if (phoneRegistered) "smartphone" else "phonelink_setup"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.DEVICE.container(isDark), contentColor = SettingsCategoryColor.DEVICE.content(isDark)),
                onClick = onOpenPhone
            )
        }

        Title("App")
        Section {
            PageItem(
                title = "Appearance",
                description = "Themes, colors, and visual styles",
                icon = rememberSymbolPainter("palette"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.APPEARANCE.container(isDark), contentColor = SettingsCategoryColor.APPEARANCE.content(isDark)),
                onClick = onOpenAppearance
            )
            PageItem(
                title = "Dashboard",
                description = "Grid size, columns, and rows",
                icon = rememberSymbolPainter("dashboard"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.LAYOUT.container(isDark), contentColor = SettingsCategoryColor.LAYOUT.content(isDark)),
                onClick = onOpenDashboard
            )
            PageItem(
                title = "Screensaver",
                description = "Dashboard cards shown while your device is idle",
                icon = rememberSymbolPainter("bedtime"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.SCREENSAVER.container(isDark), contentColor = SettingsCategoryColor.SCREENSAVER.content(isDark)),
                onClick = onOpenScreensaver
            )
            PageItem(
                title = "Cameras",
                description = "Frigate server, snapshots, and recordings",
                icon = rememberSymbolPainter("videocam"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.MEDIA.container(isDark), contentColor = SettingsCategoryColor.MEDIA.content(isDark)),
                onClick = onOpenCameras
            )
            PageItem(
                title = "Widgets",
                description = "Home screen widgets and their entities",
                icon = rememberSymbolPainter("widgets"),
                iconStyle = MotionSectionDefaults.iconStyle(containerColor = SettingsCategoryColor.EXTERNAL.container(isDark), contentColor = SettingsCategoryColor.EXTERNAL.content(isDark)),
                onClick = {
                    context.startActivity(Intent(context, WidgetSettingsActivity::class.java))
                }
            )
        }
    }
}
