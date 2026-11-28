package com.malagel.viewy.ui

import com.malagel.viewy.measurement.LengthDraft
import com.malagel.viewy.measurement.LengthUnit
import com.malagel.viewy.measurement.lengthInMeters
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LengthLabelTextTest {
    @Test fun wholeLengthsHaveOneDecimal() {
        assertEquals("2.0", lengthLabelText(2.0, Locale.US))
        assertEquals("120.0", lengthLabelText(120.0, Locale.US))
        assertEquals("100,000.0", lengthLabelText(100000.0, Locale.US))
    }

    @Test fun fractionalLengthsDoNotGainZeroPadding() {
        assertEquals("2.343", lengthLabelText(2.343, Locale.US))
        assertEquals("2.3", lengthLabelText(2.3, Locale.US))
        assertEquals("0.125", lengthLabelText(0.125, Locale.US))
    }

    @Test fun existingPrecisionCapUsesPlainDecimalsAtEveryMagnitude() {
        assertEquals("2.34312", lengthLabelText(2.343123456, Locale.US))
        assertEquals("2.0", lengthLabelText(2.0000001, Locale.US))
        assertEquals("123,457,000.0", lengthLabelText(123456789.0, Locale.US))
        assertEquals("0.00000123457", lengthLabelText(0.00000123456789, Locale.US))
        assertEquals("2,000,000.0", lengthLabelText(2000000.0, Locale.US))
    }

    @Test fun localeDecimalSeparatorAndDigitsArePreserved() {
        assertEquals("2,0", lengthLabelText(2.0, Locale.GERMANY))
        assertEquals("2,343", lengthLabelText(2.343, Locale.GERMANY))
        assertEquals("٢٫٠", lengthLabelText(2.0, Locale.forLanguageTag("ar")))
    }

    @Test fun feetAreFormattedAfterUnitConversion() {
        val whole = lengthInMeters("6", LengthUnit.FEET)!!
        val fractional = lengthInMeters("6.12345", LengthUnit.FEET)!!
        assertEquals("6.0", lengthLabelText(LengthUnit.FEET.fromMeters(whole), Locale.US))
        assertEquals("6.12345", lengthLabelText(LengthUnit.FEET.fromMeters(fractional), Locale.US))
    }
    @Test fun lengthEntryRetainsFullPrecisionAndResultsUseTheDisplayLocale() {
        val spanish = Locale.forLanguageTag("es-CL")
        val meters = lengthInMeters("6,125", LengthUnit.FEET)!!
        val input = LengthDraft.open(meters, LengthUnit.FEET).displayText(spanish)
        assertEquals("6,125", input)
        assertEquals(meters, lengthInMeters(input, LengthUnit.FEET)!!, 1e-15)
        assertEquals("2,3431", LengthDraft.open(2.343123456, LengthUnit.METERS).displayText(spanish))
        assertEquals("<0.0001", LengthDraft.open(0.0000001, LengthUnit.METERS).displayText(Locale.US))
        assertEquals("3.05 m", distanceText(3.05, LengthUnit.METERS, Locale.US))
        assertEquals("3,05 m", distanceText(3.05, LengthUnit.METERS, spanish))
        assertEquals("10.01 ft", distanceText(3.05, LengthUnit.FEET, Locale.US))
        assertEquals("6,125", lengthLabelText(LengthUnit.FEET.fromMeters(meters), spanish))
    }
}
