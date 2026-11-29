package com.contexivra.citizen

import com.contexivra.citizen.engine.LayerStatus
import com.contexivra.citizen.engine.Outcome
import com.contexivra.citizen.engine.SemanticVerdict
import com.contexivra.citizen.engine.adviceFor
import com.contexivra.citizen.engine.assess
import com.contexivra.citizen.engine.selectProfile
import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.Statement
import com.contexivra.citizen.model.profileFromMap
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mirrors fixtures/profile-and-layers.json and the scenarios of fixtures/scenarios.json. */
class LayerEngineTest {
    private fun layer(id: String, severity: String, reference: Map<String, Any?>, enabled: Boolean = true) =
        mapOf("id" to id, "label" to id, "severity" to severity, "enabled" to enabled, "reference" to reference)

    private fun profile(disabled: Set<String> = emptySet(), expiresAt: String = "2026-12-31"): Profile =
        profileFromMap(
            mapOf(
                "organization_id" to "demo-parcel",
                "profile_id" to "delivery",
                "version" to 1L,
                "effective_from" to "2026-11-26",
                "expires_at" to expiresAt,
                "layers" to listOf(
                    layer("uniform", "indicative", mapOf("allowed_uniforms" to listOf(
                        mapOf("type" to "polo", "colors" to listOf("yellow", "red"), "logo" to "DEMO PARCEL")))),
                    layer("placement", "indicative", mapOf("logo_position" to listOf("left_chest"))),
                    layer("garment", "indicative", mapOf("garment_cut" to listOf("polo", "jacket"))),
                    layer("vehicle", "indicative", mapOf("allowed_vehicles" to listOf(
                        mapOf("type" to "van", "marking" to "DEMO PARCEL"),
                        mapOf("type" to "van", "marking" to "unmarked", "condition" to "confirmed_subcontractor")))),
                    layer("equipment", "indicative", mapOf("allowed_equipment" to listOf("parcel", "scanner"))),
                    layer("badge", "indicative", mapOf("valid_status" to listOf("valid"), "optional" to true)),
                    layer("protocol", "critical", mapOf(
                        "expected_actions" to listOf("carrying_parcel", "handing_over_parcel"),
                        "prohibited_actions" to listOf("presenting_payment_terminal", "holding_cash"))),
                    layer("context", "indicative", mapOf("service_type" to listOf("parcel_delivery"))),
                ).map { if (it["id"] in disabled) it + ("enabled" to false) else it },
            ),
        )

    private val conforming = Observation(
        uniformType = "polo", uniformColors = listOf("yellow", "red"), logoText = "DEMO PARCEL",
        logoPosition = "left_chest", vehicleType = "van", vehicleMarking = "DEMO PARCEL",
        equipment = listOf("parcel", "handheld scanner"), actions = listOf("carrying_parcel"), notes = "",
    )
    private val delivery = Statement(serviceType = "parcel_delivery")
    private val today = "2026-11-28"

    private fun outcome(
        observation: Observation = conforming,
        statement: Statement = delivery,
        profile: Profile = profile(),
    ) = assess(profile, observation, statement, today).outcome

    @Test fun s01Conforming() = assertEquals(Outcome.CONSISTENT, outcome())

    @Test fun s02WrongUniform() =
        assertEquals(Outcome.ADDITIONAL_CONFIRMATION, outcome(conforming.copy(uniformColors = listOf("green"))))

    @Test fun s03WrongPlacement() =
        assertEquals(Outcome.ADDITIONAL_CONFIRMATION, outcome(conforming.copy(logoPosition = "right_chest")))

    @Test fun s04AuthorizedSubcontractor() = assertEquals(
        Outcome.CONSISTENT,
        outcome(conforming.copy(vehicleMarking = "unmarked"), delivery.copy(subcontractorConfirmed = true)),
    )

    @Test fun unmarkedVehicleWithoutConfirmationIsUnknownNotMismatch() {
        val result = assess(profile(), conforming.copy(vehicleMarking = "unmarked"), delivery, today)
        assertEquals(LayerStatus.UNKNOWN, result.results.first { it.layerId == "vehicle" }.status)
    }

    @Test fun s05UnlistedVehicle() =
        assertEquals(Outcome.ADDITIONAL_CONFIRMATION, outcome(conforming.copy(vehicleType = "motorcycle")))

    @Test fun s06ForbiddenPaymentIsCriticalEvenWhenEverythingElseMatches() = assertEquals(
        Outcome.CRITICAL_DISCREPANCY,
        outcome(conforming.copy(actions = listOf("carrying_parcel", "presenting_payment_terminal"))),
    )

    @Test fun s07OcclusionGivesInsufficientInformation() = assertEquals(
        Outcome.INSUFFICIENT_INFORMATION,
        outcome(
            Observation(NOT_VISIBLE, emptyList(), NOT_VISIBLE, NOT_VISIBLE, NOT_VISIBLE, NOT_VISIBLE, emptyList(), emptyList(), "blurred"),
        ),
    )

    @Test fun unknownCriticalCueGivesInsufficientInformation() =
        assertEquals(Outcome.INSUFFICIENT_INFORMATION, outcome(conforming.copy(actions = emptyList())))

    @Test fun s09DisabledLayerIsNotApplicable() {
        val observation = conforming.copy(logoPosition = "right_chest")
        assertEquals(Outcome.ADDITIONAL_CONFIRMATION, outcome(observation))
        val result = assess(profile(disabled = setOf("placement")), observation, delivery, today)
        assertEquals(Outcome.CONSISTENT, result.outcome)
        assertEquals(LayerStatus.NOT_APPLICABLE, result.results.first { it.layerId == "placement" }.status)
    }

    @Test fun s12ExpiredProfileIsStale() =
        assertEquals(Outcome.STALE_REFERENCE, outcome(profile = profile(expiresAt = "2026-11-27")))

    @Test fun modelCanCorrectAWordMismatchOnAVisualLayer() {
        // "polo shirt" is not in the closed list, so take a logo spelled differently instead.
        val observation = conforming.copy(logoText = "DEMO-PARCEL")
        assertEquals(Outcome.ADDITIONAL_CONFIRMATION, outcome(observation))
        val semantic = mapOf("uniform" to SemanticVerdict(LayerStatus.MATCH, "Same logo, written with a hyphen."))
        assertEquals(Outcome.CONSISTENT, assess(profile(), observation, delivery, today, semantic).outcome)
    }

    @Test fun modelCannotOverrideTheCriticalLayerOrInventAMatch() {
        val observation = conforming.copy(
            actions = listOf("presenting_payment_terminal"), logoPosition = NOT_VISIBLE,
        )
        val semantic = mapOf(
            "protocol" to SemanticVerdict(LayerStatus.MATCH, "Looks fine."),
            "placement" to SemanticVerdict(LayerStatus.MATCH, "Probably on the left."),
        )
        val result = assess(profile(), observation, delivery, today, semantic)
        assertEquals(Outcome.CRITICAL_DISCREPANCY, result.outcome)
        assertEquals(LayerStatus.UNKNOWN, result.results.first { it.layerId == "placement" }.status)
    }

    @Test fun picksTheOrganizationFromTheMarkingReadInTheVideo() {
        val other = profile().copy(
            organizationId = "other-co", organizationName = "Other Co",
            layers = profile().layers.map { layer ->
                when (layer.id) {
                    "uniform" -> layer.copy(reference = mapOf("allowed_uniforms" to listOf(
                        mapOf("type" to "jacket", "colors" to listOf("blue"), "logo" to "OTHER CO"))))
                    "vehicle" -> layer.copy(reference = mapOf("allowed_vehicles" to listOf(
                        mapOf("type" to "car", "marking" to "OTHER CO"))))
                    else -> layer
                }
            },
        )
        val all = listOf(other, profile())
        assertEquals("demo-parcel", selectProfile(all, conforming, today)?.organizationId)
        // A wrong uniform without logo is still attributed through the vehicle marking.
        val noLogo = conforming.copy(uniformColors = listOf("green"), logoText = NOT_VISIBLE)
        assertEquals("demo-parcel", selectProfile(all, noLogo, today)?.organizationId)
        // Nothing readable, or an unknown brand: no reference is chosen.
        assertEquals(null, selectProfile(all, conforming.copy(logoText = NOT_VISIBLE, vehicleMarking = "unmarked"), today))
        assertEquals(null, selectProfile(all, conforming.copy(logoText = "ACME", vehicleMarking = "ACME"), today))
    }

    @Test fun criticalAdviceSaysWhatWasSeen() {
        val result = assess(profile(), conforming.copy(actions = listOf("presenting_payment_terminal")), delivery, today)
        val advice = adviceFor(result.outcome, "Demo Parcel", result.results)
        assertEquals(true, advice.startsWith("Seen: presenting payment terminal. Demo Parcel states"))
    }

    @Test fun optionalBadgeDoesNotLowerCoverage() =
        assertEquals(1.0, assess(profile(), conforming, delivery, today).coverage, 0.0001)
}
