package com.contexivra.citizen

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.contexivra.citizen.ai.ClaimReader
import com.contexivra.citizen.ai.OnDeviceModel
import com.contexivra.citizen.ai.OnDeviceState
import com.contexivra.citizen.ai.Source
import com.contexivra.citizen.data.ProfileRepository
import com.contexivra.citizen.engine.Assessment
import com.contexivra.citizen.engine.MergedObservation
import com.contexivra.citizen.engine.SemanticVerdict
import com.contexivra.citizen.engine.Outcome
import com.contexivra.citizen.engine.adviceFor
import com.contexivra.citizen.engine.assess
import com.contexivra.citizen.engine.mergeObservations
import com.contexivra.citizen.engine.selectProfile
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.Statement
import com.contexivra.citizen.model.key
import com.contexivra.citizen.video.FrameSource
import com.contexivra.citizen.video.samplePositions
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class FrameStatus { PENDING, READING, DONE, FAILED }

data class FrameState(val position: Float, val status: FrameStatus)

enum class Phase { IDLE, READING, COMPARING, DONE }

data class CheckResult(
    val merged: MergedObservation,
    /** Null when no published reference matches the markings read in the video. */
    val assessment: Assessment?,
    val profile: Profile?,
    val onDeviceCalls: Int,
    val cloudCalls: Int,
    /** True when the model's comparison of meanings was used, false for rules only. */
    val semantic: Boolean,
    val durationMs: Long,
    /** What the citizen should do next, in one or two sentences. */
    val advice: String,
    /** True when the advice was written by the model, false when it comes from rules. */
    val adviceFromModel: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProfileRepository(application)
    private val store = SettingsStore(application)

    val usingEmulator = repository.usingEmulator

    var settings by mutableStateOf(store.load())
        private set
    var profiles by mutableStateOf<List<Profile>?>(null)
        private set
    /** Key of a reference chosen by hand in the settings; null means automatic. */
    var forcedProfile by mutableStateOf<String?>(null)
        private set
    var profileError by mutableStateOf<String?>(null)
        private set
    var onDeviceState by mutableStateOf<OnDeviceState?>(null)
        private set
    var video by mutableStateOf<Uri?>(null)
        private set
    var frames by mutableStateOf<List<FrameState>>(emptyList())
        private set
    var phase by mutableStateOf(Phase.IDLE)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<CheckResult?>(null)
        private set

    /** While true, the interface must not start anything else. */
    val busy: Boolean get() = phase == Phase.READING || phase == Phase.COMPARING

    init {
        loadProfile()
        viewModelScope.launch { onDeviceState = OnDeviceModel.state() }
    }

    fun loadProfile() {
        profileError = null
        viewModelScope.launch {
            try {
                val loaded = repository.published()
                profiles = loaded
                if (loaded.none { it.key == forcedProfile }) forcedProfile = null
                if (loaded.isEmpty()) profileError = "No organization has published a reference yet."
            } catch (e: Exception) {
                profileError = "The references could not be loaded: ${e.message}"
            }
        }
    }

    fun forceProfile(key: String?) {
        if (!busy) forcedProfile = key
    }

    fun updateSettings(updated: Settings) {
        if (busy) return
        settings = updated
        store.save(updated)
    }

    fun downloadOnDeviceModel() {
        onDeviceState = OnDeviceState.DOWNLOADING
        viewModelScope.launch {
            try {
                OnDeviceModel.download().collect { }
            } catch (e: Exception) {
                error = e.message
            }
            onDeviceState = OnDeviceModel.state()
        }
    }

    fun reset() {
        if (busy) return
        video = null
        frames = emptyList()
        result = null
        error = null
        phase = Phase.IDLE
    }

    /** Reads the sampled frames one after the other, merges them, then compares. */
    fun check(uri: Uri) {
        if (busy) return
        val references = profiles
        if (references.isNullOrEmpty()) {
            error = profileError ?: "The references are not loaded yet."
            return
        }
        video = uri
        result = null
        error = null
        frames = samplePositions(settings.frames).map { FrameState(it, FrameStatus.PENDING) }
        phase = Phase.READING

        viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            val reader = ClaimReader(settings.mode)
            val readings = mutableListOf<Observation>()
            var onDevice = 0
            var cloud = 0
            var lastFailure: String? = null

            fun count(source: Source) {
                if (source == Source.ON_DEVICE) onDevice++ else if (source == Source.IN_CLOUD) cloud++
            }

            try {
                FrameSource(getApplication(), uri).use { source ->
                    frames.indices.forEach { index ->
                        mark(index, FrameStatus.READING)
                        try {
                            val bitmap = source.frameAt(frames[index].position)
                                ?: throw IllegalStateException("The frame could not be extracted.")
                            val reading = reader.read(bitmap)
                            readings += reading.observation
                            count(reading.source)
                            mark(index, FrameStatus.DONE)
                        } catch (e: Exception) {
                            lastFailure = e.message
                            mark(index, FrameStatus.FAILED)
                        }
                    }
                }
            } catch (e: Exception) {
                lastFailure = "The video could not be opened: ${e.message}"
            }

            if (readings.isEmpty()) {
                error = "No frame could be read. ${lastFailure.orEmpty()}"
                phase = Phase.IDLE
                return@launch
            }

            phase = Phase.COMPARING
            val merged = mergeObservations(readings)
            val today = LocalDate.now().toString()
            val reference = references.firstOrNull { it.key == forcedProfile }
                ?: selectProfile(references, merged.observation, today)
            val semantic: Map<String, SemanticVerdict> = if (reference == null) emptyMap() else try {
                val (verdicts, source) = reader.match(reference, merged.observation)
                count(source)
                verdicts
            } catch (e: Exception) {
                emptyMap() // The rule-based comparison stands on its own.
            }
            val assessment = reference?.let { assess(it, merged.observation, Statement(), today, semantic) }
            val base = CheckResult(
                merged = merged,
                assessment = assessment,
                profile = reference,
                onDeviceCalls = onDevice,
                cloudCalls = cloud,
                semantic = semantic.isNotEmpty(),
                durationMs = SystemClock.elapsedRealtime() - started,
                advice = adviceFor(assessment?.outcome, reference?.organizationName, assessment?.results.orEmpty()),
            )
            result = base
            phase = Phase.DONE

            // The result is shown at once; the model's wording of the advice replaces the
            // rule-based one when it arrives. A critical discrepancy keeps the fixed warning.
            if (reference != null && assessment != null && assessment.outcome != Outcome.CRITICAL_DISCREPANCY) {
                try {
                    val (advice, _) = reader.advise(assessment.outcome, reference.organizationName, assessment.results)
                    if (advice != null && result === base) result = base.copy(advice = advice, adviceFromModel = true)
                } catch (e: Exception) {
                    // The rule-based advice stays.
                }
            }
            return@launch
            phase = Phase.DONE
        }
    }

    private fun mark(index: Int, status: FrameStatus) {
        frames = frames.mapIndexed { i, frame -> if (i == index) frame.copy(status = status) else frame }
    }
}
