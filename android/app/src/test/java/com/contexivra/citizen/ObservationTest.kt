package com.contexivra.citizen

import com.contexivra.citizen.model.InvalidObservationException
import com.contexivra.citizen.model.parseObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ObservationTest {
    private val valid = """
        {"uniform_type":"Polo","uniform_colors":["Yellow"," red ","not_visible","yellow"],
         "logo_text":" DEMO PARCEL ","logo_position":"left_chest","vehicle_type":"van",
         "vehicle_marking":"DEMO PARCEL","equipment":["parcel"],"actions":["carrying_parcel","dancing"],"notes":""}
    """.trimIndent()

    @Test
    fun parsesAndNormalizesAValidAnswer() {
        val observation = parseObservation(valid)
        assertEquals("polo", observation.uniformType)
        assertEquals(listOf("yellow", "red"), observation.uniformColors)
        assertEquals("DEMO PARCEL", observation.logoText)
        assertEquals(listOf("carrying_parcel"), observation.actions) // unknown actions are dropped
    }

    @Test
    fun acceptsAMarkdownCodeFence() {
        assertEquals("van", parseObservation("```json\n$valid\n```").vehicleType)
    }

    @Test
    fun rejectsTextThatIsNotJson() {
        assertThrows(InvalidObservationException::class.java) { parseObservation("A person in a polo.") }
    }

    @Test
    fun rejectsAMissingField() {
        assertThrows(InvalidObservationException::class.java) {
            parseObservation(valid.replace("\"notes\":\"\"", "\"other\":\"\""))
        }
    }

    @Test
    fun rejectsAValueOutsideTheAllowedList() {
        assertThrows(InvalidObservationException::class.java) {
            parseObservation(valid.replace("\"van\"", "\"spaceship\""))
        }
    }
}
