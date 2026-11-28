package com.contexivra.citizen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.contexivra.citizen.ai.OnDeviceState
import com.contexivra.citizen.ai.Source
import com.contexivra.citizen.engine.LayerResult
import com.contexivra.citizen.engine.LayerStatus
import com.contexivra.citizen.engine.Outcome
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Statement
import com.contexivra.citizen.ui.theme.ContexivraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ContexivraTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    CheckScreen(Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private val ACTIONS = listOf(
    "deliver_parcel" to "Hand over a parcel",
    "request_receipt_confirmation" to "Confirm receipt",
    "request_unplanned_payment" to "Pay something unplanned",
    "request_bank_pin" to "Give a bank PIN",
)

@Composable
fun CheckScreen(modifier: Modifier = Modifier, model: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.selectPhoto(loadBitmap(context, uri))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Contexivra", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Check a professional claim against the references published by the organization. " +
                "You get cues, never a verdict about the person.",
            style = MaterialTheme.typography.bodyMedium,
        )

        ReferenceCard(model)
        OnDeviceCard(model)

        Section("1. Photo of the uniform, vehicle, or equipment")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("Choose a photo") }
            OutlinedButton(onClick = { model.selectPhoto(demoBitmap(context)) }) { Text("Use the demo scene") }
        }
        model.photo?.let { photo ->
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = "Selected photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
            )
        }

        Section("2. What are you being asked to do?")
        StatementForm(model.statement, model::updateStatement)

        Button(
            onClick = model::check,
            enabled = model.photo != null && model.profile != null && !model.busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (model.busy) "Analyzing…" else "Check the cues") }

        if (model.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        model.result?.let { ResultCard(it) }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ReferenceCard(model: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            val profile = model.profile
            when {
                profile != null -> Text(
                    "Reference: ${profile.organizationId} / ${profile.profileId}, version ${profile.version}, " +
                        "valid ${profile.effectiveFrom} to ${profile.expiresAt}",
                )
                model.profileError != null -> {
                    Text(model.profileError.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::loadProfile) { Text("Retry") }
                }
                else -> Text("Loading the reference profile…")
            }
            if (model.usingEmulator) {
                Text("Source: local Firebase emulator (debug build)", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OnDeviceCard(model: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                when (model.onDeviceState) {
                    OnDeviceState.AVAILABLE -> "On-device model ready: the photo is analyzed on this phone."
                    OnDeviceState.DOWNLOADABLE -> "This phone supports the on-device model, but it is not downloaded yet."
                    OnDeviceState.DOWNLOADING -> "Downloading the on-device model…"
                    OnDeviceState.UNAVAILABLE ->
                        "On-device model not available on this phone: the photo is sent to the cloud model."
                    null -> "Checking the on-device model…"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (model.onDeviceState == OnDeviceState.DOWNLOADABLE) {
                TextButton(onClick = model::downloadOnDeviceModel) { Text("Download the on-device model") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatementForm(statement: Statement, onChange: (Statement) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ACTIONS.forEach { (id, label) ->
            FilterChip(
                selected = statement.requestedAction == id,
                onClick = {
                    onChange(statement.copy(requestedAction = if (statement.requestedAction == id) null else id))
                },
                label = { Text(label) },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = statement.serviceType == "parcel_delivery",
            onCheckedChange = { onChange(statement.copy(serviceType = if (it) "parcel_delivery" else null)) },
        )
        Text("I am expecting a parcel delivery")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = statement.subcontractorConfirmed,
            onCheckedChange = { onChange(statement.copy(subcontractorConfirmed = it)) },
        )
        Text("The organization confirmed a subcontractor")
    }
}

@Composable
private fun ResultCard(result: CheckResult) {
    val assessment = result.assessment
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = outcomeColor(assessment.outcome).copy(alpha = 0.15f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(assessment.outcome.message, style = MaterialTheme.typography.titleLarge)
            Text(
                "This is a comparison of visible cues with the organization's references. " +
                    "It does not identify or judge the person.",
                style = MaterialTheme.typography.bodySmall,
            )
            assessment.results.forEach { LayerRow(it) }
            Text(
                "Compared: ${(assessment.coverage * 100).toInt()} % of applicable layers",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Inference: " + when (result.reading.source) {
                    Source.ON_DEVICE -> "on-device (Gemini Nano)"
                    Source.IN_CLOUD -> "in the cloud"
                    Source.UNREPORTED -> "source not reported"
                } + ", ${"%.1f".format(result.reading.durationMs / 1000.0)} s · profile version ${result.profile.version}",
                style = MaterialTheme.typography.bodySmall,
            )
            ObservationSummary(result.reading.observation)
        }
    }
}

@Composable
private fun LayerRow(result: LayerResult) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                when (result.status) {
                    LayerStatus.MATCH -> "MATCH"
                    LayerStatus.MISMATCH -> "MISMATCH"
                    LayerStatus.UNKNOWN -> "UNKNOWN"
                    LayerStatus.NOT_APPLICABLE -> "N/A"
                },
                color = statusColor(result.status),
                fontWeight = FontWeight.Bold,
            )
            Text(result.label + if (result.critical) " (critical)" else "", fontWeight = FontWeight.Medium)
        }
        Text(result.reason, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ObservationSummary(observation: Observation) {
    Text("What the model read", style = MaterialTheme.typography.titleSmall)
    Text(
        listOf(
            "Garment: ${observation.uniformType}, ${observation.uniformColors.joinToString().ifEmpty { "no color" }}",
            "Logo: ${observation.logoText} (${observation.logoPosition})",
            "Vehicle: ${observation.vehicleType}, marking ${observation.vehicleMarking}",
            "Equipment: ${observation.equipment.joinToString().ifEmpty { "none" }}",
            observation.notes,
        ).filter { it.isNotBlank() }.joinToString("\n"),
        style = MaterialTheme.typography.bodySmall,
    )
}

private fun statusColor(status: LayerStatus): Color = when (status) {
    LayerStatus.MATCH -> Color(0xFF2E7D32)
    LayerStatus.MISMATCH -> Color(0xFFC62828)
    LayerStatus.UNKNOWN -> Color(0xFF8D6E00)
    LayerStatus.NOT_APPLICABLE -> Color(0xFF757575)
}

private fun outcomeColor(outcome: Outcome): Color = when (outcome) {
    Outcome.CONSISTENT -> Color(0xFF2E7D32)
    Outcome.CRITICAL_DISCREPANCY -> Color(0xFFC62828)
    else -> Color(0xFF8D6E00)
}
