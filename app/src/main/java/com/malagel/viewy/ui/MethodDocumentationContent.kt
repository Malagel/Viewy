package com.malagel.viewy.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.malagel.viewy.R
import com.malagel.viewy.domain.MeasurementMethod

/** Resource references only: localized text and offline, pre-rendered assets. */
internal sealed interface DocumentationBlock {
    data class Heading(@param:StringRes val text: Int, val subheading: Boolean = false) : DocumentationBlock
    data class Paragraph(@param:StringRes val text: Int) : DocumentationBlock
    data class BulletList(val items: List<Int>) : DocumentationBlock
    data object KnownHeightGeometry : DocumentationBlock
    data object ElevationTriangle : DocumentationBlock
    data class Equation(
        @param:DrawableRes val drawable: Int,
        @param:StringRes val description: Int,
    ) : DocumentationBlock
    data class Image(
        @param:DrawableRes val drawable: Int,
        @param:StringRes val description: Int,
        @param:StringRes val caption: Int? = null,
        @param:DrawableRes val darkDrawable: Int = drawable,
        // For transparent, single-color equations: use the theme's readable foreground.
        val monochrome: Boolean = false,
    ) : DocumentationBlock
}

internal data class MethodDocumentationContent(
    @param:StringRes val title: Int,
    val blocks: List<DocumentationBlock>,
)

/** Called only while documentation is mounted; identity is independent of display language. */
internal fun methodDocumentation(method: MeasurementMethod): MethodDocumentationContent? = when (method) {
    MeasurementMethod.KNOWN_OBJECT_HEIGHT -> MethodDocumentationContent(
        R.string.known_height_method,
        listOf(
            DocumentationBlock.Paragraph(R.string.documentation_p_intro),
            DocumentationBlock.Heading(R.string.documentation_h_mathematics),
            DocumentationBlock.Paragraph(R.string.documentation_p_imagine),
            DocumentationBlock.Paragraph(R.string.documentation_p_triangles),
            DocumentationBlock.Paragraph(R.string.documentation_p_cases),
            DocumentationBlock.KnownHeightGeometry,
            DocumentationBlock.Paragraph(R.string.documentation_p_horizontal_line),
            DocumentationBlock.Paragraph(R.string.documentation_p_elevation_angles),
            DocumentationBlock.Paragraph(R.string.documentation_p_variables),
            DocumentationBlock.BulletList(listOf(R.string.documentation_v_height, R.string.documentation_v_distance, R.string.documentation_v_alpha, R.string.documentation_v_beta, R.string.documentation_v_top, R.string.documentation_v_bottom)),
            DocumentationBlock.Paragraph(R.string.documentation_p_signs),
            DocumentationBlock.Heading(R.string.documentation_s_trigonometry, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_tangent),
            DocumentationBlock.Equation(R.drawable.documentation_eq_tangent, R.string.documentation_eq_tangent),
            DocumentationBlock.Paragraph(R.string.documentation_p_opposite),
            DocumentationBlock.Paragraph(R.string.documentation_p_rearranging),
            DocumentationBlock.Equation(R.drawable.documentation_eq_top, R.string.documentation_eq_top),
            DocumentationBlock.Equation(R.drawable.documentation_eq_bottom, R.string.documentation_eq_bottom),
            DocumentationBlock.Paragraph(R.string.documentation_p_same_base),
            DocumentationBlock.Heading(R.string.documentation_s_deriving, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_height_difference),
            DocumentationBlock.Equation(R.drawable.documentation_eq_height, R.string.documentation_eq_height),
            DocumentationBlock.Paragraph(R.string.documentation_p_substitution),
            DocumentationBlock.Equation(R.drawable.documentation_eq_substitution, R.string.documentation_eq_substitution),
            DocumentationBlock.Paragraph(R.string.documentation_p_factoring),
            DocumentationBlock.Equation(R.drawable.documentation_eq_factor, R.string.documentation_eq_factor),
            DocumentationBlock.Paragraph(R.string.documentation_p_dividing),
            DocumentationBlock.Equation(R.drawable.documentation_eq_distance, R.string.documentation_eq_distance),
            DocumentationBlock.Paragraph(R.string.documentation_p_derived),
            DocumentationBlock.Heading(R.string.documentation_h_measuring),
            DocumentationBlock.Paragraph(R.string.documentation_p_smartphone),
            DocumentationBlock.Heading(R.string.documentation_s_accelerometer, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_accelerometer_mass),
            DocumentationBlock.Paragraph(R.string.documentation_p_gravity),
            DocumentationBlock.Heading(R.string.documentation_s_gyroscope, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_gyroscope_motion),
            DocumentationBlock.Heading(R.string.documentation_s_combining, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_fusion),
            DocumentationBlock.Paragraph(R.string.documentation_p_integration),
            DocumentationBlock.Paragraph(R.string.documentation_p_tilt),
            DocumentationBlock.Paragraph(R.string.documentation_p_orientation),
            DocumentationBlock.Paragraph(R.string.documentation_p_quaternion),
            DocumentationBlock.Heading(R.string.documentation_s_calculating, subheading = true),
            DocumentationBlock.Paragraph(R.string.documentation_p_direction),
            DocumentationBlock.Paragraph(R.string.documentation_p_written),
            DocumentationBlock.Equation(R.drawable.documentation_eq_vector, R.string.documentation_eq_vector),
            DocumentationBlock.Paragraph(R.string.documentation_p_negative_x),
            DocumentationBlock.Equation(R.drawable.documentation_eq_negative_vector, R.string.documentation_eq_negative_vector),
            DocumentationBlock.Paragraph(R.string.documentation_p_components),
            DocumentationBlock.BulletList(listOf(R.string.documentation_v_x, R.string.documentation_v_y, R.string.documentation_v_z)),
            DocumentationBlock.Paragraph(R.string.documentation_p_pythagoras),
            DocumentationBlock.Equation(R.drawable.documentation_eq_horizontal, R.string.documentation_eq_horizontal),
            DocumentationBlock.Paragraph(R.string.documentation_p_quantities),
            DocumentationBlock.ElevationTriangle,
            DocumentationBlock.Paragraph(R.string.documentation_p_relationship),
            DocumentationBlock.Equation(R.drawable.documentation_eq_slope, R.string.documentation_eq_slope),
            DocumentationBlock.Paragraph(R.string.documentation_p_inverse),
            DocumentationBlock.Equation(R.drawable.documentation_eq_inverse, R.string.documentation_eq_inverse),
            DocumentationBlock.Paragraph(R.string.documentation_p_magnitude),
            DocumentationBlock.Equation(R.drawable.documentation_eq_elevation, R.string.documentation_eq_elevation),
            DocumentationBlock.Paragraph(R.string.documentation_p_atan2),
            DocumentationBlock.Paragraph(R.string.documentation_p_done),
        ),
    )
    MeasurementMethod.KNOWN_DISTANCE -> MethodDocumentationContent(
        R.string.known_distance_method,
        listOf(
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_intro),
            DocumentationBlock.Heading(R.string.known_distance_documentation_horizontal_title),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_horizontal),
            DocumentationBlock.Heading(R.string.known_distance_documentation_geometry_title),
            DocumentationBlock.BulletList(listOf(
                R.string.known_distance_documentation_height,
                R.string.known_distance_documentation_distance,
                R.string.known_distance_documentation_alpha,
                R.string.known_distance_documentation_beta,
                R.string.known_distance_documentation_offsets,
            )),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_signs),
            DocumentationBlock.KnownHeightGeometry,
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_cases),
            DocumentationBlock.Heading(R.string.known_distance_documentation_derivation_title, subheading = true),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_tangent),
            DocumentationBlock.Equation(R.drawable.documentation_eq_tangent, R.string.documentation_eq_tangent),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_multiply),
            DocumentationBlock.Equation(R.drawable.documentation_eq_top, R.string.documentation_eq_top),
            DocumentationBlock.Equation(R.drawable.documentation_eq_bottom, R.string.documentation_eq_bottom),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_subtract),
            DocumentationBlock.Equation(R.drawable.documentation_eq_height, R.string.documentation_eq_height),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_factor),
            DocumentationBlock.Equation(R.drawable.documentation_eq_substitution, R.string.documentation_eq_substitution),
            DocumentationBlock.Equation(R.drawable.documentation_eq_height_result, R.string.documentation_eq_height_result),
            DocumentationBlock.Heading(R.string.known_distance_documentation_angles_title),
            DocumentationBlock.Heading(R.string.known_distance_documentation_fusion_title, subheading = true),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_fusion),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_sensors),
            DocumentationBlock.Heading(R.string.known_distance_documentation_vectors_title, subheading = true),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_ray),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_components),
            DocumentationBlock.Equation(R.drawable.documentation_eq_vector, R.string.documentation_eq_vector),
            DocumentationBlock.Equation(R.drawable.documentation_eq_horizontal, R.string.documentation_eq_horizontal),
            DocumentationBlock.ElevationTriangle,
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_elevation),
            DocumentationBlock.Equation(R.drawable.documentation_eq_elevation, R.string.documentation_eq_elevation),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_slopes),
            DocumentationBlock.Equation(R.drawable.documentation_eq_slope, R.string.documentation_eq_slope),
            DocumentationBlock.Heading(R.string.known_distance_documentation_limits_title),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_assumptions),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_distance_error),
            DocumentationBlock.Paragraph(R.string.known_distance_documentation_other_errors),
        ),
    )
}
