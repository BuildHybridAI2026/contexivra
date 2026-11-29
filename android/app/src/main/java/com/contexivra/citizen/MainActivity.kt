package com.contexivra.citizen

import android.net.Uri
import android.os.Bundle
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.contexivra.citizen.ai.OnDeviceState
import com.contexivra.citizen.engine.LayerResult
import com.contexivra.citizen.engine.LayerStatus
import com.contexivra.citizen.engine.Outcome
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.key
import com.contexivra.citizen.ui.theme.ContexivraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ContexivraTheme { CheckScreen() } }
    }
}

private val DEMOS = listOf(
    "Conforming delivery" to R.raw.demo_conforming,
    "Wrong uniform" to R.raw.demo_wrong_uniform,
    "Unlisted vehicle" to R.raw.demo_unlisted_vehicle,
    "Payment requested" to R.raw.demo_payment_request,
)

private val Ok = Color(0xFF2E7D32)
private val Bad = Color(0xFFC62828)
private val Warn = Color(0xFF9A6B00)
private val Na = Color(0xFF8A8F98)
private val Night = Color(0xFF10141C)

@Composable
fun CheckScreen(model: MainViewModel = viewModel()) {
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var showDemos by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    // A new result opens the sheet by itself; closing it leaves buttons to reopen or restart.
    LaunchedEffect(model.result) { sheetOpen = model.result != null }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.check(uri)
    }
    val pickVideo = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

    Box(Modifier.fillMaxSize().background(Night)) {
        model.video?.let { VideoBackground(it) }
        // Darkens the top and bottom so that white text stays readable over any video.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.55f), 0.22f to Color.Transparent,
                    0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f),
                ),
            ),
        )

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(model, onSettings = { if (!model.busy) showSettings = true })

            if (model.video == null) {
                Start(model, showDemos, onToggleDemos = { showDemos = !showDemos }, onPick = pickVideo) { demo ->
                    model.check(Uri.parse("android.resource://${context.packageName}/$demo"))
                }
            } else {
                val result = model.result
                when {
                    model.busy || (result == null && model.error == null) ->
                        Progress(model, Modifier.align(Alignment.BottomStart))
                    else -> BottomActions(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        error = model.error.takeIf { result == null },
                        onShow = if (result != null) ({ sheetOpen = true }) else null,
                        onAgain = { model.video?.let(model::check) },
                        onNew = model::reset,
                    )
                }
            }
        }

        val result = model.result
        if (result != null && sheetOpen) ResultSheet(result, onDismiss = { sheetOpen = false })
        if (showSettings) SettingsScreen(model, onClose = { showSettings = false })
    }
}

@Composable
private fun VideoBackground(uri: Uri) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context -> VideoView(context) },
        update = { view ->
            if (view.tag != uri) {
                view.tag = uri
                view.setVideoURI(uri)
                view.setOnPreparedListener { player ->
                    player.isLooping = true
                    player.setVolume(0f, 0f)
                    view.start()
                }
            }
        },
    )
}

@Composable
private fun TopBar(model: MainViewModel, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Contexivra", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.weight(1f))
        val result = model.result
        val (color, label) = when {
            result != null && result.cloudCalls == 0 && result.onDeviceCalls > 0 -> Ok to "On this phone"
            result != null && result.onDeviceCalls == 0 -> Warn to "Cloud model"
            result != null -> Warn to "Phone and cloud"
            else -> Na to model.settings.mode.label
        }
        Chip(color, label)
        Spacer(Modifier.width(8.dp))
        Text(
            "⚙",
            color = Color.White.copy(alpha = if (model.busy) 0.35f else 1f),
            fontSize = 22.sp,
            modifier = Modifier.clip(CircleShape).clickable(enabled = !model.busy, onClick = onSettings).padding(6.dp),
        )
    }
}

@Composable
private fun Chip(color: Color, label: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun BoxScope.Start(
    model: MainViewModel,
    showDemos: Boolean,
    onToggleDemos: () -> Unit,
    onPick: () -> Unit,
    onDemo: (Int) -> Unit,
) {
    Column(
        Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val profiles = model.profiles
        val ready = !profiles.isNullOrEmpty()
        when {
            ready -> Chip(Ok, "${profiles!!.size} published reference${if (profiles.size > 1) "s" else ""}")
            model.profileError != null -> {
                Text(model.profileError.orEmpty(), color = Color(0xFFFF8A80), textAlign = TextAlign.Center)
                TextButton(onClick = model::loadProfile) { Text("Retry", color = Color.White) }
            }
            else -> Chip(Na, "Loading the reference…")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onPick, enabled = ready) { Text("＋  Choose a video") }
        OutlinedButton(onClick = onToggleDemos, enabled = ready) {
            Text("Try a demo video", color = Color.White)
        }
        if (showDemos) {
            DEMOS.forEach { (label, resource) ->
                TextButton(onClick = { onDemo(resource) }) { Text(label, color = Color.White) }
            }
        }
        model.error?.let { Text(it, color = Color(0xFFFF8A80), textAlign = TextAlign.Center) }
        Spacer(Modifier.height(8.dp))
        Text(
            "We compare the uniform, vehicle, and visible actions with what the organization " +
                "published. We never identify the person.",
            color = Color.White.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            fontSize = 13.sp,
        )
    }
}

/** Shown when no analysis is running: reopen the last result, run it again, or start over. */
@Composable
private fun BottomActions(
    modifier: Modifier,
    error: String?,
    onShow: (() -> Unit)?,
    onAgain: () -> Unit,
    onNew: () -> Unit,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        error?.let { Text(it, color = Color(0xFFFF8A80)) }
        if (onShow != null) {
            Button(onClick = onShow, modifier = Modifier.fillMaxWidth()) { Text("Show the result") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f)) {
                Text("Analyze again", color = Color.White)
            }
            OutlinedButton(onClick = onNew, modifier = Modifier.weight(1f)) {
                Text("New video", color = Color.White)
            }
        }
    }
}

/** Timeline of the sampled frames. The dot of the frame being read blinks. */
@Composable
private fun Progress(model: MainViewModel, modifier: Modifier) {
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
        label = "blink",
    )
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp)) {
        val reading = model.frames.indexOfFirst { it.status == FrameStatus.READING }
        Text(
            when {
                model.phase == Phase.COMPARING -> "Comparing with the published reference…"
                reading >= 0 -> "Reading frame ${reading + 1} of ${model.frames.size}…"
                else -> model.error ?: "Preparing…"
            },
            color = Color.White,
        )
        Text("Clothing, vehicle, equipment, actions", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                model.frames.forEach { frame ->
                    val color = when (frame.status) {
                        FrameStatus.DONE -> Color.White
                        FrameStatus.FAILED -> Color(0xFFFF6B6B)
                        FrameStatus.READING -> Color(0xFFFFC94D)
                        FrameStatus.PENDING -> Color.Black.copy(alpha = 0.6f)
                    }
                    Box(
                        Modifier
                            .size(14.dp)
                            .alpha(if (frame.status == FrameStatus.READING) blink else 1f)
                            .clip(CircleShape)
                            .background(color)
                            .border(2.dp, Color.White, CircleShape),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ResultSheet(result: CheckResult, onDismiss: () -> Unit) {
    val assessment = result.assessment
    val profile = result.profile
    // The critical layer first, then discrepancies, then the rest.
    val ordered = assessment?.results.orEmpty().sortedBy {
        when {
            it.critical && it.status == LayerStatus.MISMATCH -> 0
            it.status == LayerStatus.MISMATCH -> 1
            it.status == LayerStatus.MATCH -> 2
            it.status == LayerStatus.UNKNOWN -> 3
            else -> 4
        }
    }
    var details by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Never under the status bar or over the app's top bar, even with all details open.
        modifier = Modifier.statusBarsPadding().padding(top = 56.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // Opaque so that text stays readable; no scrim, so the video stays visible above.
        containerColor = Color.White,
        contentColor = Color(0xFF14181F),
        scrimColor = Color.Transparent,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, bottom = 28.dp),
        ) {
            // First: two or three words, then one piece of advice. Everything else on demand.
            Text(
                assessment?.outcome?.label ?: "Unknown organization",
                color = assessment?.let { outcomeColor(it.outcome) } ?: Warn,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(result.advice, fontSize = 15.sp, lineHeight = 22.sp)
            Spacer(Modifier.height(14.dp))
            TextButton(onClick = { details = !details }, modifier = Modifier.align(Alignment.End)) {
                Text(if (details) "Hide details" else "Details")
            }

            if (details) {
                Text(
                    if (profile != null) {
                        "Compared with ${profile.organizationName} · ${profile.profileName}. " +
                            "This compares visible cues. It does not identify or judge the person."
                    } else {
                        "No reference was used for this video."
                    },
                    color = Color(0xFF5D6675),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ordered.forEach { layer ->
                        Row(
                            Modifier.border(1.dp, Color(0xFFE2E5EA), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor(layer.status)))
                            Spacer(Modifier.width(6.dp))
                            Text(layer.label, fontSize = 12.sp)
                        }
                    }
                }
                if (ordered.isNotEmpty()) Spacer(Modifier.height(10.dp))
                ordered.forEach { LayerRow(it) }
                Spacer(Modifier.height(10.dp))
                Text(
                    footer(result) + if (result.adviceFromModel) " · advice written by the model" else " · advice from fixed rules",
                    color = Color(0xFF5D6675),
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text("What was read from the video", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(summary(result.merged.observation), color = Color(0xFF5D6675), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun LayerRow(result: LayerResult) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(
            when (result.status) {
                LayerStatus.MATCH -> "MATCH"
                LayerStatus.MISMATCH -> "MISMATCH"
                LayerStatus.UNKNOWN -> "UNKNOWN"
                LayerStatus.NOT_APPLICABLE -> "N/A"
            },
            color = statusColor(result.status),
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier.width(78.dp).padding(top = 2.dp),
        )
        Column {
            Text(result.label + if (result.critical) " · critical" else "", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(result.reason, color = Color(0xFF5D6675), fontSize = 12.sp)
        }
    }
}

private fun footer(result: CheckResult): String {
    val source = when {
        result.cloudCalls == 0 -> "on-device"
        result.onDeviceCalls == 0 -> "cloud"
        else -> "${result.onDeviceCalls} on-device and ${result.cloudCalls} cloud calls"
    }
    val base = "${result.merged.frames} frames read · $source · ${"%.1f".format(result.durationMs / 1000.0)} s"
    val assessment = result.assessment ?: return base
    val profile = result.profile ?: return base
    return "$base · compared: ${(assessment.coverage * 100).toInt()} % of layers · " +
        (if (result.semantic) "meaning compared by the model" else "compared by rules only") +
        " · version ${profile.version}, valid until ${profile.expiresAt}"
}

private fun summary(observation: Observation): String = listOf(
    "Garment: ${observation.uniformType}, ${observation.uniformColors.joinToString().ifEmpty { "no color" }}",
    "Logo: ${observation.logoText} (${observation.logoPosition})",
    "Vehicle: ${observation.vehicleType}, marking ${observation.vehicleMarking}",
    "Equipment: ${observation.equipment.joinToString().ifEmpty { "none" }}",
    "Actions: ${observation.actions.joinToString { it.replace('_', ' ') }.ifEmpty { "none" }}",
    observation.notes,
).filter { it.isNotBlank() }.joinToString("\n")

@Composable
private fun SettingsScreen(model: MainViewModel, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Done") }
            }

            Heading("Inference")
            Mode.entries.forEach { mode ->
                Choice(model.settings.mode == mode, mode.label, mode.description) {
                    model.updateSettings(model.settings.copy(mode = mode))
                }
            }
            Text(
                when (model.onDeviceState) {
                    OnDeviceState.AVAILABLE -> "On-device model: ready on this phone."
                    OnDeviceState.DOWNLOADABLE -> "On-device model: supported, not downloaded yet."
                    OnDeviceState.DOWNLOADING -> "On-device model: downloading…"
                    OnDeviceState.UNAVAILABLE -> "On-device model: not available on this phone."
                    null -> "On-device model: checking…"
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (model.onDeviceState == OnDeviceState.DOWNLOADABLE) {
                TextButton(onClick = model::downloadOnDeviceModel) { Text("Download the on-device model") }
            }

            Heading("Frames read per video")
            FRAME_CHOICES.forEach { count ->
                Choice(model.settings.frames == count, "$count frames", if (count == 3) "Faster." else "More robust, slower.") {
                    model.updateSettings(model.settings.copy(frames = count))
                }
            }

            Heading("Reference")
            Choice(model.forcedProfile == null, "Automatic", "Recognized from the logo or vehicle marking in the video.") {
                model.forceProfile(null)
            }
            model.profiles.orEmpty().forEach { profile ->
                Choice(
                    model.forcedProfile == profile.key,
                    "${profile.organizationName} · ${profile.profileName}",
                    "Version ${profile.version}, valid ${profile.effectiveFrom} to ${profile.expiresAt}",
                ) { model.forceProfile(profile.key) }
            }
            model.profileError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (model.usingEmulator) Text("Source: local Firebase emulator (debug build)", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = model::loadProfile) { Text("Reload the references") }

            Heading("Privacy")
            Text(
                "No account and no personal data. Videos are not stored by this app. With on-device " +
                    "inference, frames never leave the phone; with the cloud model, the sampled frames " +
                    "are sent for analysis. The app never identifies a person.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
}

@Composable
private fun Choice(selected: Boolean, label: String, description: String, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column {
            Text(label)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun statusColor(status: LayerStatus): Color = when (status) {
    LayerStatus.MATCH -> Ok
    LayerStatus.MISMATCH -> Bad
    LayerStatus.UNKNOWN -> Warn
    LayerStatus.NOT_APPLICABLE -> Na
}

private fun outcomeColor(outcome: Outcome): Color = when (outcome) {
    Outcome.CONSISTENT -> Ok
    Outcome.CRITICAL_DISCREPANCY -> Bad
    else -> Warn
}
