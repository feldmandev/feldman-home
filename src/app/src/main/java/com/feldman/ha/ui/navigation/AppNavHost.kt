package com.feldman.ha.ui.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.feldman.motion.MotionDest as Dest
import com.feldman.motion.MotionDestBackStack as DestBackStack
import com.feldman.motion.MotionBottomSheetSceneStrategy
import com.feldman.motion.MotionNavigationPage
import com.feldman.motion.MotionNavigationState
import com.feldman.motion.MotionNavHost
import com.feldman.motion.MotionNavigator as Navigator
import com.feldman.motion.MotionPaneType
import com.feldman.motion.motionPaneMetadata as paneMetadata
import kotlin.reflect.KClass

@Composable
fun AppNavHost(
    backStack: DestBackStack,
    destinations: List<AppDest>,
    navigationState: MotionNavigationState<Dest>,
    dashboardBackgroundColor: Color,
    modifier: Modifier = Modifier,
    // The adaptive strategy resolves the window through the local Context. Hosts that have no
    // Activity (the screensaver's DreamService) pass [windowAdaptiveInfo] instead of being pushed
    // onto the non-adaptive path, which loses panes, sheet blur and the shared sheet host state.
    adaptive: Boolean = true,
    windowAdaptiveInfo: WindowAdaptiveInfo? = null
) {
    if (adaptive) {
        val colors = MaterialTheme.colorScheme
        val dashboardBackground = remember(colors, dashboardBackgroundColor) {
            NavEntryDecorator<Dest>(onPop = {}) { entry ->
                if (entry.contentKey is AppDest.Dashboard) {
                    MaterialTheme(colorScheme = colors.copy(background = dashboardBackgroundColor)) {
                        entry.Content()
                    }
                } else {
                    entry.Content()
                }
            }
        }
        // The Motion host shares sheet state with the page blur and tap-origin effects.
        // Each widget launch owns fresh sheet animations, including after a backgrounded exit.
        key(LocalAppState.current.externalSheetRequestId) {
            MotionNavHost(
                backStack = backStack,
                destinations = destinations,
                navigationState = navigationState,
                modifier = modifier,
                windowAdaptiveInfo = windowAdaptiveInfo,
                additionalEntryDecorators = listOf(dashboardBackground)
            )
        }
        return
    }

    // DreamService has no Activity/WindowContext for MotionNavHost's adaptive strategy.
    val bottomSheetStrategy = remember { MotionBottomSheetSceneStrategy<Dest>() }

    NavDisplay(
        backStack = backStack.backStack,
        modifier = modifier,
        onBack = { backStack.pop() },
        sceneStrategies = listOf(bottomSheetStrategy),
        transitionSpec = navigationState.transitionSpec(),
        popTransitionSpec = navigationState.popTransitionSpec(),
        predictivePopTransitionSpec = navigationState.predictivePopTransitionSpec(),
        entryProvider = entryProvider {
            for (destInstance in destinations) {
                @Suppress("UNCHECKED_CAST")
                val clazz = destInstance::class as KClass<Dest>

                addEntryProvider(
                    clazz = clazz,
                    clazzContentKey = { it },
                    metadata = destInstance.paneMetadata()
                ) { dest ->
                    val navigator = object : Navigator {
                        override fun invoke(dest: Dest, resetStack: Boolean) {
                            if (resetStack) {
                                backStack.resetTo(dest)
                            } else {
                                backStack.navigate(dest)
                            }
                        }
                    }
                    val content = @Composable {
                        dest.Content(
                            onNavigate = navigator,
                            onBack = { backStack.pop() },
                            onFabAction = {}
                        )
                    }
                    if (dest.pane == MotionPaneType.BOTTOM_SHEET) {
                        content()
                    } else {
                        MotionNavigationPage(
                            state = navigationState,
                            destination = dest,
                            backgroundColor = if (dest is AppDest.Dashboard) {
                                dashboardBackgroundColor
                            } else {
                                MaterialTheme.colorScheme.background
                            },
                            content = content
                        )
                    }
                }
            }
        }
    )
}
