package com.feldman.ha

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.feldman.ha.api.getStoredApi
import com.feldman.ha.api.provideHAApi
import com.feldman.ha.ui.standby.StandbyContentView
import com.feldman.ha.ui.standby.HomeStandbyOrientation
import com.feldman.ha.ui.standby.keepStandbyInsetsStable
import com.feldman.ha.ui.cards.FactoryEntityStateSheetContent
import com.feldman.ha.data.HAEntity
import com.feldman.ha.widgets.CardStyle
import com.feldman.ha.widgets.ConfigureQuery
import com.feldman.ha.widgets.ServiceMap
import com.feldman.ha.widgets.WidgetSpec
import com.feldman.ha.widgets.WidgetActionRetryWorker
import com.feldman.motion.MotionBottomSheetSceneStrategy
import com.feldman.motion.MotionTheme
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.net.ServerSocket

class HomeReliabilityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun landscapeScreensaverKeepsFlingVelocity() = entitySheetKeepsFlingVelocity(HomeStandbyOrientation.LANDSCAPE)

    @Test
    fun portraitScreensaverKeepsFlingVelocity() = entitySheetKeepsFlingVelocity(HomeStandbyOrientation.PORTRAIT)

    @Test
    fun automaticScreensaverKeepsFlingVelocity() = entitySheetKeepsFlingVelocity(HomeStandbyOrientation.AUTO)

    @OptIn(ExperimentalMaterial3Api::class)
    private fun entitySheetKeepsFlingVelocity(orientation: HomeStandbyOrientation) {
        lateinit var coordinates: LayoutCoordinates
        lateinit var root: StandbyContentView
        var flingVelocity = 0f
        var headerBottom = 0f
        var sheetDismissals = 0
        val entity = HAEntity("text.test", List(80) { "Line $it" }.joinToString("\n"), emptyMap())
        val spec = WidgetSpec(
            key = "test", title = "Test device", iconRes = null, domain = "text",
            style = CardStyle.BUTTON, configureQuery = ConfigureQuery("text."),
            rows = emptyList(), haBindings = emptyList(), actions = ServiceMap()
        )
        val observeFling = object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                flingVelocity = available.y
                return Velocity.Zero
            }
        }
        compose.activityRule.scenario.onActivity { activity ->
            root = StandbyContentView(activity, orientation) {
                MotionTheme {
                    headerBottom = with(LocalDensity.current) { 52.dp.toPx() }
                    val stack = remember { mutableStateListOf("dashboard", "sheet") }
                    val strategy = remember { MotionBottomSheetSceneStrategy<String>() }
                    val api = remember { provideHAApi("demo", "demo") }
                    NavDisplay(
                        backStack = stack,
                        modifier = Modifier.fillMaxSize(),
                        onBack = { sheetDismissals++; stack.removeAt(stack.lastIndex) },
                        sceneStrategies = listOf(strategy),
                        entryProvider = entryProvider {
                            entry("dashboard") { Text("Standby") }
                            entry("sheet", metadata = MotionBottomSheetSceneStrategy.bottomSheet()) {
                                Box(Modifier.fillMaxWidth().onGloballyPositioned { coordinates = it }.nestedScroll(observeFling)) {
                                    FactoryEntityStateSheetContent(
                                        entity = entity, spec = spec, api = api,
                                        names = emptyMap(), configs = emptyMap(), allEntities = listOf(entity),
                                        onUpdated = {}
                                    )
                                }
                            }
                        }
                    )
                }
            }
            activity.setContentView(root)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val exclusion = root.systemGestureExclusionRects.single()
            assertTrue("Dream content must be excluded from SystemUI's fullscreen swipes",
                exclusion.contains(root.width / 2, root.height / 2))
            assertTrue("The system top and bottom edges must remain accessible",
                exclusion.top > 0 && exclusion.bottom < root.height)
        }
        val scroll = compose.onNode(hasScrollAction()).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        compose.mainClock.autoAdvance = false
        var start = Offset.Zero
        var end = Offset.Zero
        compose.runOnIdle {
            // Starting on the header used to move only the sheet, then spring back on release.
            start = coordinates.localToScreen(Offset(coordinates.size.width / 2f, headerBottom))
            end = coordinates.localToScreen(Offset(coordinates.size.width / 2f, headerBottom * 0.2f))
        }
        // Send screen-space events through Android's view transforms, as a real finger does.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        for (step in 0..12) {
            val point = start + (end - start) * (step / 12f)
            val action = if (step == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE
            val event = MotionEvent.obtain(downTime, downTime + step * 10L, action, point.x, point.y, 0)
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        val up = MotionEvent.obtain(downTime, downTime + 121, MotionEvent.ACTION_UP, end.x, end.y, 0)
        instrumentation.sendPointerSync(up)
        up.recycle()
        var releasedAt = 0f
        compose.runOnIdle {
            releasedAt = scroll.value()
            assertTrue("Dragging from the header must scroll content", releasedAt > 0f)
        }
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle {
            assertTrue("Fling should use the rotated list's vertical axis: $flingVelocity", flingVelocity < -100f)
            assertTrue("The sheet must keep scrolling after release ($releasedAt -> ${scroll.value()})", scroll.value() > releasedAt)
            assertEquals("Scrolling must leave the sheet open", 0, sheetDismissals)
        }
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun standbyIgnoresTransientBarsButKeepsKeyboardInsets() {
        compose.runOnIdle {
            val root = FrameLayout(InstrumentationRegistry.getInstrumentation().targetContext)
            root.keepStandbyInsetsStable()
            val keyboard = Insets.of(0, 0, 0, 400)
            val cutout = Insets.of(0, 24, 0, 0)
            val incoming = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 48, 0, 60))
                .setInsets(WindowInsetsCompat.Type.ime(), keyboard)
                .setInsets(WindowInsetsCompat.Type.displayCutout(), cutout)
                .setVisible(WindowInsetsCompat.Type.systemBars(), true)
                .build()
            val delivered = ViewCompat.dispatchApplyWindowInsets(root, incoming)
            assertEquals(Insets.NONE, delivered.getInsets(WindowInsetsCompat.Type.systemBars()))
            assertEquals(Insets.NONE, delivered.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()))
            assertEquals(keyboard, delivered.getInsets(WindowInsetsCompat.Type.ime()))
            assertEquals(cutout, delivered.getInsets(WindowInsetsCompat.Type.displayCutout()))
        }
    }

    @Test
    fun widgetActionSchedulesFallbackAndReachesDemoApi() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("ha_prefs", Context.MODE_PRIVATE)
        val oldUrl = prefs.getString("url", null)
        val oldToken = prefs.getString("token", null)
        prefs.edit().putString("url", "demo").putString("token", "demo").commit()
        try {
            val api = getStoredApi(context)!!
            val entityId = "lock.front_door_lock"
            api.callService("lock", "lock", mapOf("entity_id" to entityId))
            // This used to throw while building expedited work with a 15-second initial delay.
            WidgetActionRetryWorker.enqueue(context, "lock", null, "state", "lock", "unlock", mapOf("entity_id" to entityId))
            withTimeout(10_000) {
                while (api.getState(entityId).state != "unlocked") delay(100)
                val queue = context.getSharedPreferences("widget_action_queue", Context.MODE_PRIVATE)
                while (queue.contains("WidgetAction_lock_state")) delay(100)
            }
        } finally {
            prefs.edit().putString("url", oldUrl).putString("token", oldToken).commit()
        }
    }

    @Test
    fun lockToggleUsesSupportedHomeAssistantServices() = runBlocking {
        ServerSocket(0).use { server ->
            server.soTimeout = 10_000
            val requests = mutableListOf<String>()
            val responses = listOf(
                """{"entity_id":"lock.test","state":"locked","attributes":{}}""", "[]",
                """{"entity_id":"lock.test","state":"unlocked","attributes":{}}""", "[]"
            )
            val serve = launch(Dispatchers.IO) {
                responses.forEach { body ->
                    server.accept().use { socket ->
                        socket.soTimeout = 10_000
                        val reader = socket.getInputStream().bufferedReader()
                        requests += reader.readLine()
                        var contentLength = 0
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                            if (header.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = header.substringAfter(':').trim().toInt()
                            }
                        }
                        repeat(contentLength) { reader.read() }
                        socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()
                        )
                    }
                }
            }
            val api = provideHAApi("test", "http://127.0.0.1:${server.localPort}")
            repeat(2) {
                assertTrue(api.callService("lock", "toggle", mapOf("entity_id" to "lock.test")).isSuccessful)
            }
            serve.join()
            assertEquals(listOf(
                "GET /api/states/lock.test HTTP/1.1", "POST /api/services/lock/unlock HTTP/1.1",
                "GET /api/states/lock.test HTTP/1.1", "POST /api/services/lock/lock HTTP/1.1"
            ), requests)
        }
    }
}
