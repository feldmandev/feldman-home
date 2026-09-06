package com.feldman.ha.ui.pages

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.feldman.ha.data.HAEntity
import com.feldman.ha.broadlink.BroadlinkLanClient
import com.feldman.ha.broadlink.BroadlinkLanDevice
import com.feldman.ha.ui.navigation.AppState
import com.feldman.motion.MotionButton
import com.feldman.motion.MotionButtonState
import com.feldman.motion.MotionScaffold
import com.feldman.motion.MotionDest
import com.feldman.motion.MotionDestBackStack
import com.feldman.motion.MotionNavigationPage
import com.feldman.motion.MotionNavigator
import com.feldman.motion.MotionThemeRepository
import com.feldman.motion.rememberMotionDestBackStack
import com.feldman.motion.rememberMotionNavigationState
import com.feldman.motion.rememberSymbolPainter
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToInt

private enum class BroadlinkStage { LIST, REMOTE, TYPE, CLIMATE, CUSTOM, NAME, LEARN }

@Serializable
@Parcelize
private data class BroadlinkRoute(
    val stage: String,
    val detail: String = ""
) : MotionDest {
    @IgnoredOnParcel
    @Transient
    override val label: String = when (stage) {
        "remote" -> "Choose Broadlink"
        "type" -> "Choose device"
        "climate" -> "Air conditioner controls"
        "custom" -> "Remote buttons"
        "name" -> "Name the device"
        "learn" -> "Record commands"
        else -> "Remote setup"
    }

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

private enum class TemperatureControl(val label: String, val description: String) {
    ABSOLUTE("The remote shows a chosen temperature", "Record every temperature shown on its display."),
    STEP("The AC only moves warmer or cooler", "Record Temperature + and Temperature − once."),
    NONE("There are no temperature buttons", "Do not add temperature commands.")
}

private enum class PowerControl(val label: String) {
    SEPARATE("No — On and Off used different buttons"),
    TOGGLE("Yes — On and Off used the same button"),
    ON_AND_TOGGLE("One Power button, plus a separate On button"),
    OFF_AND_TOGGLE("One Power button, plus a separate Off button"),
    NONE("This remote cannot turn the AC on or off")
}

private enum class ClimateQuestion { POWER, STATE, TEMPERATURE, MODE, FAN, DETAILS }

private enum class ClimateSignalBehavior {
    FULL_STATE,
    INDIVIDUAL,
    UNSURE
}

private enum class RepeatedControl {
    DIRECT,
    CYCLE,
    NONE
}

@Composable
fun BroadlinkSetupPage(
    appState: AppState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf(BroadlinkProfileStore.load(context)) }
    val routeBackStack = rememberMotionDestBackStack(BroadlinkRoute("list"))
    var selectedRemote by remember { mutableStateOf<HAEntity?>(null) }
    var signalType by remember { mutableStateOf("ir") }
    var deviceType by remember { mutableStateOf("climate") }
    var name by remember { mutableStateOf("") }
    var temperatureControl by remember { mutableStateOf<TemperatureControl?>(null) }
    var powerControl by remember { mutableStateOf<PowerControl?>(null) }
    var signalBehavior by remember { mutableStateOf<ClimateSignalBehavior?>(null) }
    var modeControl by remember { mutableStateOf<RepeatedControl?>(null) }
    var fanControl by remember { mutableStateOf<RepeatedControl?>(null) }
    var minTemperature by remember { mutableStateOf("16") }
    var maxTemperature by remember { mutableStateOf("30") }
    var temperatureStep by remember { mutableStateOf("1") }
    var modes by remember { mutableStateOf("cool, heat, dry, fan_only, auto") }
    var fanModes by remember { mutableStateOf("auto, low, medium, high") }
    var swingModes by remember { mutableStateOf("off, swing") }
    var extraCommands by remember { mutableStateOf("") }
    var hasTurbo by remember { mutableStateOf(false) }
    var hasSwing by remember { mutableStateOf(false) }
    val customCommands = remember { mutableStateListOf<String>() }
    var newCommand by remember { mutableStateOf("") }
    var activeProfile by remember { mutableStateOf<BroadlinkProfile?>(null) }
    var selectedCommandIndex by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var deleteProfile by remember { mutableStateOf<BroadlinkProfile?>(null) }
    var broadlinkEntityIds by remember { mutableStateOf<Set<String>?>(null) }
    var broadlinkLookupFailed by remember { mutableStateOf(false) }
    var lanDevices by remember { mutableStateOf<List<BroadlinkLanDevice>>(emptyList()) }
    var selectedLanDevice by remember { mutableStateOf<BroadlinkLanDevice?>(null) }
    var scanningLan by remember { mutableStateOf(false) }
    var pendingLanDeviceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(appState.api, appState.all) {
        runCatching {
            val raw = appState.api.renderTemplate(
                mapOf("template" to "{{ integration_entities('broadlink') | tojson }}")
            ).string()
            val array = JSONArray(raw)
            buildSet { for (index in 0 until array.length()) add(array.getString(index)) }
        }.onSuccess {
            broadlinkEntityIds = it
            broadlinkLookupFailed = false
        }.onFailure {
            broadlinkEntityIds = emptySet()
            broadlinkLookupFailed = true
        }
    }

    val remotes = remember(appState.all, broadlinkEntityIds) {
        val ids = broadlinkEntityIds ?: emptySet()
        appState.all.filter { it.entity_id.startsWith("remote.") && it.entity_id in ids }
            .sortedBy { friendlyName(it).lowercase(Locale.getDefault()) }
    }
    val nativeEmitters = remember(appState.all, broadlinkEntityIds) {
        val ids = broadlinkEntityIds ?: emptySet()
        appState.all.count {
            it.entity_id in ids &&
                (it.entity_id.startsWith("infrared.") || it.entity_id.startsWith("radio_frequency."))
        }
    }

    fun resetDraft() {
        selectedRemote = null
        selectedLanDevice = null
        signalType = "ir"
        deviceType = "climate"
        name = ""
        temperatureControl = null
        powerControl = null
        signalBehavior = null
        modeControl = null
        fanControl = null
        minTemperature = "16"
        maxTemperature = "30"
        temperatureStep = "1"
        modes = "cool, heat, dry, fan_only, auto"
        fanModes = "auto, low, medium, high"
        swingModes = "off, swing"
        extraCommands = ""
        hasTurbo = false
        hasSwing = false
        customCommands.clear()
        newCommand = ""
        activeProfile = null
        selectedCommandIndex = 0
        status = null
    }

    fun navigateBack() {
        status = null
        if (!routeBackStack.pop()) onBack()
    }

    fun navigate(stage: BroadlinkStage, detail: String = "") {
        routeBackStack.navigate(BroadlinkRoute(stage.name.lowercase(Locale.US), detail))
    }

    fun navigateToList() {
        routeBackStack.resetTo(BroadlinkRoute("list"))
    }

    fun report(message: String, error: Boolean = false) {
        status = message
        statusIsError = error
    }

    fun updateProfile(profile: BroadlinkProfile) {
        activeProfile = profile
        BroadlinkProfileStore.save(context, profile)
        profiles = BroadlinkProfileStore.load(context)
    }

    fun callRemote(
        service: String,
        profile: BroadlinkProfile,
        command: BroadlinkCommand,
        onSuccess: () -> Unit
    ) {
        if (busy) return
        busy = true
        status = null
        scope.launch {
            runCatching {
                appState.api.callService(
                    "remote",
                    service,
                    buildMap {
                        put("entity_id", profile.remoteEntityId)
                        put("device", profile.commandDevice)
                        put("command", if (service == "send_command" && command.rawCode != null) {
                            "b64:${command.rawCode}"
                        } else command.id)
                        if (service == "learn_command") put("command_type", profile.signalType)
                    }
                )
            }.onSuccess { response ->
                if (response.isSuccessful) onSuccess()
                else report("Home Assistant rejected the command (${response.code()}).", true)
            }.onFailure { error ->
                report(error.localizedMessage ?: "Home Assistant did not complete the command.", true)
            }
            busy = false
        }
    }

    fun learnRemote(
        profile: BroadlinkProfile,
        onSuccess: (String) -> Unit
    ) {
        val lanDevice = selectedLanDevice
        if (busy) return
        busy = true
        status = null
        scope.launch {
            var result = runCatching {
                appState.api.learnBroadlink(profile.remoteEntityId, profile.signalType).code
            }
            if (result.isFailure && lanDevice != null) {
                result = runCatching { BroadlinkLanClient(lanDevice).learn(profile.signalType) }
            }
            result
                .onSuccess(onSuccess)
                .onFailure {
                    report(
                        it.localizedMessage
                            ?: "Home Assistant could not capture the Broadlink command.",
                        true
                    )
                }
            busy = false
        }
    }

    fun startLanScan(preferredId: String? = null) {
        if (scanningLan) return
        scanningLan = true
        scope.launch {
            runCatching { BroadlinkLanClient.discover() }
                .onSuccess { devices ->
                    lanDevices = devices
                    selectedLanDevice = devices.firstOrNull { it.id == preferredId }
                        ?: selectedLanDevice?.let { selected -> devices.firstOrNull { it.id == selected.id } }
                        ?: devices.singleOrNull()
                }
                .onFailure { report(it.localizedMessage ?: "Could not find Broadlink hardware on this network.", true) }
            scanningLan = false
        }
    }

    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startLanScan(pendingLanDeviceId)
        } else {
            report("Local network access is required to find Broadlink hardware.", true)
        }
    }

    fun scanLan(preferredId: String? = null) {
        pendingLanDeviceId = preferredId
        if (
            Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(
                context,
                SettingsLocalNetworkPermission
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startLanScan(preferredId)
        } else {
            localNetworkPermissionLauncher.launch(SettingsLocalNetworkPermission)
        }
    }

    BroadlinkFlowHost(
        backStack = routeBackStack,
        onRootBack = onBack
    ) { route ->
    val stage = BroadlinkStage.valueOf(route.stage.uppercase(Locale.US))
    val climateQuestion = route.detail.takeIf { stage == BroadlinkStage.CLIMATE }
        ?.let { runCatching { ClimateQuestion.valueOf(it) }.getOrNull() }
        ?: ClimateQuestion.POWER
    LaunchedEffect(stage, route.detail) {
        if (stage == BroadlinkStage.LEARN) {
            val profile = activeProfile ?: profiles.firstOrNull { it.id == route.detail }
            if (profile != null) {
                activeProfile = profile
            }
        }
    }
    MotionScaffold(
        title = when (stage) {
            BroadlinkStage.LIST -> "Remote setup"
            BroadlinkStage.REMOTE -> "Choose Broadlink"
            BroadlinkStage.TYPE -> "Choose device"
            BroadlinkStage.CLIMATE -> "Air conditioner controls"
            BroadlinkStage.CUSTOM -> "Remote buttons"
            BroadlinkStage.NAME -> "Name the device"
            BroadlinkStage.LEARN -> activeProfile?.name ?: "Record commands"
        },
        scaffoldModifier = Modifier.fillMaxSize(),
        topBar = {
            SettingsTopBar(
                title = when (stage) {
                    BroadlinkStage.LIST -> "Remote setup"
                    BroadlinkStage.REMOTE -> "Choose Broadlink"
                    BroadlinkStage.TYPE -> "Choose device"
                    BroadlinkStage.CLIMATE -> "Air conditioner controls"
                    BroadlinkStage.CUSTOM -> "Remote buttons"
                    BroadlinkStage.NAME -> "Name the device"
                    BroadlinkStage.LEARN -> activeProfile?.name ?: "Record commands"
                },
                onBack = ::navigateBack,
                chromeColor = colorScheme.secondaryContainer
            )
        }
    ) {
        when (stage) {
            BroadlinkStage.LIST -> {
                item {
                    Text(
                        text = if (nativeEmitters > 0) {
                            "Teach a Broadlink the commands from a physical remote. Home Assistant stores the recordings so they remain available to automations and SmartIR workflows."
                        } else {
                            "Teach a Broadlink the commands from an infrared or radio-frequency remote, then test and manage every recording here."
                        },
                        modifier = Modifier.padding(12.dp),
                        color = colorScheme.onSurfaceVariant
                    )
                }
                title("Devices")
                section {
                    profiles.forEach { profile ->
                        val learned = profile.commands.count { it.learned }
                        pageItem(
                            key = profile.id,
                            title = profile.name,
                            description = "$learned of ${profile.commands.size} commands recorded · ${profile.signalType.uppercase()} · ${profile.remoteEntityId}",
                            icon = rememberSymbolPainter(if (profile.deviceType == "climate") "mode_fan" else "remote_gen"),
                            backgroundColor = colorScheme.primaryContainer,
                            iconColor = colorScheme.onPrimaryContainer,
                            onClick = {
                                activeProfile = profile
                                selectedCommandIndex = profile.commands.indexOfFirst { !it.learned }.coerceAtLeast(0)
                                navigate(BroadlinkStage.LEARN, profile.id)
                            }
                        )
                    }
                    pageItem(
                        title = "Set up a new remote",
                        description = "Choose the Broadlink, describe the device, and record its buttons",
                        icon = rememberSymbolPainter("add"),
                        backgroundColor = colorScheme.tertiaryContainer,
                        iconColor = colorScheme.onTertiaryContainer,
                        onClick = {
                            resetDraft()
                            navigate(BroadlinkStage.REMOTE)
                        }
                    )
                }
            }

            BroadlinkStage.REMOTE -> {
                item {
                    WizardStepIntro(
                        step = "Step 1 of 5",
                        title = "Which Broadlink should learn the commands?",
                        description = "Choose the Broadlink closest to the device, then blink it to confirm you picked the right one."
                    )
                }
                title("Available Broadlinks")
                section {
                    if (broadlinkEntityIds == null) {
                        item(padding = 16.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text("Finding Broadlink remotes…")
                            }
                        }
                    } else if (remotes.isEmpty()) {
                        item(padding = 16.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("No remote entities found", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (broadlinkLookupFailed) {
                                        "Home Assistant could not list the Broadlink integration. Check this account's permissions and connection."
                                    } else {
                                        "Add your Broadlink integration in Home Assistant first, then refresh this app."
                                    },
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        remotes.forEach { remote ->
                            choiceItem(
                                key = remote.entity_id,
                                title = friendlyName(remote),
                                icon = rememberSymbolPainter("settings_remote"),
                                selected = selectedRemote?.entity_id == remote.entity_id,
                                onClick = { selectedRemote = remote }
                            )
                        }
                    }
                }
                title("Remote signal")
                section {
                    segmentedPickerItem(
                        options = listOf("Infrared", "Radio frequency"),
                        selectedIndex = if (signalType == "ir") 0 else 1,
                        onSelected = { signalType = if (it == 0) "ir" else "rf" }
                    )
                    item(padding = 16.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Blink sends a harmless identification pulse for about a second. Watch the selected Broadlink's status light.",
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            MotionButton(
                                text = if (busy) "Blinking…" else "Blink selected Broadlink",
                                icon = "radar",
                                enabled = selectedRemote != null && !busy,
                                onClick = {
                                    val remote = selectedRemote ?: return@MotionButton
                                    busy = true
                                    status = null
                                    scope.launch {
                                        runCatching {
                                            appState.api.callService(
                                                "remote",
                                                "send_command",
                                                mapOf(
                                                    "entity_id" to remote.entity_id,
                                                    "command" to "b64:JgACAAEBDQU=",
                                                    "num_repeats" to 8,
                                                    "delay_secs" to 0.12
                                                )
                                            )
                                        }.onSuccess { response ->
                                            report(
                                                if (response.isSuccessful) "Blink sent. Check the selected Broadlink's status light."
                                                else "That entity did not accept the identify packet (${response.code()}).",
                                                !response.isSuccessful
                                            )
                                        }.onFailure { report(it.localizedMessage ?: "Could not reach the remote.", true) }
                                        busy = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                fontSize = 18.sp
                            )
                        }
                    }
                }
                title("Optional direct phone access")
                section {
                    if (scanningLan) {
                        item(padding = 16.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text("Finding Broadlinks on this Wi-Fi…")
                            }
                        }
                    }
                    lanDevices.forEach { device ->
                        choiceItem(
                            key = device.id,
                            title = "${device.name} · ${device.host}${if (device.locked) " · locked" else ""}",
                            icon = rememberSymbolPainter("router"),
                            selected = selectedLanDevice?.id == device.id,
                            onClick = { selectedLanDevice = device }
                        )
                    }
                    pageItem(
                        title = if (lanDevices.isEmpty()) "Scan for Broadlinks" else "Scan again",
                        description = "Not needed when Feldman Proxy is installed in Home Assistant",
                        icon = rememberSymbolPainter("refresh"),
                        onClick = { scanLan() }
                    )
                }
                item {
                    WizardNextButton(
                        "Continue",
                        selectedRemote != null && !busy
                    ) { navigate(BroadlinkStage.TYPE) }
                }
            }

            BroadlinkStage.TYPE -> {
                item {
                    WizardStepIntro(
                        step = "Step 2 of 5",
                        title = "What does this remote control?",
                        description = "Air conditioner creates a guided temperature and mode set. Other device lets you define the buttons yourself."
                    )
                }
                title("Device")
                section {
                    pageItem(
                        title = "Air conditioner",
                        description = "Power, temperature, modes, fan speeds, swing, and turbo",
                        icon = rememberSymbolPainter("mode_fan"),
                        backgroundColor = colorScheme.primaryContainer,
                        iconColor = colorScheme.onPrimaryContainer,
                        onClick = {
                            deviceType = "climate"
                            navigate(BroadlinkStage.CLIMATE, ClimateQuestion.POWER.name)
                        }
                    )
                    pageItem(
                        title = "Other device",
                        description = "Create and name the remote's buttons yourself",
                        icon = rememberSymbolPainter("remote_gen"),
                        backgroundColor = colorScheme.secondaryContainer,
                        iconColor = colorScheme.onSecondaryContainer,
                        onClick = {
                            deviceType = "custom"
                            navigate(BroadlinkStage.CUSTOM)
                        }
                    )
                }
            }

            BroadlinkStage.CLIMATE -> {
                val sendsFullState = signalBehavior != ClimateSignalBehavior.INDIVIDUAL &&
                    temperatureControl != TemperatureControl.STEP
                val questionNumber = ClimateQuestion.entries.indexOf(climateQuestion) + 1
                item {
                    WizardStepIntro(
                        step = "AC setup · question $questionNumber of ${ClimateQuestion.entries.size}",
                        title = when (climateQuestion) {
                            ClimateQuestion.POWER -> "Press On, then press Off"
                            ClimateQuestion.STATE -> "See what one button sends"
                            ClimateQuestion.TEMPERATURE -> "Try the temperature controls"
                            ClimateQuestion.MODE -> "How do you change the mode?"
                            ClimateQuestion.FAN -> "How do you change fan speed?"
                            ClimateQuestion.DETAILS -> "Confirm what the remote can select"
                        },
                        description = when (climateQuestion) {
                            ClimateQuestion.POWER -> "Turn the AC off, press the button you use for On, then turn it off the normal way. Did your finger use the same physical button both times?"
                            ClimateQuestion.STATE -> "Set the AC to Cool at a low temperature. Cover the front of the remote, change its display to Heat at a clearly different temperature, then uncover it and press Temperature + once."
                            ClimateQuestion.TEMPERATURE -> "Watch both the remote display and the AC while pressing Temperature + and Temperature −. Pick the result you actually see."
                            ClimateQuestion.MODE -> "Look at the buttons, then change from Cool to Heat and back."
                            ClimateQuestion.FAN -> "Change through the available fan speeds using the physical remote."
                            ClimateQuestion.DETAILS -> "Only list choices that really appear on the remote. These become the commands you will record."
                        }
                    )
                }
                when (climateQuestion) {
                    ClimateQuestion.POWER -> {
                        title("What happened?")
                        section {
                            PowerControl.entries.forEach { option ->
                                choiceItem(
                                    key = option.name,
                                    title = option.label,
                                    icon = rememberSymbolPainter("power_settings_new"),
                                    selected = powerControl == option,
                                    onClick = { powerControl = option }
                                )
                            }
                        }
                        item {
                            WizardNextButton("Next test", powerControl != null) {
                                navigate(BroadlinkStage.CLIMATE, ClimateQuestion.STATE.name)
                            }
                        }
                    }

                    ClimateQuestion.STATE -> {
                        title("What did the AC do?")
                        section {
                            choiceItem(
                                title = "It jumped to the remote’s new mode and temperature",
                                icon = rememberSymbolPainter("dataset"),
                                selected = signalBehavior == ClimateSignalBehavior.FULL_STATE,
                                onClick = { signalBehavior = ClimateSignalBehavior.FULL_STATE }
                            )
                            choiceItem(
                                title = "Only the temperature moved one step; the mode stayed",
                                icon = rememberSymbolPainter("exposure"),
                                selected = signalBehavior == ClimateSignalBehavior.INDIVIDUAL,
                                onClick = { signalBehavior = ClimateSignalBehavior.INDIVIDUAL }
                            )
                            choiceItem(
                                title = "I cannot run this test / the remote has no display",
                                icon = rememberSymbolPainter("help"),
                                selected = signalBehavior == ClimateSignalBehavior.UNSURE,
                                onClick = { signalBehavior = ClimateSignalBehavior.UNSURE }
                            )
                        }
                        item {
                            Text(
                                if (signalBehavior == ClimateSignalBehavior.UNSURE) {
                                    "We’ll use the common AC-remote behavior and record complete states. You can still re-record or remove commands later."
                                } else {
                                    "This answer tells the app whether one press sends the whole display or only one action—no technical guess required."
                                },
                                modifier = Modifier.padding(12.dp),
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        item {
                            WizardNextButton("Continue", signalBehavior != null) {
                                navigate(BroadlinkStage.CLIMATE, ClimateQuestion.TEMPERATURE.name)
                            }
                        }
                    }

                    ClimateQuestion.TEMPERATURE -> {
                        title("Temperature behavior")
                        section {
                            TemperatureControl.entries.forEach { option ->
                                choiceItem(
                                    key = option.name,
                                    title = option.label,
                                    icon = rememberSymbolPainter("thermostat"),
                                    selected = temperatureControl == option,
                                    onClick = { temperatureControl = option }
                                )
                            }
                        }
                        item {
                            Text(
                                temperatureControl?.description.orEmpty(),
                                modifier = Modifier.padding(12.dp),
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        item {
                            WizardNextButton("Continue", temperatureControl != null) {
                                navigate(BroadlinkStage.CLIMATE, ClimateQuestion.MODE.name)
                            }
                        }
                    }

                    ClimateQuestion.MODE -> {
                        title("Mode buttons")
                        section {
                            choiceItem(
                                title = "Cool, Heat, Dry… have separate buttons",
                                icon = rememberSymbolPainter("ac_unit"),
                                selected = modeControl == RepeatedControl.DIRECT,
                                onClick = { modeControl = RepeatedControl.DIRECT }
                            )
                            choiceItem(
                                title = "I press one Mode button repeatedly",
                                icon = rememberSymbolPainter("cycle"),
                                selected = modeControl == RepeatedControl.CYCLE,
                                onClick = { modeControl = RepeatedControl.CYCLE }
                            )
                            choiceItem(
                                title = "There is no mode control",
                                icon = rememberSymbolPainter("block"),
                                selected = modeControl == RepeatedControl.NONE,
                                onClick = { modeControl = RepeatedControl.NONE }
                            )
                        }
                        item {
                            WizardNextButton("Continue", modeControl != null) {
                                navigate(BroadlinkStage.CLIMATE, ClimateQuestion.FAN.name)
                            }
                        }
                    }

                    ClimateQuestion.FAN -> {
                        title("Fan buttons")
                        section {
                            choiceItem(
                                title = "Each fan speed has its own button",
                                icon = rememberSymbolPainter("mode_fan"),
                                selected = fanControl == RepeatedControl.DIRECT,
                                onClick = { fanControl = RepeatedControl.DIRECT }
                            )
                            choiceItem(
                                title = "I press one Fan button repeatedly",
                                icon = rememberSymbolPainter("cycle"),
                                selected = fanControl == RepeatedControl.CYCLE,
                                onClick = { fanControl = RepeatedControl.CYCLE }
                            )
                            choiceItem(
                                title = "There is no fan-speed control",
                                icon = rememberSymbolPainter("block"),
                                selected = fanControl == RepeatedControl.NONE,
                                onClick = { fanControl = RepeatedControl.NONE }
                            )
                        }
                        item {
                            WizardNextButton("Continue", fanControl != null) {
                                navigate(BroadlinkStage.CLIMATE, ClimateQuestion.DETAILS.name)
                            }
                        }
                    }

                    ClimateQuestion.DETAILS -> {
                        if (temperatureControl == TemperatureControl.ABSOLUTE) {
                            title("Temperature range")
                            section {
                                item(padding = 16.dp) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        DecimalField(minTemperature, { minTemperature = it }, "Minimum", Modifier.weight(1f))
                                        DecimalField(maxTemperature, { maxTemperature = it }, "Maximum", Modifier.weight(1f))
                                        DecimalField(temperatureStep, { temperatureStep = it }, "Step", Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        title("Choices shown on the remote")
                        section {
                            item(padding = 16.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (modeControl != RepeatedControl.NONE && (sendsFullState || modeControl == RepeatedControl.DIRECT)) {
                                        SettingsTextField(modes, { modes = it }, "Modes (Cool, Heat, Dry…)")
                                    }
                                    if (fanControl != RepeatedControl.NONE && (sendsFullState || fanControl == RepeatedControl.DIRECT)) {
                                        SettingsTextField(fanModes, { fanModes = it }, "Fan speeds (Auto, Low, High…)")
                                    }
                                    if (hasSwing && sendsFullState) {
                                        SettingsTextField(swingModes, { swingModes = it }, "Swing positions")
                                    }
                                    SettingsTextField(extraCommands, { extraCommands = it }, "Other buttons (Eco, Sleep, Display…), optional")
                                }
                            }
                            switchItem(
                                title = "The remote has a Swing button",
                                icon = rememberSymbolPainter("swap_vert"),
                                checked = hasSwing,
                                onCheckedChange = { hasSwing = it }
                            )
                            switchItem(
                                title = "The remote has Turbo / Boost",
                                icon = rememberSymbolPainter("speed"),
                                checked = hasTurbo,
                                onCheckedChange = { hasTurbo = it }
                            )
                        }
                        item {
                            WizardNextButton("Choose a name", true) {
                                val control = temperatureControl ?: return@WizardNextButton
                                val validation = validateClimateRange(control, minTemperature, maxTemperature, temperatureStep)
                                if (validation != null) report(validation, true) else navigate(BroadlinkStage.NAME)
                            }
                        }
                    }
                }
            }

            BroadlinkStage.CUSTOM -> {
                item {
                    WizardStepIntro(
                        step = "Step 3 of 5",
                        title = "Which buttons should be available?",
                        description = "Add each button from the original remote. You can remove mistakes now and relearn recordings later."
                    )
                }
                title("Commands")
                section {
                    customCommands.forEachIndexed { index, command ->
                        item(key = "$command:$index", padding = 12.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(command, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                MotionButton(
                                    icon = "delete",
                                    onClick = { customCommands.removeAt(index) },
                                    width = 48.dp,
                                    height = 48.dp,
                                    iconSize = 22.dp
                                )
                            }
                        }
                    }
                    item(padding = 16.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newCommand,
                                onValueChange = { newCommand = it },
                                label = { Text("Command name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            MotionButton(
                                icon = "add",
                                enabled = newCommand.isNotBlank(),
                                onClick = {
                                    val value = newCommand.trim()
                                    if (value.isNotEmpty() && customCommands.none { it.equals(value, true) }) {
                                        customCommands += value
                                        newCommand = ""
                                    }
                                },
                                width = 56.dp,
                                height = 56.dp
                            )
                        }
                    }
                }
                item { WizardNextButton("Choose a name", customCommands.isNotEmpty()) { navigate(BroadlinkStage.NAME) } }
            }

            BroadlinkStage.NAME -> {
                item {
                    WizardStepIntro(
                        step = if (deviceType == "climate") "AC setup · final details" else "Step 4 of 5",
                        title = "What should this device be called?",
                        description = "Home Assistant uses this name to keep all of the learned commands together."
                    )
                }
                title("Name")
                section {
                    item(padding = 16.dp) {
                        SettingsTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = if (deviceType == "climate") "Climate name" else "Device name"
                        )
                    }
                }
                item {
                    WizardNextButton("Start recording", name.isNotBlank()) {
                        val remote = selectedRemote ?: return@WizardNextButton
                        val generated = if (deviceType == "climate") {
                            val resolvedTemperatureControl = temperatureControl ?: return@WizardNextButton
                            val resolvedPowerControl = powerControl ?: return@WizardNextButton
                            val resolvedModeControl = modeControl ?: return@WizardNextButton
                            val resolvedFanControl = fanControl ?: return@WizardNextButton
                            val resolvedFullState = signalBehavior != ClimateSignalBehavior.INDIVIDUAL &&
                                resolvedTemperatureControl != TemperatureControl.STEP
                            buildClimateCommands(
                                resolvedTemperatureControl,
                                resolvedPowerControl,
                                resolvedFullState,
                                resolvedModeControl,
                                resolvedFanControl,
                                minTemperature.toDoubleOrNull(),
                                maxTemperature.toDoubleOrNull(),
                                temperatureStep.toDoubleOrNull(),
                                splitOptions(modes),
                                splitOptions(fanModes),
                                if (hasSwing && resolvedFullState) splitOptions(swingModes) else emptyList(),
                                splitOptions(extraCommands),
                                hasSwing,
                                hasTurbo
                            )
                        } else {
                            customCommands.map { BroadlinkCommand(commandId(it), it, "Custom") }
                        }
                        if (generated.isEmpty()) {
                            report("Add at least one command.", true)
                            return@WizardNextButton
                        }
                        val profile = BroadlinkProfile(
                            name = name.trim(),
                            remoteEntityId = remote.entity_id,
                            commandDevice = commandId(name),
                            signalType = signalType,
                            deviceType = deviceType,
                            commands = generated,
                            minTemperature = minTemperature.toDoubleOrNull(),
                            maxTemperature = maxTemperature.toDoubleOrNull(),
                            temperatureStep = temperatureStep.toDoubleOrNull(),
                            fullStateRemote = signalBehavior != ClimateSignalBehavior.INDIVIDUAL &&
                                temperatureControl != TemperatureControl.STEP,
                            lanDeviceId = selectedLanDevice?.id
                        )
                        updateProfile(profile)
                        selectedCommandIndex = 0
                        navigate(BroadlinkStage.LEARN, profile.id)
                    }
                }
            }

            BroadlinkStage.LEARN -> {
                val profile = activeProfile
                if (profile == null) {
                    item { Text("Device could not be loaded.", modifier = Modifier.padding(16.dp)) }
                } else {
                    val commands = profile.commands
                    val selected = commands.getOrNull(selectedCommandIndex)
                    val learnedCount = commands.count { it.learned }
                    item {
                        WizardStepIntro(
                            step = if (profile.deviceType == "climate") {
                                "Recording · $learnedCount of ${commands.size} complete"
                            } else {
                                "Step 5 of 5 · $learnedCount of ${commands.size} recorded"
                            },
                            title = "Record one command at a time",
                            description = if (profile.signalType == "rf") {
                                "Tap Record. First hold the button for the frequency sweep, then press it again when the Broadlink light changes."
                            } else {
                                "Tap Record, wait for the Broadlink light, then point the original remote at it and press the requested button."
                            }
                        )
                    }
                    if (selected != null) {
                        title("Selected command")
                        section {
                            item(padding = 16.dp, containerColor = colorScheme.primaryContainer) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(selected.group, color = colorScheme.onPrimaryContainer)
                                    Text(selected.label, style = MaterialTheme.typography.headlineMedium, color = colorScheme.onPrimaryContainer)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MotionButton(
                                            text = if (busy) "Listening…" else if (selected.learned) "Record again" else "Record",
                                            icon = if (busy) null else "sensors",
                                            enabled = !busy,
                                            onClick = {
                                                learnRemote(profile) { rawCode ->
                                                    val updatedCommands = profile.commands.mapIndexed { index, command ->
                                                        if (index == selectedCommandIndex) {
                                                            command.copy(learned = true, rawCode = rawCode)
                                                        } else command
                                                    }
                                                    val updated = profile.copy(commands = updatedCommands)
                                                    updateProfile(updated)
                                                    report("Recorded ${selected.label}.")
                                                    val next = updatedCommands.indexOfFirst { !it.learned }
                                                    if (next >= 0) selectedCommandIndex = next
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            height = 56.dp,
                                            fontSize = 18.sp
                                        )
                                        MotionButton(
                                            text = "Test",
                                            icon = "play_arrow",
                                            enabled = selected.learned && !busy,
                                            onClick = {
                                                callRemote("send_command", profile, selected) {
                                                    report("Sent ${selected.label}.")
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            height = 56.dp,
                                            fontSize = 18.sp
                                        )
                                    }
                                    if (selected.rawCode != null) {
                                        MotionButton(
                                            text = "Copy raw code",
                                            icon = "content_copy",
                                            enabled = !busy,
                                            onClick = {
                                                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                                clipboard.setPrimaryClip(
                                                    android.content.ClipData.newPlainText(
                                                        selected.label,
                                                        "b64:${selected.rawCode}"
                                                    )
                                                )
                                                report("Copied ${selected.label} as a Home Assistant b64 command.")
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            height = 52.dp,
                                            fontSize = 16.sp
                                        )
                                    }
                                    if (busy) CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                                }
                            }
                        }
                    }
                    title("All commands")
                    section {
                        commands.forEachIndexed { index, command ->
                            pageItem(
                                key = command.id,
                                title = command.label,
                                description = "${command.group} · ${if (command.learned) "Recorded" else "Not recorded"}",
                                icon = rememberSymbolPainter(if (command.learned) "check_circle" else "radio_button_unchecked"),
                                backgroundColor = if (command.learned) colorScheme.tertiaryContainer else colorScheme.surface,
                                iconColor = if (command.learned) colorScheme.onTertiaryContainer else colorScheme.onSurface,
                                onClick = { selectedCommandIndex = index }
                            )
                        }
                    }
                    if (selected?.learned == true) {
                        item {
                            MotionButton(
                                text = "Undo this recording",
                                icon = "undo",
                                enabled = !busy,
                                onClick = {
                                    val forget: () -> Unit = {
                                        val updated = profile.copy(
                                            commands = profile.commands.mapIndexed { index, command ->
                                                if (index == selectedCommandIndex) {
                                                    command.copy(learned = false, rawCode = null)
                                                } else command
                                            }
                                        )
                                        updateProfile(updated)
                                        report("Removed ${selected.label}.")
                                    }
                                    if (selected.rawCode != null) forget()
                                    else callRemote("delete_command", profile, selected, forget)
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp),
                                fontSize = 17.sp
                            )
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            WizardNextButton(if (learnedCount == commands.size) "Finish setup" else "Save and exit", true) {
                                BroadlinkProfileStore.save(context, profile)
                                profiles = BroadlinkProfileStore.load(context)
                                navigateToList()
                            }
                            TextButton(
                                onClick = { deleteProfile = profile },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) { Text("Delete device", color = colorScheme.error) }
                            Spacer(Modifier.height(80.dp))
                        }
                    }
                }
            }
        }

        if (status != null) {
            item {
                Text(
                    status.orEmpty(),
                    modifier = Modifier.padding(16.dp),
                    color = if (statusIsError) colorScheme.error else colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
    }

    deleteProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            title = { Text("Delete ${profile.name}?") },
            text = { Text("The recipe will be removed from this app. Recorded codes stay in Home Assistant unless you undo them first.") },
            confirmButton = {
                TextButton(onClick = {
                    BroadlinkProfileStore.delete(context, profile.id)
                    profiles = BroadlinkProfileStore.load(context)
                    deleteProfile = null
                    activeProfile = null
                    navigateToList()
                }) { Text("Delete", color = colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteProfile = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BroadlinkFlowHost(
    backStack: MotionDestBackStack,
    onRootBack: () -> Unit,
    content: @Composable (BroadlinkRoute) -> Unit
) {
    val context = LocalContext.current
    val motionLevel by remember(context) { MotionThemeRepository(context).motionLevel }
        .collectAsState(initial = com.feldman.motion.MotionLevel.MEDIUM)
    val navigationState = rememberMotionNavigationState(
        backStack = backStack.backStack,
        topLevelDestinations = emptyList(),
        motionLevel = motionLevel,
        showsBottomBar = { false }
    )
    PredictiveBackHandler(enabled = !backStack.canPop) {
        it.collect { }
        onRootBack()
    }
    NavDisplay(
        backStack = backStack.backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = { if (!backStack.pop()) onRootBack() },
        transitionSpec = navigationState.transitionSpec(),
        popTransitionSpec = navigationState.popTransitionSpec(),
        predictivePopTransitionSpec = navigationState.predictivePopTransitionSpec(),
        entryProvider = entryProvider {
            addEntryProvider(
                clazz = BroadlinkRoute::class,
                clazzContentKey = { it }
            ) { route ->
                MotionNavigationPage(
                    state = navigationState,
                    destination = route,
                    backgroundColor = colorScheme.background
                ) {
                    content(route)
                }
            }
        }
    )
}

@Composable
private fun WizardStepIntro(step: String, title: String, description: String) {
    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = step,
            style = MaterialTheme.typography.labelLarge,
            color = colorScheme.primary
        )
        Text(text = title, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WizardNextButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    MotionButton(
        text = text,
        icon = "arrow_forward",
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(60.dp),
        fontSize = 19.sp,
        defaultState = MotionButtonState(
            backgroundColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            outlineWidth = 0.dp,
            outlineColor = colorScheme.outline
        )
    )
}

@Composable
private fun DecimalField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = modifier
    )
}

private fun friendlyName(entity: HAEntity): String =
    entity.attributes["friendly_name"]?.toString()?.takeIf { it.isNotBlank() } ?: entity.entity_id

private fun splitOptions(value: String): List<String> =
    value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private fun commandId(label: String): String = label
    .trim()
    .lowercase(Locale.US)
    .replace(Regex("[^a-z0-9]+"), "_")
    .trim('_')
    .ifBlank { "command" }

private fun validateClimateRange(
    control: TemperatureControl,
    minText: String,
    maxText: String,
    stepText: String
): String? {
    if (control != TemperatureControl.ABSOLUTE) return null
    val min = minText.toDoubleOrNull() ?: return "Enter a valid minimum temperature."
    val max = maxText.toDoubleOrNull() ?: return "Enter a valid maximum temperature."
    val step = stepText.toDoubleOrNull() ?: return "Enter a valid temperature step."
    if (max < min) return "Maximum temperature must be at least the minimum."
    if (step <= 0) return "Temperature step must be greater than zero."
    if (((max - min) / step).roundToInt() > 100) return "Use a larger temperature step or a smaller range."
    return null
}

private fun buildClimateCommands(
    temperatureControl: TemperatureControl,
    powerControl: PowerControl,
    fullStateRemote: Boolean,
    modeControl: RepeatedControl,
    fanControl: RepeatedControl,
    minTemperature: Double?,
    maxTemperature: Double?,
    temperatureStep: Double?,
    modes: List<String>,
    fanModes: List<String>,
    swingModes: List<String>,
    extraCommands: List<String>,
    hasSwing: Boolean,
    hasTurbo: Boolean
): List<BroadlinkCommand> {
    val result = mutableListOf<BroadlinkCommand>()
    when (powerControl) {
        PowerControl.SEPARATE -> {
            result += BroadlinkCommand("power_on", "Power on", "Power")
            result += BroadlinkCommand("power_off", "Power off", "Power")
        }
        PowerControl.TOGGLE -> result += BroadlinkCommand("power_toggle", "Power toggle", "Power")
        PowerControl.ON_AND_TOGGLE -> {
            result += BroadlinkCommand("power_on", "Power on", "Power")
            result += BroadlinkCommand("power_toggle", "Power toggle", "Power")
        }
        PowerControl.OFF_AND_TOGGLE -> {
            result += BroadlinkCommand("power_off", "Power off", "Power")
            result += BroadlinkCommand("power_toggle", "Power toggle", "Power")
        }
        PowerControl.NONE -> Unit
    }

    val temperatures = if (temperatureControl == TemperatureControl.ABSOLUTE &&
        minTemperature != null && maxTemperature != null && temperatureStep != null && temperatureStep > 0
    ) {
        buildList {
            var value = minTemperature
            while (value <= maxTemperature + 0.0001 && size <= 100) {
                add(value)
                value += temperatureStep
            }
        }
    } else emptyList()

    if (fullStateRemote) {
        val stateModes: List<String?> = if (modeControl == RepeatedControl.NONE) listOf(null)
            else modes.ifEmpty { listOf("auto") }
        val stateFans: List<String?> = if (fanControl == RepeatedControl.NONE) listOf(null)
            else fanModes.ifEmpty { listOf("auto") }
        val stateSwings: List<String?> = swingModes.ifEmpty { listOf(null) }
        val stateTemperatures: List<Double?> = temperatures.ifEmpty { listOf(null) }
        stateModes.forEach { mode ->
            stateFans.forEach { fan ->
                stateSwings.forEach { swing ->
                    stateTemperatures.forEach { temperature ->
                        val temperatureLabel = temperature?.let(::formatTemperature)
                        val parts = listOfNotNull(mode, fan, swing, temperatureLabel)
                        result += BroadlinkCommand(
                            id = "state_${parts.joinToString("_") { commandId(it) }}",
                            label = parts.joinToString(" · ") { it.replace('_', ' ').replaceFirstChar(Char::uppercase) },
                            group = "Complete state"
                        )
                    }
                }
            }
        }
    } else {
        when (modeControl) {
            RepeatedControl.DIRECT -> modes.forEach { mode ->
                result += BroadlinkCommand("mode_${commandId(mode)}", mode.replace('_', ' ').replaceFirstChar(Char::uppercase), "Mode")
            }
            RepeatedControl.CYCLE -> result += BroadlinkCommand("mode_next", "Next mode", "Mode")
            RepeatedControl.NONE -> Unit
        }
        when (fanControl) {
            RepeatedControl.DIRECT -> fanModes.forEach { fan ->
                result += BroadlinkCommand("fan_${commandId(fan)}", fan.replace('_', ' ').replaceFirstChar(Char::uppercase), "Fan")
            }
            RepeatedControl.CYCLE -> result += BroadlinkCommand("fan_next", "Next fan speed", "Fan")
            RepeatedControl.NONE -> Unit
        }
        swingModes.forEach { swing ->
            result += BroadlinkCommand("swing_${commandId(swing)}", swing.replace('_', ' ').replaceFirstChar(Char::uppercase), "Swing")
        }
        when (temperatureControl) {
            TemperatureControl.ABSOLUTE -> temperatures.forEach { temperature ->
                val formatted = formatTemperature(temperature)
                result += BroadlinkCommand("temperature_${commandId(formatted)}", "$formatted°", "Temperature")
            }
            TemperatureControl.STEP -> {
                result += BroadlinkCommand("temperature_up", "Temperature up", "Temperature")
                result += BroadlinkCommand("temperature_down", "Temperature down", "Temperature")
            }
            TemperatureControl.NONE -> Unit
        }
    }
    if (hasSwing && swingModes.isEmpty()) result += BroadlinkCommand("swing_toggle", "Swing", "Extra")
    if (hasTurbo) result += BroadlinkCommand("turbo", "Turbo / boost", "Extra")
    extraCommands.forEach { extra ->
        result += BroadlinkCommand("extra_${commandId(extra)}", extra.replace('_', ' ').replaceFirstChar(Char::uppercase), "Extra")
    }
    return result.distinctBy { it.id }
}

private fun formatTemperature(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
