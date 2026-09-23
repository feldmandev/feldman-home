@file:Suppress("PROPERTY_WONT_BE_SERIALIZED")

package com.feldman.ha.ui.navigation

import androidx.compose.runtime.Composable
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavEdge
import com.github.skydoves.navgraph.annotations.NavGraphRoot
import com.feldman.motion.MotionDest as Dest
import com.feldman.motion.MotionNavigator as Navigator
import com.feldman.ha.ui.pages.CamerasPage
import com.feldman.ha.ui.pages.FrigateCameraPage
import com.feldman.ha.ui.pages.HomeAssistantCameraPage
import com.feldman.ha.ui.pages.CameraSettingsPage
import com.feldman.ha.ui.pages.ConnectionSettingsPage
import com.feldman.ha.ui.pages.BroadlinkSetupPage
import com.feldman.ha.ui.pages.DashboardSettingsPage
import com.feldman.ha.ui.pages.DeviceDetailsPage
import com.feldman.ha.ui.pages.HistoryExplorerMode
import com.feldman.ha.ui.pages.HistoryExplorerPage
import com.feldman.ha.ui.pages.HistoryTargetPickerSheet
import com.feldman.ha.ui.pages.PhoneSettingsPage
import com.feldman.ha.ui.pages.PhoneAlarmsSheet
import com.feldman.ha.ui.pages.SettingsPage
import com.feldman.ha.ui.pages.ScreensaverSettingsPage
import com.feldman.ha.ui.pages.AppearancePage
import com.feldman.ha.ui.pages.HomePage
import com.feldman.ha.ui.cards.FactoryEntityStateSheetContent
import com.feldman.ha.ui.pages.factorySpecForEntity
import com.feldman.ha.R
import com.feldman.ha.ui.pages.CustomFeatureDetailPage
import com.feldman.motion.MotionPaneType as PaneType
import com.feldman.motion.MotionBottomSheetBackdropScope
import com.feldman.motion.MotionBottomSheetEffects
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.IgnoredOnParcel

@Serializable
@Parcelize
sealed class AppDest : Dest {

    @NavGraphRoot
    @NavEdge(to = Grid::class, label = "bottom bar: cameras")
    @NavEdge(to = Detail::class, label = "open Frigate camera")
    @NavEdge(to = HACamera::class, label = "open Home Assistant camera")
    @NavEdge(to = DeviceDetails::class, label = "open device details")
    @NavEdge(to = EntitySheet::class, label = "open entity controls")
    @NavEdge(to = History::class, label = "open history")
    @NavEdge(to = Logbook::class, label = "open logbook")
    @NavEdge(to = HistoryTargetPicker::class, label = "edit history targets")
    @NavEdge(to = PhoneAlarms::class, label = "manage phone alarms")
    @NavEdge(to = Settings::class, label = "settings")
    @Serializable
    @Parcelize
    data class Dashboard(val dummy: Int = 0) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Home"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = R.drawable.ic_home
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = R.drawable.ic_home

        @NavDestination(route = Dashboard::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            com.feldman.ha.ui.pages.HomePage(
                api = state.api,
                selected = state.selected,
                selectedLandscape = state.selectedLandscape,
                all = state.all,
                loading = state.loading,
                edit = state.edit,
                onEditToggle = state.onEditToggle,
                names = state.names,
                configs = state.configs,
                saveLayout = state.saveLayout,
                saveConfigs = state.saveConfigs,
                saveNames = state.saveNames,
                scaffoldPadding = state.scaffoldPadding,
                activeCardKey = state.activeCardKey,
                onActiveCardKeyChange = state.onActiveCardKeyChange,
                configEntityId = state.configEntityId,
                onConfigEntityIdChange = state.onConfigEntityIdChange,
                onShowSettings = state.onShowSettings,
                dashboardFullscreen = state.dashboardFullscreen,
                onDashboardFullscreenChange = state.onDashboardFullscreenChange,
                isCameraOpen = false,
                loadFailed = state.loadFailed,
                refreshCountdown = state.refreshCountdown,
                onRetryLoad = state.onRetryLoad,
                onNavigate = onNavigate,
                onAddEntity = state.onAddEntity,
                onRemoveEntity = state.onRemoveEntity,
                dashboardEditActionRequest = state.dashboardEditActionRequest,
                onDashboardEditActionHandled = state.onDashboardEditActionHandled,
                entityStateSheetState = state.dashboardEntitySheetState,
                hostManagesBackground = state.hostManagesDashboardBackground,
                showExpressiveSurface = state.showExpressiveDashboardSurface,
                externalSheetEntityId = state.externalSheetEntityId,
                externalSheetRequestId = state.externalSheetRequestId,
                onExternalSheetOpened = state.onExternalSheetOpened,
                showTopBar = state.showDashboardTopBar,
                showPageTabs = state.showDashboardPageTabs,
                inlineCardSettings = state.inlineCardSettings,
                onBackgroundTap = state.onDashboardBackgroundTap,
            )
        }
    }

    @Serializable
    @Parcelize
    data class EntitySheet(val entityId: String, val requestId: Int = 0) : AppDest() {
        @IgnoredOnParcel @Transient override val label = "Entity controls"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val pane = PaneType.BOTTOM_SHEET
        @IgnoredOnParcel @Transient override val parent: AppDest = Dashboard()
        @IgnoredOnParcel @Transient override val bottomSheetEffects = MotionBottomSheetEffects(
            blurBackground = true,
            darkenBackground = true,
            backdropScope = MotionBottomSheetBackdropScope.FULL_SCREEN
        )

        @NavDestination(route = EntitySheet::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            val entity = state.all.firstOrNull { it.entity_id == entityId }
            val spec = entity?.let { factorySpecForEntity(it, state.configs[it.entity_id]) }
            if (entity != null && spec != null) {
                FactoryEntityStateSheetContent(
                    entity = entity,
                    spec = spec,
                    api = state.api,
                    names = state.names,
                    configs = state.configs,
                    allEntities = state.all,
                    onUpdated = state.onRefreshEntities,
                    onOpenDetails = { onNavigate(DeviceDetails(entityId)) },
                    onOpenHistory = { onNavigate(History(entityId)) },
                    onOpenLogbook = { onNavigate(Logbook(entityId)) }
                )
            }
        }
    }

    @Serializable
    @Parcelize
    data class DeviceDetails(val entityId: String) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Device details"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false
        @IgnoredOnParcel
        @Transient
        override val parent = Dashboard()

        @NavDestination(route = DeviceDetails::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            DeviceDetailsPage(
                entityId = entityId,
                appState = LocalAppState.current,
                onNavigate = onNavigate,
                onBack = onBack
            )
        }
    }

    @Serializable
    @Parcelize
    data class History(val initialEntityId: String) : AppDest() {
        @IgnoredOnParcel @Transient override val label = "History"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val parent = Dashboard()

        @NavDestination(route = History::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            HistoryExplorerPage(
                mode = HistoryExplorerMode.HISTORY,
                initialEntityId = initialEntityId,
                appState = LocalAppState.current,
                onOpenTargets = { onNavigate(HistoryTargetPicker(mode = "HISTORY", initialEntityId)) },
                onBack = onBack
            )
        }
    }

    @Serializable
    @Parcelize
    data class Logbook(val initialEntityId: String) : AppDest() {
        @IgnoredOnParcel @Transient override val label = "Logbook"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val parent = Dashboard()

        @NavDestination(route = Logbook::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            HistoryExplorerPage(
                mode = HistoryExplorerMode.LOGBOOK,
                initialEntityId = initialEntityId,
                appState = LocalAppState.current,
                onOpenTargets = { onNavigate(HistoryTargetPicker(mode = "LOGBOOK", initialEntityId)) },
                onBack = onBack
            )
        }
    }

    @Serializable
    @Parcelize
    data class HistoryTargetPicker(val mode: String, val initialEntityId: String) : AppDest() {
        @IgnoredOnParcel @Transient override val label = "Choose targets"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val pane = PaneType.BOTTOM_SHEET
        @IgnoredOnParcel @Transient override val parent: AppDest =
            if (mode == "LOGBOOK") Logbook(initialEntityId) else History(initialEntityId)
        @IgnoredOnParcel @Transient override val bottomSheetEffects = MotionBottomSheetEffects(
            backdropScope = MotionBottomSheetBackdropScope.FULL_SCREEN
        )

        @NavDestination(route = HistoryTargetPicker::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            HistoryTargetPickerSheet(
                mode = if (mode == "LOGBOOK") HistoryExplorerMode.LOGBOOK else HistoryExplorerMode.HISTORY,
                initialEntityId = initialEntityId,
                appState = LocalAppState.current,
                onClose = onBack
            )
        }
    }

    @Serializable
    @Parcelize
    data class PhoneAlarms(val editNextOnOpen: Boolean = false) : AppDest() {
        @IgnoredOnParcel @Transient override val label = "Alarms"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val pane = PaneType.BOTTOM_SHEET
        @IgnoredOnParcel @Transient override val parent: AppDest = Dashboard()
        @IgnoredOnParcel @Transient override val bottomSheetEffects = MotionBottomSheetEffects(
            blurBackground = true,
            darkenBackground = true,
            backdropScope = MotionBottomSheetBackdropScope.FULL_SCREEN
        )

        @NavDestination(route = PhoneAlarms::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            PhoneAlarmsSheet(editNextOnOpen = editNextOnOpen, onDismiss = onBack)
        }
    }

    @NavEdge(to = Dashboard::class, label = "bottom bar: home")
    @NavEdge(to = Detail::class, label = "open camera")
    @Serializable
    @Parcelize
    data class Grid(val frigateUrl: String, val token: String) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Cameras"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = R.drawable.ic_menu_camera
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = R.drawable.ic_menu_camera

        @NavDestination(route = Grid::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            CamerasPage(
                frigateUrl = frigateUrl,
                token = token,
                tokenProvider = state.tokenProvider,
                onCameraClick = { camera -> onNavigate(Detail(camera, frigateUrl, token)) },
                onShowSettings = state.onShowSettings,
                scaffoldPadding = state.scaffoldPadding
            )
        }
    }

    @Serializable
    @Parcelize
    data class Detail(val cameraName: String, val frigateUrl: String, val token: String) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Camera Detail"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val pane = PaneType.DETAIL
        @IgnoredOnParcel
        @Transient
        override val parent = Grid(frigateUrl, token)

        @NavDestination(route = Detail::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            FrigateCameraPage(
                cameraName = cameraName,
                frigateUrl = frigateUrl,
                token = token,
                tokenProvider = state.tokenProvider,
                onBack = onBack,
                onFullScreenChange = state.onFullScreenChange,
                scaffoldPadding = state.scaffoldPadding
            )
        }
    }

    @Serializable
    @Parcelize
    data object Settings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Settings"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = Settings::class)
        @NavEdge(to = ThemeSettings::class, label = "appearance")
        @NavEdge(to = ConnectionSettings::class, label = "connection")
        @NavEdge(to = DashboardSettings::class, label = "dashboard")
        @NavEdge(to = ScreensaverSettings::class, label = "screensaver")
        @NavEdge(to = CameraSettings::class, label = "cameras")
        @NavEdge(to = PhoneSettings::class, label = "phone")
        @NavEdge(to = BroadlinkSetup::class, label = "IR and RF remotes")
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            SettingsPage(
                onBack = onBack,
                onOpenAppearance = { onNavigate(ThemeSettings) },
                onOpenConnection = { onNavigate(ConnectionSettings) },
                onOpenDashboard = { onNavigate(DashboardSettings) },
                onOpenScreensaver = { onNavigate(ScreensaverSettings) },
                onOpenCameras = { onNavigate(CameraSettings) },
                onOpenPhone = { onNavigate(PhoneSettings) },
                onOpenBroadlink = { onNavigate(BroadlinkSetup) }
            )
        }
    }

    @Serializable
    @Parcelize
    data object BroadlinkSetup : AppDest() {
        @IgnoredOnParcel @Transient override val label = "IR & RF remotes"
        @IgnoredOnParcel @Transient override val filledIcon = 0
        @IgnoredOnParcel @Transient override val outlineIcon = 0
        @IgnoredOnParcel @Transient override val showNavigation = false
        @IgnoredOnParcel @Transient override val parent = Settings

        @NavDestination(route = BroadlinkSetup::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            BroadlinkSetupPage(appState = LocalAppState.current, onBack = onBack)
        }
    }

    @Serializable
    @Parcelize
    data object ConnectionSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Connection"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = ConnectionSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            ConnectionSettingsPage(
                initialBaseUrl = state.baseUrl,
                initialToken = state.token,
                frigateUrl = state.frigateUrl,
                onBack = onBack,
                onSave = state.onSaveSettings
            )
        }
    }

    @Serializable
    @Parcelize
    data object DashboardSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Dashboard"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = DashboardSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            DashboardSettingsPage(onBack = onBack)
        }
    }

    @Serializable
    @Parcelize
    data object ScreensaverSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Screensaver"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = ScreensaverSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            ScreensaverSettingsPage(onBack = onBack)
        }
    }
    @Serializable
    @Parcelize
    data object CameraSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Cameras"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = CameraSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            CameraSettingsPage(
                baseUrl = state.baseUrl,
                token = state.token,
                initialFrigateUrl = state.frigateUrl,
                onBack = onBack,
                onSave = state.onSaveSettings
            )
        }
    }

    @Serializable
    @Parcelize
    data object PhoneSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Phone"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = PhoneSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            PhoneSettingsPage(onBack = onBack)
        }
    }

    @Serializable
    @Parcelize
    data object ThemeSettings : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Appearance"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = ThemeSettings::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            AppearancePage(onBack = onBack)
        }
    }

    @Serializable
    @Parcelize
    data class HACamera(val entityId: String, val haBaseUrl: String, val token: String) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Camera"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = HACamera::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            HomeAssistantCameraPage(
                entityId = entityId,
                haBaseUrl = haBaseUrl,
                token = token,
                tokenProvider = state.tokenProvider,
                haEntity = state.all.find { it.entity_id == entityId },
                onBack = onBack,
                onFullScreenChange = state.onFullScreenChange,
            )
        }
    }

    @Serializable
    @Parcelize
    data class CustomFeatureDetail(val entityId: String, val featureId: String? = null) : AppDest() {
        @IgnoredOnParcel
        @Transient
        override val label = "Configure Custom Feature"
        @IgnoredOnParcel
        @Transient
        override val filledIcon = 0
        @IgnoredOnParcel
        @Transient
        override val outlineIcon = 0
        @IgnoredOnParcel
        @Transient
        override val showNavigation = false

        @NavDestination(route = CustomFeatureDetail::class)
        @Composable
        override fun Content(onNavigate: Navigator, onBack: () -> Unit, searchQuery: String, onFabAction: ((() -> Unit) -> Unit) -> Unit) {
            val state = LocalAppState.current
            CustomFeatureDetailPage(
                entityId = entityId,
                featureId = featureId,
                onBack = onBack,
                appState = state
            )
        }
    }
}
