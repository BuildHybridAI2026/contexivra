package com.contexivra.citizen.model

/** One configurable check of a profile, as published by the organization. Data only. */
data class Layer(
    val id: String,
    val label: String,
    val critical: Boolean,
    val enabled: Boolean,
    val reference: Map<String, Any?>,
)

/** A published, dated version of an organization's reference profile. */
data class Profile(
    val organizationId: String,
    val profileId: String,
    /** Display names. Fall back to the identifiers for versions published without them. */
    val organizationName: String,
    val profileName: String,
    val version: Int,
    val effectiveFrom: String,
    val expiresAt: String,
    val layers: List<Layer>,
)

class InvalidProfileException(message: String) : Exception(message)

/** Builds a profile from a Firestore document. Rejects a document without the expected shape. */
fun profileFromMap(data: Map<String, Any?>): Profile {
    fun string(name: String): String =
        data[name] as? String ?: throw InvalidProfileException("Profile field \"$name\" is missing.")

    val layers = (data["layers"] as? List<*>
        ?: throw InvalidProfileException("Profile field \"layers\" is missing."))
        .map { raw ->
            val layer = raw as? Map<*, *> ?: throw InvalidProfileException("A layer is not an object.")
            Layer(
                id = layer["id"] as? String ?: throw InvalidProfileException("A layer has no id."),
                label = layer["label"] as? String ?: "",
                critical = layer["severity"] == "critical",
                enabled = layer["enabled"] != false,
                reference = (layer["reference"] as? Map<*, *>).orEmpty()
                    .mapKeys { it.key.toString() },
            )
        }

    return Profile(
        organizationId = string("organization_id"),
        profileId = string("profile_id"),
        organizationName = (data["organization_name"] as? String)?.takeIf { it.isNotBlank() } ?: string("organization_id"),
        profileName = (data["profile_name"] as? String)?.takeIf { it.isNotBlank() } ?: string("profile_id"),
        version = (data["version"] as? Number)?.toInt()
            ?: throw InvalidProfileException("Profile field \"version\" is missing."),
        effectiveFrom = string("effective_from"),
        expiresAt = string("expires_at"),
        layers = layers,
    )
}

/** Identifies a published reference across organizations. */
val Profile.key: String get() = "${organizationId}_$profileId"
