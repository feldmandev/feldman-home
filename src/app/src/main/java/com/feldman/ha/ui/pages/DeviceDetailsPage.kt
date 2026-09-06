package com.feldman.ha.ui.pages

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.feldman.ha.ui.cards.FactoryEntityDetailsPageContent
import com.feldman.ha.ui.navigation.AppState
import com.feldman.ha.ui.navigation.AppDest
import com.feldman.motion.MotionNavigator
import com.feldman.motion.MotionScaffold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailsPage(
    entityId: String,
    appState: AppState,
    onNavigate: MotionNavigator,
    onBack: () -> Unit
) {
    val entity = appState.all.firstOrNull { it.entity_id == entityId }
    val spec = entity?.let { factorySpecForEntity(it, appState.configs[it.entity_id]) }

    MotionScaffold(
        scaffoldModifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Device details") },
                navigationIcon = {
                    FilledIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) {
        if (entity != null && spec != null) {
            item(key = entityId) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val useTwoColumns = maxWidth >= 840.dp
                    Column(Modifier.fillMaxWidth()) {
                        FactoryEntityDetailsPageContent(
                            entity = entity,
                            spec = spec,
                            api = appState.api,
                            names = appState.names,
                            configs = appState.configs,
                            allEntities = appState.all,
                            twoColumn = useTwoColumns,
                            onOpenHistory = { onNavigate(AppDest.History(entityId)) },
                            onOpenLogbook = { onNavigate(AppDest.Logbook(entityId)) },
                            onUpdated = appState.onRefreshEntities
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    "This entity is no longer available.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}
