package com.malagel.viewy.ui

import com.malagel.viewy.measurement.KnownHeightState

internal val MeasurementUiState.knownHeight: KnownHeightState
    get() = measurement as KnownHeightState
