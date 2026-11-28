package com.contexivra.citizen.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val NOT_VISIBLE = "not_visible"

/**
 * Professional cues read from one photo by the model.
 * Only clothing, vehicle, and equipment: nothing about the person.
 */
data class Observation(
    val uniformType: String,
    val uniformColors: List<String>,
    val logoText: String,
    val logoPosition: String,
    val vehicleType: String,
    val vehicleMarking: String,
    val equipment: List<String>,
    /** Visible actions, from the closed list [KNOWN_ACTIONS]. */
    val actions: List<String>,
    val notes: String,
)

/** The only actions the model may report. Anything else is dropped. */
val KNOWN_ACTIONS = listOf(
    "carrying_parcel",
    "handing_over_parcel",
    "presenting_scanner",
    "presenting_payment_terminal",
    "holding_cash",
    "entering_property",
)

/** Optional context from outside the video. Null means "not stated". */
data class Statement(
    val serviceType: String? = null,
    val subcontractorConfirmed: Boolean = false,
    val badgeStatus: String? = null,
)

class InvalidObservationException(message: String) : Exception(message)

private val UNIFORM_TYPES =
    setOf("polo", "shirt", "t-shirt", "jacket", "vest", "coverall", "other", NOT_VISIBLE)
private val LOGO_POSITIONS =
    setOf("left_chest", "right_chest", "center_chest", "back", "sleeve", "cap", "other", NOT_VISIBLE)
private val VEHICLE_TYPES =
    setOf("van", "car", "truck", "motorcycle", "bicycle", "other", NOT_VISIBLE)

/**
 * Parses and strictly validates the model's answer. Anything unexpected is rejected:
 * the engine never works on a guessed shape.
 */
fun parseObservation(text: String): Observation {
    val root: JsonElement = try {
        Json.parseToJsonElement(stripCodeFence(text))
    } catch (e: Exception) {
        throw InvalidObservationException("The model did not answer with JSON.")
    }
    if (root !is JsonObject) throw InvalidObservationException("The model's answer is not a JSON object.")

    return Observation(
        uniformType = root.enumField("uniform_type", UNIFORM_TYPES),
        uniformColors = root.listField("uniform_colors"),
        logoText = root.stringField("logo_text"),
        logoPosition = root.enumField("logo_position", LOGO_POSITIONS),
        vehicleType = root.enumField("vehicle_type", VEHICLE_TYPES),
        vehicleMarking = root.stringField("vehicle_marking"),
        equipment = root.listField("equipment"),
        actions = root.listField("actions").filter { it in KNOWN_ACTIONS },
        notes = root.stringField("notes"),
    )
}

/** Models sometimes wrap JSON in a Markdown code fence even when told not to. */
private fun stripCodeFence(text: String): String {
    val trimmed = text.trim()
    if (!trimmed.startsWith("```")) return trimmed
    return trimmed.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
}

private fun JsonObject.stringField(name: String): String {
    val value = this[name]
    if (value !is JsonPrimitive || !value.isString) {
        throw InvalidObservationException("Field \"$name\" is missing or is not a string.")
    }
    return value.content.trim()
}

private fun JsonObject.enumField(name: String, allowed: Set<String>): String {
    val value = stringField(name).lowercase()
    if (value !in allowed) throw InvalidObservationException("Field \"$name\" has an unexpected value.")
    return value
}

private fun JsonObject.listField(name: String): List<String> {
    val value = this[name] as? JsonArray
        ?: throw InvalidObservationException("Field \"$name\" is missing or is not a list.")
    return value.map { item ->
        if (item !is JsonPrimitive || !item.isString) {
            throw InvalidObservationException("Field \"$name\" must contain only strings.")
        }
        item.content.trim().lowercase()
    }.filter { it.isNotEmpty() && it != NOT_VISIBLE }.distinct()
}
