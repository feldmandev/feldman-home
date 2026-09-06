@file:Suppress("PROPERTY_WONT_BE_SERIALIZED")

package com.feldman.ha.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.feldman.motion.MotionDest
import com.feldman.motion.MotionLevel
import com.feldman.motion.MotionNavigationPage
import com.feldman.motion.MotionNavigator
import com.feldman.motion.MotionThemeRepository
import com.feldman.motion.rememberMotionDestBackStack
import com.feldman.motion.rememberMotionNavigationState
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
@Parcelize
private data class LocalPageDest(
    val routeId: String,
    private val pageLabel: String
) : MotionDest {
    @IgnoredOnParcel
    @Transient
    override val label: String = pageLabel

    @IgnoredOnParcel
    @Transient
    override val showNavigation: Boolean = false

    @Composable
    override fun Content(
        onNavigate: MotionNavigator,
        onBack: () -> Unit,
        searchQuery: String,
        onFabAction: ((() -> Unit) -> Unit) -> Unit
    ) = Unit
}

/** Gives a locally-owned fullscreen editor a real Motion/Nav3 destination and back owner. */
@Composable
fun LocalMotionDestinationPage(
    routeId: String,
    label: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val destination = remember(routeId, label) { LocalPageDest(routeId, label) }
    val backStack = rememberMotionDestBackStack(destination)
    val context = LocalContext.current
    val motionLevel by remember(context) { MotionThemeRepository(context).motionLevel }
        .collectAsState(initial = MotionLevel.MEDIUM)
    val navigationState = rememberMotionNavigationState(
        backStack = backStack.backStack,
        topLevelDestinations = emptyList(),
        motionLevel = motionLevel,
        showsBottomBar = { false }
    )
    PredictiveBackHandler(enabled = !backStack.canPop) {
        it.collect { }
        onBack()
    }

    NavDisplay(
        backStack = backStack.backStack,
        modifier = modifier,
        onBack = { if (!backStack.pop()) onBack() },
        transitionSpec = navigationState.transitionSpec(),
        popTransitionSpec = navigationState.popTransitionSpec(),
        predictivePopTransitionSpec = navigationState.predictivePopTransitionSpec(),
        entryProvider = entryProvider {
            addEntryProvider(
                clazz = LocalPageDest::class,
                clazzContentKey = { it }
            ) { dest ->
                MotionNavigationPage(
                    state = navigationState,
                    destination = dest,
                    backgroundColor = MaterialTheme.colorScheme.background
                ) {
                    content()
                }
            }
        }
    )
}
