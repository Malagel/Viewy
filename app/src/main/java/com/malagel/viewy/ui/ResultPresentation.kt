package com.malagel.viewy.ui

import com.malagel.viewy.measurement.MeasurementCompletion

/** The revision is the estimate reference (or a token that changes only when the result is revised). */
internal class ResultIdentity(val completion: MeasurementCompletion, private val revision: Any) {
    override fun equals(other: Any?): Boolean =
        other is ResultIdentity && completion === other.completion && revision === other.revision

    override fun hashCode(): Int = 31 * System.identityHashCode(completion) + System.identityHashCode(revision)
}

internal data class ResultContent(
    val identity: ResultIdentity,
    val primary: ResultPrimary,
    val supportingRows: List<ResultSupportingRow> = emptyList(),
    val footer: String? = null,
)

/** Localized quantity and formatting supplied by the measurement method. */
internal data class ResultPrimary(
    val title: String,
    val description: String,
    val layoutText: String,
    val unitLabel: String,
    val frameText: (Float) -> String,
)

internal sealed interface ResultSupportingRow {
    data class Action(val text: String, val onClick: () -> Unit) : ResultSupportingRow
    data class Text(val text: String) : ResultSupportingRow
}

/** Host-local memory of the last entered completion, shared by all corrections of that measurement. */
internal class ResultEntryMemory(initialCompletion: MeasurementCompletion?) {
    private var entered = initialCompletion

    fun enter(completion: MeasurementCompletion): Boolean {
        if (entered === completion) return false
        entered = completion
        return true
    }
}

/** One frame-driven timeline: surface, counter, then optional supporting content. */
internal object ResultReveal {
    const val entranceMillis = 450
    const val countMillis = 750
    const val fadeMillis = 180

    fun totalMillis(supportingCount: Int): Int = entranceMillis + countMillis + supportingCount * fadeMillis
    fun primaryVisible(elapsed: Float): Boolean = elapsed >= entranceMillis
    fun countFraction(elapsed: Float): Float = ((elapsed - entranceMillis) / countMillis).coerceIn(0f, 1f)
    fun supportingAlpha(elapsed: Float, index: Int): Float =
        ((elapsed - entranceMillis - countMillis - index * fadeMillis) / fadeMillis).coerceIn(0f, 1f)
}
