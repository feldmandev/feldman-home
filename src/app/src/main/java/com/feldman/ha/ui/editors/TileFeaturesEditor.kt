package com.feldman.ha.ui.editors

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.feldman.motion.*

/** Shared feature selection and ordering for app tiles and launcher widgets. */
@Composable
fun MotionScaffoldScope.TileFeaturesEditor(
    rows: List<String>,
    available: List<String>,
    label: (String) -> String,
    icon: (String) -> String,
    onMove: (Int, Int) -> Unit,
    onEdit: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: (String) -> Unit,
    onAddCustom: () -> Unit,
    canEdit: (String) -> Boolean = { true }
) {
    val haptic = LocalHapticFeedback.current
    var adding by remember { mutableStateOf(false) }
    item(modifier = Modifier.padding(top = 8.dp)) {
        ReorderableColumn(
            list = rows,
            onSettle = onMove,
            onMove = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            verticalArrangement = Arrangement.spacedBy(ITEM_SPACER),
            modifier = Modifier.fillMaxWidth()
        ) { _, id, dragging, index ->
            ReorderableItem {
                MotionCard(
                    position = featurePosition(index, rows.size),
                    modifier = Modifier.zIndex(if (dragging) 1f else 0f),
                    contentPadding = 4.dp,
                    longPressMorphEnabled = false,
                    selected = dragging,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).draggableHandle(), contentAlignment = Alignment.Center) {
                            Icon(rememberSymbolPainter("drag_handle"), "Reorder ${label(id)}")
                        }
                        Icon(rememberSymbolPainter(icon(id)), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(label(id), Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        if (canEdit(id)) {
                            MotionButton(icon = "tune", onClick = { onEdit(id) }, width = 48.dp, height = 48.dp,
                                modifier = Modifier.semantics { contentDescription = "Edit ${label(id)}" })
                        }
                        MotionButton(icon = "remove", onClick = { onRemove(id) }, width = 48.dp, height = 48.dp,
                            modifier = Modifier.semantics { contentDescription = "Remove ${label(id)}" })
                    }
                }
            }
        }
    }
    section {
        item(padding = 0.dp) {
            MotionButton(
                text = if (adding) "Done adding" else "Add feature", icon = if (adding) "check" else "add",
                onClick = { adding = !adding }, modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 16.sp
            )
        }
    }
    if (adding) {
        title("Available features", modifier = Modifier.padding(bottom = 8.dp))
        section {
            available.filter { it !in rows }.distinct().forEach { id ->
                item(key = id, padding = 0.dp) {
                    MotionButton(
                        text = label(id), icon = icon(id), onClick = { onAdd(id) },
                        modifier = Modifier.fillMaxWidth(), height = 56.dp, fontSize = 16.sp
                    )
                }
            }
            item(key = "custom", padding = 0.dp) {
                MotionButton(
                    text = "Custom feature", icon = "add_circle",
                    onClick = { adding = false; onAddCustom() },
                    modifier = Modifier.fillMaxWidth(), height = 56.dp, fontSize = 16.sp
                )
            }
        }
    }
}
internal fun featurePosition(index: Int, count: Int): ItemPosition = when {
    count == 1 -> ItemPosition.Alone
    index == 0 -> ItemPosition.Start
    index == count - 1 -> ItemPosition.End
    else -> ItemPosition.Middle
}
