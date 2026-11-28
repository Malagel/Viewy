package com.malagel.viewy.measurement

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Entry units are local to a draft; the global presentation preference remains meters/feet. */
enum class LengthEntryUnit(val metersPerUnit: BigDecimal, val label: String) {
    METERS(BigDecimal.ONE, "m"), CENTIMETERS(BigDecimal("0.01"), "cm"),
    FEET(BigDecimal("0.3048"), "ft"), INCHES(BigDecimal("0.0254"), "in");

    val alternative: LengthEntryUnit get() = when (this) {
        METERS -> CENTIMETERS
        CENTIMETERS -> METERS
        FEET -> INCHES
        INCHES -> FEET
    }
}

/** Canonical point-decimal text and an independent physical value: switches never reparse rounded text. */
@ConsistentCopyVisibility
data class LengthDraft private constructor(
    val text: String,
    val unit: LengthEntryUnit,
    private val physicalMeters: BigDecimal?,
    val applyRejected: Boolean = false,
    val rejectedDigitId: Long = 0,
) {
    val meters: Double? get() = physicalMeters?.toDouble()?.takeIf(::isSupportedLength)

    val atDigitLimit: Boolean get() = text.count(Char::isDigit) >= maximumDigits

    fun displayText(locale: Locale): String {
        // Keep very small, valid converted lengths honest without exposing a long decimal tail.
        val value = if (meters != null && text.toBigDecimalOrNull()?.signum() == 0) "<0.0001" else text
        return value.replace('.', decimalSeparator(locale))
    }

    fun key(character: Char): LengthDraft {
        val next = when {
            character in '0'..'9' -> if (text == "0") character.toString() else text + character
            character == '.' || character == ',' -> if ('.' in text) return this else if (text.isEmpty()) "0." else "$text."
            else -> return this
        }
        if (character in '0'..'9' && next.count(Char::isDigit) > maximumDigits) {
            return copy(rejectedDigitId = rejectedDigitId + 1)
        }
        return edited(next)
    }

    internal fun rejectedApply(): LengthDraft = copy(applyRejected = true)

    fun backspace(): LengthDraft = edited(text.dropLast(1))

    private fun edited(value: String): LengthDraft = copy(text = value,
        physicalMeters = value.toBigDecimalOrNull()?.multiply(unit.metersPerUnit), applyRejected = false)

    fun switchUnit(): LengthDraft = convertedTo(unit.alternative)

    fun inSystem(preference: LengthUnit): LengthDraft {
        val metric = unit == LengthEntryUnit.METERS || unit == LengthEntryUnit.CENTIMETERS
        return if (metric == (preference == LengthUnit.METERS)) this
        else convertedTo(if (preference == LengthUnit.METERS) LengthEntryUnit.METERS else LengthEntryUnit.FEET)
    }

    private fun convertedTo(next: LengthEntryUnit): LengthDraft = copy(unit = next,
        text = if (meters != null) physicalMeters!!.entryText(next) else text, applyRejected = false)

    companion object {
        const val maximumDigits = 10
        private const val convertedFractionDigits = 4

        fun open(meters: Double?, preference: LengthUnit): LengthDraft {
            val unit = if (preference == LengthUnit.METERS) LengthEntryUnit.METERS else LengthEntryUnit.FEET
            val physical = meters?.takeIf(::isSupportedLength)?.let(BigDecimal::valueOf)
            return LengthDraft(physical?.entryText(unit) ?: "", unit, physical)
        }

        fun decimalSeparator(locale: Locale): Char =
            if (DecimalFormatSymbols.getInstance(locale).decimalSeparator == ',') ',' else '.'

        private fun BigDecimal.entryText(unit: LengthEntryUnit): String =
            divide(unit.metersPerUnit, convertedFractionDigits, RoundingMode.DOWN).stripTrailingZeros().toPlainString()
    }
}

/** One temporary numeric session. The caller owns applying the confirmed physical value. */
class LengthEditor {
    var draft: LengthDraft? = null
        private set

    fun open(meters: Double?, preference: LengthUnit) {
        if (draft == null) draft = LengthDraft.open(meters, preference)
    }

    fun key(character: Char) { draft = draft?.key(character) }
    fun backspace() { draft = draft?.backspace() }
    fun switchUnit() { draft = draft?.switchUnit() }
    fun preferenceChanged(preference: LengthUnit) { draft = draft?.inSystem(preference) }
    fun cancel() { draft = null }

    /** Apply a supported value synchronously, keeping the draft available if the caller rejects it. */
    fun confirm(apply: (Double) -> Boolean): Boolean {
        val current = draft ?: return false
        val meters = current.meters ?: return false
        if (!apply(meters)) {
            draft = current.rejectedApply()
            return false
        }
        draft = null
        return true
    }
}
