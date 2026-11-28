package com.contexivra.citizen.engine

import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private fun toJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { it.key.toString() to toJson(it.value) })
    is List<*> -> JsonArray(value.map(::toJson))
    else -> JsonPrimitive(value.toString())
}

/** The layers a model may compare by meaning, as text. */
fun semanticLayers(profile: Profile) =
    profile.layers.filter { it.enabled && !it.critical && it.id in SEMANTIC_LAYERS }

/**
 * Text-only prompt: published references on one side, what was read from the video on the
 * other. The model compares meanings; it never sees an image here.
 */
fun buildMatchPrompt(profile: Profile, observation: Observation): String {
    val references = buildJsonObject {
        semanticLayers(profile).forEach { put(it.id, toJson(it.reference)) }
    }
    val observed = buildJsonObject {
        put("uniform_type", observation.uniformType)
        putJsonArray("uniform_colors") { observation.uniformColors.forEach { add(JsonPrimitive(it)) } }
        put("logo_text", observation.logoText)
        put("logo_position", observation.logoPosition)
        put("vehicle_type", observation.vehicleType)
        put("vehicle_marking", observation.vehicleMarking)
        putJsonArray("equipment") { observation.equipment.forEach { add(JsonPrimitive(it)) } }
    }
    return """
You compare two descriptions of work clothing, vehicle, and equipment. Both are text.
REFERENCE is what an organization published for a job role, one entry per layer.
OBSERVED is what was read from a video. "not_visible" means it could not be seen.
For each layer of REFERENCE, decide whether OBSERVED means the same thing, even when the words differ (for example "handheld scanner" and "scanner", or "navy" and "dark blue").
- "MATCH": the observed cues agree with the reference of that layer.
- "MISMATCH": the observed cues clearly contradict it (another color, another garment, another vehicle, other marking).
- "UNKNOWN": the needed cues are not visible. Never guess.
Layers: "uniform" compares garment type, colors, and logo text; "placement" the logo position; "garment" the garment type; "vehicle" the vehicle type and marking; "equipment" the work items (extra items are not a contradiction).
Say nothing about any person.
Answer with one JSON object and nothing else: {"layers":[{"id":"<layer id>","status":"MATCH|MISMATCH|UNKNOWN","reason":"<one short sentence saying what was seen and what was expected>"}]}

REFERENCE: $references
OBSERVED: $observed
""".trim()
}

/**
 * Parses the model's comparison. Entries that are malformed or about an unexpected layer
 * are ignored: the rule-based result then stands for that layer.
 */
fun parseMatch(text: String, allowedIds: Set<String>): Map<String, SemanticVerdict> {
    val cleaned = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val root = try {
        Json.parseToJsonElement(cleaned) as? JsonObject
    } catch (e: Exception) {
        null
    } ?: return emptyMap()
    val layers = root["layers"] as? JsonArray ?: return emptyMap()

    return layers.mapNotNull { item ->
        val entry = item as? JsonObject ?: return@mapNotNull null
        val id = (entry["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        val status = when ((entry["status"] as? JsonPrimitive)?.content) {
            "MATCH" -> LayerStatus.MATCH
            "MISMATCH" -> LayerStatus.MISMATCH
            "UNKNOWN" -> LayerStatus.UNKNOWN
            else -> return@mapNotNull null
        }
        val reason = (entry["reason"] as? JsonPrimitive)?.content?.trim().orEmpty()
        if (id !in allowedIds || reason.isEmpty()) return@mapNotNull null
        id to SemanticVerdict(status, reason.take(240))
    }.toMap()
}
