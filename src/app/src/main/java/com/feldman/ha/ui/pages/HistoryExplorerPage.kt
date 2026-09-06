package com.feldman.ha.ui.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.feldman.ha.data.HAEntity
import com.feldman.ha.ui.cards.EntityHistoryGraph
import com.feldman.ha.ui.cards.MultiEntityActivityLogbook
import com.feldman.ha.ui.history.HistoryTarget
import com.feldman.ha.ui.history.HistoryTargetCatalog
import com.feldman.ha.ui.history.HistoryTargetType
import com.feldman.ha.ui.history.loadHistoryTargetCatalog
import com.feldman.ha.ui.history.resolveHistoryTargets
import com.feldman.ha.ui.navigation.AppState
import com.feldman.motion.ItemPosition
import com.feldman.motion.MotionButton
import com.feldman.motion.MotionButtonState
import com.feldman.motion.MotionCard
import com.feldman.motion.MotionScaffold
import com.feldman.motion.motionBottomSheetAnchor
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class HistoryExplorerMode { HISTORY, LOGBOOK }

private enum class RangeBoundary { START, END }
private enum class DateTimePhase { DATE, TIME }

private val historyTargetSelections = mutableStateMapOf<String, List<HistoryTarget>>()

private fun historyTargetSessionKey(mode: HistoryExplorerMode, initialEntityId: String): String =
    "${mode.name}:$initialEntityId"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryExplorerPage(
    mode: HistoryExplorerMode,
    initialEntityId: String,
    appState: AppState,
    onOpenTargets: () -> Unit,
    onBack: () -> Unit
) {
    val initialEntity = appState.all.firstOrNull { it.entity_id == initialEntityId }
    val initialName = initialEntity?.displayName(appState.names) ?: initialEntityId
    val sessionKey = remember(mode, initialEntityId) { historyTargetSessionKey(mode, initialEntityId) }
    val initialTargets = remember(initialEntityId, initialName) {
        if (initialEntityId.isBlank()) emptyList()
        else listOf(HistoryTarget(HistoryTargetType.ENTITY, initialEntityId, initialName))
    }
    val targets = historyTargetSelections.getOrPut(sessionKey) { initialTargets }
    var endTime by remember { mutableStateOf(Instant.now()) }
    var startTime by remember { mutableStateOf(endTime.minus(Duration.ofHours(24))) }
    var resolvedIds by remember { mutableStateOf(listOf(initialEntityId).filter(String::isNotBlank)) }
    var resolving by remember { mutableStateOf(false) }
    var editingBoundary by remember { mutableStateOf<RangeBoundary?>(null) }
    var dateTimePhase by remember { mutableStateOf(DateTimePhase.DATE) }
    var pendingDate by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(targets, appState.all) {
        resolving = true
        resolvedIds = runCatching { resolveHistoryTargets(appState.api, targets, appState.all) }
            .getOrDefault(targets.filter { it.type == HistoryTargetType.ENTITY }.map { it.id })
        resolving = false
    }

    val entities = resolvedIds.mapNotNull { id -> appState.all.firstOrNull { it.entity_id == id } }
    MotionScaffold(
        scaffoldModifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (mode == HistoryExplorerMode.HISTORY) "History" else "Logbook") },
                navigationIcon = {
                    FilledIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) {
        item(key = "range") {
            RangeCard(
                startTime = startTime,
                endTime = endTime,
                onPreset = { duration ->
                    endTime = Instant.now()
                    startTime = endTime.minus(duration)
                },
                onEditStart = {
                    editingBoundary = RangeBoundary.START
                    dateTimePhase = DateTimePhase.DATE
                },
                onEditEnd = {
                    editingBoundary = RangeBoundary.END
                    dateTimePhase = DateTimePhase.DATE
                }
            )
        }
        item(key = "targets") {
            Spacer(Modifier.height(24.dp))
            TargetSummaryCard(
                targets = targets,
                onEdit = onOpenTargets
            )
        }
        if (resolving) {
            item(key = "resolving") {
                Spacer(Modifier.height(32.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                }
            }
        } else if (entities.isEmpty()) {
            item(key = "empty") {
                Spacer(Modifier.height(28.dp))
                Text(
                    "Add a target to view ${if (mode == HistoryExplorerMode.HISTORY) "history" else "activity"}.",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (mode == HistoryExplorerMode.LOGBOOK) {
            item(key = "combined-logbook-${resolvedIds.joinToString()}") {
                Spacer(Modifier.height(24.dp))
                MultiEntityActivityLogbook(
                    entities = entities,
                    api = appState.api,
                    startTime = startTime,
                    endTime = endTime
                )
            }
        } else {
            entities.forEachIndexed { index, entity ->
                item(key = "${mode.name}-${entity.entity_id}") {
                    Spacer(Modifier.height(if (index == 0) 6.dp else 20.dp))
                    EntityHistoryGraph(
                        entity = entity,
                        api = appState.api,
                        startTime = startTime,
                        endTime = endTime,
                        showActivity = false
                    )
                }
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(96.dp)) }
    }

    editingBoundary?.let { boundary ->
        val current = if (boundary == RangeBoundary.START) startTime else endTime
        when (dateTimePhase) {
            DateTimePhase.DATE -> DateSelectionDialog(
                instant = current,
                onDismiss = { editingBoundary = null },
                onSelected = {
                    pendingDate = it
                    dateTimePhase = DateTimePhase.TIME
                }
            )
            DateTimePhase.TIME -> TimeSelectionDialog(
                instant = current,
                onDismiss = { editingBoundary = null },
                onSelected = { hour, minute ->
                    val instant = pendingDate.orEmpty(current)
                        .atTime(hour, minute)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                    if (boundary == RangeBoundary.START) {
                        startTime = instant
                        if (!endTime.isAfter(startTime)) endTime = startTime.plus(Duration.ofHours(1))
                    } else {
                        endTime = instant
                        if (!endTime.isAfter(startTime)) startTime = endTime.minus(Duration.ofHours(1))
                    }
                    editingBoundary = null
                }
            )
        }
    }
}

@Composable
private fun RangeCard(
    startTime: Instant,
    endTime: Instant,
    onPreset: (Duration) -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    MotionCard(
        position = ItemPosition.Alone,
        containerColor = scheme.surfaceContainerHigh,
        contentPadding = 24.dp,
        longPressMorphEnabled = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Time range", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetButton("1 hour", Duration.ofHours(1), Duration.between(startTime, endTime), onPreset)
                PresetButton("24 hours", Duration.ofHours(24), Duration.between(startTime, endTime), onPreset)
                PresetButton("7 days", Duration.ofDays(7), Duration.between(startTime, endTime), onPreset)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateTimeButton("Start", startTime, onEditStart, Modifier.weight(1f))
                DateTimeButton("End", endTime, onEditEnd, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PresetButton(
    label: String,
    duration: Duration,
    selectedDuration: Duration,
    onPreset: (Duration) -> Unit
) {
    MotionButton(
        text = label,
        selected = absDurationDifference(duration, selectedDuration) < Duration.ofMinutes(2),
        onClick = { onPreset(duration) },
        height = 44.dp,
        fontSize = 14.sp,
        contentPadding = PaddingValues(horizontal = 14.dp)
    )
}

@Composable
private fun DateTimeButton(label: String, instant: Instant, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        MotionButton(
            text = dateTimeFormatter.format(instant),
            icon = "calendar_month",
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            height = 56.dp,
            fontSize = 14.sp,
            iconSize = 20.dp,
            contentPadding = PaddingValues(horizontal = 8.dp),
            defaultState = MotionButtonState(
                backgroundColor = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                cornerRadius = 24f,
                outlineWidth = 0.dp
            )
        )
    }
}

@Composable
private fun TargetSummaryCard(targets: List<HistoryTarget>, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    MotionCard(
        position = ItemPosition.Alone,
        containerColor = scheme.secondaryContainer,
        contentPadding = 24.dp,
        longPressMorphEnabled = false
    ) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSecondaryContainer) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Targets", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            if (targets.isEmpty()) "No targets selected"
                            else "${targets.size} selected · entities, devices, areas, or labels",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSecondaryContainer.copy(alpha = 0.78f)
                        )
                    }
                    MotionButton(
                        text = "Edit",
                        icon = "tune",
                        onClick = onEdit,
                        modifier = Modifier.motionBottomSheetAnchor(),
                        height = 48.dp,
                        fontSize = 15.sp,
                        iconSize = 19.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    )
                }
                if (targets.isNotEmpty()) {
                    Text(
                        targets.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun HistoryTargetPickerSheet(
    mode: HistoryExplorerMode,
    initialEntityId: String,
    appState: AppState,
    onClose: () -> Unit
) {
    val sessionKey = remember(mode, initialEntityId) { historyTargetSessionKey(mode, initialEntityId) }
    val initialEntity = appState.all.firstOrNull { it.entity_id == initialEntityId }
    val initialTargets = remember(initialEntityId, initialEntity, appState.names) {
        if (initialEntityId.isBlank()) emptyList()
        else listOf(
            HistoryTarget(
                HistoryTargetType.ENTITY,
                initialEntityId,
                initialEntity?.displayName(appState.names) ?: initialEntityId
            )
        )
    }
    val selectedTargets = historyTargetSelections.getOrPut(sessionKey) { initialTargets }
    var targetTypes by remember { mutableStateOf(emptySet<HistoryTargetType>()) }
    var query by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf(HistoryTargetCatalog()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(appState.api) {
        catalog = runCatching { loadHistoryTargetCatalog(appState.api) }.getOrDefault(HistoryTargetCatalog())
        loading = false
    }

    val choices = remember(targetTypes, query, selectedTargets, appState.all, catalog, appState.names) {
        val source = buildList {
            if (targetTypes.isEmpty() || HistoryTargetType.ENTITY in targetTypes) {
                addAll(appState.all.map {
                    HistoryTarget(HistoryTargetType.ENTITY, it.entity_id, it.displayName(appState.names))
                })
            }
            if (targetTypes.isEmpty() || HistoryTargetType.DEVICE in targetTypes) addAll(catalog.devices)
            if (targetTypes.isEmpty() || HistoryTargetType.AREA in targetTypes) addAll(catalog.areas)
            if (targetTypes.isEmpty() || HistoryTargetType.LABEL in targetTypes) addAll(catalog.labels)
        }
        val selectedKeys = selectedTargets.mapTo(mutableSetOf()) { it.type to it.id }
        source
            .filter {
                query.isBlank() || it.name.contains(query, ignoreCase = true) ||
                    it.id.contains(query, ignoreCase = true)
            }
            .sortedByDescending { (it.type to it.id) in selectedKeys }
            .take(40)
    }

    val scheme = MaterialTheme.colorScheme
    MotionScaffold(
        scaffoldModifier = Modifier.fillMaxWidth(),
        containerColor = scheme.background,
        bottomBar = {
            Surface(color = scheme.surfaceContainer) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    placeholder = {
                        Text(
                            if (targetTypes.isEmpty()) "Search all targets"
                            else "Search ${targetTypes.joinToString { it.label.lowercase() }}"
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = scheme.surfaceContainerHigh,
                        unfocusedContainerColor = scheme.surfaceContainerHigh,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                    )
                )
            }
        }
    ) {
        item(key = "picker-heading") {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Choose targets", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${selectedTargets.size} selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
                MotionButton(
                    text = "Done",
                    icon = "check",
                    onClick = onClose,
                    height = 48.dp,
                    fontSize = 15.sp,
                    iconSize = 19.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp)
                )
            }
        }
        item(key = "picker-search") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                Text(
                    "Target types",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HistoryTargetType.entries.forEach { type ->
                        MotionButton(
                            text = type.label,
                            icon = type.icon,
                            selected = type in targetTypes,
                            onClick = {
                                targetTypes = if (type in targetTypes) targetTypes - type else targetTypes + type
                            },
                            defaultState = MotionButtonState(
                                backgroundColor = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface
                            ),
                            selectedState = MotionButtonState(
                                backgroundColor = scheme.primary,
                                contentColor = scheme.onPrimary
                            ),
                            height = 48.dp,
                            fontSize = 15.sp,
                            iconSize = 19.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (targetTypes.isEmpty()) "Searching entities, devices, areas, and labels"
                    else "Only ${targetTypes.joinToString { it.label.lowercase() }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        if (loading && (targetTypes.isEmpty() || targetTypes.any { it != HistoryTargetType.ENTITY })) {
            item(key = "picker-loading") {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                }
            }
        } else if (choices.isEmpty()) {
            item(key = "picker-empty") {
                Text(
                    "No matching targets",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant
                )
            }
        } else {
            title("Targets")
            section(longPressMorphEnabled = true) {
                choices.forEach { choice ->
                    val selected = selectedTargets.any { it.type == choice.type && it.id == choice.id }
                    item(
                        key = "${choice.type.name}:${choice.id}",
                        selected = selected,
                        cardSelected = selected,
                        containerColor = if (selected) scheme.primary else scheme.surfaceContainerHigh,
                        padding = 0.dp
                    ) {
                        CompositionLocalProvider(
                            LocalContentColor provides if (selected) scheme.onPrimary else scheme.onSurface
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp)
                                    .clickable {
                                        historyTargetSelections[sessionKey] = if (selected) {
                                            selectedTargets.filterNot {
                                                it.type == choice.type && it.id == choice.id
                                            }
                                        } else {
                                            selectedTargets + choice
                                        }
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(choice.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${choice.type.label} · ${choice.id}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LocalContentColor.current.copy(alpha = 0.74f)
                                    )
                                }
                                if (selected) Icon(Icons.Outlined.Check, "Selected ${choice.name}")
                            }
                        }
                    }
                }
            }
        }
        item(key = "picker-bottom") { Spacer(Modifier.height(20.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateSelectionDialog(instant: Instant, onDismiss: () -> Unit, onSelected: (LocalDate) -> Unit) {
    val initialDate = instant.atZone(ZoneId.systemDefault()).toLocalDate()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let {
                    onSelected(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                }
            }) { Text("Next") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSelectionDialog(
    instant: Instant,
    onDismiss: () -> Unit,
    onSelected: (Int, Int) -> Unit
) {
    val localTime = instant.atZone(ZoneId.systemDefault()).toLocalTime()
    val state = rememberTimePickerState(initialHour = localTime.hour, initialMinute = localTime.minute)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose time") },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onSelected(state.hour, state.minute) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun HAEntity.displayName(names: Map<String, String>): String =
    names[entity_id]?.takeIf(String::isNotBlank)
        ?: attributes["friendly_name"]?.toString()?.takeIf(String::isNotBlank)
        ?: entity_id

private fun LocalDate?.orEmpty(fallback: Instant): LocalDate =
    this ?: fallback.atZone(ZoneId.systemDefault()).toLocalDate()

private fun absDurationDifference(first: Duration, second: Duration): Duration =
    Duration.ofMillis(kotlin.math.abs(first.minus(second).toMillis()))

private val dateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
    .withZone(ZoneId.systemDefault())
