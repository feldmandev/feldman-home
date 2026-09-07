package com.feldman.ha.ui.standby

import android.content.pm.ActivityInfo
import android.service.dreams.DreamService
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.feldman.motion.MotionTheme

class HomeStandbyService :
    DreamService(),
    LifecycleOwner,
    SavedStateRegistryOwner,
    // Navigation 3 scopes a ViewModelStore per back-stack entry, so the host requires an owner on
    // the view tree. A DreamService is not a ComponentActivity and brings none of its own, which is
    // what actually made the adaptive host unusable here — not the window lookup the old comment
    // blamed. Without this the dream dies on the first composition with
    // "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner".
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        isInteractive = true
        isFullscreen = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true

        window?.let { dreamWindow ->
            WindowCompat.setDecorFitsSystemWindows(dreamWindow, false)
            WindowInsetsControllerCompat(dreamWindow, dreamWindow.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            dreamWindow.attributes = dreamWindow.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                // Ask the system to turn the window, rather than turning the content inside it.
                //
                // The standby used to reach a forced orientation by rotating the whole Compose
                // tree through a graphics layer. Compose tracks pointer velocity in untransformed
                // window coordinates (PlatformVelocityTracker feeds the tracker
                // originalEventPosition), so under that rotation a drag along a list's local Y ran
                // along the window's X and every velocity came out as zero: lists dragged but never
                // flung, and a released sheet settled with v=0 and sprang back.
                //
                // Positions are transformed correctly, so only velocity was wrong -- which is why
                // it looked like scrolling worked and only the fling was missing.
                screenOrientation = when (HomeStandbyPreferences.orientation(this@HomeStandbyService)) {
                    HomeStandbyOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    HomeStandbyOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    HomeStandbyOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }

        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        val root = FrameLayout(this).apply {
            setViewTreeLifecycleOwner(this@HomeStandbyService)
            setViewTreeSavedStateRegistryOwner(this@HomeStandbyService)
            setViewTreeViewModelStoreOwner(this@HomeStandbyService)
        }
        val content = ComposeView(this).apply {
            setContent {
                MotionTheme {
                    HomeStandbyHost(
                        onDismiss = ::finish,
                        isInteractive = false,
                        allowEdit = false
                    )
                }
            }
        }
        root.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)

        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDetachedFromWindow() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        // The dream is torn down and rebuilt on every wake, so the store has to go with it.
        viewModelStore.clear()
        super.onDetachedFromWindow()
    }
}
