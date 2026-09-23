package com.feldman.ha.ui.standby

import android.content.pm.ActivityInfo
import android.service.dreams.DreamService
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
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
                // Prefer native window rotation; StandbyContentView handles fixed dream windows.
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

        val root = StandbyContentView(this) {
            MotionTheme {
                HomeStandbyHost(
                    onDismiss = ::finish,
                    isInteractive = true,
                    allowEdit = false
                )
            }
        }.apply {
            setViewTreeLifecycleOwner(this@HomeStandbyService)
            setViewTreeSavedStateRegistryOwner(this@HomeStandbyService)
            setViewTreeViewModelStoreOwner(this@HomeStandbyService)
        }
        setContentView(root)

        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window?.let {
                WindowInsetsControllerCompat(it, it.decorView)
                    .hide(WindowInsetsCompat.Type.systemBars())
            }
        }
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

// Filter before Compose reads raw insets (including the sheet's height cap). Consuming padding
// inside Compose alone does not cover those reads or the animation after Quick Settings closes.
internal fun View.keepStandbyInsetsStable() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        insets.withoutStandbySystemBars()
    }
    ViewCompat.setWindowInsetsAnimationCallback(
        this,
        object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onProgress(
                insets: WindowInsetsCompat,
                runningAnimations: MutableList<WindowInsetsAnimationCompat>
            ): WindowInsetsCompat = insets.withoutStandbySystemBars()
        }
    )
}

private fun WindowInsetsCompat.withoutStandbySystemBars(): WindowInsetsCompat =
    WindowInsetsCompat.Builder(this)
        .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
        .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
        .setVisible(WindowInsetsCompat.Type.systemBars(), false)
        .build()
