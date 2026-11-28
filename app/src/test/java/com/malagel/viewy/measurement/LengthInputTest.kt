package com.malagel.viewy.measurement

import org.junit.Assert.*
import org.junit.Test

class LengthInputTest {
    @Test fun positiveDecimalAndLocaleComma() {
        assertEquals(2.75, lengthInMeters(" 2.75 ", LengthUnit.METERS)!!, 0.0)
        assertEquals(2.75, lengthInMeters("2,75", LengthUnit.METERS)!!, 0.0)
        assertEquals(0.5, lengthInMeters(".5", LengthUnit.METERS)!!, 0.0)
    }
    @Test fun feetConversionUsesExactInternationalFootWithoutPresentationRounding() {
        assertEquals(1.8288, lengthInMeters("6", LengthUnit.FEET)!!, 1e-15)
        val meters = lengthInMeters("6.123456789", LengthUnit.FEET)!!
        assertEquals(6.123456789, LengthUnit.FEET.fromMeters(meters), 1e-14)
    }
    @Test fun invalidAndNonpositiveValuesAreRejected() {
        for (text in listOf("", "0", "-1", "NaN", "Infinity", "1e3", "1.2.3", "1,000.5", "abc", "9".repeat(400))) {
            assertNull(text, lengthInMeters(text, LengthUnit.METERS))
        }
    }
    @Test fun lengthMustRemainRepresentableWhenSwitchingUnits() {
        assertNull(lengthInMeters("1" + "0".repeat(308), LengthUnit.METERS))
    }

    @Test fun unsupportedInitialLengthsOpenAsEmptyDrafts() {
        for (meters in listOf(Double.NaN, Double.POSITIVE_INFINITY, -2.0, 0.0, Double.MAX_VALUE)) {
            val draft = LengthDraft.open(meters, LengthUnit.FEET)
            assertEquals("", draft.text)
            assertEquals(LengthEntryUnit.FEET, draft.unit)
            assertNull(draft.meters)
        }
    }
}
