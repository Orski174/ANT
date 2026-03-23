package com.ant.networkcellanalyzer.domain.model

import java.time.Instant

/**
 * Domain model representing a single cellular network measurement snapshot.
 */
data class CellMeasurement(
    val operatorName: String?,
    val mccMnc: String?,
    val networkType: String?,        // "2G", "3G", "4G"
    val signalPowerDbm: Double?,
    val snrDb: Double?,
    val frequencyBand: String?,
    val cellId: String?,
    val measuredAt: Instant = Instant.now(),
)
