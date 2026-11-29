package com.contexivra.citizen.ai

import android.graphics.Bitmap
import android.os.SystemClock
import com.contexivra.citizen.BuildConfig
import com.contexivra.citizen.Mode
import com.contexivra.citizen.engine.LayerResult
import com.contexivra.citizen.engine.Outcome
import com.contexivra.citizen.engine.SemanticVerdict
import com.contexivra.citizen.engine.buildAdvicePrompt
import com.contexivra.citizen.engine.cleanAdvice
import com.contexivra.citizen.engine.buildMatchPrompt
import com.contexivra.citizen.engine.parseMatch
import com.contexivra.citizen.engine.semanticLayers
import com.contexivra.citizen.model.Profile
import com.google.firebase.ai.type.GenerateContentResponse
import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.parseObservation
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.ondevice.DownloadStatus
import com.google.firebase.ai.ondevice.FirebaseAIOnDevice
import com.google.firebase.ai.ondevice.OnDeviceModelStatus
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.content
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class Source { ON_DEVICE, IN_CLOUD, UNREPORTED }

data class Reading(val observation: Observation, val source: Source, val durationMs: Long)

enum class OnDeviceState { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

private val PROMPT = """
You describe one frame of a video taken at a front door, to check a professional claim (for example a delivery worker).
Report only what is clearly visible about clothing, logos, vehicle, and equipment.
Never describe or infer anything about the person: no face, body, age, gender, skin, or identity.
Answer with one JSON object and nothing else, with exactly these fields:
- "uniform_type": one of "polo", "shirt", "t-shirt", "jacket", "vest", "coverall", "other", "$NOT_VISIBLE". A "polo" has short sleeves and a collar, with a short buttoned opening at the neck; a "shirt" is buttoned from top to bottom; a "t-shirt" has no collar; a "vest" has no sleeves. If an object hides part of the garment, decide from the collar and sleeves.
- "uniform_colors": list of colors of the upper work garment only, including its collar and trims, as simple lowercase English color names. Ignore trousers, shoes, and background.
- "logo_text": the text of the logo exactly as written, or "$NOT_VISIBLE".
- "logo_position": one of "left_chest", "right_chest", "center_chest", "back", "sleeve", "cap", "other", "$NOT_VISIBLE". Use the wearer's own left and right, not the viewer's: when the person faces the camera, a logo on the right side of the image is on the wearer's left chest.
- "vehicle_type": one of "van", "car", "truck", "motorcycle", "bicycle", "other", "$NOT_VISIBLE".
- "vehicle_marking": the text or brand marking on the vehicle, "unmarked" if a vehicle is visible without marking, or "$NOT_VISIBLE" if no vehicle is visible.
- "equipment": list of every work item visible, held or attached to the person, such as "parcel", "scanner", "bag", "tool". Empty list if none.
- "actions": list of what the person is visibly doing, using only these values: "carrying_parcel", "handing_over_parcel", "presenting_scanner", "presenting_payment_terminal" (a card payment terminal held out), "holding_cash", "entering_property". Empty list if none is clearly visible.
- "notes": one short sentence on anything that limits the reading (blur, occlusion, angle), or an empty string.
Use "$NOT_VISIBLE" when something is absent, hidden, or too blurred. Do not guess.
""".trimIndent()

/**
 * Firebase AI Logic hybrid inference: Gemini Nano on the phone when the device supports it,
 * the cloud model otherwise, according to the chosen [Mode].
 */
@OptIn(PublicPreviewAPI::class)
class ClaimReader(mode: Mode) {
    private val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
        modelName = BuildConfig.CLOUD_MODEL,
        onDeviceConfig = OnDeviceConfig(
            mode = when (mode) {
                Mode.PREFER_ON_DEVICE -> InferenceMode.PREFER_ON_DEVICE
                Mode.ONLY_ON_DEVICE -> InferenceMode.ONLY_ON_DEVICE
                Mode.ONLY_IN_CLOUD -> InferenceMode.ONLY_IN_CLOUD
            },
        ),
    )

    /** Reads professional cues from one frame. */
    suspend fun read(frame: Bitmap): Reading {
        val started = SystemClock.elapsedRealtime()
        val response = model.generateContent(
            content {
                image(frame)
                text(PROMPT)
            },
        )
        val text = response.text ?: throw IllegalStateException("The model returned no text.")
        return Reading(parseObservation(text), source(response), SystemClock.elapsedRealtime() - started)
    }

    /** Text-only comparison of meanings between the published references and the readings. */
    suspend fun match(profile: Profile, observation: Observation): Pair<Map<String, SemanticVerdict>, Source> {
        val layers = semanticLayers(profile)
        if (layers.isEmpty()) return emptyMap<String, SemanticVerdict>() to Source.UNREPORTED
        val response = model.generateContent(buildMatchPrompt(profile, observation))
        return parseMatch(response.text.orEmpty(), layers.map { it.id }.toSet()) to source(response)
    }

    /** One piece of practical advice from the layer results, or null if the answer is unusable. */
    suspend fun advise(outcome: Outcome, organization: String, results: List<LayerResult>): Pair<String?, Source> {
        val response = model.generateContent(buildAdvicePrompt(outcome, organization, results))
        return cleanAdvice(response.text) to source(response)
    }

    private fun source(response: GenerateContentResponse): Source = when (response.inferenceSource) {
        InferenceSource.ON_DEVICE -> Source.ON_DEVICE
        InferenceSource.IN_CLOUD -> Source.IN_CLOUD
        else -> Source.UNREPORTED
    }
}

@OptIn(PublicPreviewAPI::class)
object OnDeviceModel {
    suspend fun state(): OnDeviceState = try {
        when (FirebaseAIOnDevice.checkStatus()) {
            OnDeviceModelStatus.AVAILABLE -> OnDeviceState.AVAILABLE
            OnDeviceModelStatus.DOWNLOADABLE -> OnDeviceState.DOWNLOADABLE
            OnDeviceModelStatus.DOWNLOADING -> OnDeviceState.DOWNLOADING
            else -> OnDeviceState.UNAVAILABLE
        }
    } catch (e: Exception) {
        OnDeviceState.UNAVAILABLE
    }

    /** Downloads the on-device model. Emits true when the download is complete. */
    fun download(): Flow<Boolean> = FirebaseAIOnDevice.download().map { status ->
        if (status is DownloadStatus.DownloadFailed) throw IllegalStateException("The model download failed.")
        status is DownloadStatus.DownloadCompleted
    }
}
