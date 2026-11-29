package com.contexivra.citizen.engine

import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.Statement

private fun normalize(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

/** The texts by which an organization can be recognized: its name, logos, vehicle markings. */
private fun Profile.markings(): Set<String> {
    val texts = mutableListOf(organizationName, organizationId)
    layers.forEach { layer ->
        (layer.reference["allowed_uniforms"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
            .forEach { (it["logo"] as? String)?.let(texts::add) }
        (layer.reference["allowed_vehicles"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
            .forEach { (it["marking"] as? String)?.takeIf { marking -> marking != "unmarked" }?.let(texts::add) }
    }
    return texts.map(::normalize).filter { it.length >= 3 }.toSet()
}

/**
 * Chooses the published reference to compare with, without asking the user:
 * first the organization whose logo or vehicle marking was read in the video, then,
 * among its references, the one that agrees best. Null when no marking read in the video
 * belongs to a published organization.
 */
fun selectProfile(profiles: List<Profile>, observation: Observation, today: String): Profile? {
    val seen = listOf(observation.logoText, observation.vehicleMarking)
        .filter { it.isNotBlank() && it != NOT_VISIBLE && it != "unmarked" }
        .map(::normalize)
        .filter { it.length >= 3 }
    if (seen.isEmpty()) return null

    val candidates = profiles.filter { profile ->
        val markings = profile.markings()
        seen.any { text -> markings.any { it == text || it.contains(text) || text.contains(it) } }
    }
    return candidates.maxByOrNull { profile ->
        val results = assess(profile, observation, Statement(), today).results
        results.count { it.status == LayerStatus.MATCH } - results.count { it.status == LayerStatus.MISMATCH }
    }
}
