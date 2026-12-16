package com.feldman.ha.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.feldman.motion.rememberSymbolPainter

/** Where a search result leads. Mirrors the hub's rows. */
internal enum class SettingsPageTarget(val title: String, val icon: String, val color: SettingsCategoryColor) {
    CONNECTION("Connection", "cloud", SettingsCategoryColor.CONNECTION),
    PHONE("Phone", "smartphone", SettingsCategoryColor.DEVICE),
    APPEARANCE("Appearance", "palette", SettingsCategoryColor.APPEARANCE),
    DASHBOARD("Dashboard", "dashboard", SettingsCategoryColor.LAYOUT),
    SCREENSAVER("Screensaver", "bedtime", SettingsCategoryColor.SCREENSAVER),
    CAMERAS("Cameras", "videocam", SettingsCategoryColor.MEDIA),
    WIDGETS("Widgets", "widgets", SettingsCategoryColor.EXTERNAL)
}

/**
 * One searchable setting. [keywords] holds the words people type that are not in the title
 * ("dark mode" for Theme, "fahrenheit" for Units), so a search finds the setting by intent.
 */
internal data class SettingsSearchEntry(
    val title: String,
    val section: String,
    val page: SettingsPageTarget,
    val icon: String,
    val keywords: List<String> = emptyList()
)

internal val SettingsSearchIndex: List<SettingsSearchEntry> = listOf(
    // Connection
    SettingsSearchEntry("Instance URL", "Instance", SettingsPageTarget.CONNECTION, "link",
        listOf("server", "address", "host", "home assistant", "nabu casa", "remote", "local")),
    SettingsSearchEntry("Search local network", "Instance", SettingsPageTarget.CONNECTION, "travel_explore",
        listOf("discover", "mdns", "scan", "find")),
    SettingsSearchEntry("Log in with Home Assistant", "Sign in", SettingsPageTarget.CONNECTION, "login",
        listOf("account", "oauth", "sign in", "login", "auth")),
    SettingsSearchEntry("Long-lived access token", "Sign in", SettingsPageTarget.CONNECTION, "key",
        listOf("token", "api key", "password", "auth")),
    SettingsSearchEntry("Units", "Home Assistant", SettingsPageTarget.CONNECTION, "thermostat",
        listOf("unit system", "temperature", "celsius", "fahrenheit", "metric", "imperial", "us customary", "°c", "°f")),
    // Phone
    SettingsSearchEntry("Register phone", "Mobile app", SettingsPageTarget.PHONE, "phonelink_setup",
        listOf("mobile app", "registration", "webhook", "device")),
    SettingsSearchEntry("Name in Home Assistant", "Mobile app", SettingsPageTarget.PHONE, "badge",
        listOf("device name", "rename")),
    SettingsSearchEntry("Live updates", "Sensors", SettingsPageTarget.PHONE, "bolt",
        listOf("background", "realtime", "battery")),
    SettingsSearchEntry("Sensors", "Sensors", SettingsPageTarget.PHONE, "sensors",
        listOf("battery", "wifi", "network", "storage", "location", "charging", "report")),
    // Appearance
    SettingsSearchEntry("Theme", "Theme", SettingsPageTarget.APPEARANCE, "dark_mode",
        listOf("dark mode", "light mode", "night", "system")),
    SettingsSearchEntry("OLED black", "Theme", SettingsPageTarget.APPEARANCE, "contrast",
        listOf("amoled", "pure black", "battery")),
    SettingsSearchEntry("Color", "Color", SettingsPageTarget.APPEARANCE, "colors",
        listOf("accent", "seed", "dynamic color", "wallpaper", "material you")),
    SettingsSearchEntry("Palette style", "Color", SettingsPageTarget.APPEARANCE, "format_paint",
        listOf("vibrant", "tonal", "expressive", "monochrome", "fidelity")),
    SettingsSearchEntry("Expressive design", "Color", SettingsPageTarget.APPEARANCE, "auto_awesome",
        listOf("tinted cards", "card background", "canvas")),
    SettingsSearchEntry("Motion", "Motion", SettingsPageTarget.APPEARANCE, "animation",
        listOf("animations", "reduce motion", "springs", "bounce")),
    // Dashboard
    SettingsSearchEntry("Columns", "Grid size", SettingsPageTarget.DASHBOARD, "view_column",
        listOf("grid", "portrait", "landscape", "width", "layout")),
    SettingsSearchEntry("Rows", "Grid size", SettingsPageTarget.DASHBOARD, "table_rows",
        listOf("grid", "portrait", "landscape", "height", "layout")),
    // Screensaver
    SettingsSearchEntry("Customize screensaver", "Dashboard", SettingsPageTarget.SCREENSAVER, "dashboard_customize",
        listOf("standby", "idle", "cards", "dream", "clock")),
    SettingsSearchEntry("Orientation", "Screensaver", SettingsPageTarget.SCREENSAVER, "screen_rotation",
        listOf("portrait", "landscape", "rotate")),
    SettingsSearchEntry("Card style", "Screensaver", SettingsPageTarget.SCREENSAVER, "view_agenda",
        listOf("filled", "outlined")),
    SettingsSearchEntry("Android screensaver", "Screensaver", SettingsPageTarget.SCREENSAVER, "bedtime",
        listOf("daydream", "dream", "charging", "dock")),
    // Cameras
    SettingsSearchEntry("Frigate URL", "Frigate", SettingsPageTarget.CAMERAS, "videocam",
        listOf("nvr", "recordings", "snapshots", "camera")),
    // Widgets
    SettingsSearchEntry("Home screen widgets", "Widgets", SettingsPageTarget.WIDGETS, "widgets",
        listOf("launcher", "glance", "refresh", "entities"))
)

/**
 * Ranks [SettingsSearchIndex] against [query]. Every word must match the title, section, page
 * or a keyword, so "dark" and "dark oled" narrow rather than widen. Title hits come first.
 */
internal fun searchSettings(query: String): List<SettingsSearchEntry> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return SettingsSearchIndex.mapNotNull { entry ->
        val title = entry.title.lowercase()
        val haystack = buildString {
            append(title).append(' ')
            append(entry.section.lowercase()).append(' ')
            append(entry.page.title.lowercase()).append(' ')
            entry.keywords.joinTo(this, " ") { it.lowercase() }
        }
        if (!words.all { haystack.contains(it) }) return@mapNotNull null
        val score = when {
            title.startsWith(words.first()) -> 0
            words.all { title.contains(it) } -> 1
            entry.page.title.lowercase().startsWith(words.first()) -> 2
            else -> 3
        }
        score to entry
    }.sortedBy { it.first }.map { it.second }
}

/** The pill search field at the top of the settings hub. */
@Composable
internal fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(colorScheme.secondaryContainer)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = rememberSymbolPainter("search"),
            contentDescription = null,
            tint = colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    "Search settings",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSecondaryContainer.copy(alpha = 0.72f)
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colorScheme.onSecondaryContainer),
                cursorBrush = SolidColor(colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Search settings" }
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh)
                    .clickable {
                        onQueryChange("")
                        focusManager.clearFocus()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberSymbolPainter("close"),
                    contentDescription = "Clear search",
                    tint = colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Spacer(Modifier.size(44.dp))
        }
    }
}
