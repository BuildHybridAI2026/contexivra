package com.contexivra.citizen.engine

import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import kotlin.math.ceil
import kotlin.math.max

/** The readings of several frames, merged field by field. */
data class MergedObservation(
    val observation: Observation,
    val frames: Int,
    /** For each single-value field, how many frames agreed on the retained value. */
    val support: Map<String, Int>,
)

/** A listed item is kept when at least 40 % of the frames report it (never less than one). */
fun listThreshold(frames: Int): Int = max(1, ceil(frames * 0.4).toInt())

/**
 * Merges frame readings by vote, so that one wrong reading cannot decide the result.
 * Single values: the most frequent visible value. Lists: items seen in enough frames.
 */
fun mergeObservations(readings: List<Observation>): MergedObservation {
    require(readings.isNotEmpty()) { "At least one reading is needed." }
    val support = mutableMapOf<String, Int>()

    fun vote(field: String, value: (Observation) -> String): String {
        val counts = readings.map(value).filter { it.isNotEmpty() && it != NOT_VISIBLE }
            .groupingBy { it.lowercase() }.eachCount()
        val winner = counts.maxByOrNull { it.value } ?: return NOT_VISIBLE
        support[field] = winner.value
        // Keep the original casing of the first reading that gave the winning value.
        return readings.map(value).first { it.lowercase() == winner.key }
    }

    fun frequent(values: (Observation) -> List<String>): List<String> {
        val threshold = listThreshold(readings.size)
        return readings.flatMap { values(it).distinct() }.groupingBy { it }.eachCount()
            .filter { it.value >= threshold }.keys.toList()
    }

    val merged = Observation(
        uniformType = vote("uniform_type") { it.uniformType },
        uniformColors = frequent { it.uniformColors },
        logoText = vote("logo_text") { it.logoText },
        logoPosition = vote("logo_position") { it.logoPosition },
        vehicleType = vote("vehicle_type") { it.vehicleType },
        vehicleMarking = vote("vehicle_marking") { it.vehicleMarking },
        equipment = frequent { it.equipment },
        actions = frequent { it.actions },
        notes = readings.map { it.notes }.firstOrNull { it.isNotBlank() }.orEmpty(),
    )
    return MergedObservation(merged, readings.size, support)
}
