package com.contexivra.citizen

import com.contexivra.citizen.engine.LayerStatus
import com.contexivra.citizen.engine.cleanAdvice
import com.contexivra.citizen.engine.mergeObservations
import com.contexivra.citizen.engine.parseMatch
import com.contexivra.citizen.model.NOT_VISIBLE
import com.contexivra.citizen.model.Observation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeTest {
    private val good = Observation(
        "polo", listOf("yellow", "red"), "DEMO PARCEL", "left_chest", "van", "DEMO PARCEL",
        listOf("parcel"), listOf("carrying_parcel"), "",
    )

    @Test
    fun oneWrongReadingDoesNotDecide() {
        val wrong = good.copy(uniformType = "vest", logoPosition = "center_chest", uniformColors = listOf("yellow", "blue"))
        val merged = mergeObservations(listOf(good, wrong, good))
        assertEquals("polo", merged.observation.uniformType)
        assertEquals("left_chest", merged.observation.logoPosition)
        assertEquals(listOf("yellow", "red"), merged.observation.uniformColors)
        assertEquals(2, merged.support["uniform_type"])
        assertEquals(3, merged.frames)
    }

    @Test
    fun notVisibleNeverWinsOverAVisibleValue() {
        val hidden = good.copy(vehicleType = NOT_VISIBLE, vehicleMarking = NOT_VISIBLE)
        assertEquals("van", mergeObservations(listOf(hidden, hidden, good)).observation.vehicleType)
    }

    @Test
    fun anActionSeenInOneFrameOfFiveIsDropped() {
        val odd = good.copy(actions = listOf("presenting_payment_terminal"))
        val merged = mergeObservations(listOf(good, good, good, good, odd))
        assertEquals(listOf("carrying_parcel"), merged.observation.actions)
    }

    @Test
    fun parsesAComparisonAndIgnoresBadEntries() {
        val text = """{"layers":[
            {"id":"uniform","status":"MATCH","reason":"Yellow and red polo with the same logo."},
            {"id":"protocol","status":"MATCH","reason":"Not a layer the model may judge."},
            {"id":"vehicle","status":"MAYBE","reason":"Unknown status."},
            {"id":"equipment","status":"UNKNOWN","reason":""}]}"""
        val verdicts = parseMatch(text, setOf("uniform", "vehicle", "equipment"))
        assertEquals(setOf("uniform"), verdicts.keys)
        assertEquals(LayerStatus.MATCH, verdicts.getValue("uniform").status)
        assertTrue(parseMatch("not json", setOf("uniform")).isEmpty())
    }

    @Test
    fun keepsOnlyShortPlainAdvice() {
        assertEquals("Ask who sent them, then call the company.", cleanAdvice("  \"Ask who sent them,\n then call the company.\" "))
        assertEquals(null, cleanAdvice("{\"advice\": \"Ask who sent them and call the company.\"}"))
        assertEquals(null, cleanAdvice("Ok"))
        assertEquals(null, cleanAdvice(null))
    }
}
