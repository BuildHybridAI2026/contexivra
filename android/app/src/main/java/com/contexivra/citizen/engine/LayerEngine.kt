package com.contexivra.citizen.engine

import com.contexivra.citizen.model.Layer
import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.Statement

enum class LayerStatus { MATCH, MISMATCH, UNKNOWN, NOT_APPLICABLE }

data class LayerResult(
    val layerId: String,
    val label: String,
    val critical: Boolean,
    val status: LayerStatus,
    val reason: String,
)

/**
 * A statement about the cues, never about the person.
 * [label] is the two or three words shown first; [message] is the full statement.
 */
enum class Outcome(val label: String, val message: String) {
    CRITICAL_DISCREPANCY("Do not proceed", "Significant discrepancy: confirm with the organization"),
    INSUFFICIENT_INFORMATION("Not enough to tell", "Insufficient information"),
    ADDITIONAL_CONFIRMATION("Check further", "Additional confirmation advised"),
    CONSISTENT("Looks consistent", "Consistent cues: identity not confirmed"),
    STALE_REFERENCE("Reference out of date", "The reference profile is out of date: confirm with the organization"),
}

/** Advice written by rule: always available, and the only one used for a critical discrepancy. */
fun adviceFor(outcome: Outcome?, organization: String?, results: List<LayerResult> = emptyList()): String {
    val name = organization ?: "the organization"
    return when (outcome) {
        Outcome.CONSISTENT ->
            "What is visible matches what $name published. That does not prove who the person is: " +
                "if anything feels off, ask for an order number you can check."
        Outcome.ADDITIONAL_CONFIRMATION ->
            "Some cues differ from what $name published. Ask who sent them and why, and check with " +
                "$name through its official website or phone number before going further."
        Outcome.CRITICAL_DISCREPANCY -> {
            // Says what was seen, taken from the critical layer: "Seen: presenting payment terminal."
            val seen = results.firstOrNull { it.critical && it.status == LayerStatus.MISMATCH }
                ?.reason?.substringBefore(". ")?.plus(". ").orEmpty()
            seen + "$name states its staff never do this. Do not pay or hand anything over, and " +
                "contact $name through its official website or phone number."
        }
        Outcome.INSUFFICIENT_INFORMATION ->
            "Too little was visible to compare. Try a video showing the uniform and vehicle clearly, " +
                "or ask for a reference you can verify with $name."
        Outcome.STALE_REFERENCE ->
            "The reference published by $name has expired, so this comparison is not reliable. " +
                "Check with $name directly."
        null ->
            "No logo or marking in this video belongs to an organization that published a reference. " +
                "Ask who they work for, then look up that organization's official contact online."
    }
}

data class Assessment(
    val outcome: Outcome,
    val results: List<LayerResult>,
    /** Share of applicable layers that could be compared, from 0 to 1. */
    val coverage: Double,
)

/** Illustrative threshold for the MVP, to adjust with tests. */
const val COVERAGE_THRESHOLD = 0.6

/**
 * Deterministic comparison of what was observed against the published profile.
 * The model only extracts; every decision is made here, by rules.
 * [today] is an ISO date (YYYY-MM-DD).
 */
fun assess(
    profile: Profile,
    observation: Observation,
    statement: Statement,
    today: String,
    semantic: Map<String, SemanticVerdict> = emptyMap(),
): Assessment {
    val results = profile.layers.map { layer ->
        refine(layer, evaluate(layer, observation, statement), semantic[layer.id])
    }

    // An optional layer that could not be checked does not count against coverage.
    val counted = results.zip(profile.layers).filter { (result, layer) ->
        result.status != LayerStatus.NOT_APPLICABLE &&
            !(layer.reference["optional"] == true && result.status == LayerStatus.UNKNOWN)
    }.map { it.first }
    val compared = counted.count { it.status == LayerStatus.MATCH || it.status == LayerStatus.MISMATCH }
    val coverage = if (counted.isEmpty()) 0.0 else compared.toDouble() / counted.size

    val outcome = when {
        results.any { it.critical && it.status == LayerStatus.MISMATCH } -> Outcome.CRITICAL_DISCREPANCY
        today < profile.effectiveFrom || today > profile.expiresAt -> Outcome.STALE_REFERENCE
        results.any { it.critical && it.status == LayerStatus.UNKNOWN } -> Outcome.INSUFFICIENT_INFORMATION
        coverage < COVERAGE_THRESHOLD -> Outcome.INSUFFICIENT_INFORMATION
        results.any { it.status == LayerStatus.MISMATCH } -> Outcome.ADDITIONAL_CONFIRMATION
        else -> Outcome.CONSISTENT
    }
    return Assessment(outcome, results, coverage)
}

/** A model's opinion on one layer: do the observed cues mean the same as the reference? */
data class SemanticVerdict(val status: LayerStatus, val reason: String)

/** Layers where meaning matters more than exact words. Never the critical ones. */
val SEMANTIC_LAYERS = setOf("uniform", "placement", "garment", "vehicle", "equipment")

/**
 * Lets the model's semantic comparison replace the word-by-word result, within limits:
 * only on non-critical visual layers, and only when the rules had something to compare.
 * The model can never turn "nothing visible" into a match.
 */
private fun refine(layer: Layer, rule: LayerResult, semantic: SemanticVerdict?): LayerResult {
    val comparable = rule.status == LayerStatus.MATCH || rule.status == LayerStatus.MISMATCH
    if (semantic == null || layer.critical || layer.id !in SEMANTIC_LAYERS || !comparable) return rule
    if (semantic.status == LayerStatus.NOT_APPLICABLE) return rule
    return rule.copy(status = semantic.status, reason = semantic.reason)
}

private fun evaluate(layer: Layer, observation: Observation, statement: Statement): LayerResult {
    val (status, reason) = when {
        !layer.enabled -> LayerStatus.NOT_APPLICABLE to "Disabled by the organization."
        else -> when (layer.id) {
            "uniform" -> uniform(layer, observation)
            "placement" -> oneOf(layer, "logo_position", observation.logoPosition.visible(), "logo position")
            "garment" -> oneOf(layer, "garment_cut", observation.uniformType.visible(), "garment")
            "vehicle" -> vehicle(layer, observation, statement)
            "equipment" -> equipment(layer, observation)
            "badge" -> oneOf(layer, "valid_status", statement.badgeStatus, "badge status")
            "protocol" -> protocol(layer, observation)
            "context" -> oneOf(layer, "service_type", statement.serviceType, "service")
            else -> LayerStatus.NOT_APPLICABLE to "This app version does not know this layer."
        }
    }
    return LayerResult(layer.id, layer.label.ifEmpty { layer.id }, layer.critical, status, reason)
}

private typealias Verdict = Pair<LayerStatus, String>

private fun String.visible(): String? = takeUnless { it.isEmpty() || it == NOT_VISIBLE }

private fun Layer.strings(key: String): List<String> =
    (reference[key] as? List<*>).orEmpty().filterIsInstance<String>()

private fun Layer.objects(key: String): List<Map<*, *>> =
    (reference[key] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()

private fun same(a: String?, b: String?): Boolean =
    a != null && b != null && a.trim().equals(b.trim(), ignoreCase = true)

/** Generic rule: the observed value must be one of the published values. */
private fun oneOf(layer: Layer, key: String, observed: String?, name: String): Verdict {
    val allowed = layer.strings(key)
    return when {
        allowed.isEmpty() -> LayerStatus.NOT_APPLICABLE to "No reference published for this layer."
        observed == null -> LayerStatus.UNKNOWN to "The $name could not be determined."
        allowed.any { same(it, observed) } -> LayerStatus.MATCH to "The $name matches the reference."
        else -> LayerStatus.MISMATCH to "The $name differs from the reference."
    }
}

private fun uniform(layer: Layer, observation: Observation): Verdict {
    val allowed = layer.objects("allowed_uniforms")
    if (allowed.isEmpty()) return LayerStatus.NOT_APPLICABLE to "No reference published for this layer."
    val type = observation.uniformType.visible()
    if (type == null || observation.uniformColors.isEmpty()) {
        return LayerStatus.UNKNOWN to "The uniform is not clearly visible."
    }
    val logo = observation.logoText.visible()

    // Type and colors first; the logo can only be compared when it is readable.
    val candidates = allowed.filter { reference ->
        val colors = (reference["colors"] as? List<*>).orEmpty().filterIsInstance<String>()
        same(reference["type"] as? String, type) &&
            colors.all { color -> observation.uniformColors.any { same(it, color) } }
    }
    return when {
        candidates.isEmpty() -> LayerStatus.MISMATCH to "The uniform type or colors differ from the reference."
        logo == null -> LayerStatus.UNKNOWN to "Type and colors match, but the logo is not readable."
        candidates.any { same(it["logo"] as? String, logo) || (it["logo"] as? String).isNullOrEmpty() } ->
            LayerStatus.MATCH to "Type, colors, and logo match the reference."
        else -> LayerStatus.MISMATCH to "The logo differs from the reference."
    }
}

private fun vehicle(layer: Layer, observation: Observation, statement: Statement): Verdict {
    val allowed = layer.objects("allowed_vehicles")
    if (allowed.isEmpty()) return LayerStatus.NOT_APPLICABLE to "No reference published for this layer."
    val type = observation.vehicleType.visible()
        ?: return LayerStatus.UNKNOWN to "No vehicle is visible."
    val marking = observation.vehicleMarking.visible()
        ?: return LayerStatus.UNKNOWN to "The vehicle marking is not readable."

    val matching = allowed.filter { same(it["type"] as? String, type) && same(it["marking"] as? String, marking) }
    return when {
        matching.isEmpty() -> LayerStatus.MISMATCH to "The vehicle differs from the reference."
        matching.any { it["condition"] == null } -> LayerStatus.MATCH to "The vehicle matches the reference."
        statement.subcontractorConfirmed ->
            LayerStatus.MATCH to "Unmarked vehicle, allowed for a confirmed subcontractor."
        else -> LayerStatus.UNKNOWN to "Unmarked vehicle: allowed only if the organization confirms a subcontractor."
    }
}

private fun equipment(layer: Layer, observation: Observation): Verdict {
    val allowed = layer.strings("allowed_equipment")
    return when {
        allowed.isEmpty() -> LayerStatus.NOT_APPLICABLE to "No reference published for this layer."
        // Extra items are not a discrepancy: people carry many things.
        observation.equipment.any { seen -> allowed.any { seen.contains(it, ignoreCase = true) } } ->
            LayerStatus.MATCH to "Listed equipment is visible."
        else -> LayerStatus.UNKNOWN to "No listed equipment is visible."
    }
}

private fun protocol(layer: Layer, observation: Observation): Verdict {
    val prohibited = layer.strings("prohibited_actions")
    val expected = layer.strings("expected_actions") + layer.strings("allowed_actions")
    val seenProhibited = observation.actions.filter { action -> prohibited.any { same(it, action) } }
    return when {
        prohibited.isEmpty() && expected.isEmpty() ->
            LayerStatus.NOT_APPLICABLE to "No reference published for this layer."
        seenProhibited.isNotEmpty() ->
            LayerStatus.MISMATCH to "Seen: ${seenProhibited.joinToString { it.replace('_', ' ') }}. " +
                "The organization states its staff never do this."
        observation.actions.any { action -> expected.any { same(it, action) } } ->
            LayerStatus.MATCH to "The visible actions are part of the published protocol."
        else -> LayerStatus.UNKNOWN to "No action of the published protocol is visible."
    }
}
