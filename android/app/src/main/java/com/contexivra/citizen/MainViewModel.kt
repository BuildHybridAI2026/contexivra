package com.contexivra.citizen

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.contexivra.citizen.ai.ClaimReader
import com.contexivra.citizen.ai.OnDeviceState
import com.contexivra.citizen.ai.Reading
import com.contexivra.citizen.data.ProfileNotPublishedException
import com.contexivra.citizen.data.ProfileRepository
import com.contexivra.citizen.engine.Assessment
import com.contexivra.citizen.engine.assess
import com.contexivra.citizen.model.InvalidObservationException
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.Statement
import kotlinx.coroutines.launch
import java.time.LocalDate

const val ORGANIZATION_ID = "demo-parcel"
const val PROFILE_ID = "delivery"

data class CheckResult(val reading: Reading, val assessment: Assessment, val profile: Profile)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val reader = ClaimReader()
    private val repository = ProfileRepository(application)

    val usingEmulator = repository.usingEmulator

    var profile by mutableStateOf<Profile?>(null)
        private set
    var profileError by mutableStateOf<String?>(null)
        private set
    var onDeviceState by mutableStateOf<OnDeviceState?>(null)
        private set
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var statement by mutableStateOf(Statement())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<CheckResult?>(null)
        private set

    init {
        loadProfile()
        viewModelScope.launch { onDeviceState = reader.onDeviceState() }
    }

    fun loadProfile() {
        profileError = null
        viewModelScope.launch {
            try {
                profile = repository.published(ORGANIZATION_ID, PROFILE_ID)
            } catch (e: ProfileNotPublishedException) {
                profileError = e.message
            } catch (e: Exception) {
                profileError = "The reference profile could not be loaded: ${e.message}"
            }
        }
    }

    fun selectPhoto(bitmap: Bitmap?) {
        if (bitmap == null) return
        photo = bitmap
        result = null
        error = null
    }

    fun updateStatement(updated: Statement) {
        statement = updated
        // The photo does not change: re-run the rules only, without a new model call.
        result = result?.let { it.copy(assessment = assess(it.profile, it.reading.observation, updated, today())) }
    }

    fun downloadOnDeviceModel() {
        onDeviceState = OnDeviceState.DOWNLOADING
        viewModelScope.launch {
            try {
                reader.downloadOnDeviceModel().collect { }
            } catch (e: Exception) {
                error = e.message
            }
            onDeviceState = reader.onDeviceState()
        }
    }

    fun check() {
        val image = photo ?: return
        val reference = profile ?: return
        busy = true
        error = null
        result = null
        viewModelScope.launch {
            try {
                val reading = reader.read(image)
                result = CheckResult(reading, assess(reference, reading.observation, statement, today()), reference)
            } catch (e: InvalidObservationException) {
                error = "The model's answer was rejected: ${e.message} Try again or use another photo."
            } catch (e: Exception) {
                error = "The photo could not be analyzed: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    private fun today(): String = LocalDate.now().toString()
}
